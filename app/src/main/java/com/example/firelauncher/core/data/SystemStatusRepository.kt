package com.example.firelauncher.core.data

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import android.os.Environment
import android.os.StatFs
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Provides live device telemetry (Wi-Fi/IP, SSID, free RAM, free storage) and optional
 * minimal weather summary via Open-Meteo, cached in [LauncherPrefs].
 */
object SystemStatusRepository {
    private const val WEATHER_TTL_MS = 30 * 60 * 1000L
    private val executor = Executors.newSingleThreadExecutor()

    data class WifiStatus(val connected: Boolean, val name: String)

    fun buildHudLine(ctx: Context): String {
        val net = networkStatus(ctx)
        val ram = freeRamMb(ctx)
        val storage = freeStorageGb()
        return "FIRE//LAUNCHER · $net · ${ram}MB RAM · $storage FREE"
    }

    @Suppress("DEPRECATION")
    fun wifiStatus(ctx: Context): WifiStatus {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return WifiStatus(false, "Offline")
        val network = cm.activeNetwork ?: return WifiStatus(false, "Offline")
        val caps = cm.getNetworkCapabilities(network) ?: return WifiStatus(false, "Offline")
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) &&
            !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
        ) {
            return WifiStatus(true, "Ethernet")
        }
        if (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            return WifiStatus(false, "Offline")
        }

        val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val rawSsid = runCatching { wm?.connectionInfo?.ssid }.getOrNull()
        val extraInfo = runCatching { cm.activeNetworkInfo?.extraInfo }.getOrNull()
        val ssid = cleanSsid(rawSsid) ?: cleanSsid(extraInfo) ?: "Wi-Fi"
        return WifiStatus(true, ssid)
    }

    private fun cleanSsid(raw: String?): String? {
        val trimmed = raw?.trim()?.trim('"') ?: return null
        if (trimmed.isEmpty() ||
            trimmed.equals("<unknown ssid>", ignoreCase = true) ||
            trimmed.equals("0x", ignoreCase = true)
        ) {
            return null
        }
        return trimmed
    }

    private fun networkStatus(ctx: Context): String {
        val cm = ctx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return "NET N/A"
        val network = cm.activeNetwork ?: return "NET OFFLINE"
        val caps = cm.getNetworkCapabilities(network) ?: return "NET OFFLINE"
        val transport = when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "WIFI"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ETH"
            else -> "NET"
        }
        val ip = cm.getLinkProperties(network)?.linkAddresses
            ?.map { it.address }
            ?.firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
        return if (ip != null) "$transport $ip" else "$transport ON"
    }

    private fun freeRamMb(ctx: Context): Long {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 0L
        val info = ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        return info.availMem / (1024L * 1024L)
    }

    private fun freeStorageGb(): String {
        val avail = StatFs(Environment.getDataDirectory().path).availableBytes
        val gb = avail / (1024.0 * 1024.0 * 1024.0)
        return String.format(Locale.US, "%.1fGB", gb)
    }

    fun fetchWeatherAsync(ctx: Context, onResult: (String?) -> Unit) {
        if (!LauncherPrefs.isWeatherEnabled(ctx)) {
            onResult(null)
            return
        }
        val (cached, ts) = LauncherPrefs.getCachedWeather(ctx)
        val now = System.currentTimeMillis()
        if (!cached.isNullOrBlank() && now - ts < WEATHER_TTL_MS) {
            onResult(cached)
            return
        }
        val appCtx = ctx.applicationContext
        executor.execute {
            val summary = runCatching { queryOpenMeteo() }.getOrNull()
            if (summary != null) {
                LauncherPrefs.setCachedWeather(appCtx, summary, System.currentTimeMillis())
                onResult(summary)
            } else {
                onResult(cached)
            }
        }
    }

    private fun queryOpenMeteo(): String? {
        val geoJson = httpGet("https://ipwho.is/") ?: return null
        val geo = JSONObject(geoJson)
        if (!geo.optBoolean("success", true)) return null
        val lat = geo.optDouble("latitude", Double.NaN)
        val lon = geo.optDouble("longitude", Double.NaN)
        if (lat.isNaN() || lon.isNaN()) return null

        val url = String.format(
            Locale.US,
            "https://api.open-meteo.com/v1/forecast?latitude=%.4f&longitude=%.4f&current_weather=true",
            lat,
            lon,
        )
        val weatherJson = httpGet(url) ?: return null
        val current = JSONObject(weatherJson).optJSONObject("current_weather") ?: return null
        val temp = Math.round(current.optDouble("temperature", Double.NaN))
        val code = current.optInt("weathercode", -1)
        val label = weatherLabel(code)
        return "${temp}°C $label"
    }

    private fun httpGet(urlStr: String): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 4000
            readTimeout = 4000
            requestMethod = "GET"
        }
        return try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun weatherLabel(code: Int): String = when (code) {
        0 -> "CLEAR"
        1, 2, 3 -> "CLOUDY"
        45, 48 -> "FOG"
        51, 53, 55, 56, 57 -> "DRIZZLE"
        61, 63, 65, 66, 67, 80, 81, 82 -> "RAIN"
        71, 73, 75, 77, 85, 86 -> "SNOW"
        95, 96, 99 -> "STORM"
        else -> "TEMP"
    }
}
