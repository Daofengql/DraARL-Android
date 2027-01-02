package cn.silverdragon.draarl.tools.provision

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import cn.silverdragon.draarl.data.QrPayload
import javax.net.SocketFactory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope

class WifiProvisionController internal constructor(
    connector: SoftApConnector,
    apiFactory: (SocketFactory?) -> Box32LocalApi,
    parentScope: CoroutineScope,
    ioDispatcher: CoroutineDispatcher,
    pollDelayMs: Long = POLL_INTERVAL_MS
) {
    constructor(
        context: Context,
        parentScope: CoroutineScope,
        ioDispatcher: CoroutineDispatcher
    ) : this(
        connector = AndroidSoftApConnector(context.applicationContext),
        apiFactory = { factory -> Box32LocalApiClient(socketFactory = factory) },
        parentScope = parentScope,
        ioDispatcher = ioDispatcher
    )

    var uiState by mutableStateOf(Box32ProvisionUiState())
        private set

    private val executor = ProvisionSessionExecutor(
        connector = connector,
        apiFactory = apiFactory,
        parentScope = parentScope,
        ioDispatcher = ioDispatcher,
        pollDelayMs = pollDelayMs,
        stateStore = ProvisionStateStore(read = { uiState }, write = { uiState = it })
    )

    fun startFromQr(payload: QrPayload.WifiProvision) {
        if (executor.closed) return
        executor.startQrConnect(Box32ProvisionTarget(payload.ssid, payload.password, payload.security))
    }

    fun connectDirect() {
        if (executor.closed) return
        executor.startDirectConnect()
    }

    fun refreshStatus() {
        executor.runMutation(
            block = { it.fetchStatus() },
            onSuccess = { _, status ->
                uiState = uiState.copy(phase = ProvisionConnectionPhase.CONNECTED, device = status, error = "")
            }
        )
    }

    fun scanNearbyWifi() = executor.runScan()

    fun saveAndConnectWifi(ssid: String, password: String) {
        val normalizedSsid = ssid.trim()
        val validationError = validateWifiCredentials(normalizedSsid, password)
        if (validationError != null) {
            uiState = uiState.copy(error = validationError)
            return
        }
        uiState = uiState.copy(
            message = "正在保存并连接 $normalizedSsid…",
            pendingConnectSsid = normalizedSsid
        )
        executor.runMutation(
            block = { api -> submitWifiProfileAndConnect(api, normalizedSsid, password) },
            onSuccess = { api, status ->
                val notice = savedWifiNotice(normalizedSsid, status.restarting)
                uiState = uiState.copy(device = status, message = notice, error = "")
                if (!status.restarting) executor.startPolling(api, normalizedSsid)
            },
            clearPendingOnFailure = true
        )
    }

    fun connectSavedProfile(ssid: String) {
        val current = uiState.device
        val index = current?.profiles?.indexOfFirst { it.ssid == ssid } ?: -1
        if (current == null || index < 0) return
        uiState = uiState.copy(message = "正在连接 $ssid…", pendingConnectSsid = ssid)
        executor.runMutation(
            block = { api ->
                if (!current.wifiEnabled) api.updateConfig(wifiEnabled = true) else api.connectWifiProfile(index)
            },
            onSuccess = { api, status ->
                uiState = uiState.copy(device = status, message = "已请求连接 $ssid，正在等待联网…", error = "")
                if (!status.restarting) executor.startPolling(api, ssid)
            },
            clearPendingOnFailure = true
        )
    }

    fun deleteSavedProfile(ssid: String) {
        val index = uiState.device?.profiles?.indexOfFirst { it.ssid == ssid } ?: -1
        if (index < 0) return
        executor.runMutation(
            block = { api -> api.deleteWifiProfile(index) },
            onSuccess = { _, status ->
                uiState = uiState.copy(device = status, message = "已删除网络 $ssid", error = "")
            }
        )
    }

    fun saveAdvancedSettings(wifiEnabled: Boolean, cellularEnabled: Boolean, apiUrl: String, apn: String) {
        val validationError = validateAdvancedNetworkSettings(apiUrl, apn)
        if (validationError != null) {
            uiState = uiState.copy(error = validationError)
            return
        }
        val current = uiState.device
        val patch = AdvancedNetworkPatch(wifiEnabled, cellularEnabled, apiUrl, apn)
        executor.runMutation(
            block = { api -> applyAdvancedPatch(api, current, patch) },
            onSuccess = { _, status ->
                val notice = if (status.restarting) "网络模式已保存，Box32 正在重启生效。" else "高级网络参数已保存。"
                uiState = uiState.copy(device = status, message = notice, error = "")
            }
        )
    }

    fun clearFeedback() {
        uiState = uiState.copy(error = "", message = "")
    }

    fun disconnect() = executor.disconnect()

    fun close() = executor.close()

    private companion object {
        const val POLL_INTERVAL_MS = 2_000L
    }
}

private fun submitWifiProfileAndConnect(api: Box32LocalApi, ssid: String, password: String): Box32DeviceStatus {
    var status = api.addWifiProfile(ssid, password)
    if (!status.wifiEnabled) status = api.updateConfig(wifiEnabled = true)
    val index = status.profiles.indexOfFirst { it.ssid == ssid }
    if (!status.restarting && index >= 0) status = api.connectWifiProfile(index)
    return status
}

private data class AdvancedNetworkPatch(
    val wifiEnabled: Boolean,
    val cellularEnabled: Boolean,
    val apiUrl: String,
    val apn: String
)

private fun applyAdvancedPatch(
    api: Box32LocalApi,
    current: Box32DeviceStatus?,
    patch: AdvancedNetworkPatch
): Box32DeviceStatus {
    val normalizedUrl = patch.apiUrl.trim()
    val normalizedApn = patch.apn.trim().ifEmpty { "auto" }
    return api.updateConfig(
        wifiEnabled = patch.wifiEnabled.takeIf { current == null || current.wifiEnabled != it },
        cellularEnabled = patch.cellularEnabled.takeIf { current == null || current.cellularEnabled != it },
        apiUrl = normalizedUrl.takeIf { current == null || current.apiUrl != it },
        apn = normalizedApn.takeIf { current == null || current.apn != it }
    )
}

private fun savedWifiNotice(ssid: String, restarting: Boolean): String = if (restarting) {
    "已保存 $ssid 并切换为 Wi-Fi 模式，设备正在重启连接。"
} else {
    "已保存 $ssid，正在等待设备联网（成功后约 10 秒关闭热点）。"
}
