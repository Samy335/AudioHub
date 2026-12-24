package com.audiohub.phone

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * Tiny dependency-free read-only ContentProvider that exposes only the downloaded update APK
 * inside [Context.getCacheDir]/updates so Android's package installer can open it safely
 * without pulling in AndroidX FileProvider.
 */
class ApkFileProvider : ContentProvider() {

    companion object {
        const val AUTHORITY_SUFFIX = ".apkprovider"
        const val UPDATE_DIR_NAME = "updates"
        const val UPDATE_FILE_NAME = "AudioHub-update.apk"

        fun getUpdateFile(context: Context): File {
            val dir = File(context.cacheDir, UPDATE_DIR_NAME)
            if (!dir.exists()) dir.mkdirs()
            return File(dir, UPDATE_FILE_NAME)
        }

        fun getUpdateUri(context: Context): Uri =
            Uri.parse("content://${context.packageName}$AUTHORITY_SUFFIX/$UPDATE_FILE_NAME")
    }

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = "application/vnd.android.package-archive"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val ctx = context ?: throw FileNotFoundException("Context unavailable")
        if (uri.lastPathSegment != UPDATE_FILE_NAME) {
            throw FileNotFoundException("Unsupported update path")
        }
        val file = getUpdateFile(ctx)
        if (!file.exists()) throw FileNotFoundException("Update APK not found")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val ctx = context ?: return null
        if (uri.lastPathSegment != UPDATE_FILE_NAME) return null
        val file = getUpdateFile(ctx)
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val values = arrayOfNulls<Any>(cols.size)
        for (i in cols.indices) {
            values[i] = when (cols[i]) {
                OpenableColumns.DISPLAY_NAME -> "Audio Hub.apk"
                OpenableColumns.SIZE -> if (file.exists()) file.length() else 0L
                else -> null
            }
        }
        return MatrixCursor(cols, 1).apply { addRow(values) }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}
