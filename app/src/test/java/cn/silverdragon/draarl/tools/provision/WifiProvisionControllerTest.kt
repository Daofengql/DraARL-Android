package cn.silverdragon.draarl.tools.provision

import cn.silverdragon.draarl.data.QrPayload
import java.util.concurrent.Executors
import javax.net.SocketFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WifiProvisionControllerTest {
    @Test
    fun startFromQrConnectsLoadsStatusAndScansNetworks() = runBlocking {
        val connector = FakeSoftApConnector(SoftApConnectResult.Connected(SocketFactory.getDefault()))
        val api = FakeBox32Api(
            statusProvider = {
                Box32DeviceStatus(
                    model = "Box32-ANA-E",
                    version = "1.0.0",
                    setupActive = true,
                    setupSsid = "DraARL-Box32-1234",
                    wifiEnabled = true
                )
            },
            scanProvider = { listOf(Box32ScanNetwork("PhoneHotspot", -48, true)) }
        )
        val fixture = createFixture(this, connector, api)
        try {
            fixture.controller.startFromQr(QrPayload.WifiProvision("DraARL-Box32-1234", "88888888"))
            awaitCondition {
                fixture.controller.uiState.phase == ProvisionConnectionPhase.CONNECTED &&
                    fixture.controller.uiState.scannedNetworks.size == 1
            }

            assertEquals("Box32-ANA-E", fixture.controller.uiState.device?.model)
            assertEquals("PhoneHotspot", fixture.controller.uiState.scannedNetworks.first().ssid)
            assertEquals(1, api.scanCalls)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun manualFallbackShowsTargetHintWithoutFailure() = runBlocking {
        val connector = FakeSoftApConnector(SoftApConnectResult.ManualRequired("请手动连接热点"))
        val fixture = createFixture(this, connector, FakeBox32Api())
        try {
            fixture.controller.startFromQr(QrPayload.WifiProvision("DraARL-Box32-ABCD", "88888888"))
            awaitCondition { fixture.controller.uiState.phase == ProvisionConnectionPhase.MANUAL_JOIN_REQUIRED }

            assertEquals("DraARL-Box32-ABCD", fixture.controller.uiState.target?.ssid)
            assertEquals("", fixture.controller.uiState.error)
            assertFalse(fixture.controller.uiState.busy)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun saveAndConnectWifiPollsUntilConnectedAndHandlesApCloseGracefully() = runBlocking {
        val connector = FakeSoftApConnector(SoftApConnectResult.Connected(SocketFactory.getDefault()))
        var connected = false
        val api = FakeBox32Api(
            statusProvider = {
                Box32DeviceStatus(
                    model = "Box32-ANA-E",
                    wifiEnabled = true,
                    wifiConnected = connected,
                    wifiSsid = if (connected) "Field5GOff" else "",
                    ip = if (connected) "192.168.43.18" else "",
                    profiles = listOf(Box32WifiProfile("Field5GOff", connected))
                )
            },
            onConnectProfile = { connected = true }
        )
        val fixture = createFixture(this, connector, api)
        try {
            fixture.controller.startFromQr(QrPayload.WifiProvision("DraARL-Box32-1234", "88888888"))
            awaitCondition { fixture.controller.uiState.phase == ProvisionConnectionPhase.CONNECTED }

            fixture.controller.saveAndConnectWifi("Field5GOff", "12345678")
            awaitCondition { fixture.controller.uiState.device?.wifiConnected == true }
            assertEquals("192.168.43.18", fixture.controller.uiState.device?.ip)

            connector.triggerDisconnect()
            awaitCondition { fixture.controller.uiState.phase == ProvisionConnectionPhase.IDLE }
            assertEquals("", fixture.controller.uiState.error)
            assertTrue(fixture.controller.uiState.message.isNotBlank())
        } finally {
            fixture.close()
        }
    }

    @Test
    fun rejectsShortWifiPasswordBeforeCallingDeviceApi() = runBlocking {
        val connector = FakeSoftApConnector(SoftApConnectResult.Connected(SocketFactory.getDefault()))
        val api = FakeBox32Api()
        val fixture = createFixture(this, connector, api)
        try {
            fixture.controller.startFromQr(QrPayload.WifiProvision("DraARL-Box32-1234", "88888888"))
            awaitCondition { fixture.controller.uiState.phase == ProvisionConnectionPhase.CONNECTED }

            fixture.controller.saveAndConnectWifi("MyWifi", "1234")
            assertNotNull(fixture.controller.uiState.error.takeIf(String::isNotBlank))
            assertEquals(0, api.addCalls)
        } finally {
            fixture.close()
        }
    }

    private fun createFixture(
        scope: CoroutineScope,
        connector: FakeSoftApConnector,
        api: FakeBox32Api
    ): ProvisionFixture {
        val dispatcher = Executors.newFixedThreadPool(2).asCoroutineDispatcher()
        return ProvisionFixture(
            controller = WifiProvisionController(
                connector = connector,
                apiFactory = { api },
                parentScope = scope,
                ioDispatcher = dispatcher,
                pollDelayMs = 10L
            ),
            dispatcher = dispatcher
        )
    }

    private suspend fun awaitCondition(condition: () -> Boolean) {
        withTimeout(2_000) {
            while (!condition()) yield()
        }
    }
}

private data class ProvisionFixture(
    val controller: WifiProvisionController,
    val dispatcher: ExecutorCoroutineDispatcher
) {
    fun close() {
        controller.close()
        dispatcher.close()
    }
}

private class FakeSoftApConnector(private val result: SoftApConnectResult) : SoftApConnector {
    private var disconnectCallback: (() -> Unit)? = null

    override suspend fun connect(target: Box32ProvisionTarget, onDisconnected: () -> Unit): SoftApConnectResult {
        disconnectCallback = onDisconnected
        return result
    }

    override fun currentWifiSocketFactory(): SocketFactory = SocketFactory.getDefault()

    override fun disconnect() {
        disconnectCallback = null
    }

    fun triggerDisconnect() {
        disconnectCallback?.invoke()
    }
}

private class FakeBox32Api(
    private val statusProvider: () -> Box32DeviceStatus = { Box32DeviceStatus(model = "Box32-ANA-E") },
    private val scanProvider: () -> List<Box32ScanNetwork> = { emptyList() },
    private val onConnectProfile: (Int) -> Unit = {}
) : Box32LocalApi {
    var scanCalls = 0
    var addCalls = 0

    override fun fetchStatus(): Box32DeviceStatus = statusProvider()

    override fun scanNetworks(): List<Box32ScanNetwork> {
        scanCalls++
        return scanProvider()
    }

    override fun addWifiProfile(ssid: String, password: String): Box32DeviceStatus {
        addCalls++
        return statusProvider()
    }

    override fun connectWifiProfile(index: Int): Box32DeviceStatus {
        onConnectProfile(index)
        return statusProvider()
    }

    override fun deleteWifiProfile(index: Int): Box32DeviceStatus = statusProvider()

    override fun updateConfig(
        wifiEnabled: Boolean?,
        cellularEnabled: Boolean?,
        apiUrl: String?,
        apn: String?
    ): Box32DeviceStatus = statusProvider()

    override fun stopSetupAp(): Box32DeviceStatus = statusProvider()
}
