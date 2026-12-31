package com.blkfinch.pulse.data.export

import android.content.Context
import android.database.sqlite.SQLiteDatabaseLockedException
import android.database.sqlite.SQLiteException
import android.os.Handler
import android.os.Looper
import androidx.room.withTransaction
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.blkfinch.pulse.data.MetricDefinitionUpdateResult
import com.blkfinch.pulse.data.PulseDatabase
import com.blkfinch.pulse.data.PulseRepository
import com.blkfinch.pulse.domain.Metric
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.ZipInputStream
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
    fun writesAllSixEntriesThroughTheDocumentProvider() = runBlocking {
        val type = repository.observeEventTypes().first().first()
        repository.saveCheckIn(mood = 4, energy = null, libido = 3)
        repository.logEvent(type.id)

        val uri = SnapshotTestDocumentProvider.documentUri("snapshot-six.zip")
        val result = SnapshotExporter(repository, clock).exportTo(context.contentResolver, uri)
        assertTrue(result is SnapshotExportResult.Success)
        assertTrue(SnapshotTestDocumentProvider.openedForWrite.contains("snapshot-six.zip"))

        val stream = context.contentResolver.openInputStream(uri)
        assertNotNull(stream)
        val bytes = stream!!.use { it.readBytes() }
        val entries = readZip(bytes)
        assertEquals(
            setOf(
                "manifest.json", "checkins.csv", "events.csv", "event_types.csv",
                "metric_definitions.csv", "backup.json",
            ),
            entries.keys,
        )
        val manifest = JSONObject(entries.getValue("manifest.json"))
        assertEquals(2, manifest.getInt("format_version"))
        val counts = manifest.getJSONObject("row_counts")
        assertEquals(1, counts.getInt("checkins"))
        assertEquals(1, counts.getInt("events"))
        assertEquals(3, counts.getInt("metric_definitions"))
        val definitionRows = parseCsv(entries.getValue("metric_definitions.csv"))
        assertEquals(4, definitionRows.size)
        assertEquals(listOf("mood", "energy", "libido"), definitionRows.drop(1).map { it[0] })
        assertEquals(3, JSONObject(entries.getValue("backup.json")).getJSONArray("metric_definitions").length())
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

    /**
     * P2 regression: a slow destination must not block the caller's (main) thread, and success must
     * not be reported until the stream has closed.
     */
    @Test
    fun blockedDestinationKeepsMainThreadResponsiveAndSucceedsOnlyAfterClose() = runBlocking {
        repository.saveCheckIn(mood = 4, energy = null, libido = 3)

        val entered = CountDownLatch(1)
        val release = CountDownLatch(1)
        val closeCount = AtomicInteger(0)
        val destination = object : OutputStream() {
            override fun write(b: Int) {
                entered.countDown()
                release.await()
            }

            override fun close() {
                closeCount.incrementAndGet()
            }
        }

        val exporter = SnapshotExporter(repository, clock)
        val result = AtomicReference<SnapshotExportResult?>(null)
        // The UI calls the exporter from the main dispatcher; the exporter must move I/O off it.
        val exportJob = launch(Dispatchers.Main) { result.set(exporter.exportTo(destination)) }

        try {
            assertTrue("export never reached the destination", entered.await(15, TimeUnit.SECONDS))
            assertNull("success must not be reported before the stream closes", result.get())

            // While the destination blocks the exporter's I/O thread, the main thread must stay free.
            val mainRan = CompletableDeferred<Unit>()
            Handler(Looper.getMainLooper()).post { mainRan.complete(Unit) }
            withTimeout(15_000) { mainRan.await() }
        } finally {
            release.countDown()
        }

        exportJob.join()
        assertTrue(result.get() is SnapshotExportResult.Success)
        assertEquals(1, closeCount.get())
    }

    /**
     * P2 regression: cancelling before serialization must close the destination exactly once, keep
     * the records, report no success and leak no stream.
     */
    @Test
    fun cancellationBeforeSerializationClosesTheStreamOnceAndLeavesRecordsIntact() = runBlocking {
        repository.saveCheckIn(mood = 4, energy = null, libido = 3)
        val entered = CompletableDeferred<Unit>()
        val export = SnapshotExporter(repository, clock) {
            entered.complete(Unit)
            awaitCancellation()
        }
        val destination = CloseTrackingOutputStream()
        val result = AtomicReference<SnapshotExportResult?>(null)

        val job = launch { result.set(export.exportTo(destination)) }
        entered.await()
        job.cancelAndJoin()

        assertEquals(0, destination.bytes.size())
        assertEquals(1, destination.closeCount)
        assertNull(result.get())
        assertEquals(1, repository.observeCheckIns(day).first().size)
    }

    /**
     * Retained post-read test: a row inserted after the snapshot is read appears everywhere or
     * nowhere across two consecutive exports.
     */
    @Test
    fun postReadInsertAppearsEverywhereOrNowhere() = runBlocking {
        repository.saveCheckIn(mood = 4, energy = null, libido = 3)
        val inserted = AtomicBoolean(false)
        val exporter = SnapshotExporter(repository, clock) {
            if (inserted.compareAndSet(false, true)) {
                repository.saveCheckIn(mood = 5, energy = null, libido = null)
            }
        }

        val first = ByteArrayOutputStream()
        assertTrue(exporter.exportTo(first) is SnapshotExportResult.Success)
        val firstEntries = readZip(first.toByteArray())
        assertTrue(firstEntries.getValue("manifest.json").contains("\"checkins\": 1"))
        assertEquals(2, parseCsv(firstEntries.getValue("checkins.csv")).size)

        val second = ByteArrayOutputStream()
        assertTrue(exporter.exportTo(second) is SnapshotExportResult.Success)
        val secondEntries = readZip(second.toByteArray())
        assertTrue(secondEntries.getValue("manifest.json").contains("\"checkins\": 2"))
        assertEquals(3, parseCsv(secondEntries.getValue("checkins.csv")).size)
    }

    /**
     * P3 regression: a writer on a second connection is attempted while the read transaction is
     * open between table reads. Because the table reads share one transaction, the writer cannot
     * interleave, so the export is a single point in time: the concurrent row appears nowhere in
     * the archive and is present in the live database only after the snapshot.
     */
    @Test
    fun concurrentWriterDuringTransactionalReadCannotInterleave() = runBlocking {
        val seededType = repository.observeEventTypes().first().first()
        repository.saveCheckIn(mood = 4, energy = null, libido = 3)
        repository.logEvent(seededType.id)

        val writerDatabase = PulseDatabase.open(context, databaseName, clock)
        try {
            val writerRepository = PulseRepository(writerDatabase, clock) { chicago }
            val readStarted = CompletableDeferred<Unit>()
            val releaseRead = CompletableDeferred<Unit>()
            val exporter = SnapshotExporter(
                repository = repository,
                clock = clock,
                betweenTableReads = {
                    // Runs inside the read transaction, after the check-ins read and before the events read.
                    readStarted.complete(Unit)
                    releaseRead.await()
                },
            )

            val sink = ByteArrayOutputStream()
            val exportJob = launch(Dispatchers.IO) { exporter.exportTo(sink) }

            withTimeout(30_000) {
                readStarted.await()
                // A second connection cannot commit while the snapshot transaction is open, so the
                // writer cannot slip a row between the table reads.
                val interleaved = runCatching {
                    writerDatabase.withTransaction { writerRepository.logEvent(seededType.id) }
                }
                assertTrue(
                    "a concurrent write must not commit between the snapshot table reads",
                    interleaved.isFailure,
                )
                releaseRead.complete(Unit)
                exportJob.join()
            }

            val entries = readZip(sink.toByteArray())
            val counts = JSONObject(entries.getValue("manifest.json")).getJSONObject("row_counts")
            val backup = JSONObject(entries.getValue("backup.json"))
            val checkInRows = parseCsv(entries.getValue("checkins.csv")).drop(1)
            val eventRows = parseCsv(entries.getValue("events.csv")).drop(1)
            val typeRows = parseCsv(entries.getValue("event_types.csv")).drop(1)
            val definitionRows = parseCsv(entries.getValue("metric_definitions.csv")).drop(1)

            // The export is the pre-write snapshot: the concurrent row appears nowhere.
            assertEquals(2, JSONObject(entries.getValue("manifest.json")).getInt("format_version"))
            assertEquals(1, counts.getInt("checkins"))
            assertEquals(1, counts.getInt("events"))
            assertEquals(6, counts.getInt("event_types"))
            assertEquals(3, counts.getInt("metric_definitions"))

            // Counts agree across manifest.json, the CSVs and backup.json.
            assertEquals(counts.getInt("checkins"), checkInRows.size)
            assertEquals(counts.getInt("events"), eventRows.size)
            assertEquals(counts.getInt("event_types"), typeRows.size)
            assertEquals(counts.getInt("metric_definitions"), definitionRows.size)
            assertEquals(counts.getInt("checkins"), backup.getJSONArray("checkins").length())
            assertEquals(counts.getInt("events"), backup.getJSONArray("events").length())
            assertEquals(counts.getInt("event_types"), backup.getJSONArray("event_types").length())
            assertEquals(counts.getInt("metric_definitions"), backup.getJSONArray("metric_definitions").length())
            assertEquals(
                definitionRows.map { it[0] },
                (0 until backup.getJSONArray("metric_definitions").length()).map { index ->
                    backup.getJSONArray("metric_definitions").getJSONObject(index).getString("metric_id")
                },
            )

            // IDs agree between checkins.csv and backup.json.
            assertEquals(checkInRows.map { it[0] }.toSet(), backup.getJSONArray("checkins").ids())

            // Every event joins to a present event type in both representations.
            val typeIds = typeRows.map { it[0] }.toSet()
            assertTrue(eventRows.all { it[6] in typeIds })
            assertTrue(backup.getJSONArray("events").ids("event_type_id").all { it in typeIds })

            // The concurrent row commits after the snapshot and is present in the live database.
            repository.logEvent(seededType.id)
            assertEquals(2, repository.observeEvents(day).first().size)
            assertEquals(1, repository.observeCheckIns(day).first().size)
        } finally {
            writerDatabase.close()
        }
    }

    /**
     * A concurrent definition edit attempted between table reads cannot interleave with the
     * snapshot transaction. The archive therefore contains one coherent definition set in both the
     * CSV and JSON representations, and a later edit is reflected coherently by the next export.
     */
    @Test
    fun concurrentDefinitionEditBetweenTableReadsProducesCoherentSnapshot() = runBlocking {
        val originalDefinitions = repository.observeMetricDefinitions().first()
        val libido = originalDefinitions.single { it.metric == Metric.LIBIDO }
        repository.saveCheckIn(mood = 4, energy = null, libido = null)

        val writerDatabase = PulseDatabase.open(context, databaseName, clock)
        try {
            val writerRepository = PulseRepository(writerDatabase, clock) { chicago }
            val readStarted = CompletableDeferred<Unit>()
            val releaseRead = CompletableDeferred<Unit>()
            val exporter = SnapshotExporter(
                repository = repository,
                clock = clock,
                betweenTableReads = {
                    // Runs inside the read transaction after the check-ins read and before the
                    // events and definitions reads.
                    readStarted.complete(Unit)
                    releaseRead.await()
                },
            )

            val sink = ByteArrayOutputStream()
            val exportJob = launch(Dispatchers.IO) { exporter.exportTo(sink) }

            withTimeout(30_000) {
                readStarted.await()
                val interleaved = runCatching {
                    writerDatabase.withTransaction {
                        writerRepository.updateMetricDefinition(
                            metric = Metric.LIBIDO,
                            expectedCurrent = libido,
                            name = "Pain",
                            descriptors = PAIN_DESCRIPTORS,
                        )
                    }
                }
                val failure = interleaved.exceptionOrNull()
                assertTrue(
                    "expected a SQLite lock/busy failure, but got $failure",
                    failure.isSqliteLockFailure(),
                )
                releaseRead.complete(Unit)
                exportJob.join()
            }

            val entries = readZip(sink.toByteArray())
            val manifest = JSONObject(entries.getValue("manifest.json"))
            assertEquals(2, manifest.getInt("format_version"))
            val counts = manifest.getJSONObject("row_counts")
            assertEquals(3, counts.getInt("metric_definitions"))

            val definitionRows = parseCsv(entries.getValue("metric_definitions.csv"))
            val header = definitionRows.first()
            val rows = definitionRows.drop(1)
            assertEquals(listOf("mood", "energy", "libido"), rows.map { it[0] })
            assertEquals("Libido", rows.single { it[0] == "libido" }[header.indexOf("name")])
            assertEquals(originalDefinitions.map { it.name }, rows.map { it[1] })

            val backup = JSONObject(entries.getValue("backup.json"))
            val backupDefinitions = backup.getJSONArray("metric_definitions")
            assertEquals(counts.getInt("metric_definitions"), backupDefinitions.length())
            assertEquals(
                rows.map { row -> listOf(row[0], row[1]) + row.drop(2) },
                (0 until backupDefinitions.length()).map { index ->
                    val definition = backupDefinitions.getJSONObject(index)
                    val descriptors = definition.getJSONArray("descriptors")
                    listOf(
                        definition.getString("metric_id"),
                        definition.getString("name"),
                    ) + (0 until descriptors.length()).map { descriptors.getString(it) }
                },
            )

            // The blocked edit never landed; a later edit is reflected coherently by the next export.
            assertEquals(originalDefinitions, repository.observeMetricDefinitions().first())
            val updated = writerRepository.updateMetricDefinition(
                metric = Metric.LIBIDO,
                expectedCurrent = libido,
                name = "Pain",
                descriptors = PAIN_DESCRIPTORS,
            )
            assertTrue(updated is MetricDefinitionUpdateResult.Updated)
            assertEquals(
                "Pain",
                repository.observeMetricDefinitions().first().single { it.metric == Metric.LIBIDO }.name,
            )

            val second = ByteArrayOutputStream()
            assertTrue(SnapshotExporter(repository, clock).exportTo(second) is SnapshotExportResult.Success)
            val secondEntries = readZip(second.toByteArray())
            val secondRows = parseCsv(secondEntries.getValue("metric_definitions.csv")).drop(1)
            val secondBackup = JSONObject(secondEntries.getValue("backup.json")).getJSONArray("metric_definitions")
            assertEquals("Pain", secondRows.single { it[0] == "libido" }[1])
            assertEquals(
                "Pain",
                (0 until secondBackup.length())
                    .map { secondBackup.getJSONObject(it) }
                    .single { it.getString("metric_id") == "libido" }
                    .getString("name"),
            )
        } finally {
            writerDatabase.close()
        }
    }

    private fun Throwable?.isSqliteLockFailure(): Boolean = when (this) {
        is SQLiteDatabaseLockedException -> true
        is SQLiteException -> message.orEmpty().let { text ->
            text.contains("locked", ignoreCase = true) || text.contains("busy", ignoreCase = true)
        }
        else -> false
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

    private fun JSONArray.ids(key: String = "id"): Set<String> =
        (0 until length()).map { getJSONObject(it).getString(key) }.toSet()

    /** Counts [close] calls and records every byte, so a leak or double close is observable. */
    private class CloseTrackingOutputStream : OutputStream() {
        val bytes = ByteArrayOutputStream()
        var closeCount = 0
            private set

        override fun write(b: Int) {
            bytes.write(b)
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            bytes.write(b, off, len)
        }

        override fun close() {
            closeCount++
        }
    }

    private companion object {
        val PAIN_DESCRIPTORS = listOf("None", "Mild", "Moderate", "Severe", "Extreme")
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
