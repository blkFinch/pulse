package com.blkfinch.pulse.data.export

import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.EventEntity
import com.blkfinch.pulse.data.EventTypeEntity
import com.blkfinch.pulse.data.ReminderSettings
import com.blkfinch.pulse.domain.MetricDefinition
import java.io.BufferedOutputStream
import java.io.OutputStream
import java.time.Instant
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Serializes a [SnapshotV2] into the six archive members.
 *
 * Deliberately dependency-free: the export format is a public interface and must not depend
 * on any JSON or CSV library. CSV follows RFC 4180 (UTF-8, quoting for commas, quotes and new
 * lines, empty fields for nulls). Times are ISO 8601: UTC instants end in `Z`, local times carry
 * millisecond precision, settings clocks use `HH:mm`, and offsets are signed whole minutes.
 */
internal object SnapshotCodec {
    const val MANIFEST_NAME = "manifest.json"
    const val CHECKINS_NAME = "checkins.csv"
    const val EVENTS_NAME = "events.csv"
    const val EVENT_TYPES_NAME = "event_types.csv"
    const val METRIC_DEFINITIONS_NAME = "metric_definitions.csv"
    const val BACKUP_NAME = "backup.json"

    /** Archive members in write order. */
    val archiveEntries = listOf(
        MANIFEST_NAME,
        CHECKINS_NAME,
        EVENTS_NAME,
        EVENT_TYPES_NAME,
        METRIC_DEFINITIONS_NAME,
        BACKUP_NAME,
    )

    val checkInColumns = listOf(
        "id", "observed_at_utc", "local_date", "local_time", "timezone_id", "utc_offset_minutes",
        "mood", "energy", "libido", "created_at_utc", "updated_at_utc",
    )
    val eventColumns = listOf(
        "id", "observed_at_utc", "local_date", "local_time", "timezone_id", "utc_offset_minutes",
        "event_type_id", "metadata_json", "created_at_utc", "updated_at_utc",
    )
    val eventTypeColumns = listOf(
        "id", "display_name", "sort_order", "archived", "created_at_utc", "updated_at_utc",
    )
    val metricDefinitionColumns = listOf(
        "metric_id", "name", "score_1", "score_2", "score_3", "score_4", "score_5",
    )

    private const val ROW_SEPARATOR = "\r\n"

    // Fixed millisecond width keeps UTC text ordered by instant and round-trips exactly.
    private val instantFormat: DateTimeFormatter = DateTimeFormatterBuilder().appendInstant(3).toFormatter()
    private val localTimeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
    private val clockTimeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    /**
     * Writes the six members to [output]. Does not close [output]: the caller owns the stream and
     * reports success only after it has flushed and closed it. [ZipOutputStream.finish] writes the
     * central directory, so the archive is complete once this returns.
     */
    fun writeArchive(snapshot: SnapshotV2, output: OutputStream) {
        val buffered = BufferedOutputStream(output)
        val zip = ZipOutputStream(buffered)
        zip.entry(MANIFEST_NAME, manifestJson(snapshot))
        zip.entry(CHECKINS_NAME, checkInsCsv(snapshot))
        zip.entry(EVENTS_NAME, eventsCsv(snapshot))
        zip.entry(EVENT_TYPES_NAME, eventTypesCsv(snapshot))
        zip.entry(METRIC_DEFINITIONS_NAME, metricDefinitionsCsv(snapshot))
        zip.entry(BACKUP_NAME, backupJson(snapshot))
        zip.finish()
        buffered.flush()
    }

    fun manifestJson(snapshot: SnapshotV2): String = render(
        JsonObject(
            listOf(
                "format_version" to JsonInt(SNAPSHOT_FORMAT_VERSION),
                "exported_at_utc" to JsonString(instantText(snapshot.exportedAtUtc)),
                "full_snapshot" to JsonBool(true),
                "row_counts" to JsonObject(
                    listOf(
                        "checkins" to JsonInt(snapshot.rowCounts.checkins),
                        "events" to JsonInt(snapshot.rowCounts.events),
                        "event_types" to JsonInt(snapshot.rowCounts.eventTypes),
                        "metric_definitions" to JsonInt(snapshot.rowCounts.metricDefinitions),
                    ),
                ),
            ),
        ),
    )

    fun backupJson(snapshot: SnapshotV2): String = render(
        JsonObject(
            listOf(
                "format_version" to JsonInt(SNAPSHOT_FORMAT_VERSION),
                "checkins" to JsonArray(snapshot.checkIns.map(::checkInJson)),
                "events" to JsonArray(snapshot.events.map(::eventJson)),
                "event_types" to JsonArray(snapshot.eventTypes.map(::eventTypeJson)),
                "metric_definitions" to JsonArray(snapshot.metricDefinitions.map(::metricDefinitionJson)),
                "settings" to settingsJson(snapshot.settings),
            ),
        ),
    )

    fun checkInsCsv(snapshot: SnapshotV2): String = csv(checkInColumns, snapshot.checkIns.map(::checkInRow))

    fun eventsCsv(snapshot: SnapshotV2): String = csv(eventColumns, snapshot.events.map(::eventRow))

    fun eventTypesCsv(snapshot: SnapshotV2): String = csv(eventTypeColumns, snapshot.eventTypes.map(::eventTypeRow))

    fun metricDefinitionsCsv(snapshot: SnapshotV2): String =
        csv(metricDefinitionColumns, snapshot.metricDefinitions.map(::metricDefinitionRow))

    private fun checkInRow(row: CheckInEntity): List<String?> = listOf(
        row.id,
        instantText(row.observation.instant),
        row.observation.localDate.toString(),
        localTimeText(row.observation.localTime),
        row.observation.zoneId,
        row.observation.offsetMinutes.toString(),
        row.mood?.toString(),
        row.energy?.toString(),
        row.libido?.toString(),
        instantText(row.createdAt),
        instantText(row.updatedAt),
    )

    private fun eventRow(row: EventEntity): List<String?> = listOf(
        row.id,
        instantText(row.observation.instant),
        row.observation.localDate.toString(),
        localTimeText(row.observation.localTime),
        row.observation.zoneId,
        row.observation.offsetMinutes.toString(),
        row.eventTypeId,
        row.metadataJson,
        instantText(row.createdAt),
        instantText(row.updatedAt),
    )

    private fun eventTypeRow(row: EventTypeEntity): List<String?> = listOf(
        row.id,
        row.displayName,
        row.sortOrder.toString(),
        if (row.archived) "1" else "0",
        instantText(row.createdAt),
        instantText(row.updatedAt),
    )

    private fun metricDefinitionRow(row: MetricDefinition): List<String?> = listOf(
        row.metric.wireKey,
        row.name,
        row.descriptors[0],
        row.descriptors[1],
        row.descriptors[2],
        row.descriptors[3],
        row.descriptors[4],
    )

    private fun checkInJson(row: CheckInEntity): JsonNode = JsonObject(
        checkInColumns.zip(checkInRow(row)).map { (key, value) -> key to jsonScalar(key, value) },
    )

    private fun eventJson(row: EventEntity): JsonNode = JsonObject(
        eventColumns.zip(eventRow(row)).map { (key, value) -> key to jsonScalar(key, value) },
    )

    private fun eventTypeJson(row: EventTypeEntity): JsonNode = JsonObject(
        eventTypeColumns.zip(eventTypeRow(row)).map { (key, value) ->
            key to when (key) {
                "sort_order" -> JsonInt(row.sortOrder)
                "archived" -> JsonBool(row.archived)
                else -> jsonScalar(key, value)
            }
        },
    )

    private fun metricDefinitionJson(row: MetricDefinition): JsonNode = JsonObject(
        listOf(
            "metric_id" to JsonString(row.metric.wireKey),
            "name" to JsonString(row.name),
            "descriptors" to JsonArray(row.descriptors.map { JsonString(it) }),
        ),
    )

    private fun jsonScalar(key: String, value: String?): JsonNode = when {
        value == null -> JsonNull
        key == "utc_offset_minutes" || key == "mood" || key == "energy" || key == "libido" -> JsonInt(value.toInt())
        else -> JsonString(value)
    }

    private fun settingsJson(settings: ReminderSettings): JsonNode = JsonObject(
        listOf(
            "enabled" to JsonBool(settings.enabled),
            "times" to JsonArray(settings.times.map { JsonString(it.format(clockTimeFormat)) }),
            "days" to JsonArray(settings.days.sortedBy { it.value }.map { JsonInt(it.value) }),
            "quiet_hours" to (
                settings.quietHours?.let { quiet ->
                    JsonObject(
                        listOf(
                            "start" to JsonString(quiet.start.format(clockTimeFormat)),
                            "end" to JsonString(quiet.end.format(clockTimeFormat)),
                        ),
                    )
                } ?: JsonNull
                ),
        ),
    )

    private fun instantText(instant: Instant): String = instantFormat.format(instant)

    private fun localTimeText(time: LocalTime): String = localTimeFormat.format(time)

    private fun csv(columns: List<String>, rows: List<List<String?>>): String = buildString {
        append(columns.joinToString(",") { csvField(it) })
        append(ROW_SEPARATOR)
        rows.forEach { row ->
            append(row.joinToString(",") { csvField(it) })
            append(ROW_SEPARATOR)
        }
    }

    private fun csvField(value: String?): String {
        if (value == null) return ""
        val needsQuotes = value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuotes) "\"" + value.replace("\"", "\"\"") + "\"" else value
    }

    private fun ZipOutputStream.entry(name: String, text: String) {
        putNextEntry(ZipEntry(name))
        write(text.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private sealed interface JsonNode

    private object JsonNull : JsonNode
    private data class JsonBool(val value: Boolean) : JsonNode
    private data class JsonInt(val value: Int) : JsonNode
    private data class JsonString(val value: String) : JsonNode
    private data class JsonArray(val items: List<JsonNode>) : JsonNode
    private data class JsonObject(val fields: List<Pair<String, JsonNode>>) : JsonNode

    private fun render(node: JsonNode): String = buildString { renderNode(node, 0, this) }

    private fun renderNode(node: JsonNode, indentLevel: Int, out: StringBuilder) {
        when (node) {
            JsonNull -> out.append("null")
            is JsonBool -> out.append(node.value.toString())
            is JsonInt -> out.append(node.value.toString())
            is JsonString -> out.append(quote(node.value))
            is JsonArray -> renderArray(node, indentLevel, out)
            is JsonObject -> renderObject(node, indentLevel, out)
        }
    }

    private fun renderArray(node: JsonArray, indentLevel: Int, out: StringBuilder) {
        if (node.items.isEmpty()) {
            out.append("[]")
            return
        }
        out.append("[\n")
        node.items.forEachIndexed { index, item ->
            indent(out, indentLevel + 1)
            renderNode(item, indentLevel + 1, out)
            if (index != node.items.lastIndex) out.append(',')
            out.append('\n')
        }
        indent(out, indentLevel)
        out.append(']')
    }

    private fun renderObject(node: JsonObject, indentLevel: Int, out: StringBuilder) {
        if (node.fields.isEmpty()) {
            out.append("{}")
            return
        }
        out.append("{\n")
        node.fields.forEachIndexed { index, (key, value) ->
            indent(out, indentLevel + 1)
            out.append(quote(key)).append(": ")
            renderNode(value, indentLevel + 1, out)
            if (index != node.fields.lastIndex) out.append(',')
            out.append('\n')
        }
        indent(out, indentLevel)
        out.append('}')
    }

    private fun indent(out: StringBuilder, level: Int) {
        repeat(level) { out.append("  ") }
    }

    private fun quote(value: String): String = buildString(value.length + 2) {
        append('"')
        value.forEach { ch ->
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                else -> if (ch < ' ') append("\\u%04x".format(ch.code)) else append(ch)
            }
        }
        append('"')
    }
}
