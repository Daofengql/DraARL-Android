package cn.silverdragon.draarl.tools.provision

import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class Box32LocalApiClientTest {
    private lateinit var server: MockWebServer
    private lateinit var client: Box32LocalApiClient

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        client = Box32LocalApiClient(baseUrl = server.url("/").toString().trimEnd('/'))
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun fetchesAndParsesDeviceStatus() {
        server.enqueue(
            MockResponse().setBody(
                """
                {
                  "ok": true,
                  "data": {
                    "model": "Box32-ANA-E",
                    "version": "1.0.0",
                    "mac": "AA:BB:CC:DD:EE:FF",
                    "wifi_connected": true,
                    "wifi_ssid": "FieldHotspot",
                    "wifi_rssi": -54,
                    "link": "wifi",
                    "ip": "192.168.43.25",
                    "network_mode": "wifi",
                    "restarting": false,
                    "setup": {"active": true, "ssid": "DraARL-Box32-EEFF", "ip": "192.168.4.1"},
                    "profiles": [{"ssid": "FieldHotspot", "connected": true, "rssi": -54}],
                    "config": {
                      "wifi_enabled": true,
                      "cellular_enabled": false,
                      "api_url": "https://ptt.4l2.cn",
                      "apn": "auto"
                    },
                    "server": {
                      "online": true,
                      "bound": false,
                      "binding_code": "654321",
                      "callsign": "",
                      "node_ssid": 0
                    },
                    "cellular": {"state": "disabled", "operator": "", "rssi": -1}
                  }
                }
                """.trimIndent()
            )
        )

        val status = client.fetchStatus()
        assertEquals("Box32-ANA-E", status.model)
        assertEquals("1.0.0", status.version)
        assertEquals("AA:BB:CC:DD:EE:FF", status.mac)
        assertTrue(status.wifiConnected)
        assertEquals("FieldHotspot", status.wifiSsid)
        assertEquals(-54, status.wifiRssi)
        assertEquals("654321", status.bindingCode)
        assertEquals(1, status.profiles.size)
        assertEquals("FieldHotspot", status.profiles.first().ssid)
        assertEquals("/api/status", server.takeRequest().path)
    }

    @Test
    fun scansAndMutatesProfiles() {
        val scanBody = """{"ok":true,"data":[""" +
            """{"ssid":"CampWiFi","rssi":-61,"secure":true},""" +
            """{"ssid":"OpenAP","rssi":-72,"secure":false}]}"""
        server.enqueue(MockResponse().setBody(scanBody))
        val networks = client.scanNetworks()
        assertEquals(2, networks.size)
        assertEquals("CampWiFi", networks[0].ssid)
        assertTrue(networks[0].secure)
        assertFalse(networks[1].secure)
        assertEquals("/api/scan", server.takeRequest().path)

        val addBody = """{"ok":true,"data":{"profiles":[{"ssid":"CampWiFi","connected":false}]}}"""
        server.enqueue(MockResponse().setBody(addBody))
        val afterAdd = client.addWifiProfile("CampWiFi", "12345678")
        val addRequest = server.takeRequest()
        assertEquals("POST", addRequest.method)
        assertEquals("/api/profiles", addRequest.path)
        val addJson = JSONObject(addRequest.body.readUtf8())
        assertEquals("CampWiFi", addJson.getString("ssid"))
        assertEquals("12345678", addJson.getString("password"))
        assertEquals(1, afterAdd.profiles.size)

        server.enqueue(MockResponse().setBody("""{"ok":true,"data":{"profiles":[]}}"""))
        client.deleteWifiProfile(0)
        val delRequest = server.takeRequest()
        assertEquals("DELETE", delRequest.method)
        assertEquals("/api/profiles/0", delRequest.path)
    }

    @Test(expected = Box32ApiException::class)
    fun surfacesApiErrorMessage() {
        server.enqueue(
            MockResponse()
                .setResponseCode(400)
                .setBody("""{"ok":false,"error":"Voice busy; retry while idle"}""")
        )
        client.scanNetworks()
    }
}
