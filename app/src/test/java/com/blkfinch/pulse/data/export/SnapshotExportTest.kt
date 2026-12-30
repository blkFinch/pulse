package com.blkfinch.pulse.data.export

import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.EventEntity
import com.blkfinch.pulse.data.EventTypeEntity
import com.blkfinch.pulse.data.QuietHours
import com.blkfinch.pulse.data.RecordedObservation
import com.blkfinch.pulse.data.ReminderSettings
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies the archive as a whole: the five members, the manifest row counts and field
 * preservation, using an independent JSON reader and CSV reader.
 */
class SnapshotExportTest {
    private val zone = ZoneId.of("America/Chicago")

    @Test
    fun archiveHasFiveEntriesAndManifestMatchesCsvRowCounts() {
        val snapshot = snapshot()
        val entries = writeAndRead(snapshot)

        assertEquals(
            setOf("manifest.json", "checkins.csv", "events.csv", "event_types.csv", "backup.json"),
            entries.keys,
        )

        val manifest = asMap(parseJson(entries.getValue("manifest.json")))
        assertEquals(1L, (manifest["format_version"] as Number).toLong())
        assertEquals(true, manifest["full_snapshot"])
        assertEquals("2026-03-12T00:00:00.000Z", manifest["exported_at_utc"])

        val counts = asMap(manifest["row_counts"])
        assertEquals(snapshot.checkIns.size.toLong(), (counts["checkins"] as Number).toLong())
        assertEquals(snapshot.events.size.toLong(), (counts["events"] as Number).toLong())
        assertEquals(snapshot.eventTypes.size.toLong(), (counts["event_types"] as Number).toLong())

        assertEquals(snapshot.checkIns.size, dataRowCount(entries.getValue("checkins.csv")))
        assertEquals(snapshot.events.size, dataRowCount(entries.getValue("events.csv")))
        assertEquals(snapshot.eventTypes.size, dataRowCount(entries.getValue("event_types.csv")))
    }

    @Test
    fun backupJsonPreservesEveryFieldIncludingNullsAndSettings() {
        val snapshot = snapshot(settings = settingsWithQuietHours())
        val backup = asMap(parseJson(writeAndRead(snapshot).getValue("backup.json")))

        assertEquals(1L, (backup["format_version"] as Number).toLong())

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

        val settings = asMap(backup["settings"])
        assertEquals(true, settings["enabled"])
        assertEquals(listOf("09:00", "12:00"), asList(settings["times"]))
        assertEquals(listOf(1L, 3L, 7L), asList(settings["days"]))
        val quiet = asMap(settings["quiet_hours"])
        assertEquals("12:10", quiet["start"])
        assertEquals("13:00", quiet["end"])
    }

    @Test
    fun publishedExampleMatchesTheDocumentedFormat() {
        val dir = File(repoRoot(), "docs/examples/pulse-v1")
        assertTrue("expected example directory at ${dir.path}", dir.isDirectory)

        val manifest = asMap(parseJson(File(dir, "manifest.json").readText()))
        assertEquals(1L, (manifest["format_version"] as Number).toLong())

        val checkIns = File(dir, "checkins.csv").readText()
        val events = File(dir, "events.csv").readText()
        val types = File(dir, "event_types.csv").readText()
        val counts = asMap(manifest["row_counts"])
        assertEquals((counts["checkins"] as Number).toLong(), dataRowCount(checkIns).toLong())
        assertEquals((counts["events"] as Number).toLong(), dataRowCount(events).toLong())
        assertEquals((counts["event_types"] as Number).toLong(), dataRowCount(types).toLong())

        assertEquals(SnapshotCodec.checkInColumns, parseCsv(checkIns).first())
        assertEquals(SnapshotCodec.eventColumns, parseCsv(events).first())
        assertEquals(SnapshotCodec.eventTypeColumns, parseCsv(types).first())

        val typeIds = parseCsv(types).drop(1).map { it[0] }.toSet()
        assertTrue(parseCsv(events).drop(1).all { it[6] in typeIds })

        val backup = asMap(parseJson(File(dir, "backup.json").readText()))
        assertEquals(asList(backup["event_types"]).size, dataRowCount(types))
        assertTrue(backup.containsKey("settings"))
    }

    private fun writeAndRead(snapshot: SnapshotV1): Map<String, String> {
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

    private fun snapshot(settings: ReminderSettings = ReminderSettings()): SnapshotV1 = SnapshotV1(
        exportedAtUtc = Instant.parse("2026-03-12T00:00:00.000Z"),
        checkIns = listOf(checkIn("c-1", "2026-03-10T14:00:00.123Z", mood = 1, energy = null, libido = 4)),
        events = listOf(event("e-1", "2026-03-10T15:00:00.000Z", "t-meal", null)),
        eventTypes = listOf(
            eventType("t-meal", "Meal", 0, archived = false),
            eventType("t-nap", "Nap", 1, archived = true),
        ),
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
                when {
                    ch == '"' -> return sb.toString()
                    ch == '\\' -> sb.append(readEscape())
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
