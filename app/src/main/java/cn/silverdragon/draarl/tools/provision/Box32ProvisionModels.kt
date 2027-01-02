package cn.silverdragon.draarl.tools.provision

import java.nio.charset.StandardCharsets

private const val MAX_WIFI_SSID_BYTES = 32
private const val MIN_WIFI_PASSWORD_BYTES = 8
private const val MAX_WIFI_PASSWORD_BYTES = 63
private const val MAX_API_URL_BYTES = 180
private const val MAX_APN_BYTES = 63
internal const val DEFAULT_WIFI_RSSI = -127
private val APN_PATTERN = Regex("^[A-Za-z0-9.-]*$")

enum class ProvisionConnectionPhase {
    IDLE,
    CONNECTING_AP,
    LOADING_DEVICE,
    CONNECTED,
    MANUAL_JOIN_REQUIRED,
    ERROR
}

data class Box32ProvisionTarget(val ssid: String, val password: String, val security: String)

data class Box32WifiProfile(val ssid: String, val connected: Boolean, val rssi: Int? = null)

data class Box32ScanNetwork(val ssid: String, val rssi: Int, val secure: Boolean)

data class Box32DeviceStatus(
    val model: String = "",
    val version: String = "",
    val mac: String = "",
    val wifiConnected: Boolean = false,
    val wifiSsid: String = "",
    val wifiRssi: Int = DEFAULT_WIFI_RSSI,
    val link: String = "none",
    val ip: String = "",
    val networkMode: String = "wifi",
    val restarting: Boolean = false,
    val setupActive: Boolean = false,
    val setupSsid: String = "",
    val setupIp: String = "192.168.4.1",
    val profiles: List<Box32WifiProfile> = emptyList(),
    val wifiEnabled: Boolean = true,
    val cellularEnabled: Boolean = false,
    val apiUrl: String = "",
    val apn: String = "auto",
    val serverOnline: Boolean = false,
    val serverBound: Boolean = false,
    val bindingCode: String = "",
    val callsign: String = "",
    val nodeSsid: Int = 0,
    val cellularState: String = "",
    val cellularOperator: String = "",
    val cellularRssi: Int = -1
)

data class Box32ProvisionUiState(
    val phase: ProvisionConnectionPhase = ProvisionConnectionPhase.IDLE,
    val target: Box32ProvisionTarget? = null,
    val device: Box32DeviceStatus? = null,
    val scannedNetworks: List<Box32ScanNetwork> = emptyList(),
    val busy: Boolean = false,
    val scanningWifi: Boolean = false,
    val message: String = "",
    val error: String = "",
    val pendingConnectSsid: String = ""
)

internal fun validateWifiCredentials(ssid: String, password: String): String? {
    val ssidBytes = ssid.toByteArray(StandardCharsets.UTF_8).size
    val passwordBytes = password.toByteArray(StandardCharsets.UTF_8).size
    return when {
        ssidBytes !in 1..MAX_WIFI_SSID_BYTES -> "Wi-Fi 名称长度需在 1 到 32 字节之间"

        passwordBytes in 1 until MIN_WIFI_PASSWORD_BYTES || passwordBytes > MAX_WIFI_PASSWORD_BYTES ->
            "Wi-Fi 密码需为 8 到 63 字节，开放网络可留空"

        else -> null
    }
}

internal fun validateAdvancedNetworkSettings(apiUrl: String, apn: String): String? {
    val trimmedUrl = apiUrl.trim()
    val trimmedApn = apn.trim()
    val urlBytes = trimmedUrl.toByteArray(StandardCharsets.UTF_8).size
    val apnBytes = trimmedApn.toByteArray(StandardCharsets.UTF_8).size
    val validScheme = trimmedUrl.startsWith("http://", ignoreCase = true) ||
        trimmedUrl.startsWith("https://", ignoreCase = true)
    return when {
        trimmedUrl.isEmpty() || !validScheme || urlBytes > MAX_API_URL_BYTES ->
            "服务器地址需以 http:// 或 https:// 开头，且不超过 180 字节"

        apnBytes > MAX_APN_BYTES || !APN_PATTERN.matches(trimmedApn) ->
            "APN 仅支持字母、数字、点和连字符，且不超过 63 字节"

        else -> null
    }
}
