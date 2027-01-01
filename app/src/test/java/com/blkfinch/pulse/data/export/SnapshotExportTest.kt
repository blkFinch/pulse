package com.blkfinch.pulse.data.export

import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.EventEntity
import com.blkfinch.pulse.data.EventTypeEntity
import com.blkfinch.pulse.data.QuietHours
import com.blkfinch.pulse.data.RecordedObservation
import com.blkfinch.pulse.data.ReminderSettings
import com.blkfinch.pulse.domain.DefaultMetricCatalog
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.MetricDefinition
import com.blkfinch.pulse.domain.ObservationTime
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.zip.ZipInputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies the archive as a whole: the six members, the manifest row counts, metric definitions
 * and field preservation, using an independent JSON reader and CSV reader.
 */
class SnapshotExportTest {
    private val zone = ZoneId.of("America/Chicago")

    @Test
    fun archiveHasSixEntriesAndManifestMatchesCsvRowCounts() {
        val snapshot = snapshot()
        val entries = writeAndRead(snapshot)

        assertEquals(
            setOf(
                "manifest.json", "checkins.csv", "events.csv", "event_types.csv",
                "metric_definitions.csv", "backup.json",
            ),
            entries.keys,
        )

        val manifest = asMap(parseJson(entries.getValue("manifest.json")))
        assertEquals(2L, (manifest["format_version"] as Number).toLong())
        assertEquals(true, manifest["full_snapshot"])
        assertEquals("2026-03-12T00:00:00.000Z", manifest["exported_at_utc"])

        val counts = asMap(manifest["row_counts"])
        assertEquals(snapshot.checkIns.size.toLong(), (counts["checkins"] as Number).toLong())
        assertEquals(snapshot.events.size.toLong(), (counts["events"] as Number).toLong())
        assertEquals(snapshot.eventTypes.size.toLong(), (counts["event_types"] as Number).toLong())
        assertEquals(snapshot.metricDefinitions.size.toLong(), (counts["metric_definitions"] as Number).toLong())
        assertEquals(3L, (counts["metric_definitions"] as Number).toLong())

        assertEquals(snapshot.checkIns.size, dataRowCount(entries.getValue("checkins.csv")))
        assertEquals(snapshot.events.size, dataRowCount(entries.getValue("events.csv")))
        assertEquals(snapshot.eventTypes.size, dataRowCount(entries.getValue("event_types.csv")))
        assertEquals(snapshot.metricDefinitions.size, dataRowCount(entries.getValue("metric_definitions.csv")))
    }

    @Test
    fun metricDefinitionsAppearInCsvAndJsonInSlotOrderAndAgree() {
        val pain = MetricDefinition(
            metric = Metric.LIBIDO,
            name = "Pain, \"peak\"",
            descriptors = listOf("None", "Mild, \"soft\"", "Mod\u00e9r\u00e9 \u2713", "Severe", "\u00c9xtr\u00eame"),
        )
        val definitions = listOf(
            DefaultMetricCatalog.forMetric(Metric.MOOD),
            DefaultMetricCatalog.forMetric(Metric.ENERGY),
            pain,
        )
        val snapshot = snapshot(
            checkIns = listOf(
                checkIn("c-1", "2026-03-10T14:00:00.123Z", mood = 1, energy = null, libido = 4),
                checkIn("c-2", "2026-03-10T15:00:00.123Z", mood = null, energy = 3, libido = null),
            ),
            metricDefinitions = definitions,
        )
        val entries = writeAndRead(snapshot)

        val csvRows = parseCsv(entries.getValue("metric_definitions.csv"))
        assertEquals(
            listOf("metric_id", "name", "score_1", "score_2", "score_3", "score_4", "score_5"),
            csvRows.first(),
        )
        assertEquals(listOf("mood", "energy", "libido"), csvRows.drop(1).map { it[0] })
        assertEquals(
            listOf("libido", "Pain, \"peak\"", "None", "Mild, \"soft\"", "Mod\u00e9r\u00e9 \u2713", "Severe", "\u00c9xtr\u00eame"),
            csvRows.drop(1)[2],
        )

        val backup = asMap(parseJson(entries.getValue("backup.json")))
        assertEquals(2L, (backup["format_version"] as Number).toLong())
        val jsonDefinitions = asList(backup["metric_definitions"]).map(::asMap)
        assertEquals(listOf("mood", "energy", "libido"), jsonDefinitions.map { it["metric_id"] })
        assertEquals(
            definitions.map { definition ->
                listOf(definition.metric.wireKey, definition.name) + definition.descriptors
            },
            jsonDefinitions.map { definition ->
                listOf(definition["metric_id"] as String, definition["name"] as String) +
                    asList(definition["descriptors"]).map { it as String }
            },
        )
        assertEquals(csvRows.drop(1), jsonDefinitions.map { definition ->
            listOf(definition["metric_id"] as String, definition["name"] as String) +
                asList(definition["descriptors"]).map { it as String }
        })

        // Join a historical libido=4 to Pain/Severe using only the archive contents.
        val checkInHeader = parseCsv(entries.getValue("checkins.csv")).first()
        val parsedCheckIns = parseCsv(entries.getValue("checkins.csv")).drop(1)
        val libidoIndex = checkInHeader.indexOf("libido")
        val definitionHeader = csvRows.first()
        val libidoDefinition = csvRows.drop(1).single { it[definitionHeader.indexOf("metric_id")] == "libido" }
        fun descriptor(score: Int): String = libidoDefinition[definitionHeader.indexOf("score_$score")]
        assertEquals("4", parsedCheckIns[0][libidoIndex])
        assertEquals("Severe", descriptor(parsedCheckIns[0][libidoIndex].toInt()))
        assertEquals("", parsedCheckIns[1][libidoIndex])
        assertEquals("Pain, \"peak\"", libidoDefinition[definitionHeader.indexOf("name")])
    }

    @Test
    fun backupJsonPreservesEveryFieldIncludingNullsAndSettings() {
        val snapshot = snapshot(settings = settingsWithQuietHours())
        val backup = asMap(parseJson(writeAndRead(snapshot).getValue("backup.json")))

        assertEquals(2L, (backup["format_version"] as Number).toLong())

        val checkIn = asMap(asList(backup["checkins"]).first())
        assertEquals("c-1", checkIn["id"])
        assertEquals("2026-03-10T14:00:00.123Z", checkIn["observed_at_utc"])
        assertEquals("2026-03-10", checkIn["local_date"])
        assertEquals("09:00:00.123", checkIn["local_time"])
        assertEquals("America/Chicago", checkIn["timezone_id"])
        assertEquals(-300L, (checkIn["utc_offset_minutes"] as Number).toLong())
        assertEquals(1L, (checkIn["mood"] as Number).toLong())
        assertNull(checkIn["energy"])
        assertEquals(4L, (checkIn["libido"] as Number).toLong())

        val event = asMap(asList(backup["events"]).first())
        assertEquals("t-meal", event["event_type_id"])
        assertTrue(event.containsKey("metadata_json"))
        assertNull(event["metadata_json"])

        val typeIds = asList(backup["event_types"]).map { asMap(it)["id"] }.toSet()
        assertTrue(asList(backup["events"]).all { asMap(it)["event_type_id"] in typeIds })
        val archivedType = asList(backup["event_types"]).map { asMap(it) }.single { it["id"] == "t-nap" }
        assertEquals(true, archivedType["archived"])

        val definitions = asList(backup["metric_definitions"]).map(::asMap)
        assertEquals(listOf("mood", "energy", "libido"), definitions.map { it["metric_id"] })
        assertEquals(
            DefaultMetricCatalog.definitions.map { it.name },
            definitions.map { it["name"] },
        )
        assertEquals(
            DefaultMetricCatalog.definitions.map { it.descriptors },
            definitions.map { asList(it["descriptors"]) },
        )

        val settings = asMap(backup["settings"])
        assertEquals(true, settings["enabled"])
        assertEquals(listOf("09:00", "12:00"), asList(settings["times"]))
        assertEquals(listOf(1L, 3L, 7L), asList(settings["days"]))
        val quiet = asMap(settings["quiet_hours"])
        assertEquals("12:10", quiet["start"])
        assertEquals("13:00", quiet["end"])
    }

    @Test
    fun publishedV1ExampleRemainsTheFrozenVersionOneFormat() {
        val dir = File(repoRoot(), "docs/examples/pulse-v1")
        assertTrue("expected example directory at ${dir.path}", dir.isDirectory)
        assertFalse(File(dir, "metric_definitions.csv").exists())

        val manifest = asMap(parseJson(File(dir, "manifest.json").readText()))
        assertEquals(1L, (manifest["format_version"] as Number).toLong())

        val checkIns = File(dir, "checkins.csv").readText()
        val events = File(dir, "events.csv").readText()
        val types = File(dir, "event_types.csv").readText()
        val counts = asMap(manifest["row_counts"])
        assertEquals((counts["checkins"] as Number).toLong(), dataRowCount(checkIns).toLong())
        assertEquals((counts["events"] as Number).toLong(), dataRowCount(events).toLong())
        assertEquals((counts["event_types"] as Number).toLong(), dataRowCount(types).toLong())
        assertFalse(counts.containsKey("metric_definitions"))

        assertEquals(SnapshotCodec.checkInColumns, parseCsv(checkIns).first())
        assertEquals(SnapshotCodec.eventColumns, parseCsv(events).first())
        assertEquals(SnapshotCodec.eventTypeColumns, parseCsv(types).first())

        val typeIds = parseCsv(types).drop(1).map { it[0] }.toSet()
        assertTrue(parseCsv(events).drop(1).all { it[6] in typeIds })

        val backup = asMap(parseJson(File(dir, "backup.json").readText()))
        assertEquals(1L, (backup["format_version"] as Number).toLong())
        assertEquals(asList(backup["event_types"]).size, dataRowCount(types))
        assertFalse(backup.containsKey("metric_definitions"))
        assertTrue(backup.containsKey("settings"))
    }

    @Test
    fun publishedV2ExampleJoinsHistoricalLibidoToPainSevereAndKeepsSkippedValue() {
        val dir = File(repoRoot(), "docs/examples/pulse-v2")
        assertTrue("expected example directory at ${dir.path}", dir.isDirectory)

        val manifest = asMap(parseJson(File(dir, "manifest.json").readText()))
        assertEquals(2L, (manifest["format_version"] as Number).toLong())
        val counts = asMap(manifest["row_counts"])
        val checkInsText = File(dir, "checkins.csv").readText()
        val eventsText = File(dir, "events.csv").readText()
        val typesText = File(dir, "event_types.csv").readText()
        val definitionsText = File(dir, "metric_definitions.csv").readText()
        assertEquals((counts["checkins"] as Number).toLong(), dataRowCount(checkInsText).toLong())
        assertEquals((counts["events"] as Number).toLong(), dataRowCount(eventsText).toLong())
        assertEquals((counts["event_types"] as Number).toLong(), dataRowCount(typesText).toLong())
        assertEquals((counts["metric_definitions"] as Number).toLong(), dataRowCount(definitionsText).toLong())
        assertEquals(3L, (counts["metric_definitions"] as Number).toLong())

        assertEquals(SnapshotCodec.checkInColumns, parseCsv(checkInsText).first())
        assertEquals(SnapshotCodec.eventColumns, parseCsv(eventsText).first())
        assertEquals(SnapshotCodec.eventTypeColumns, parseCsv(typesText).first())
        assertEquals(SnapshotCodec.metricDefinitionColumns, parseCsv(definitionsText).first())

        val definitionRows = parseCsv(definitionsText).drop(1)
        assertEquals(listOf("mood", "energy", "libido"), definitionRows.map { it[0] })
        val libidoRow = definitionRows.single { it[0] == "libido" }
        assertEquals("Pain", libidoRow[1])
        assertEquals(listOf("None", "Mild", "Moderate", "Severe", "Extreme"), libidoRow.drop(2))

        val checkInHeader = parseCsv(checkInsText).first()
        val checkInRows = parseCsv(checkInsText).drop(1)
        val libidoIndex = checkInHeader.indexOf("libido")
        val scored = checkInRows.single { it[libidoIndex].isNotEmpty() }
        val skipped = checkInRows.single { it[libidoIndex].isEmpty() }
        assertEquals("4", scored[libidoIndex])
        assertEquals("Severe", libidoRow[1 + scored[libidoIndex].toInt()])
        assertEquals("", skipped[libidoIndex])
        assertEquals("3", skipped[checkInHeader.indexOf("energy")])

        val backup = asMap(parseJson(File(dir, "backup.json").readText()))
        assertEquals(2L, (backup["format_version"] as Number).toLong())
        val backupDefinitions = asList(backup["metric_definitions"]).map(::asMap)
        assertEquals(
            definitionRows.map { row -> listOf(row[0], row[1]) + row.drop(2) },
            backupDefinitions.map { definition ->
                listOf(definition["metric_id"] as String, definition["name"] as String) +
                    asList(definition["descriptors"]).map { it as String }
            },
        )
        assertEquals(
            checkInRows.map { row -> row[libidoIndex] },
            asList(backup["checkins"]).map { checkIn ->
                val value = asMap(checkIn)["libido"]
                value?.toString() ?: ""
            },
        )
        val typeIds = parseCsv(typesText).drop(1).map { it[0] }.toSet()
        assertTrue(parseCsv(eventsText).drop(1).all { it[6] in typeIds })
    }

    private fun writeAndRead(snapshot: SnapshotV2): Map<String, String> {
        val bytes = ByteArrayOutputStream()
        SnapshotCodec.writeArchive(snapshot, bytes)
        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes.toByteArray())).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entries[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return entries
    }

    private fun settingsWithQuietHours() = ReminderSettings(
        enabled = true,
        times = listOf(LocalTime.of(9, 0), LocalTime.of(12, 0)),
        days = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.SUNDAY),
        quietHours = QuietHours(LocalTime.of(12, 10), LocalTime.of(13, 0)),
    )

    private fun snapshot(
        settings: ReminderSettings = ReminderSettings(),
        metricDefinitions: List<MetricDefinition> = DefaultMetricCatalog.definitions,
        checkIns: List<CheckInEntity> = listOf(
            checkIn("c-1", "2026-03-10T14:00:00.123Z", mood = 1, energy = null, libido = 4),
        ),
    ): SnapshotV2 = SnapshotV2(
        exportedAtUtc = Instant.parse("2026-03-12T00:00:00.000Z"),
        checkIns = checkIns,
        events = listOf(event("e-1", "2026-03-10T15:00:00.000Z", "t-meal", null)),
        eventTypes = listOf(
            eventType("t-meal", "Meal", 0, archived = false),
            eventType("t-nap", "Nap", 1, archived = true),
        ),
        metricDefinitions = metricDefinitions,
        settings = settings,
    )

    private fun checkIn(id: String, utc: String, mood: Int?, energy: Int?, libido: Int?): CheckInEntity {
        val time = ObservationTime.at(Instant.parse(utc), zone)
        return CheckInEntity(
            id, RecordedObservation(time), mood, energy, libido, time.instant, time.instant,
        )
    }

    private fun event(id: String, utc: String, typeId: String, metadata: String?): EventEntity {
        val time = ObservationTime.at(Instant.parse(utc), zone)
        return EventEntity(id, RecordedObservation(time), typeId, metadata, time.instant, time.instant)
    }

    private fun eventType(id: String, name: String, sortOrder: Int, archived: Boolean) = EventTypeEntity(
        id, name, sortOrder, archived,
        if (archived) null else name.lowercase(),
        Instant.parse("2026-01-01T00:00:00.000Z"),
        Instant.parse("2026-01-01T00:00:00.000Z"),
    )

    private fun dataRowCount(csv: String): Int = parseCsv(csv).size - 1

    private fun repoRoot(): File {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            if (File(dir, "settings.gradle.kts").isFile) return dir
            dir = dir.parentFile
        }
        error("Could not locate repository root from ${File("").absolutePath}")
    }

    // --- independent helpers -----------------------------------------------------------------

    @Suppress("UNCHECKED_CAST")
    private fun asMap(value: Any?): Map<String, Any?> = value as Map<String, Any?>

    private fun asList(value: Any?): List<Any?> = value as List<Any?>

    private fun parseCsv(text: String): List<List<String>> {
        val records = mutableListOf<List<String>>()
        val field = StringBuilder()
        val row = mutableListOf<String>()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                when {
                    ch == '"' && i + 1 < text.length && text[i + 1] == '"' -> { field.append('"'); i += 2 }
                    ch == '"' -> { inQuotes = false; i++ }
                    else -> { field.append(ch); i++ }
                }
                continue
            }
            when (ch) {
                '"' -> { inQuotes = true; i++ }
                ',' -> { row.add(field.toString()); field.setLength(0); i++ }
                '\r' -> {
                    if (i + 1 < text.length && text[i + 1] == '\n') i += 2 else i++
                    row.add(field.toString()); field.setLength(0); records.add(row.toList()); row.clear()
                }
                '\n' -> { row.add(field.toString()); field.setLength(0); records.add(row.toList()); row.clear(); i++ }
                else -> { field.append(ch); i++ }
            }
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString()); records.add(row.toList())
        }
        return records
    }

    private fun parseJson(text: String): Any? = JsonReader(text).readDocument()

    private class JsonReader(private val text: String) {
        private var index = 0

        fun readDocument(): Any? {
            skipWs()
            val value = readValue()
            skipWs()
            require(index == text.length) { "Trailing content at $index" }
            return value
        }

        private fun readValue(): Any? {
            skipWs()
            return when (val ch = text[index]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't' -> { expect("true"); true }
                'f' -> { expect("false"); false }
                'n' -> { expect("null"); null }
                else -> if (ch == '-' || ch.isDigit()) readNumber() else error("Unexpected '$ch' at $index")
            }
        }

        private fun readObject(): Map<String, Any?> {
            expect("{")
            val map = LinkedHashMap<String, Any?>()
            skipWs()
            if (peek() == '}') { index++; return map }
            while (true) {
                skipWs()
                val key = readString()
                skipWs()
                expect(":")
                map[key] = readValue()
                skipWs()
                when (peek()) {
                    ',' -> index++
                    '}' -> { index++; return map }
                    else -> error("Expected ',' or '}' at $index")
                }
            }
        }

        private fun readArray(): List<Any?> {
            expect("[")
            val list = mutableListOf<Any?>()
            skipWs()
            if (peek() == ']') { index++; return list }
            while (true) {
                list.add(readValue())
                skipWs()
                when (peek()) {
                    ',' -> index++
                    ']' -> { index++; return list }
                    else -> error("Expected ',' or ']' at $index")
                }
            }
        }

        private fun readString(): String {
            expect("\"")
            val sb = StringBuilder()
            while (true) {
                val ch = text[index++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> sb.append(readEscape())
                    else -> sb.append(ch)
                }
            }
        }

        private fun readEscape(): Char {
            val esc = text[index++]
            return when (esc) {
                '"' -> '"'
                '\\' -> '\\'
                '/' -> '/'
                'b' -> '\b'
                'f' -> '\u000C'
                'n' -> '\n'
                'r' -> '\r'
                't' -> '\t'
                'u' -> {
                    val hex = text.substring(index, index + 4)
                    index += 4
                    hex.toInt(16).toChar()
                }
                else -> error("Bad escape \\$esc")
            }
        }

        private fun readNumber(): Long {
            val start = index
            if (peek() == '-') index++
            while (index < text.length && text[index].isDigit()) index++
            return text.substring(start, index).toLong()
        }

        private fun expect(token: String) {
            require(text.startsWith(token, index)) { "Expected '$token' at $index" }
            index += token.length
        }

        private fun peek(): Char = text[index]

        private fun skipWs() {
            while (index < text.length && text[index].isWhitespace()) index++
        }
    }
}
