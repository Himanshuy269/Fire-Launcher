package com.example.firelauncher.core.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.firelauncher.core.model.LauncherPreferences
import com.example.firelauncher.core.model.ThemeStyle
import com.example.firelauncher.core.model.WallpaperStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "firelauncher_prefs")

/**
 * Persists user launcher preferences (favorites, order, theme, wallpaper, clock format)
 * in Jetpack DataStore so settings survive TV restarts.
 */
class PreferencesRepository(private val context: Context) {

    val preferences: Flow<LauncherPreferences> = context.dataStore.data.map { prefs ->
        val rawFavs = prefs[KEY_FAVORITES]
        val favList = if (rawFavs == null) {
            LauncherPreferences.DEFAULT_FAVORITES
        } else {
            rawFavs.split(',').filter { it.isNotBlank() }
        }
        LauncherPreferences(
            favoritePackages = favList,
            themeStyle = ThemeStyle.fromId(prefs[KEY_THEME]),
            wallpaperStyle = WallpaperStyle.fromId(prefs[KEY_WALLPAPER]),
            customWallpaperPath = prefs[KEY_CUSTOM_WALLPAPER],
            use24HourClock = prefs[KEY_USE_24H] ?: false,
            showGreeting = prefs[KEY_SHOW_GREETING] ?: true,
            homeRedirectEnabled = prefs[KEY_HOME_REDIRECT] ?: false,
            launchOnBootEnabled = prefs[KEY_LAUNCH_ON_BOOT] ?: false,
            maxFavorites = prefs[KEY_MAX_FAVS] ?: LauncherPreferences.MAX_FAVORITES,
        )
    }

    suspend fun setFavorites(packageNames: List<String>) {
        context.dataStore.edit { prefs ->
            prefs[KEY_FAVORITES] = packageNames.distinct().joinToString(",")
        }
    }

    suspend fun addFavorite(packageName: String, maxFavorites: Int = LauncherPreferences.MAX_FAVORITES) {
        context.dataStore.edit { prefs ->
            val current = currentFavs(prefs).toMutableList()
            if (packageName !in current && current.size < maxFavorites) {
                current.add(packageName)
                prefs[KEY_FAVORITES] = current.joinToString(",")
            }
        }
    }

    suspend fun removeFavorite(packageName: String) {
        context.dataStore.edit { prefs ->
            val current = currentFavs(prefs).filter { it != packageName }
            prefs[KEY_FAVORITES] = current.joinToString(",")
        }
    }

    suspend fun moveFavorite(index: Int, delta: Int) {
        context.dataStore.edit { prefs ->
            val current = currentFavs(prefs).toMutableList()
            val target = index + delta
            if (index in current.indices && target in current.indices) {
                val item = current.removeAt(index)
                current.add(target, item)
                prefs[KEY_FAVORITES] = current.joinToString(",")
            }
        }
    }

    suspend fun setThemeStyle(style: ThemeStyle) {
        context.dataStore.edit { prefs ->
            prefs[KEY_THEME] = style.id
        }
    }

    suspend fun setWallpaperStyle(style: WallpaperStyle) {
        context.dataStore.edit { prefs ->
            prefs[KEY_WALLPAPER] = style.id
        }
    }

    suspend fun setCustomWallpaperPath(path: String?) {
        context.dataStore.edit { prefs ->
            if (path == null) {
                prefs.remove(KEY_CUSTOM_WALLPAPER)
            } else {
                prefs[KEY_CUSTOM_WALLPAPER] = path
                prefs[KEY_WALLPAPER] = WallpaperStyle.CUSTOM_IMAGE.id
            }
        }
    }

    suspend fun setUse24HourClock(use24h: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_USE_24H] = use24h
        }
    }

    suspend fun setShowGreeting(show: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_SHOW_GREETING] = show
        }
    }

    suspend fun setHomeRedirectEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_HOME_REDIRECT] = enabled
        }
    }

    suspend fun setLaunchOnBootEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[KEY_LAUNCH_ON_BOOT] = enabled
        }
    }

    private fun currentFavs(prefs: Preferences): List<String> {
        val raw = prefs[KEY_FAVORITES]
        return if (raw == null) {
            LauncherPreferences.DEFAULT_FAVORITES
        } else {
            raw.split(',').filter { it.isNotBlank() }
        }
    }

    companion object {
        private val KEY_FAVORITES = stringPreferencesKey("favorites_v1")
        private val KEY_THEME = stringPreferencesKey("theme_style")
        private val KEY_WALLPAPER = stringPreferencesKey("wallpaper_style")
        private val KEY_CUSTOM_WALLPAPER = stringPreferencesKey("custom_wallpaper_path")
        private val KEY_USE_24H = booleanPreferencesKey("use_24h_clock")
        private val KEY_SHOW_GREETING = booleanPreferencesKey("show_greeting")
        private val KEY_HOME_REDIRECT = booleanPreferencesKey("home_redirect_enabled")
        private val KEY_LAUNCH_ON_BOOT = booleanPreferencesKey("launch_on_boot_enabled")
        private val KEY_MAX_FAVS = intPreferencesKey("max_favorites")
    }
}
