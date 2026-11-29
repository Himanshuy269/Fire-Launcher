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
}
