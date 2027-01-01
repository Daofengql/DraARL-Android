package cn.silverdragon.draarl.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class QrPayloadTest {
    @Test
    fun parsesWebLoginQr() {
        val token = "a1b2c3d4".repeat(8)
        val parsed = QrPayload.parse("draarl://qr-login?token=$token")
        assertEquals(QrPayload.WebLogin(token), parsed)
    }

    @Test
    fun parsesDeviceBindQrAndRawCode() {
        assertEquals(QrPayload.DeviceBind("076334"), QrPayload.parse("draarl://bind?code=076334"))
        assertEquals(QrPayload.DeviceBind("123456"), QrPayload.parse(" 123456 "))
    }

    @Test
    fun rejectsInvalidPayloads() {
        assertNull(QrPayload.parse(""))
        assertNull(QrPayload.parse("https://example.com"))
        assertNull(QrPayload.parse("draarl://qr-login?token=short"))
        assertNull(QrPayload.parse("draarl://bind?code=12ab56"))
        assertNull(QrPayload.parse("12345"))
    }

    @Test
    fun parsesDeepLinkUrisStrictly() {
        val token = "a1B2c3D4".repeat(8)
        assertEquals(
            QrPayload.WebLogin(token.lowercase()),
            QrPayload.parseDeepLink("DRAARL://QR-LOGIN?token=$token")
        )
        assertEquals(QrPayload.DeviceBind("076334"), QrPayload.parseDeepLink("draarl://bind?code=076334"))
        assertNull(QrPayload.parseDeepLink("123456"))
        assertNull(QrPayload.parseDeepLink("https://example.com"))
        assertNull(QrPayload.parseDeepLink("draarl://unknown?token=$token"))
        assertNull(QrPayload.parseDeepLink("draarl://qr-login?token=short"))
    }
}
