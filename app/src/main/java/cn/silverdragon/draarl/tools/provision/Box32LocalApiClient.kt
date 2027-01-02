package cn.silverdragon.draarl.tools.provision

import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

class Box32ApiException(message: String, cause: Throwable? = null) : IOException(message, cause)

interface Box32LocalApi {
    fun fetchStatus(): Box32DeviceStatus

    fun scanNetworks(): List<Box32ScanNetwork>

    fun addWifiProfile(ssid: String, password: String): Box32DeviceStatus

    fun connectWifiProfile(index: Int): Box32DeviceStatus

    fun deleteWifiProfile(index: Int): Box32DeviceStatus

    fun updateConfig(
        wifiEnabled: Boolean? = null,
        cellularEnabled: Boolean? = null,
        apiUrl: String? = null,
        apn: String? = null
    ): Box32DeviceStatus

    fun stopSetupAp(): Box32DeviceStatus
}

class Box32LocalApiClient(private val baseUrl: String = DEFAULT_BASE_URL, socketFactory: SocketFactory? = null) :
    Box32LocalApi {
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .apply { if (socketFactory != null) socketFactory(socketFactory) }
        .build()

    override fun fetchStatus(): Box32DeviceStatus =
        parseBox32Status(executeEnvelope("GET", "/api/status", null).requireDataObject())

    override fun scanNetworks(): List<Box32ScanNetwork> =
        parseBox32ScanList(executeEnvelope("GET", "/api/scan", null).optJSONArray("data"))

    override fun addWifiProfile(ssid: String, password: String): Box32DeviceStatus {
        val body = JSONObject().put("ssid", ssid).put("password", password)
        return parseBox32Status(executeEnvelope("POST", "/api/profiles", body).requireDataObject())
    }

    override fun connectWifiProfile(index: Int): Box32DeviceStatus =
        parseBox32Status(executeEnvelope("POST", "/api/profiles/$index/connect", JSONObject()).requireDataObject())

    override fun deleteWifiProfile(index: Int): Box32DeviceStatus =
        parseBox32Status(executeEnvelope("DELETE", "/api/profiles/$index", null).requireDataObject())

    override fun updateConfig(
        wifiEnabled: Boolean?,
        cellularEnabled: Boolean?,
        apiUrl: String?,
        apn: String?
    ): Box32DeviceStatus {
        val body = JSONObject()
        wifiEnabled?.let { body.put("wifi_enabled", it) }
        cellularEnabled?.let { body.put("cellular_enabled", it) }
        apiUrl?.let { body.put("api_url", it) }
        apn?.let { body.put("apn", it) }
        return parseBox32Status(executeEnvelope("POST", "/api/config", body).requireDataObject())
    }

    override fun stopSetupAp(): Box32DeviceStatus =
        parseBox32Status(executeEnvelope("POST", "/api/setup/stop", JSONObject()).requireDataObject())

    private fun executeEnvelope(method: String, path: String, payload: JSONObject?): JSONObject {
        val request = buildBox32Request(baseUrl, method, path, payload)
        val responseOutcome = try {
            client.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                val root = parseEnvelopeJson(raw)
                val ok = root?.optBoolean("ok", response.isSuccessful) ?: response.isSuccessful
                if (!response.isSuccessful || !ok) {
                    val serverError = root?.optString("error").orEmpty()
                        .ifBlank { "设备返回错误（HTTP ${response.code}）" }
                    Result.failure(Box32ApiException(serverError))
                } else if (root == null) {
                    Result.failure(Box32ApiException("无法解析设备响应"))
                } else {
                    Result.success(root)
                }
            }
        } catch (error: IOException) {
            Result.failure(Box32ApiException("无法连接 Box32 设备（192.168.4.1）", error))
        }
        return responseOutcome.getOrThrow()
    }

    companion object {
        const val DEFAULT_HOST_IP = "192.168.4.1"
        const val DEFAULT_BASE_URL = "http://192.168.4.1"
        private const val CONNECT_TIMEOUT_SECONDS = 8L
        private const val READ_TIMEOUT_SECONDS = 12L
        private const val WRITE_TIMEOUT_SECONDS = 8L
        internal val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}

private fun JSONObject.requireDataObject(): JSONObject = optJSONObject("data") ?: throw Box32ApiException("设备返回数据不完整")

private fun buildBox32Request(baseUrl: String, method: String, path: String, payload: JSONObject?): Request {
    val url = baseUrl.trimEnd('/') + path
    val builder = Request.Builder().url(url).header("Cache-Control", "no-store")
    val body = payload?.toString()?.toRequestBody(Box32LocalApiClient.JSON_MEDIA_TYPE)
    when (method) {
        "GET" -> builder.get()
        "DELETE" -> builder.delete()
        else -> builder.method(method, body ?: "{}".toRequestBody(Box32LocalApiClient.JSON_MEDIA_TYPE))
    }
    return builder.build()
}

private fun parseEnvelopeJson(raw: String): JSONObject? = try {
    if (raw.isBlank()) null else JSONObject(raw)
} catch (_: JSONException) {
    null
}

private fun parseBox32Status(data: JSONObject): Box32DeviceStatus {
    val setup = data.optJSONObject("setup") ?: JSONObject()
    val config = data.optJSONObject("config") ?: JSONObject()
    val server = data.optJSONObject("server") ?: JSONObject()
    val cellular = data.optJSONObject("cellular") ?: JSONObject()
    val setupIp = setup.optString("ip", Box32LocalApiClient.DEFAULT_HOST_IP)
        .ifBlank { Box32LocalApiClient.DEFAULT_HOST_IP }
    return Box32DeviceStatus(
        model = data.optString("model"),
        version = data.optString("version"),
        mac = data.optString("mac"),
        wifiConnected = data.optBoolean("wifi_connected", false),
        wifiSsid = data.optString("wifi_ssid"),
        wifiRssi = data.optInt("wifi_rssi", DEFAULT_WIFI_RSSI),
        link = data.optString("link", "none"),
        ip = data.optString("ip"),
        networkMode = data.optString("network_mode", "wifi"),
        restarting = data.optBoolean("restarting", false),
        setupActive = setup.optBoolean("active", false),
        setupSsid = setup.optString("ssid"),
        setupIp = setupIp,
        profiles = parseBox32Profiles(data.optJSONArray("profiles")),
        wifiEnabled = config.optBoolean("wifi_enabled", true),
        cellularEnabled = config.optBoolean("cellular_enabled", false),
        apiUrl = config.optString("api_url"),
        apn = config.optString("apn", "auto"),
        serverOnline = server.optBoolean("online", false),
        serverBound = server.optBoolean("bound", false),
        bindingCode = server.optString("binding_code"),
        callsign = server.optString("callsign"),
        nodeSsid = server.optInt("node_ssid", 0),
        cellularState = cellular.optString("state"),
        cellularOperator = cellular.optString("operator"),
        cellularRssi = cellular.optInt("rssi", -1)
    )
}

private fun parseBox32Profiles(array: JSONArray?): List<Box32WifiProfile> {
    if (array == null) return emptyList()
    return (0 until array.length()).mapNotNull { index ->
        val item = array.optJSONObject(index)
        val ssid = item?.optString("ssid").orEmpty()
        if (item == null || ssid.isBlank()) {
            null
        } else {
            val rssi = if (item.has("rssi")) item.optInt("rssi") else null
            Box32WifiProfile(ssid = ssid, connected = item.optBoolean("connected", false), rssi = rssi)
        }
    }
}

private fun parseBox32ScanList(array: JSONArray?): List<Box32ScanNetwork> {
    if (array == null) return emptyList()
    return (0 until array.length()).mapNotNull { index ->
        val item = array.optJSONObject(index)
        val ssid = item?.optString("ssid").orEmpty()
        if (item == null || ssid.isBlank()) {
            null
        } else {
            Box32ScanNetwork(
                ssid = ssid,
                rssi = item.optInt("rssi", DEFAULT_WIFI_RSSI),
                secure = item.optBoolean("secure", true)
            )
        }
    }
}
