package com.example.firelauncher.core.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Loads and stores custom wallpaper images inside app-private storage with
 * 1080p downsampling to stay within Fire TV Stick HD memory limits.
 */
class WallpaperRepository(private val context: Context) {

    private val wallpaperDir: File
        get() = File(context.filesDir, "wallpapers").apply { if (!exists()) mkdirs() }

    suspend fun loadWallpaper(path: String?): ImageBitmap? = withContext(Dispatchers.IO) {
        if (path.isNullOrBlank()) return@withContext null
        val file = File(path)
        if (!file.exists() || !file.isFile) return@withContext null

        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, MAX_W, MAX_H)

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.RGB_565
            }
            BitmapFactory.decodeFile(file.absolutePath, decodeOpts)?.asImageBitmap()
        }.getOrNull()
    }

    suspend fun saveCustomWallpaper(bytes: ByteArray, filename: String = "custom_wallpaper.jpg"): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val safeName = filename.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                val target = File(wallpaperDir, safeName)
                target.writeBytes(bytes)
                target.absolutePath
            }.getOrNull()
        }

    fun listLocalWallpapers(): List<File> =
        wallpaperDir.listFiles()?.filter { it.isFile }?.sortedBy { it.name } ?: emptyList()

    private fun calculateInSampleSize(width: Int, height: Int, reqW: Int, reqH: Int): Int {
        var inSampleSize = 1
        if (height > reqH || width > reqW) {
            val halfH = height / 2
            val halfW = width / 2
            while ((halfH / inSampleSize) >= reqH && (halfW / inSampleSize) >= reqW) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }

    companion object {
        private const val MAX_W = 1920
        private const val MAX_H = 1080
    }
}
