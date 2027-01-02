package cn.silverdragon.draarl.tools.provision

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import androidx.annotation.RequiresApi
import java.util.concurrent.atomic.AtomicBoolean
import javax.net.SocketFactory
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

sealed interface SoftApConnectResult {
    data class Connected(val socketFactory: SocketFactory) : SoftApConnectResult

    data class ManualRequired(val reason: String) : SoftApConnectResult

    data class Failed(val reason: String) : SoftApConnectResult
}

interface SoftApConnector {
    suspend fun connect(target: Box32ProvisionTarget, onDisconnected: () -> Unit): SoftApConnectResult

    fun currentWifiSocketFactory(): SocketFactory?

    fun disconnect()
}

class AndroidSoftApConnector(context: Context) : SoftApConnector {
    private val connectivityManager =
        context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val lock = Any()
    private var activeCallback: ConnectivityManager.NetworkCallback? = null

    override suspend fun connect(target: Box32ProvisionTarget, onDisconnected: () -> Unit): SoftApConnectResult {
        disconnect()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            connectWithNetworkSpecifier(target, onDisconnected)
        } else {
            SoftApConnectResult.ManualRequired("当前系统版本请先在系统 Wi-Fi 中连接该热点，再点击“直接读取设备”")
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun connectWithNetworkSpecifier(
        target: Box32ProvisionTarget,
        onDisconnected: () -> Unit
    ): SoftApConnectResult = suspendCancellableCoroutine { continuation ->
        val settled = AtomicBoolean(false)
        val specifier = WifiNetworkSpecifier.Builder()
            .setSsid(target.ssid)
            .apply {
                if (target.password.isNotEmpty() && !target.security.equals("nopass", ignoreCase = true)) {
                    setWpa2Passphrase(target.password)
                }
            }
            .build()
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .setNetworkSpecifier(specifier)
            .build()

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (settled.compareAndSet(false, true) && continuation.isActive) {
                    continuation.resume(SoftApConnectResult.Connected(network.socketFactory))
                }
            }

            override fun onUnavailable() {
                clearIfCurrent(this)
                if (settled.compareAndSet(false, true) && continuation.isActive) {
                    continuation.resume(
                        SoftApConnectResult.Failed("未连接到 ${target.ssid}，请确认设备已开启配网热点并在系统弹窗中允许连接")
                    )
                }
            }

            override fun onLost(network: Network) {
                clearIfCurrent(this)
                if (settled.get()) onDisconnected()
            }
        }

        synchronized(lock) { activeCallback = callback }
        continuation.invokeOnCancellation { unregisterCallback(callback) }
        try {
            connectivityManager.requestNetwork(request, callback, CONNECT_TIMEOUT_MS)
        } catch (error: SecurityException) {
            unregisterCallback(callback)
            if (settled.compareAndSet(false, true) && continuation.isActive) {
                continuation.resume(
                    SoftApConnectResult.ManualRequired("系统限制了自动连接热点（${error.message.orEmpty()}），请手动连接后读取设备")
                )
            }
        } catch (error: IllegalArgumentException) {
            unregisterCallback(callback)
            if (settled.compareAndSet(false, true) && continuation.isActive) {
                continuation.resume(SoftApConnectResult.Failed("热点参数无效：${error.message.orEmpty()}"))
            }
        }
    }

    override fun currentWifiSocketFactory(): SocketFactory? {
        val active = connectivityManager.activeNetwork
        if (active != null && hasWifiTransport(active)) return active.socketFactory
        @Suppress("DEPRECATION")
        val fallback = connectivityManager.allNetworks.firstOrNull(::hasWifiTransport)
        return fallback?.socketFactory
    }

    override fun disconnect() {
        val callback = synchronized(lock) {
            val current = activeCallback
            activeCallback = null
            current
        }
        if (callback != null) {
            runCatching { connectivityManager.unregisterNetworkCallback(callback) }
        }
    }

    private fun hasWifiTransport(network: Network): Boolean {
        val caps = connectivityManager.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    private fun clearIfCurrent(callback: ConnectivityManager.NetworkCallback) {
        synchronized(lock) {
            if (activeCallback === callback) activeCallback = null
        }
    }

    private fun unregisterCallback(callback: ConnectivityManager.NetworkCallback) {
        clearIfCurrent(callback)
        runCatching { connectivityManager.unregisterNetworkCallback(callback) }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 30_000
    }
}
