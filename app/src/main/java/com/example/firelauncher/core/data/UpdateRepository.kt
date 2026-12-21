package com.example.firelauncher.core.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import com.example.firelauncher.core.service.HomeRedirectAccessibilityService
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Checks GitHub Releases for FireLauncher updates, downloads the APK into cache,
 * and invokes Android's PackageInstaller via [ApkFileProvider] (API 28+ compatible).
 */
object UpdateRepository {
    private const val TAG = "FireLauncherUpdate"
    private const val GITHUB_LATEST_URL = "https://api.github.com/repos/Himanshuy269/Fire-Launcher/releases/latest"
    private const val GITHUB_LIST_URL = "https://api.github.com/repos/Himanshuy269/Fire-Launcher/releases?per_page=1"
    private const val MAX_REDIRECTS = 5

    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val downloading = AtomicBoolean(false)

    data class AppVersion(val name: String, val code: Long)

    data class ReleaseInfo(
        val tagName: String,
        val displayVersion: String,
        val apkUrl: String,
        val apkSizeBytes: Long,
    )

    sealed class CheckResult {
        data class UpdateAvailable(val current: AppVersion, val release: ReleaseInfo) : CheckResult()
        data class UpToDate(val current: AppVersion, val latestTag: String) : CheckResult()
        data class NoReleases(val current: AppVersion) : CheckResult()
        data class Error(val current: AppVersion, val message: String) : CheckResult()
    }

    enum class InstallLaunchResult {
        LAUNCHED_INSTALLER,
        NEEDS_UNKNOWN_SOURCES_PERMISSION,
        DOWNLOAD_FAILED,
        INSTALLER_NOT_FOUND,
    }

    fun isDownloading(): Boolean = downloading.get()

    fun updateApkFile(ctx: Context): File =
        File(File(ctx.cacheDir, "updates"), ApkFileProvider.APK_FILE_NAME)

    fun currentVersion(ctx: Context): AppVersion {
        val info = runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0) }.getOrNull()
        val name = info?.versionName?.takeIf { it.isNotBlank() } ?: "1.0"
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info?.longVersionCode ?: 1L
        } else {
            @Suppress("DEPRECATION")
            info?.versionCode?.toLong() ?: 1L
        }
        return AppVersion(name, code)
    }

    fun canInstallUpdates(ctx: Context): Boolean =
        runCatching { ctx.packageManager.canRequestPackageInstalls() }.getOrDefault(false)

    fun openInstallPermissionSettings(ctx: Context): Boolean {
        HomeRedirectAccessibilityService.suppressForSettings(20_000L)
        val candidates = listOf(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", ctx.packageName, null)),
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)),
        )
        for (candidate in candidates) {
            candidate.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val launched = runCatching {
                ctx.startActivity(candidate)
                true
            }.getOrDefault(false)
            if (launched) return true
        }
        return AppRepository.openSystemSettings(ctx)
    }

    fun checkForUpdateAsync(ctx: Context, onResult: (CheckResult) -> Unit) {
        val appCtx = ctx.applicationContext
        val current = currentVersion(appCtx)
        executor.execute {
            val result = runCatching { queryLatestRelease(current) }
                .getOrElse { t ->
                    Log.w(TAG, "Update check failed", t)
                    CheckResult.Error(current, t.message ?: "Network error")
                }
            mainHandler.post { onResult(result) }
        }
    }

    fun downloadAndInstallAsync(
        ctx: Context,
        release: ReleaseInfo,
        onProgress: (Int) -> Unit,
        onComplete: (InstallLaunchResult) -> Unit,
    ) {
        val appCtx = ctx.applicationContext
        if (!canInstallUpdates(appCtx)) {
            onComplete(InstallLaunchResult.NEEDS_UNKNOWN_SOURCES_PERMISSION)
            return
        }
        if (!downloading.compareAndSet(false, true)) return

        executor.execute {
            var lastPct = -1
            val targetFile = updateApkFile(appCtx)
            val downloaded = try {
                downloadFile(release.apkUrl, targetFile, release.apkSizeBytes) { pct ->
                    if (pct != lastPct) {
                        lastPct = pct
                        mainHandler.post { onProgress(pct) }
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "APK download failed", t)
                false
            } finally {
                downloading.set(false)
            }

            mainHandler.post {
                if (!downloaded || !isValidApkZip(targetFile)) {
                    targetFile.delete()
                    onComplete(InstallLaunchResult.DOWNLOAD_FAILED)
                } else {
                    onComplete(launchInstaller(appCtx))
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    fun launchInstaller(ctx: Context): InstallLaunchResult {
        if (!canInstallUpdates(ctx)) return InstallLaunchResult.NEEDS_UNKNOWN_SOURCES_PERMISSION
        val uri = ApkFileProvider.contentUri()
        HomeRedirectAccessibilityService.suppressForSettings(25_000L)

        val candidates = listOf(
            Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                setDataAndType(uri, ApkFileProvider.APK_MIME_TYPE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                putExtra(Intent.EXTRA_NOT_UNKNOWN_SOURCE, true)
                putExtra(Intent.EXTRA_RETURN_RESULT, false)
            },
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, ApkFileProvider.APK_MIME_TYPE)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
        )
        for (intent in candidates) {
            val started = runCatching {
                ctx.startActivity(intent)
                true
            }.getOrDefault(false)
            if (started) return InstallLaunchResult.LAUNCHED_INSTALLER
        }
        return InstallLaunchResult.INSTALLER_NOT_FOUND
    }

    private fun queryLatestRelease(current: AppVersion): CheckResult {
        val (code, body) = httpGetWithStatus(GITHUB_LATEST_URL)
        val releaseObj = when {
            code == HttpURLConnection.HTTP_OK && body != null -> JSONObject(body)
            code == HttpURLConnection.HTTP_NOT_FOUND -> {
                val (listCode, listBody) = httpGetWithStatus(GITHUB_LIST_URL)
                if (listCode != HttpURLConnection.HTTP_OK || listBody == null) {
                    return CheckResult.NoReleases(current)
                }
                val arr = JSONArray(listBody)
                if (arr.length() == 0) return CheckResult.NoReleases(current)
                arr.getJSONObject(0)
            }
            else -> return CheckResult.Error(current, "HTTP $code")
        }

        val tagName = releaseObj.optString("tag_name").trim()
        val displayVersion = tagName.removePrefix("v").removePrefix("V").ifBlank { tagName }
        val assets = releaseObj.optJSONArray("assets") ?: JSONArray()
        var apkUrl: String? = null
        var apkSize = -1L

        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val url = asset.optString("browser_download_url")
            val name = asset.optString("name")
            val contentType = asset.optString("content_type")
            if (name.endsWith(".apk", ignoreCase = true) ||
                url.endsWith(".apk", ignoreCase = true) ||
                contentType == ApkFileProvider.APK_MIME_TYPE
            ) {
                apkUrl = url
                apkSize = asset.optLong("size", -1L)
                break
            }
        }

        if (apkUrl.isNullOrBlank()) {
            return CheckResult.NoReleases(current)
        }

        val remote = ReleaseInfo(
            tagName = tagName.ifBlank { displayVersion },
            displayVersion = displayVersion,
            apkUrl = apkUrl,
            apkSizeBytes = apkSize,
        )

        return if (isNewerVersion(displayVersion, current.name)) {
            CheckResult.UpdateAvailable(current, remote)
        } else {
            CheckResult.UpToDate(current, remote.tagName)
        }
    }

    internal fun isNewerVersion(remote: String, current: String): Boolean {
        val rParts = parseVersionParts(remote)
        val cParts = parseVersionParts(current)
        if (rParts.isEmpty() || cParts.isEmpty()) return remote != current
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val c = cParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }

    private fun parseVersionParts(version: String): List<Int> =
        Regex("""\d+""").findAll(version).mapNotNull { it.value.toIntOrNull() }.toList()

    private fun httpGetWithStatus(urlStr: String): Pair<Int, String?> {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 6_000
            readTimeout = 6_000
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "FireLauncher-Android")
        }
        return try {
            val code = conn.responseCode
            val text = if (code in 200..299) conn.inputStream.bufferedReader().use { it.readText() } else null
            code to text
        } finally {
            conn.disconnect()
        }
    }

    private fun downloadFile(
        urlStr: String,
        targetFile: File,
        expectedSize: Long,
        onProgress: (Int) -> Unit,
    ): Boolean {
        targetFile.parentFile?.mkdirs()
        val tmpFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
        var currentUrl = urlStr
        var conn: HttpURLConnection? = null

        for (redirect in 0 until MAX_REDIRECTS) {
            val attempt = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "FireLauncher-Android")
            }
            val code = attempt.responseCode
            if (code in 300..399) {
                val location = attempt.getHeaderField("Location")
                attempt.disconnect()
                if (location.isNullOrBlank()) return false
                currentUrl = URL(URL(currentUrl), location).toString()
                continue
            }
            conn = attempt
            break
        }

        val activeConn = conn ?: return false
        return try {
            if (activeConn.responseCode != HttpURLConnection.HTTP_OK) return false
            val total = activeConn.contentLengthLong.takeIf { it > 0L } ?: expectedSize
            var downloaded = 0L
            val buf = ByteArray(16 * 1024)
            activeConn.inputStream.use { input ->
                FileOutputStream(tmpFile).use { output ->
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        if (total > 0L) {
                            onProgress(((downloaded * 100L) / total).toInt().coerceIn(0, 100))
                        }
                    }
                }
            }
            if (targetFile.exists()) targetFile.delete()
            tmpFile.renameTo(targetFile)
        } finally {
            activeConn.disconnect()
            if (tmpFile.exists()) tmpFile.delete()
        }
    }

    private fun isValidApkZip(file: File): Boolean {
        if (!file.exists() || file.length() < 10_240L) return false
        return runCatching {
            file.inputStream().use { input ->
                input.read() == 0x50 && input.read() == 0x4B
            }
        }.getOrDefault(false)
    }
}
