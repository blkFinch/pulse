package com.blkfinch.pulse.test

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

/**
 * Debug-only stand-in for Android's Create Document picker, used by `SnapshotExporterTest`.
 *
 * It is declared in the debug manifest so it is owned by the app under test: the instrumentation
 * and the provider share a process and UID, so the export runs through a real
 * [android.content.ContentResolver] with no cross-app access. It is never part of a release build.
 * [failOnOpen] simulates an unusable destination.
 */
class SnapshotTestDocumentProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val name = requireNotNull(uri.lastPathSegment) { "Snapshot document URI needs a name." }
        if (name in failOnOpen) throw FileNotFoundException("simulated open failure: $name")
        val file = File(requireNotNull(context).cacheDir, name)
        val flags = if (mode.startsWith("r")) {
            openedForRead += name
            ParcelFileDescriptor.MODE_READ_ONLY
        } else {
            openedForWrite += name
            ParcelFileDescriptor.MODE_WRITE_ONLY or
                ParcelFileDescriptor.MODE_CREATE or
                ParcelFileDescriptor.MODE_TRUNCATE
        }
        return ParcelFileDescriptor.open(file, flags)
    }

    override fun getType(uri: Uri): String = "application/zip"

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException()

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = throw UnsupportedOperationException()

    companion object {
        const val AUTHORITY = "com.blkfinch.pulse.test.snapshot"

        val openedForWrite = mutableListOf<String>()
        val openedForRead = mutableListOf<String>()
        val failOnOpen = mutableSetOf<String>()

        fun documentUri(name: String): Uri = Uri.parse("content://$AUTHORITY/$name")

        fun reset() {
            openedForWrite.clear()
            openedForRead.clear()
            failOnOpen.clear()
        }
    }
}
