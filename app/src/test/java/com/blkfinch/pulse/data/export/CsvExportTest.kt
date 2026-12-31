package com.blkfinch.pulse.data.export

import com.blkfinch.pulse.data.CheckInEntity
import com.blkfinch.pulse.data.EventEntity
import com.blkfinch.pulse.data.EventTypeEntity
import com.blkfinch.pulse.data.RecordedObservation
import com.blkfinch.pulse.data.ReminderSettings
import com.blkfinch.pulse.domain.DefaultMetricCatalog
import com.blkfinch.pulse.domain.Metric
import com.blkfinch.pulse.domain.MetricDefinition
import com.blkfinch.pulse.domain.ObservationTime
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies the CSV members with an independent RFC 4180 parser.
 *
 * The parser deliberately shares no code with [SnapshotCodec] so a quoting or null bug cannot
 * pass unnoticed. Unicode, commas, quotes and embedded newlines must survive a round trip.
 */
class CsvExportTest {
    private val zone = ZoneId.of("America/Chicago")

    @Test
    fun headersMatchTheDocumentedSpecOrder() {
        val rows = parseCsv(SnapshotCodec.checkInsCsv(snapshot(emptyList(), emptyList(), emptyList())))
        assertEquals(SnapshotCodec.checkInColumns, rows.first())

        val eventRows = parseCsv(SnapshotCodec.eventsCsv(snapshot(emptyList(), emptyList(), emptyList())))
        assertEquals(SnapshotCodec.eventColumns, eventRows.first())

        val typeRows = parseCsv(SnapshotCodec.eventTypesCsv(snapshot(emptyList(), emptyList(), emptyList())))
        assertEquals(SnapshotCodec.eventTypeColumns, typeRows.first())

        val definitionRows =
            parseCsv(SnapshotCodec.metricDefinitionsCsv(snapshot(emptyList(), emptyList(), emptyList())))
        assertEquals(SnapshotCodec.metricDefinitionColumns, definitionRows.first())
        assertEquals(
            listOf("metric_id", "name", "score_1", "score_2", "score_3", "score_4", "score_5"),
            definitionRows.first(),
        )
    }

    @Test
    fun checkInNullsUseEmptyFieldsAndKeepIsoTimes() {
        val checkIn = checkIn("c-1", "2026-03-10T14:00:00.123Z", mood = 1, energy = null, libido = 4)
        val rows = parseCsv(SnapshotCodec.checkInsCsv(snapshot(listOf(checkIn), emptyList(), emptyList())))
        val header = rows.first()
        val row = rows[1]

        fun value(key: String): String = row[header.indexOf(key)]

        assertEquals("c-1", value("id"))
        assertEquals("2026-03-10T14:00:00.123Z", value("observed_at_utc"))
        assertEquals("2026-03-10", value("local_date"))
        assertEquals("09:00:00.123", value("local_time"))
        assertEquals("America/Chicago", value("timezone_id"))
        assertEquals("-300", value("utc_offset_minutes"))
        assertEquals("1", value("mood"))
        assertEquals("", value("energy"))
        assertEquals("4", value("libido"))
    }

    @Test
    fun metricDefinitionQuotingPreservesUnicodeCommasAndQuotes() {
        val pain = MetricDefinition(
            metric = Metric.LIBIDO,
            name = "Pain, \"peak\"",
            descriptors = listOf(
                "None",
                "Mild, \"soft\"",
                "Moderate",
                "S\u00e9v\u00e8re \u2713",
                "\u00c9xtr\u00eame",
            ),
        )
        val definitions = DefaultMetricCatalog.definitions.map { definition ->
            if (definition.metric == Metric.LIBIDO) pain else definition
        }
        val rows = parseCsv(SnapshotCodec.metricDefinitionsCsv(snapshot(emptyList(), emptyList(), emptyList(), definitions)))
        val header = rows.first()
        val byId = rows.drop(1).associateBy { it[header.indexOf("metric_id")] }

        assertEquals(listOf("mood", "energy", "libido"), rows.drop(1).map { it[0] })
        val painRow = byId.getValue("libido")
        assertEquals("Pain, \"peak\"", painRow[header.indexOf("name")])
        assertEquals("Mild, \"soft\"", painRow[header.indexOf("score_2")])
        assertEquals("S\u00e9v\u00e8re \u2713", painRow[header.indexOf("score_4")])
        assertEquals("\u00c9xtr\u00eame", painRow[header.indexOf("score_5")])
    }

    @Test
    fun unicodeCommasQuotesAndNewlinesSurviveRoundTrip() {
        val tricky = "Breakfast, \"second\" helping\nfollowed by a nap\r\nand tea \u00e9\u5b57"
        val types = listOf(
            eventType("t-tricky", tricky, sortOrder = 0, archived = false),
            eventType("t-archived", "Old, archived \"type\"", sortOrder = 1, archived = true),
        )
        val metadata = "{\"note\":\"a,b\",\"quote\":\"\\\"\",\"line\":\"x\ny\"}"
        val event = eventEntity("e-1", "2026-03-10T15:00:00.000Z", "t-tricky", metadata)

        val rows = parseCsv(SnapshotCodec.eventTypesCsv(snapshot(emptyList(), emptyList(), types)))
        val byId = rows.drop(1).associateBy { it[0] }
        assertEquals(tricky, byId.getValue("t-tricky")[1])
        assertEquals("0", byId.getValue("t-tricky")[3])
        assertEquals("Old, archived \"type\"", byId.getValue("t-archived")[1])
        assertEquals("1", byId.getValue("t-archived")[3])

        val eventRows = parseCsv(SnapshotCodec.eventsCsv(snapshot(emptyList(), listOf(event), types)))
        val eventHeader = eventRows.first()
        val eventRow = eventRows[1]
        assertEquals(metadata, eventRow[eventHeader.indexOf("metadata_json")])
        assertEquals("t-tricky", eventRow[eventHeader.indexOf("event_type_id")])
    }

    @Test
    fun parsedFilesJoinEveryEventToItsTypeAndReproduceCountsAndMeans() {
        val types = listOf(
            eventType("t-meal", "Meal", 0, archived = false),
            eventType("t-nap", "Nap", 1, archived = true),
        )
        val checkIns = listOf(
            checkIn("c-1", "2026-03-10T14:00:00.000Z", mood = 1, energy = 2, libido = null),
            checkIn("c-2", "2026-03-10T19:00:00.000Z", mood = 5, energy = 2, libido = null),
            checkIn("c-3", "2026-03-11T15:00:00.000Z", mood = 4, energy = null, libido = 5),
        )
        val events = listOf(
            eventEntity("e-1", "2026-03-10T14:05:00.000Z", "t-meal", null),
            eventEntity("e-2", "2026-03-10T20:00:00.000Z", "t-meal", null),
            eventEntity("e-3", "2026-03-11T16:00:00.000Z", "t-nap", null),
        )
        val snapshot = snapshot(checkIns, events, types)

        val typeIds = parseCsv(SnapshotCodec.eventTypesCsv(snapshot)).drop(1).map { it[0] }.toSet()
        val parsedEvents = parseCsv(SnapshotCodec.eventsCsv(snapshot)).drop(1)
        assertTrue(parsedEvents.all { it[6] in typeIds })
        assertEquals(mapOf("t-meal" to 2, "t-nap" to 1), parsedEvents.groupingBy { it[6] }.eachCount())

        val parsedCheckIns = parseCsv(SnapshotCodec.checkInsCsv(snapshot)).drop(1)
        val header = SnapshotCodec.checkInColumns
        val moodValues = parsedCheckIns.mapNotNull { row ->
            row[header.indexOf("mood")].ifEmpty { null }?.toInt()
        }
        val energyValues = parsedCheckIns.mapNotNull { row ->
            row[header.indexOf("energy")].ifEmpty { null }?.toInt()
        }
        val libidoValues = parsedCheckIns.mapNotNull { row ->
            row[header.indexOf("libido")].ifEmpty { null }?.toInt()
        }
        assertEquals(10.0 / 3.0, moodValues.average(), 1e-9)
        assertEquals(2.0, energyValues.average(), 1e-9)
        assertEquals(5.0, libidoValues.average(), 1e-9)
    }

    private fun snapshot(
        checkIns: List<CheckInEntity>,
        events: List<EventEntity>,
        types: List<EventTypeEntity>,
        metricDefinitions: List<MetricDefinition> = DefaultMetricCatalog.definitions,
    ) = SnapshotV2(
        exportedAtUtc = Instant.parse("2026-03-12T00:00:00.000Z"),
        checkIns = checkIns,
        events = events,
        eventTypes = types,
        metricDefinitions = metricDefinitions,
        settings = ReminderSettings(),
    )

    private fun checkIn(
        id: String,
        utc: String,
        mood: Int?,
        energy: Int?,
        libido: Int?,
    ): CheckInEntity {
        val time = ObservationTime.at(Instant.parse(utc), zone)
        return CheckInEntity(
            id = id,
            observation = RecordedObservation(time),
            mood = mood,
            energy = energy,
            libido = libido,
            createdAt = time.instant,
            updatedAt = time.instant,
        )
    }

    private fun eventEntity(id: String, utc: String, typeId: String, metadata: String?): EventEntity {
        val time = ObservationTime.at(Instant.parse(utc), zone)
        return EventEntity(
            id = id,
            observation = RecordedObservation(time),
            eventTypeId = typeId,
            metadataJson = metadata,
            createdAt = time.instant,
            updatedAt = time.instant,
        )
    }

    private fun eventType(id: String, name: String, sortOrder: Int, archived: Boolean) = EventTypeEntity(
        id = id,
        displayName = name,
        sortOrder = sortOrder,
        archived = archived,
        activeNameKey = if (archived) null else name.lowercase(),
        createdAt = Instant.parse("2026-01-01T00:00:00.000Z"),
        updatedAt = Instant.parse("2026-01-01T00:00:00.000Z"),
    )

    /** Minimal independent RFC 4180 reader. Handles CRLF/LF rows, `""` escapes and quoted newlines. */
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
                '\n' -> {
                    row.add(field.toString()); field.setLength(0); records.add(row.toList()); row.clear(); i++
                }
                else -> { field.append(ch); i++ }
            }
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString()); records.add(row.toList())
        }
        return records
    }
}
