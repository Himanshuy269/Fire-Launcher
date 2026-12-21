package com.example.firelauncher.core.data

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.os.Build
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
 * minimal weather + US AQI summary via Open-Meteo, cached in [LauncherPrefs].
 */
object SystemStatusRepository {
    private const val ENV_TTL_MS = 30 * 60 * 1000L
    private val executor = Executors.newSingleThreadExecutor()

    data class WifiStatus(val connected: Boolean, val name: String)

    data class AqiInfo(val value: Int, val label: String, val color: Int)

    data class EnvironmentSummary(val weatherText: String?, val aqi: AqiInfo?)

    fun buildHudLine(ctx: Context): String {
        val net = networkStatus(ctx)
        val ram = freeRamMb(ctx)
        val storage = freeStorageGb()
        return "FIRE//LAUNCHER · $net\n${ram}MB RAM · $storage FREE"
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
            return when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> WifiStatus(true, "Mobile")
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> WifiStatus(true, "Connected")
                else -> WifiStatus(false, "Offline")
            }
        }

        val transportSsid = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            (caps.transportInfo as? WifiInfo)?.ssid
        } else {
            null
        }
        val wm = ctx.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val rawSsid = runCatching { wm?.connectionInfo?.ssid }.getOrNull()
        val extraInfo = runCatching { cm.activeNetworkInfo?.extraInfo }.getOrNull()
        val ssid = cleanSsid(transportSsid) ?: cleanSsid(rawSsid) ?: cleanSsid(extraInfo) ?: "Wi-Fi"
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

    fun fetchEnvironmentAsync(ctx: Context, onResult: (EnvironmentSummary) -> Unit) {
        val needWeather = LauncherPrefs.isWeatherEnabled(ctx)
        val needAqi = LauncherPrefs.isAqiEnabled(ctx)
        if (!needWeather && !needAqi) {
            onResult(EnvironmentSummary(null, null))
            return
        }

        val now = System.currentTimeMillis()
        val (cachedWeather, weatherTs) = LauncherPrefs.getCachedWeather(ctx)
        val (cachedAqiVal, aqiTs) = LauncherPrefs.getCachedAqi(ctx)

        val weatherFresh = !needWeather || (!cachedWeather.isNullOrBlank() && now - weatherTs < ENV_TTL_MS)
        val aqiFresh = !needAqi || (cachedAqiVal != null && now - aqiTs < ENV_TTL_MS)
        if (weatherFresh && aqiFresh) {
            onResult(
                EnvironmentSummary(
                    weatherText = if (needWeather) cachedWeather else null,
                    aqi = if (needAqi) cachedAqiVal?.let(::toAqiInfo) else null,
                ),
            )
            return
        }

        val appCtx = ctx.applicationContext
        executor.execute {
            val coords = runCatching { queryCoords() }.getOrNull()
            var weatherOut = if (needWeather) cachedWeather else null
            var aqiOut = if (needAqi) cachedAqiVal else null

            if (coords != null) {
                val (lat, lon) = coords
                if (needWeather && !weatherFresh) {
                    runCatching { queryOpenMeteoWeather(lat, lon) }.getOrNull()?.let { w ->
                        weatherOut = w
                        LauncherPrefs.setCachedWeather(appCtx, w, System.currentTimeMillis())
                    }
                }
                if (needAqi && !aqiFresh) {
                    runCatching { queryOpenMeteoAqi(lat, lon) }.getOrNull()?.let { a ->
                        aqiOut = a
                        LauncherPrefs.setCachedAqi(appCtx, a, System.currentTimeMillis())
                    }
                }
            }

            onResult(
                EnvironmentSummary(
                    weatherText = if (needWeather) weatherOut else null,
                    aqi = if (needAqi) aqiOut?.let(::toAqiInfo) else null,
                ),
            )
        }
    }

    private fun queryCoords(): Pair<Double, Double>? {
        val geoJson = httpGet("https://ipwho.is/") ?: return null
        val geo = JSONObject(geoJson)
        if (!geo.optBoolean("success", true)) return null
        val lat = geo.optDouble("latitude", Double.NaN)
        val lon = geo.optDouble("longitude", Double.NaN)
        if (lat.isNaN() || lon.isNaN()) return null
        return lat to lon
    }

    private fun queryOpenMeteoWeather(lat: Double, lon: Double): String? {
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

    private fun queryOpenMeteoAqi(lat: Double, lon: Double): Int? {
        val url = String.format(
            Locale.US,
            "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=%.4f&longitude=%.4f&current=us_aqi",
            lat,
            lon,
        )
        val aqiJson = httpGet(url) ?: return null
        val current = JSONObject(aqiJson).optJSONObject("current") ?: return null
        if (!current.has("us_aqi") || current.isNull("us_aqi")) return null
        return current.optDouble("us_aqi", Double.NaN).takeIf { !it.isNaN() }?.toInt()?.coerceAtLeast(0)
    }

    private fun toAqiInfo(value: Int): AqiInfo {
        val (label, color) = when {
            value <= 50 -> "GOOD" to 0xFF4ADE80.toInt()
            value <= 100 -> "MOD" to 0xFFFACC15.toInt()
            value <= 150 -> "SENSITIVE" to 0xFFFB923C.toInt()
            value <= 200 -> "UNHEALTHY" to 0xFFF87171.toInt()
            value <= 300 -> "VERY BAD" to 0xFFC084FC.toInt()
            else -> "HAZARD" to 0xFFEF4444.toInt()
        }
        return AqiInfo(value, label, color)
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
