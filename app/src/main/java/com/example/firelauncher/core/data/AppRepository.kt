/*
 * Adapted from Unbloat-Your-TV (Lite Home) — Tiles.kt
 * Copyright (c) 2026 Sachin Kumar Shukla (MIT License)
 */
package com.example.firelauncher.core.data

import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.media.tv.TvContract
import android.media.tv.TvInputInfo
import android.media.tv.TvInputManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import com.example.firelauncher.R
import com.example.firelauncher.core.model.Input
import com.example.firelauncher.core.model.Tile
import com.example.firelauncher.core.service.HomeRedirectAccessibilityService

/**
 * Discovers installed Leanback/standard apps and HDMI inputs, extracts vivid accent colours,
 * manages pinned favourites, and launches activities safely across Android TV, Google TV, and Fire TV (API 26+).
 */
object AppRepository {
    const val MAX_FAVS = 8
    const val PS5 = "PlayStation 5"
    private const val INPUT = "input:"
    private const val INITIAL_FALLBACK_FAVS = 5
    private val DEFAULT_FAVS = listOf(
        "com.google.android.youtube.tv",
        "com.amazon.amazonvideo.livingroom",
        "com.netflix.ninja",
        "com.disney.disneyplus",
        "com.spotify.tv.android",
        "in.startv.hotstar",
        "com.plexapp.android",
        "org.videolan.vlc",
        "com.android.vending",
    )

    private val SYSTEM_HIDDEN_PACKAGES = setOf(
        "com.amazon.tv.launcher",
        "com.amazon.vizzini.ftvcds",
        "com.amazon.ssm",
        "com.amazon.hedwig",
        "com.amazon.ftv.profilepicker",
        "com.amazon.ftv.screensaver",
        "com.amazon.firetv.troubleshooting",
        "com.amazon.shoptv.firetv.client",
        "com.amazon.tahoe",
        "com.amazon.gamehub",
        "com.amazon.bueller.photos",
        "com.google.android.tvlauncher",
        "com.google.android.apps.tv.launcherx",
        "com.google.android.leanbacklauncher",
        "com.android.tv.launcher",
        "com.google.android.tungsten.setupwraith",
        "com.google.android.tv.frameworkpackagestubs",
        "com.android.providers.downloads.ui",
    )

    private fun launchIntent(ctx: Context, pkg: String): Intent? =
        ctx.packageManager.getLeanbackLaunchIntentForPackage(pkg)
            ?: ctx.packageManager.getLaunchIntentForPackage(pkg)

    fun app(ctx: Context, pkg: String): Tile? {
        val pm = ctx.packageManager
        val intent = launchIntent(ctx, pkg) ?: return null
        val info = pm.resolveActivity(intent, 0)?.activityInfo ?: return null
        val label = runCatching { info.loadLabel(pm).toString() }.getOrNull()?.takeIf { it.isNotBlank() } ?: pkg
        val banner = runCatching { pm.getActivityBanner(intent) }.getOrNull()
            ?: runCatching { pm.getApplicationBanner(pkg) }.getOrNull()
        val icon = runCatching { pm.getActivityIcon(intent) }.getOrNull()
            ?: runCatching { pm.getApplicationIcon(pkg) }.getOrNull()
            ?: runCatching { ctx.getDrawable(R.drawable.ic_launcher) }.getOrNull()
            ?: ColorDrawable(0xFF1C1C22.toInt())
        return Tile(
            id = pkg,
            label = label,
            subtitle = ctx.getString(R.string.hint_app),
            art = banner ?: icon,
            crop = banner != null,
            icon = icon,
        )
    }

    fun apps(ctx: Context): List<Tile> {
        val seen = HashSet<String>()
        val hidden = LauncherPrefs.getHiddenApps(ctx)
        return listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)
            .flatMap { category ->
                runCatching {
                    ctx.packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0)
                }.getOrDefault(emptyList())
            }
            .map { it.activityInfo.packageName }
            .filter { it != ctx.packageName && it !in SYSTEM_HIDDEN_PACKAGES && it !in hidden && seen.add(it) }
            .mapNotNull { app(ctx, it) }
            .sortedBy { it.label.lowercase() }
    }

    // HDMI inputs (safe on Fire TV Stick HD where TvInputManager typically returns empty)

    fun inputs(ctx: Context): List<Input> {
        val list = runCatching {
            ctx.getSystemService(TvInputManager::class.java)?.tvInputList.orEmpty()
                .filter { it.type == TvInputInfo.TYPE_HDMI && !it.isHidden(ctx) }
        }.getOrDefault(emptyList())
        if (list.isEmpty()) return emptyList()
        val byId = list.associateBy { it.id }
        fun name(i: TvInputInfo) = (i.loadCustomLabel(ctx) ?: i.loadLabel(ctx)).toString()
        return list.map { i -> Input(name(i), i.parentId?.let(byId::get)?.let(::name) ?: name(i), i) }
            .sortedWith(compareBy({ it.port }, { it.info.parentId != null }))
    }

    /** Resolves by name; falls back to the port a CEC device was last seen on (it vanishes when unplugged). */
    private fun findInput(ctx: Context, name: String, inputs: List<Input>): Input? {
        val found = inputs.firstOrNull { it.name == name }
        if (found != null && found.port != name) LauncherPrefs.setCachedPort(ctx, name, found.port)
        return found ?: LauncherPrefs.getCachedPort(ctx, name)?.let { p -> inputs.firstOrNull { it.name == p } }
    }

    fun input(ctx: Context, name: String, inputs: List<Input> = inputs(ctx)): Tile? {
        val target = findInput(ctx, name, inputs) ?: return null
        val short = shortName(name)
        val (a, b) = inputColours(name)
        return Tile(
            id = INPUT + name,
            label = short,
            subtitle = ctx.getString(R.string.hint_input, target.port),
            art = inputArt(ctx, short, target.port, a, b),
            crop = true,
            icon = ctx.getDrawable(R.drawable.ic_gamepad)!!,
            port = target.port,
        )
    }

    /** Most saturated-and-bright pixel of the art, capped so a glow never washes out text. */
    fun vivid(ctx: Context, t: Tile): Int {
        val bmp = Bitmap.createBitmap(24, 14, Bitmap.Config.ARGB_8888)
        val d = t.art.constantState?.newDrawable(ctx.resources)?.mutate() ?: t.art
        d.setBounds(0, 0, 24, 14)
        d.draw(Canvas(bmp))
        val hsv = FloatArray(3)
        var best = FloatArray(3)
        var bestScore = -1f
        for (x in 0 until 24) for (y in 0 until 14) {
            val px = bmp.getPixel(x, y)
            if (Color.alpha(px) < 128) continue
            Color.colorToHSV(px, hsv)
            val score = hsv[1] * hsv[2]
            if (score > bestScore) { bestScore = score; best = hsv.copyOf() }
        }
        bmp.recycle()
        if (bestScore < 0.15f) return 0xFF7FE3FF.toInt()
        best[1] = best[1].coerceAtMost(0.9f)
        best[2] = best[2].coerceIn(0.55f, 0.85f)
        return Color.HSVToColor(best)
    }

    private fun shortName(name: String) =
        Regex("""PlayStation\s*(\d)""").find(name)?.let { "PS${it.groupValues[1]}" } ?: name

    private fun inputColours(name: String) = when {
        name.contains("PlayStation", true) -> 0xFF00205B.toInt() to 0xFF0070D1.toInt()
        name.contains("Xbox", true) -> 0xFF0B3D0B.toInt() to 0xFF107C10.toInt()
        else -> 0xFF22252E.toInt() to 0xFF4A5163.toInt()
    }

    private fun inputArt(ctx: Context, title: String, port: String, a: Int, b: Int): Drawable {
        val w = 480f
        val h = 270f
        val bmp = Bitmap.createBitmap(w.toInt(), h.toInt(), Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, h, w, 0f, a, b, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = RadialGradient(w * 0.85f, h * 0.05f, h, 0x66FFFFFF, 0, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, p)
        p.shader = null
        p.color = Color.WHITE
        p.typeface = Typeface.create("sans-serif-black", Typeface.NORMAL)
        p.letterSpacing = 0.04f
        p.textAlign = Paint.Align.CENTER
        p.textSize = 128f
        while (p.measureText(title) > w - 72 && p.textSize > 40) p.textSize -= 4
        c.drawText(title, w / 2, h / 2 - (p.descent() + p.ascent()) / 2, p)
        p.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        p.letterSpacing = 0.12f
        p.textAlign = Paint.Align.LEFT
        p.textSize = 24f
        p.alpha = 200
        c.drawText(port.uppercase(), 28f, h - 26f, p)
        return BitmapDrawable(ctx.resources, bmp)
    }

    // Favourites

    fun favourites(ctx: Context): List<Tile> {
        val stored = LauncherPrefs.getFavouriteIds(ctx)
        val ids = stored ?: DEFAULT_FAVS
        val inputs by lazy { inputs(ctx) }
        val resolved = ids.mapNotNull {
            if (it.startsWith(INPUT)) input(ctx, it.removePrefix(INPUT), inputs) else app(ctx, it)
        }.take(MAX_FAVS)
        if (stored == null && resolved.isEmpty()) {
            return apps(ctx).take(INITIAL_FALLBACK_FAVS)
        }
        return resolved
    }

    fun saveFavourites(ctx: Context, ids: List<String>) =
        LauncherPrefs.saveFavouriteIds(ctx, ids)

    // Opening

    fun open(ctx: Context, id: String) {
        if (!id.startsWith(INPUT)) {
            start(ctx, launchIntent(ctx, id))
            return
        }
        val target = findInput(ctx, id.removePrefix(INPUT), inputs(ctx))
        start(ctx, target?.let { Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(it.info.id)) })
    }

    fun isDefaultHomeApp(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val held = runCatching {
                ctx.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_HOME) == true
            }.getOrDefault(false)
            if (held) return true
        }
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ctx.packageManager.resolveActivity(
                    homeIntent,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                ctx.packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            }
        }.getOrNull()
        return resolved?.activityInfo?.packageName == ctx.packageName
    }

    fun canOpenHomeSettings(ctx: Context): Boolean =
        homeSettingsCandidates(ctx).any { canResolveIntent(ctx, it) }

    fun openHomeSettings(ctx: Context): Boolean {
        HomeRedirectAccessibilityService.suppressForSettings(10_000L)
        return launchFirstCandidate(ctx, homeSettingsCandidates(ctx))
    }

    private fun homeSettingsCandidates(ctx: Context): List<Intent> = buildList {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roleIntent = runCatching {
                val rm = ctx.getSystemService(RoleManager::class.java)
                if (rm != null && rm.isRoleAvailable(RoleManager.ROLE_HOME)) {
                    rm.createRequestRoleIntent(RoleManager.ROLE_HOME)
                } else {
                    null
                }
            }.getOrNull()
            if (roleIntent != null) add(roleIntent)
        }
        add(Intent(Settings.ACTION_HOME_SETTINGS))
    }

    private fun canResolveIntent(ctx: Context, intent: Intent): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ctx.packageManager.resolveActivity(intent, PackageManager.ResolveInfoFlags.of(0L)) != null
        } else {
            @Suppress("DEPRECATION")
            ctx.packageManager.resolveActivity(intent, 0) != null
        }
    }.getOrDefault(false)

    private fun launchFirstCandidate(ctx: Context, candidates: List<Intent>): Boolean {
        for (candidate in candidates) {
            candidate.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val launched = runCatching {
                ctx.startActivity(candidate)
                true
            }.getOrDefault(false)
            if (launched) return true
        }
        return false
    }

    fun openSystemSettings(ctx: Context): Boolean {
        HomeRedirectAccessibilityService.suppressForSettings()
        val candidates = listOf(
            Intent().setClassName(
                "com.amazon.tv.launcher",
                "com.amazon.tv.launcher.ui.MainSettingsActivity",
            ),
            Intent("com.amazon.device.settings.action.DEVICE"),
            Intent(Settings.ACTION_SETTINGS),
            Intent().setClassName(
                "com.android.tv.settings",
                "com.android.tv.settings.MainSettings",
            ),
            Intent(Settings.ACTION_APPLICATION_SETTINGS),
            Intent(Settings.ACTION_WIFI_SETTINGS),
            Intent(Settings.ACTION_DISPLAY_SETTINGS),
        )
        return launchFirstCandidate(ctx, candidates)
    }

    fun openAccessibilitySettings(ctx: Context): Boolean {
        HomeRedirectAccessibilityService.suppressForSettings()
        val candidates = listOf(
            Intent().setClassName(
                "com.amazon.tv.settings.v2",
                "com.amazon.tv.settings.v2.accessibility.AccessibilityActivity",
            ),
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS),
            Intent().setClassName(
                "com.android.tv.settings",
                "com.android.tv.settings.system.AccessibilityActivity",
            ),
            Intent().setClassName(
                "com.android.tv.settings",
                "com.android.tv.settings.accessibility.AccessibilityActivity",
            ),
        )
        return launchFirstCandidate(ctx, candidates) || openSystemSettings(ctx)
    }

    fun openWifiSettings(ctx: Context): Boolean {
        HomeRedirectAccessibilityService.suppressForSettings()
        val candidates = listOf(
            Intent(Settings.ACTION_WIFI_SETTINGS),
            Intent(Settings.ACTION_WIRELESS_SETTINGS),
            Intent().setClassName(
                "com.android.tv.settings",
                "com.android.tv.settings.connectivity.NetworkActivity",
            ),
            Intent().setClassName(
                "com.amazon.tv.settings.v2",
                "com.amazon.tv.settings.v2.tv.network.NetworkActivity",
            ),
        )
        return launchFirstCandidate(ctx, candidates) || openSystemSettings(ctx)
    }

    fun start(ctx: Context, intent: Intent?): Boolean {
        val action = intent?.action
        if (action == Settings.ACTION_SETTINGS ||
            action == Settings.ACTION_ACCESSIBILITY_SETTINGS ||
            action == Settings.ACTION_APPLICATION_DETAILS_SETTINGS
        ) {
            HomeRedirectAccessibilityService.suppressForSettings()
        }
        return try {
            ctx.startActivity(intent?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: throw ActivityNotFoundException())
            true
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(ctx, R.string.cannot_open, Toast.LENGTH_SHORT).show()
            false
        } catch (_: SecurityException) {
            Toast.makeText(ctx, R.string.cannot_open, Toast.LENGTH_SHORT).show()
            false
        }
    }
}
