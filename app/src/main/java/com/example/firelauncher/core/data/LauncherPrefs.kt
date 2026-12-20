package com.example.firelauncher.core.data

import android.content.Context
import android.content.SharedPreferences

/**
 * Synchronous SharedPreferences persistence for FireLauncher.
 * Uses the same "home" preferences file and keys ("look", "favs.v2", "port:*") as Lite Home,
 * plus Fire TV-specific flags ("home_redirect", "boot_launch").
 */
object LauncherPrefs {
    const val LOOK_HOLO = "holo"
    const val LOOK_GLASS = "glass"

    private const val PREFS_NAME = "home"
    private const val KEY_LOOK = "look"
    private const val KEY_FAVS = "favs.v2"
    private const val KEY_PORT_PREFIX = "port:"
    private const val KEY_HOME_REDIRECT = "home_redirect"
    private const val KEY_BOOT_LAUNCH = "boot_launch"
    private const val KEY_HIDDEN_APPS = "hidden_apps"
    private const val KEY_CLOCK_24H = "clock_24h"
    private const val KEY_WEATHER_ENABLED = "weather_enabled"
    private const val KEY_WEATHER_TEXT = "weather_text"
    private const val KEY_WEATHER_TS = "weather_ts"
    private const val KEY_AQI_ENABLED = "aqi_enabled"
    private const val KEY_AQI_VALUE = "aqi_value"
    private const val KEY_AQI_TS = "aqi_ts"
    private const val KEY_LOCATION_ASKED = "location_asked"
    private const val KEY_FLOATING_REMOTE = "floating_remote"
    private const val KEY_FLOATING_REMOTE_Y = "floating_remote_y"
    private const val DEFAULT_REMOTE_Y_FRACTION = 0.5f

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getLook(ctx: Context): String =
        prefs(ctx).getString(KEY_LOOK, LOOK_HOLO) ?: LOOK_HOLO

    fun setLook(ctx: Context, look: String) {
        if (look == LOOK_HOLO || look == LOOK_GLASS) {
            prefs(ctx).edit().putString(KEY_LOOK, look).apply()
        }
    }

    fun getFavouriteIds(ctx: Context): List<String>? =
        prefs(ctx).getString(KEY_FAVS, null)
            ?.split(',')
            ?.filter { it.isNotBlank() }

    fun saveFavouriteIds(ctx: Context, ids: List<String>) {
        prefs(ctx).edit().putString(KEY_FAVS, ids.joinToString(",")).apply()
    }

    fun getCachedPort(ctx: Context, inputName: String): String? =
        prefs(ctx).getString(KEY_PORT_PREFIX + inputName, null)

    fun setCachedPort(ctx: Context, inputName: String, port: String) {
        prefs(ctx).edit().putString(KEY_PORT_PREFIX + inputName, port).apply()
    }

    fun isHomeRedirectEnabled(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_HOME_REDIRECT, true)

    fun setHomeRedirectEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_HOME_REDIRECT, enabled).apply()
    }

    fun isLaunchOnBootEnabled(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_BOOT_LAUNCH, true)

    fun setLaunchOnBootEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_BOOT_LAUNCH, enabled).apply()
    }

    fun getHiddenApps(ctx: Context): Set<String> =
        prefs(ctx).getStringSet(KEY_HIDDEN_APPS, emptySet())?.toSet() ?: emptySet()

    fun hideApp(ctx: Context, pkg: String) {
        val next = getHiddenApps(ctx).toMutableSet().apply { add(pkg) }
        prefs(ctx).edit().putStringSet(KEY_HIDDEN_APPS, next).apply()
    }

    fun clearHiddenApps(ctx: Context) {
        prefs(ctx).edit().remove(KEY_HIDDEN_APPS).apply()
    }

    fun isFloatingRemoteEnabled(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_FLOATING_REMOTE, true)

    fun setFloatingRemoteEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_FLOATING_REMOTE, enabled).apply()
    }

    fun getFloatingRemoteYFraction(ctx: Context): Float =
        prefs(ctx).getFloat(KEY_FLOATING_REMOTE_Y, DEFAULT_REMOTE_Y_FRACTION).coerceIn(0f, 1f)

    fun setFloatingRemoteYFraction(ctx: Context, fraction: Float) {
        prefs(ctx).edit().putFloat(KEY_FLOATING_REMOTE_Y, fraction.coerceIn(0f, 1f)).apply()
    }

    fun is24HourClock(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_CLOCK_24H, false)

    fun set24HourClock(ctx: Context, use24h: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_CLOCK_24H, use24h).apply()
    }

    fun isWeatherEnabled(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_WEATHER_ENABLED, true)

    fun setWeatherEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_WEATHER_ENABLED, enabled).apply()
    }

    fun getCachedWeather(ctx: Context): Pair<String?, Long> =
        prefs(ctx).getString(KEY_WEATHER_TEXT, null) to prefs(ctx).getLong(KEY_WEATHER_TS, 0L)

    fun setCachedWeather(ctx: Context, summary: String, timestampMs: Long) {
        prefs(ctx).edit()
            .putString(KEY_WEATHER_TEXT, summary)
            .putLong(KEY_WEATHER_TS, timestampMs)
            .apply()
    }

    fun isAqiEnabled(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_AQI_ENABLED, true)

    fun setAqiEnabled(ctx: Context, enabled: Boolean) {
        prefs(ctx).edit().putBoolean(KEY_AQI_ENABLED, enabled).apply()
    }

    fun getCachedAqi(ctx: Context): Pair<Int?, Long> {
        val v = prefs(ctx).getInt(KEY_AQI_VALUE, -1)
        return (if (v >= 0) v else null) to prefs(ctx).getLong(KEY_AQI_TS, 0L)
    }

    fun setCachedAqi(ctx: Context, usAqi: Int, timestampMs: Long) {
        prefs(ctx).edit()
            .putInt(KEY_AQI_VALUE, usAqi)
            .putLong(KEY_AQI_TS, timestampMs)
            .apply()
    }

    fun wasLocationPermissionAsked(ctx: Context): Boolean =
        prefs(ctx).getBoolean(KEY_LOCATION_ASKED, false)

    fun markLocationPermissionAsked(ctx: Context) {
        prefs(ctx).edit().putBoolean(KEY_LOCATION_ASKED, true).apply()
    }
}
