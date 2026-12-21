package com.example.firelauncher.core.data

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File
import java.io.FileNotFoundException

/**
 * Minimal ContentProvider for serving the downloaded FireLauncher update APK
 * to Android's PackageInstaller on API 24+ without requiring AndroidX FileProvider.
 */
class ApkFileProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String? =
        if (resolveAllowedApk(uri) != null) APK_MIME_TYPE else null

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        val file = resolveAllowedApk(uri) ?: return null
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val row = Array<Any?>(cols.size) { index ->
            when (cols[index]) {
                OpenableColumns.DISPLAY_NAME -> APK_FILE_NAME
                OpenableColumns.SIZE -> file.length()
                else -> null
            }
        }
        return MatrixCursor(cols, 1).apply { addRow(row) }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw FileNotFoundException("Read-only provider")
        val file = resolveAllowedApk(uri) ?: throw FileNotFoundException("Invalid update URI: $uri")
        if (!file.exists() || !file.isFile) throw FileNotFoundException("Update APK missing")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    private fun resolveAllowedApk(uri: Uri): File? {
        val ctx = context ?: return null
        if (uri.authority != AUTHORITY) return null
        if (uri.lastPathSegment != APK_FILE_NAME) return null
        return UpdateRepository.updateApkFile(ctx)
    }

    companion object {
        const val AUTHORITY = "com.example.firelauncher.updateprovider"
        const val APK_FILE_NAME = "firelauncher-update.apk"
        const val APK_MIME_TYPE = "application/vnd.android.package-archive"

        fun contentUri(): Uri =
            Uri.Builder()
                .scheme("content")
                .authority(AUTHORITY)
                .appendPath(APK_FILE_NAME)
                .build()
    }
}
