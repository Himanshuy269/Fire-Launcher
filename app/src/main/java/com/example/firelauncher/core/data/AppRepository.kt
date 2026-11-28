package com.example.firelauncher.core.data

import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.example.firelauncher.core.model.AppTile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.graphics.Color as AndroidColor

/**
 * Discovers installed, launchable applications via [PackageManager] and caches
 * pre-rendered bitmaps + dominant accent colors for smooth 60fps TV rendering.
 */
class AppRepository(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pm: PackageManager = context.packageManager

    private val _apps = MutableStateFlow<List<AppTile>>(emptyList())
    val apps: StateFlow<List<AppTile>> = _apps.asStateFlow()

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            if (intent.data?.schemeSpecificPart == context.packageName) return
            refreshApps()
        }
    }

    init {
        registerPackageReceiver()
        refreshApps()
    }

    private fun registerPackageReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(packageReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            context.registerReceiver(packageReceiver, filter)
        }
    }

    fun refreshApps() {
        scope.launch {
            val loaded = loadInstalledApps()
            _apps.value = loaded
        }
    }

    private suspend fun loadInstalledApps(): List<AppTile> = withContext(Dispatchers.IO) {
        val seen = HashSet<String>()
        val categories = listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)

        val packageNames = categories.flatMap { category ->
            val queryIntent = Intent(Intent.ACTION_MAIN).addCategory(category)
            runCatching { pm.queryIntentActivities(queryIntent, 0) }
                .getOrDefault(emptyList())
                .mapNotNull { it.activityInfo?.packageName }
        }.filter { pkg ->
            pkg != context.packageName && seen.add(pkg)
        }

        packageNames.mapNotNull { pkg -> loadAppTile(pkg) }
            .sortedBy { it.label.lowercase() }
    }

    private fun loadAppTile(packageName: String): AppTile? {
        val intent = launchIntentFor(packageName) ?: return null
        val resolveInfo = pm.resolveActivity(intent, 0) ?: return null
        val activityInfo = resolveInfo.activityInfo ?: return null

        val label = runCatching { activityInfo.loadLabel(pm).toString() }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: packageName

        val bannerDrawable = runCatching { pm.getActivityBanner(intent) }.getOrNull()
        val iconDrawable = runCatching { pm.getActivityIcon(intent) }.getOrNull()

        val bannerBitmap = bannerDrawable?.let { drawableToBitmap(it, BANNER_WIDTH, BANNER_HEIGHT) }
        val iconBitmap = iconDrawable?.let { drawableToBitmap(it, ICON_SIZE, ICON_SIZE) }

        val accentColor = extractVividColor(bannerBitmap ?: iconBitmap)

        return AppTile(
            packageName = packageName,
            label = label,
            banner = bannerBitmap?.asImageBitmap(),
            icon = iconBitmap?.asImageBitmap(),
            accentColor = accentColor,
        )
    }

    fun launchIntentFor(packageName: String): Intent? =
        pm.getLeanbackLaunchIntentForPackage(packageName)
            ?: pm.getLaunchIntentForPackage(packageName)

    fun launchApp(packageName: String): Boolean {
        val intent = launchIntentFor(packageName) ?: return false
        return startSafely(intent)
    }

    fun openAppInfo(packageName: String): Boolean {
        com.example.firelauncher.core.service.HomeRedirectAccessibilityService.suppressForSettings()
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        )
        return startSafely(intent)
    }

    fun openSystemSettings(): Boolean {
        com.example.firelauncher.core.service.HomeRedirectAccessibilityService.suppressForSettings()
        return startSafely(Intent(Settings.ACTION_SETTINGS))
    }

    private fun startSafely(intent: Intent): Boolean = try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    fun unregister() {
        runCatching { context.unregisterReceiver(packageReceiver) }
    }

    private fun drawableToBitmap(drawable: Drawable, width: Int, height: Int): Bitmap? = runCatching {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, width, height)
        drawable.draw(canvas)
        bitmap
    }.getOrNull()

    private fun extractVividColor(bitmap: Bitmap?): Color {
        if (bitmap == null) return DEFAULT_ACCENT
        val sampleW = 24
        val sampleH = 14
        val scaled = Bitmap.createScaledBitmap(bitmap, sampleW, sampleH, false)
        val hsv = FloatArray(3)
        var bestHsv = FloatArray(3)
        var bestScore = -1f

        for (x in 0 until sampleW) {
            for (y in 0 until sampleH) {
                val px = scaled.getPixel(x, y)
                if (AndroidColor.alpha(px) < 128) continue
                AndroidColor.colorToHSV(px, hsv)
                val score = hsv[1] * hsv[2]
                if (score > bestScore) {
                    bestScore = score
                    bestHsv = hsv.copyOf()
                }
            }
        }
        if (scaled !== bitmap) scaled.recycle()

        if (bestScore < 0.15f) return DEFAULT_ACCENT
        bestHsv[1] = bestHsv[1].coerceAtMost(0.9f)
        bestHsv[2] = bestHsv[2].coerceIn(0.55f, 0.85f)
        return Color(AndroidColor.HSVToColor(bestHsv))
    }

    companion object {
        private const val BANNER_WIDTH = 384
        private const val BANNER_HEIGHT = 216
        private const val ICON_SIZE = 160
        private val DEFAULT_ACCENT = Color(0xFF7FE3FF)
    }
}
