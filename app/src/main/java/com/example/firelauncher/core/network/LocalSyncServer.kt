package com.example.firelauncher.core.network

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.util.Base64
import com.example.firelauncher.core.data.AppRepository
import com.example.firelauncher.core.data.PreferencesRepository
import com.example.firelauncher.core.data.WallpaperRepository
import com.example.firelauncher.core.model.ThemeStyle
import com.example.firelauncher.core.model.WallpaperStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

data class SyncServerStatus(
    val isRunning: Boolean = false,
    val hostAddress: String = "0.0.0.0",
    val port: Int = 0,
    val pairingPin: String = "------",
    val pairedDevicesCount: Int = 0,
)

/**
 * Lightweight local Wi-Fi HTTP/JSON server + NSD service for phone-based customization.
 * Uses built-in Java [ServerSocket] and Android [NsdManager] with zero extra dependencies.
 */
class LocalSyncServer(
    private val context: Context,
    private val appRepository: AppRepository,
    private val preferencesRepository: PreferencesRepository,
    private val wallpaperRepository: WallpaperRepository,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val random = SecureRandom()
    private val validTokens = ConcurrentHashMap.newKeySet<String>()
    private val pairingPin = "%06d".format(random.nextInt(1_000_000))

    private var serverSocket: ServerSocket? = null
    private var nsdManager: NsdManager? = null
    private var registrationListener: NsdManager.RegistrationListener? = null

    private val _status = MutableStateFlow(SyncServerStatus(pairingPin = pairingPin))
    val status: StateFlow<SyncServerStatus> = _status.asStateFlow()

    fun start() {
        if (serverSocket != null) return
        scope.launch {
            runCatching {
                val socket = ServerSocket(0)
                serverSocket = socket
                val port = socket.localPort
                val host = findLocalIpv4Address() ?: "127.0.0.1"
                _status.value = SyncServerStatus(
                    isRunning = true,
                    hostAddress = host,
                    port = port,
                    pairingPin = pairingPin,
                    pairedDevicesCount = validTokens.size,
                )
                registerNsdService(port)

                while (!socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    scope.launch { handleClient(client) }
                }
            }
        }
    }

    fun stop() {
        unregisterNsdService()
        runCatching { serverSocket?.close() }
        serverSocket = null
        _status.value = _status.value.copy(isRunning = false)
        scope.cancel()
    }

    private suspend fun handleClient(socket: Socket) {
        socket.use { client ->
            val input = BufferedInputStream(client.getInputStream())
            val output = client.getOutputStream()

            val requestLine = readLine(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val path = parts[1].substringBefore("?")

            val headers = HashMap<String, String>()
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] =
                        line.substring(colon + 1).trim()
                }
            }

            val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, MAX_BODY_BYTES) ?: 0
            val bodyBytes = if (contentLength > 0) readExactBytes(input, contentLength) else ByteArray(0)

            when {
                method == "POST" && path == "/pair" -> handlePair(bodyBytes, output)
                !isAuthorized(headers["authorization"]) -> {
                    writeJson(output, 401, JSONObject().put("error", "Unauthorized"))
                }
                method == "GET" && path == "/state" -> handleGetState(output)
                method == "POST" && path == "/preferences" -> handleUpdatePreferences(bodyBytes, output)
                method == "POST" && path == "/wallpaper" -> handleUploadWallpaper(bodyBytes, output)
                else -> writeJson(output, 404, JSONObject().put("error", "Not found"))
            }
        }
    }

    private fun handlePair(bodyBytes: ByteArray, output: OutputStream) {
        val json = runCatching { JSONObject(String(bodyBytes, Charsets.UTF_8)) }.getOrNull()
        val pin = json?.optString("pin", "")
        if (pin != pairingPin) {
            writeJson(output, 403, JSONObject().put("error", "Invalid pairing PIN"))
            return
        }
        val tokenBytes = ByteArray(24).also { random.nextBytes(it) }
        val token = tokenBytes.joinToString("") { "%02x".format(it) }
        validTokens.add(token)
        _status.value = _status.value.copy(pairedDevicesCount = validTokens.size)
        writeJson(output, 200, JSONObject().put("token", token))
    }

    private suspend fun handleGetState(output: OutputStream) {
        val prefs = preferencesRepository.preferences.first()
        val apps = appRepository.apps.value

        val appsArray = JSONArray().apply {
            apps.forEach { app ->
                put(
                    JSONObject()
                        .put("packageName", app.packageName)
                        .put("label", app.label),
                )
            }
        }
        val favsArray = JSONArray(prefs.favoritePackages)

        val payload = JSONObject()
            .put("themeStyle", prefs.themeStyle.id)
            .put("wallpaperStyle", prefs.wallpaperStyle.id)
            .put("use24HourClock", prefs.use24HourClock)
            .put("showGreeting", prefs.showGreeting)
            .put("favoritePackages", favsArray)
            .put("apps", appsArray)

        writeJson(output, 200, payload)
    }

    private suspend fun handleUpdatePreferences(bodyBytes: ByteArray, output: OutputStream) {
        val json = runCatching { JSONObject(String(bodyBytes, Charsets.UTF_8)) }.getOrNull()
        if (json == null) {
            writeJson(output, 400, JSONObject().put("error", "Invalid JSON"))
            return
        }

        if (json.has("themeStyle")) {
            preferencesRepository.setThemeStyle(ThemeStyle.fromId(json.optString("themeStyle")))
        }
        if (json.has("wallpaperStyle")) {
            preferencesRepository.setWallpaperStyle(WallpaperStyle.fromId(json.optString("wallpaperStyle")))
        }
        if (json.has("use24HourClock")) {
            preferencesRepository.setUse24HourClock(json.optBoolean("use24HourClock"))
        }
        if (json.has("showGreeting")) {
            preferencesRepository.setShowGreeting(json.optBoolean("showGreeting"))
        }
        if (json.has("favoritePackages")) {
            val arr = json.optJSONArray("favoritePackages")
            if (arr != null) {
                val favs = (0 until arr.length()).mapNotNull { idx -> arr.optString(idx).takeIf { it.isNotBlank() } }
                preferencesRepository.setFavorites(favs)
            }
        }

        writeJson(output, 200, JSONObject().put("ok", true))
    }

    private suspend fun handleUploadWallpaper(bodyBytes: ByteArray, output: OutputStream) {
        val json = runCatching { JSONObject(String(bodyBytes, Charsets.UTF_8)) }.getOrNull()
        val base64 = json?.optString("imageBase64", "")
        if (base64.isNullOrBlank()) {
            writeJson(output, 400, JSONObject().put("error", "Missing imageBase64"))
            return
        }
        val bytes = runCatching { Base64.decode(base64, Base64.DEFAULT) }.getOrNull()
        if (bytes == null || bytes.isEmpty()) {
            writeJson(output, 400, JSONObject().put("error", "Invalid base64 image"))
            return
        }
        val path = wallpaperRepository.saveCustomWallpaper(bytes)
        if (path == null) {
            writeJson(output, 500, JSONObject().put("error", "Failed to save wallpaper"))
            return
        }
        preferencesRepository.setCustomWallpaperPath(path)
        writeJson(output, 200, JSONObject().put("ok", true))
    }

    private fun isAuthorized(authHeader: String?): Boolean {
        if (authHeader == null || !authHeader.startsWith("Bearer ")) return false
        val token = authHeader.removePrefix("Bearer ").trim()
        return token in validTokens
    }

    private fun registerNsdService(port: Int) {
        val serviceInfo = NsdServiceInfo().apply {
            serviceName = "FireLauncher TV"
            serviceType = "_firelauncher._tcp."
            setPort(port)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        nsdManager = (context.getSystemService(Context.NSD_SERVICE) as? NsdManager)?.also { mgr ->
            runCatching { mgr.registerService(serviceInfo, NsdManager.PROTOCOL_DNS_SD, listener) }
        }
    }

    private fun unregisterNsdService() {
        val listener = registrationListener ?: return
        runCatching { nsdManager?.unregisterService(listener) }
        registrationListener = null
    }

    private fun findLocalIpv4Address(): String? = runCatching {
        Collections.list(NetworkInterface.getNetworkInterfaces())
            .filter { it.isUp && !it.isLoopback }
            .flatMap { Collections.list(it.inetAddresses) }
            .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
            ?.hostAddress
    }.getOrNull()

    private fun readLine(input: BufferedInputStream): String? {
        val out = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b == -1) return if (out.size() == 0) null else out.toString("UTF-8")
            if (b == '\n'.code) break
            if (b != '\r'.code) out.write(b)
        }
        return out.toString("UTF-8")
    }

    private fun readExactBytes(input: BufferedInputStream, length: Int): ByteArray {
        val buffer = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(buffer, offset, length - offset)
            if (read == -1) break
            offset += read
        }
        return if (offset == length) buffer else buffer.copyOf(offset)
    }

    private fun writeJson(output: OutputStream, statusCode: Int, json: JSONObject) {
        val body = json.toString().toByteArray(Charsets.UTF_8)
        val statusText = when (statusCode) {
            200 -> "OK"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            else -> "Error"
        }
        val header = buildString {
            append("HTTP/1.1 $statusCode $statusText\r\n")
            append("Content-Type: application/json; charset=utf-8\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.UTF_8)
        output.write(header)
        output.write(body)
        output.flush()
    }

    companion object {
        private const val MAX_BODY_BYTES = 8 * 1024 * 1024
    }
}
