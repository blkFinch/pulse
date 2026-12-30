package com.blkfinch.pulse.data.export

import android.content.ContentResolver
import android.net.Uri
import com.blkfinch.pulse.data.PulseRepository
import java.io.OutputStream
import java.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Outcome of an export attempt. Success is only reported after the stream has closed. */
sealed interface SnapshotExportResult {
    data class Success(val rowCounts: SnapshotRowCounts) : SnapshotExportResult
    data class Failure(val message: String) : SnapshotExportResult
}

/**
 * Reads one transactional snapshot and writes the five-member archive.
 *
 * The whole export runs on [ioDispatcher], so opening the destination, serializing, compressing,
 * writing and closing never run on the caller's thread (the UI). The exporter is the single owner
 * of the destination stream and closes it exactly once on every exit path: success, a write or
 * close failure, a snapshot or hook error, and cancellation before serialization begins.
 *
 * A write failure may leave an incomplete file at the destination, so callers say so explicitly.
 * The database is never written here, so failure or cancellation always leaves local data intact.
 */
class SnapshotExporter internal constructor(
    private val repository: PulseRepository,
    private val clock: Clock = Clock.systemUTC(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val betweenTableReads: (suspend () -> Unit)? = null,
    private val afterSnapshotRead: (suspend () -> Unit)? = null,
) {
    constructor(repository: PulseRepository) :
        this(repository, Clock.systemUTC(), Dispatchers.IO, null, null)

    /** Opens the picked document and exports. Cancellation is left to the caller's coroutine. */
    suspend fun exportTo(resolver: ContentResolver, uri: Uri): SnapshotExportResult = withContext(ioDispatcher) {
        val output = openDestination(resolver, uri)
            ?: return@withContext SnapshotExportResult.Failure(WRITE_FAILURE_MESSAGE)
        writeOwned(output)
    }

    suspend fun exportTo(output: OutputStream): SnapshotExportResult = withContext(ioDispatcher) {
        writeOwned(output)
    }

    /**
     * Takes ownership of [output]: reads the snapshot, writes the archive and closes the stream
     * exactly once, including when the snapshot read or the hook fails, or the coroutine is
     * cancelled before serialization begins. Cancellation is propagated after cleanup.
     */
    private suspend fun writeOwned(output: OutputStream): SnapshotExportResult {
        return try {
            val snapshot = repository.snapshot(clock.instant(), onBetweenReads = betweenTableReads)
            afterSnapshotRead?.invoke()
            SnapshotCodec.writeArchive(snapshot, output)
            output.flush()
            output.close()
            SnapshotExportResult.Success(snapshot.rowCounts)
        } catch (cancelled: CancellationException) {
            closeQuietly(output)
            throw cancelled
        } catch (_: Exception) {
            closeQuietly(output)
            SnapshotExportResult.Failure(WRITE_FAILURE_MESSAGE)
        }
    }

    private fun openDestination(resolver: ContentResolver, uri: Uri): OutputStream? = try {
        resolver.openOutputStream(uri, "wt")
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private fun closeQuietly(output: OutputStream) {
        try {
            output.close()
        } catch (_: Exception) {
            // An export that already failed keeps its original outcome; a close failure must not mask it.
        }
    }

    companion object {
        const val WRITE_FAILURE_MESSAGE =
            "Export failed. The destination may hold an incomplete file. Your records are unchanged."
    }
}
