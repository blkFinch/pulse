package com.blkfinch.pulse.test

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

/**
 * Stands in for Android's Create Document picker in device tests.
 *
 * A URI under this authority resolves to a real cache file so the exporter writes a genuine ZIP
 * through [android.content.ContentResolver]. [failOnOpen] simulates an unusable destination.
 */
class SnapshotTestDocumentProvider : ContentProvider() {
    override fun onCreate(): Boolean = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val name = requireNotNull(uri.lastPathSegment) { "Snapshot document URI needs a name." }
        if (name in failOnOpen) throw FileNotFoundException("simulated open failure: $name")
        opened += name
        val file = File(requireNotNull(context).cacheDir, name)
        val flags = ParcelFileDescriptor.MODE_WRITE_ONLY or
            ParcelFileDescriptor.MODE_CREATE or
            ParcelFileDescriptor.MODE_TRUNCATE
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

        val opened = mutableListOf<String>()
        val failOnOpen = mutableSetOf<String>()

        fun documentUri(name: String): Uri = Uri.parse("content://$AUTHORITY/$name")

        fun fileFor(context: Context, name: String): File = File(context.cacheDir, name)
    }
}
