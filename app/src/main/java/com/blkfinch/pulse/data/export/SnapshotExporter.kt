package com.blkfinch.pulse.data.export

import android.content.ContentResolver
import android.net.Uri
import com.blkfinch.pulse.data.PulseRepository
import java.io.IOException
import java.io.OutputStream
import java.time.Clock
import kotlinx.coroutines.CancellationException

/** Outcome of an export attempt. Success is only reported after the stream has closed. */
sealed interface SnapshotExportResult {
    data class Success(val rowCounts: SnapshotRowCounts) : SnapshotExportResult
    data class Failure(val message: String) : SnapshotExportResult
}

/**
 * Reads one transactional snapshot and writes the five-member archive.
 *
 * A write failure may leave an incomplete file at the destination, so callers say so explicitly.
 * The database is never written here, so failure or cancellation always leaves local data intact.
 */
class SnapshotExporter internal constructor(
    private val repository: PulseRepository,
    private val clock: Clock = Clock.systemUTC(),
    private val afterSnapshotRead: (suspend () -> Unit)? = null,
) {
    constructor(repository: PulseRepository) : this(repository, Clock.systemUTC(), null)

    /** Opens the picked document and exports. Cancellation is left to the caller's coroutine. */
    suspend fun exportTo(resolver: ContentResolver, uri: Uri): SnapshotExportResult {
        val output = try {
            resolver.openOutputStream(uri, "wt")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        if (output == null) return SnapshotExportResult.Failure(WRITE_FAILURE_MESSAGE)
        return exportTo(output)
    }

    suspend fun exportTo(output: OutputStream): SnapshotExportResult = try {
        SnapshotExportResult.Success(writeArchive(output))
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: IOException) {
        SnapshotExportResult.Failure(WRITE_FAILURE_MESSAGE)
    } catch (_: Exception) {
        SnapshotExportResult.Failure(WRITE_FAILURE_MESSAGE)
    }

    /** Reads all rows in one transaction, then writes and closes the archive. Returns after close. */
    suspend fun writeArchive(output: OutputStream): SnapshotRowCounts {
        val snapshot = repository.snapshot(clock.instant())
        afterSnapshotRead?.invoke()
        SnapshotCodec.writeArchive(snapshot, output)
        return snapshot.rowCounts
    }

    companion object {
        const val WRITE_FAILURE_MESSAGE =
            "Export failed. The destination may hold an incomplete file. Your records are unchanged."
    }
}
