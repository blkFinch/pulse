package com.blkfinch.pulse.data.export

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.blkfinch.pulse.data.PulseDatabase
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.test.SnapshotTestDocumentProvider
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.OutputStream
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SnapshotExporterTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val databaseName = "export-${UUID.randomUUID()}.db"
    private val clock = Clock.fixed(Instant.parse("2026-01-02T06:00:00.000Z"), ZoneOffset.UTC)
    private val chicago = ZoneId.of("America/Chicago")
    private val day = LocalDate.parse("2026-01-02")
    private lateinit var database: PulseDatabase
    private lateinit var repository: PulseRepository

    @Before
    fun open() {
        database = PulseDatabase.open(context, databaseName, clock)
        repository = PulseRepository(database, clock) { chicago }
    }

    @After
    fun close() {
        database.close()
        context.deleteDatabase(databaseName)
        SnapshotTestDocumentProvider.reset()
    }

    @Test
    fun writesAllFiveEntriesThroughTheDocumentProvider() = runBlocking {
        val type = repository.observeEventTypes().first().first()
        repository.saveCheckIn(mood = 4, energy = null, libido = 3)
        repository.logEvent(type.id)

        val uri = SnapshotTestDocumentProvider.documentUri("snapshot-five.zip")
        val result = SnapshotExporter(repository, clock).exportTo(context.contentResolver, uri)
        assertTrue(result is SnapshotExportResult.Success)
        assertTrue(SnapshotTestDocumentProvider.openedForWrite.contains("snapshot-five.zip"))

        val stream = context.contentResolver.openInputStream(uri)
        assertNotNull(stream)
        val bytes = stream!!.use { it.readBytes() }
        val entries = readZip(bytes)
        assertEquals(
            setOf("manifest.json", "checkins.csv", "events.csv", "event_types.csv", "backup.json"),
            entries.keys,
        )
        assertTrue(entries.getValue("manifest.json").contains("\"checkins\": 1"))
        assertTrue(entries.getValue("manifest.json").contains("\"events\": 1"))
    }

    @Test
    fun unusableDestinationReportsFailureAndKeepsRecords() = runBlocking {
        SnapshotTestDocumentProvider.failOnOpen += "unwritable.zip"
        repository.saveCheckIn(mood = 4, energy = null, libido = 3)

        val result = SnapshotExporter(repository, clock).exportTo(
            context.contentResolver,
            SnapshotTestDocumentProvider.documentUri("unwritable.zip"),
        )
        assertTrue(result is SnapshotExportResult.Failure)
        assertEquals(1, repository.observeCheckIns(day).first().size)
    }

    @Test
    fun failedCloseReportsFailureAndKeepsRecords() = runBlocking {
        repository.saveCheckIn(mood = 4, energy = null, libido = 3)
        val failing = object : OutputStream() {
            override fun write(b: Int) = Unit
            override fun close() = throw IOException("simulated close failure")
        }

        val result = SnapshotExporter(repository, clock).exportTo(failing)
        assertTrue(result is SnapshotExportResult.Failure)
        assertEquals(1, repository.observeCheckIns(day).first().size)
    }

    @Test
    fun cancellationLeavesRecordsIntactAndWritesNothing() = runBlocking {
        repository.saveCheckIn(mood = 4, energy = null, libido = 3)
        val entered = CompletableDeferred<Unit>()
        val export = SnapshotExporter(repository, clock) {
            entered.complete(Unit)
            awaitCancellation()
        }
        val sink = ByteArrayOutputStream()

        val job = launch { export.exportTo(sink) }
        entered.await()
        job.cancelAndJoin()

        assertEquals(0, sink.size())
        assertEquals(1, repository.observeCheckIns(day).first().size)
    }

    @Test
    fun concurrentInsertAppearsEverywhereOrNowhere() = runBlocking {
        repository.saveCheckIn(mood = 4, energy = null, libido = 3)
        val inserted = AtomicBoolean(false)
        val exporter = SnapshotExporter(repository, clock) {
            if (inserted.compareAndSet(false, true)) repository.saveCheckIn(mood = 5, energy = null, libido = null)
        }

        val first = ByteArrayOutputStream()
        assertEquals(1, exporter.writeArchive(first).checkins)
        val firstEntries = readZip(first.toByteArray())
        assertTrue(firstEntries.getValue("manifest.json").contains("\"checkins\": 1"))
        assertEquals(2, parseCsv(firstEntries.getValue("checkins.csv")).size)

        val second = ByteArrayOutputStream()
        assertEquals(2, exporter.writeArchive(second).checkins)
        val secondEntries = readZip(second.toByteArray())
        assertTrue(secondEntries.getValue("manifest.json").contains("\"checkins\": 2"))
        assertEquals(3, parseCsv(secondEntries.getValue("checkins.csv")).size)
    }

    private fun readZip(bytes: ByteArray): Map<String, String> {
        val entries = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entries[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }
        return entries
    }

    /** Independent RFC 4180 reader for the instrumented check. */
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
}
