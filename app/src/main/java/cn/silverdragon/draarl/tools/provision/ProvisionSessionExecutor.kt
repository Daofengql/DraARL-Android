package cn.silverdragon.draarl.tools.provision

import java.io.IOException
import javax.net.SocketFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class ProvisionStateStore(val read: () -> Box32ProvisionUiState, val write: (Box32ProvisionUiState) -> Unit)

internal class ProvisionSessionExecutor(
    private val connector: SoftApConnector,
    private val apiFactory: (SocketFactory?) -> Box32LocalApi,
    parentScope: CoroutineScope,
    private val ioDispatcher: CoroutineDispatcher,
    private val pollDelayMs: Long,
    private val stateStore: ProvisionStateStore
) {
    private val controllerJob = SupervisorJob(parentScope.coroutineContext[Job])
    private val scope = CoroutineScope(parentScope.coroutineContext + controllerJob)
    private var activeJob: Job? = null
    private var pollJob: Job? = null
    private var scanJob: Job? = null
    var activeApi: Box32LocalApi? = null
        private set
    var closed = false
        private set

    fun startQrConnect(target: Box32ProvisionTarget) {
        cancelJobs()
        connector.disconnect()
        activeApi = null
        stateStore.write(
            Box32ProvisionUiState(
                phase = ProvisionConnectionPhase.CONNECTING_AP,
                target = target,
                busy = true,
                message = "正在连接设备热点 ${target.ssid}…"
            )
        )
        activeJob = scope.launch {
            val result = connector.connect(target) { scope.launch { onApLost() } }
            if (closed) return@launch
            when (result) {
                is SoftApConnectResult.Connected -> loadDevice(result.socketFactory, target)

                is SoftApConnectResult.ManualRequired -> stateStore.write(
                    stateStore.read().copy(
                        phase = ProvisionConnectionPhase.MANUAL_JOIN_REQUIRED,
                        busy = false,
                        message = result.reason,
                        error = ""
                    )
                )

                is SoftApConnectResult.Failed -> stateStore.write(
                    stateStore.read().copy(
                        phase = ProvisionConnectionPhase.ERROR,
                        busy = false,
                        message = "",
                        error = result.reason
                    )
                )
            }
        }
    }

    fun startDirectConnect() {
        cancelJobs()
        val target = stateStore.read().target
        stateStore.write(
            stateStore.read().copy(
                phase = ProvisionConnectionPhase.LOADING_DEVICE,
                busy = true,
                message = "正在读取 Box32 状态…",
                error = ""
            )
        )
        activeJob = scope.launch {
            val socketFactory = withContext(ioDispatcher) { connector.currentWifiSocketFactory() }
            if (!closed) loadDevice(socketFactory, target)
        }
    }

    fun runScan() {
        val api = activeApi
        if (api == null || closed || stateStore.read().scanningWifi) return
        scanJob?.cancel()
        stateStore.write(stateStore.read().copy(scanningWifi = true, error = ""))
        scanJob = scope.launch {
            runCatching { withContext(ioDispatcher) { api.scanNetworks() } }
                .onSuccess { networks ->
                    if (!closed) {
                        val hint = if (networks.isEmpty()) {
                            "未扫描到附近 2.4 GHz Wi-Fi，可手动输入"
                        } else {
                            "已扫描到 ${networks.size} 个网络"
                        }
                        stateStore.write(
                            stateStore.read().copy(scannedNetworks = networks, scanningWifi = false, message = hint)
                        )
                    }
                }
                .onFailure { failure ->
                    if (failure is CancellationException) throw failure
                    if (!closed) {
                        stateStore.write(
                            stateStore.read().copy(scanningWifi = false, error = failure.toProvisionError())
                        )
                    }
                }
        }
    }

    fun runMutation(
        block: (Box32LocalApi) -> Box32DeviceStatus,
        onSuccess: (Box32LocalApi, Box32DeviceStatus) -> Unit,
        clearPendingOnFailure: Boolean = false
    ) {
        val api = activeApi
        if (api == null || closed || stateStore.read().busy) return
        stateStore.write(stateStore.read().copy(busy = true, error = ""))
        activeJob = scope.launch {
            runCatching { withContext(ioDispatcher) { block(api) } }
                .onSuccess { status ->
                    if (!closed) {
                        stateStore.write(stateStore.read().copy(busy = false))
                        onSuccess(api, status)
                    }
                }
                .onFailure { failure ->
                    if (failure is CancellationException) throw failure
                    if (!closed) {
                        val current = stateStore.read()
                        stateStore.write(
                            current.copy(
                                busy = false,
                                error = failure.toProvisionError(),
                                pendingConnectSsid = if (clearPendingOnFailure) "" else current.pendingConnectSsid
                            )
                        )
                    }
                }
        }
    }

    fun startPolling(api: Box32LocalApi, targetSsid: String) {
        pollJob?.cancel()
        pollJob = scope.launch {
            var remaining = MAX_POLL_ATTEMPTS
            var done = false
            while (remaining > 0 && !done) {
                if (closed || activeApi !== api) break
                delay(pollDelayMs)
                remaining--
                done = pollOnce(api, targetSsid)
            }
        }
    }

    fun disconnect(resetUi: Boolean = true) {
        cancelJobs()
        connector.disconnect()
        activeApi = null
        if (resetUi) stateStore.write(Box32ProvisionUiState())
    }

    fun close() {
        if (closed) return
        closed = true
        disconnect(resetUi = false)
        scope.cancel()
    }

    private suspend fun loadDevice(socketFactory: SocketFactory?, target: Box32ProvisionTarget?) {
        val api = apiFactory(socketFactory)
        stateStore.write(
            stateStore.read().copy(
                phase = ProvisionConnectionPhase.LOADING_DEVICE,
                busy = true,
                message = "已连上热点，正在读取 Box32 状态…",
                error = ""
            )
        )
        runCatching { withContext(ioDispatcher) { api.fetchStatus() } }
            .onSuccess { status ->
                if (!closed) {
                    activeApi = api
                    stateStore.write(
                        stateStore.read().copy(
                            phase = ProvisionConnectionPhase.CONNECTED,
                            target = target,
                            device = status,
                            busy = false,
                            message = "已连接 ${status.model.ifBlank { "Box32" }}，请选择或输入要接入的 Wi-Fi",
                            error = ""
                        )
                    )
                    if (status.wifiEnabled) runScan()
                }
            }
            .onFailure { failure ->
                if (failure is CancellationException) throw failure
                if (!closed) {
                    activeApi = null
                    val fallback = if (target != null) {
                        ProvisionConnectionPhase.MANUAL_JOIN_REQUIRED
                    } else {
                        ProvisionConnectionPhase.ERROR
                    }
                    stateStore.write(
                        stateStore.read().copy(
                            phase = fallback,
                            busy = false,
                            message = "",
                            error = failure.toProvisionError()
                        )
                    )
                }
            }
    }

    private suspend fun pollOnce(api: Box32LocalApi, targetSsid: String): Boolean {
        val status = runCatching { withContext(ioDispatcher) { api.fetchStatus() } }.getOrNull()
        if (closed || activeApi !== api) return true
        val current = stateStore.read()
        return when {
            status == null -> {
                if (current.pendingConnectSsid == targetSsid) {
                    stateStore.write(
                        current.copy(
                            message = "配网已下发到设备，Box32 配网热点已关闭（通常表示已连上 $targetSsid）"
                        )
                    )
                }
                true
            }

            status.wifiConnected && status.wifiSsid == targetSsid -> {
                val ipPart = status.ip.takeIf(String::isNotBlank)?.let { "（IP $it）" }.orEmpty()
                stateStore.write(
                    current.copy(
                        device = status,
                        message = "Box32 已连上 $targetSsid$ipPart，配网热点稍后自动关闭。",
                        pendingConnectSsid = ""
                    )
                )
                true
            }

            else -> {
                stateStore.write(current.copy(device = status))
                false
            }
        }
    }

    private fun onApLost() {
        if (closed) return
        val current = stateStore.read()
        pollJob?.cancel()
        scanJob?.cancel()
        activeApi = null
        stateStore.write(buildApLostState(current, current.pendingConnectSsid, current.device?.wifiConnected == true))
    }

    private fun cancelJobs() {
        activeJob?.cancel()
        activeJob = null
        pollJob?.cancel()
        pollJob = null
        scanJob?.cancel()
        scanJob = null
    }

    private companion object {
        const val MAX_POLL_ATTEMPTS = 6
    }
}

private fun buildApLostState(
    previous: Box32ProvisionUiState,
    pendingSsid: String,
    alreadyConnected: Boolean
): Box32ProvisionUiState = when {
    pendingSsid.isNotBlank() -> Box32ProvisionUiState(
        phase = ProvisionConnectionPhase.IDLE,
        message = "Box32 热点已关闭，设备通常已连上 $pendingSsid。如需绑定请扫描或输入屏幕上的绑定码。"
    )

    alreadyConnected -> Box32ProvisionUiState(
        phase = ProvisionConnectionPhase.IDLE,
        message = "Box32 配网热点已关闭，网络已恢复正常。"
    )

    else -> previous.copy(
        phase = ProvisionConnectionPhase.IDLE,
        device = null,
        scannedNetworks = emptyList(),
        busy = false,
        scanningWifi = false,
        error = "与 Box32 配网热点的连接已断开"
    )
}

internal fun Throwable.toProvisionError(): String = when (this) {
    is Box32ApiException -> message ?: "Box32 接口请求失败"
    is IOException -> "无法访问 Box32（192.168.4.1），请确认已连上设备配网热点"
    else -> message ?: "配网操作失败，请稍后重试"
}
