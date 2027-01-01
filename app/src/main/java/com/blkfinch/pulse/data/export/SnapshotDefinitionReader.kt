package com.blkfinch.pulse.data.export

import com.blkfinch.pulse.domain.DefaultMetricCatalog
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.MetricDefinition
import com.blkfinch.pulse.domain.MetricDefinitionValidator

/** Raised when a backup payload does not contain a complete, valid metric definition set. */
class SnapshotDefinitionReadException(message: String) : IllegalArgumentException(message)

/**
 * Version-dispatched reader for the metric definitions a restore will apply.
 *
 * The public format version controls the definition source:
 * - Version 1 never shipped definitions, so it always supplies the frozen factory catalog
 *   regardless of any customizations on the destination device.
 * - Version 2 must carry exactly one valid definition for every known slot, in any order.
 *
 * All validation completes before a caller replaces local data. Unknown versions, missing or
 * extra slots, invalid labels, duplicate names or IDs and wrong descriptor counts are rejected.
 */
object SnapshotDefinitionReader {
    /** Reads the definitions from the authoritative backup.json payload. */
    fun read(backupJson: String): List<MetricDefinition> {
        val root = JsonParser(backupJson).parseDocument()
        if (root !is Map<*, *>) {
            throw SnapshotDefinitionReadException("backup.json must be a JSON object.")
        }
        val version = root["format_version"]
        if (version !is Long) {
            throw SnapshotDefinitionReadException("backup.json format_version must be an integer.")
        }
        return when (version) {
            1L -> DefaultMetricCatalog.definitions
            2L -> readVersion2(root)
            else -> throw SnapshotDefinitionReadException("Unsupported snapshot format version: $version.")
        }
    }

    private fun readVersion2(root: Map<*, *>): List<MetricDefinition> {
        val rawDefinitions = root["metric_definitions"]
            ?: throw SnapshotDefinitionReadException("backup.json version 2 must include metric_definitions.")
        if (rawDefinitions !is List<*>) {
            throw SnapshotDefinitionReadException("metric_definitions must be an array.")
        }

        val seenIds = mutableSetOf<String>()
        val byMetric = mutableMapOf<Metric, MetricDefinition>()

        rawDefinitions.forEachIndexed { index, raw ->
            if (raw !is Map<*, *>) {
                throw SnapshotDefinitionReadException("metric_definitions[$index] must be an object.")
            }
            val metricId = raw["metric_id"] as? String
                ?: throw SnapshotDefinitionReadException("metric_definitions[$index].metric_id must be a string.")
            val metric = Metric.fromWireKey(metricId)
                ?: throw SnapshotDefinitionReadException("Unknown metric slot: $metricId.")
            if (!seenIds.add(metricId)) {
                throw SnapshotDefinitionReadException("Duplicate metric_id: $metricId.")
            }
            val name = raw["name"] as? String
                ?: throw SnapshotDefinitionReadException("metric_definitions[$index].name must be a string.")
            val rawDescriptors = raw["descriptors"] as? List<*>
                ?: throw SnapshotDefinitionReadException("metric_definitions[$index].descriptors must be an array.")
            if (rawDescriptors.size != MetricDefinitionValidator.SCORE_COUNT) {
                throw SnapshotDefinitionReadException(
                    "metric_definitions[$index].descriptors must have exactly " +
                        "${MetricDefinitionValidator.SCORE_COUNT} entries.",
                )
            }
            val descriptors = rawDescriptors.mapIndexed { descriptorIndex, descriptor ->
                descriptor as? String ?: throw SnapshotDefinitionReadException(
                    "metric_definitions[$index].descriptors[$descriptorIndex] must be a string.",
                )
            }
            val definition = try {
                MetricDefinitionValidator.validate(metric, name, descriptors)
            } catch (error: IllegalArgumentException) {
                throw SnapshotDefinitionReadException("Invalid definition for $metricId: ${error.message}")
            }
            byMetric[metric] = definition
        }

        val missing = Metric.entries.filter { it !in byMetric }
        if (missing.isNotEmpty()) {
            throw SnapshotDefinitionReadException(
                "Missing metric definitions for: ${missing.joinToString { it.wireKey }}.",
            )
        }

        val byName = mutableMapOf<String, Metric>()
        byMetric.values.forEach { definition ->
            val existing = byName.put(definition.nameKey, definition.metric)
            if (existing != null) {
                throw SnapshotDefinitionReadException(
                    "Duplicate metric definition name '${definition.name}'.",
                )
            }
        }

        return Metric.entries.map { byMetric.getValue(it) }
    }

    /** Minimal dependency-free JSON reader; the export format avoids external JSON libraries. */
    private class JsonParser(private val text: String) {
        private var index = 0

        fun parseDocument(): Any? {
            skipWhitespace()
            val value = parseValue()
            skipWhitespace()
            if (index != text.length) fail("Trailing content at $index")
            return value
        }

        private fun parseValue(): Any? {
            skipWhitespace()
            if (index >= text.length) fail("Unexpected end of JSON")
            return when (val ch = text[index]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> { expect("true"); true }
                'f' -> { expect("false"); false }
                'n' -> { expect("null"); null }
                else -> if (ch == '-' || ch in '0'..'9') parseNumber() else fail("Unexpected '$ch' at $index")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect("{")
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek() == '}') { index++; return map }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(":")
                val value = parseValue()
                if (map.containsKey(key)) fail("Duplicate JSON key '$key'")
                map[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> index++
                    '}' -> { index++; return map }
                    else -> fail("Expected ',' or '}' at $index")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expect("[")
            val items = mutableListOf<Any?>()
            skipWhitespace()
            if (peek() == ']') { index++; return items }
            while (true) {
                items.add(parseValue())
                skipWhitespace()
                when (peek()) {
                    ',' -> index++
                    ']' -> { index++; return items }
                    else -> fail("Expected ',' or ']' at $index")
                }
            }
        }

        private fun parseString(): String {
            expect("\"")
            val builder = StringBuilder()
            while (true) {
                if (index >= text.length) fail("Unterminated string")
                when (val ch = text[index++]) {
                    '"' -> return builder.toString()
                    '\\' -> builder.append(parseEscape())
                    else -> builder.append(ch)
                }
            }
        }

        private fun parseEscape(): Char {
            if (index >= text.length) fail("Unterminated escape")
            return when (val escape = text[index++]) {
                '"' -> '"'
                '\\' -> '\\'
                '/' -> '/'
                'b' -> '\b'
                'f' -> '\u000C'
                'n' -> '\n'
                'r' -> '\r'
                't' -> '\t'
                'u' -> {
                    if (index + 4 > text.length) fail("Truncated unicode escape")
                    val hex = text.substring(index, index + 4)
                    index += 4
                    hex.toIntOrNull(16)?.toChar() ?: fail("Invalid unicode escape")
                }
                else -> fail("Invalid escape \\$escape")
            }
        }

        private fun parseNumber(): Any {
            val start = index
            if (peek() == '-') index++
            while (index < text.length && text[index] in '0'..'9') index++
            var isInteger = true
            if (index < text.length && text[index] == '.') {
                isInteger = false
                index++
                while (index < text.length && text[index] in '0'..'9') index++
            }
            if (index < text.length && (text[index] == 'e' || text[index] == 'E')) {
                isInteger = false
                index++
                if (index < text.length && (text[index] == '+' || text[index] == '-')) index++
                while (index < text.length && text[index] in '0'..'9') index++
            }
            val raw = text.substring(start, index)
            return if (isInteger) {
                raw.toLongOrNull() ?: fail("Invalid number '$raw'")
            } else {
                raw.toDoubleOrNull() ?: fail("Invalid number '$raw'")
            }
        }

        private fun expect(token: String) {
            if (!text.startsWith(token, index)) fail("Expected '$token' at $index")
            index += token.length
        }

        private fun peek(): Char {
            if (index >= text.length) fail("Unexpected end of JSON")
            return text[index]
        }

        private fun skipWhitespace() {
            while (index < text.length && text[index].isWhitespace()) index++
        }

        private fun fail(message: String): Nothing = throw SnapshotDefinitionReadException(message)
    }
}
