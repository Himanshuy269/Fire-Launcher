package com.example.firelauncher.core.model

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap

/**
 * Represents a launchable TV or Android application discovered via PackageManager.
 * Icons and banners are pre-rendered to [ImageBitmap] so adaptive icons do not
 * re-rasterize on every frame on Fire TV Stick HD hardware.
 */
data class AppTile(
    val packageName: String,
    val label: String,
    val banner: ImageBitmap?,
    val icon: ImageBitmap?,
    val accentColor: Color,
) {
    val hasBanner: Boolean get() = banner != null
}

enum class ThemeStyle(val id: String, val displayName: String, val description: String) {
    HOLO_RING(
        id = "holo",
        displayName = "Holo Ring",
        description = "3D perspective arc over an animated starfield with HUD accents",
    ),
    LIQUID_GLASS(
        id = "glass",
        displayName = "Liquid Glass",
        description = "Minimalist clock over drifting aurora with a magnifying glass dock",
    );

    companion object {
        fun fromId(id: String?): ThemeStyle =
            entries.firstOrNull { it.id == id } ?: HOLO_RING
    }
}

enum class WallpaperStyle(val id: String, val displayName: String) {
    THEME_DEFAULT("theme_default", "Theme Animated Background"),
    MIDNIGHT_SLATE("midnight_slate", "Midnight Slate"),
    DEEP_AURORA("deep_aurora", "Deep Ocean"),
    CUSTOM_IMAGE("custom_image", "Custom Image");

    companion object {
        fun fromId(id: String?): WallpaperStyle =
            entries.firstOrNull { it.id == id } ?: THEME_DEFAULT
    }
}

data class LauncherPreferences(
    val favoritePackages: List<String> = DEFAULT_FAVORITES,
    val themeStyle: ThemeStyle = ThemeStyle.HOLO_RING,
    val wallpaperStyle: WallpaperStyle = WallpaperStyle.THEME_DEFAULT,
    val customWallpaperPath: String? = null,
    val use24HourClock: Boolean = false,
    val showGreeting: Boolean = true,
    val homeRedirectEnabled: Boolean = false,
    val launchOnBootEnabled: Boolean = false,
    val maxFavorites: Int = MAX_FAVORITES,
) {
    companion object {
        const val MAX_FAVORITES = 8
        val DEFAULT_FAVORITES = listOf(
            "com.amazon.firetv.youtube",
            "com.google.android.youtube.tv",
            "com.netflix.ninja",
            "com.amazon.avod",
            "com.spotify.tv.android",
            "in.startv.hotstar",
        )
    }
}

sealed interface LauncherDestination {
    data object Home : LauncherDestination
    data class AllApps(val pickForHome: Boolean = false) : LauncherDestination
    data object Settings : LauncherDestination
}
