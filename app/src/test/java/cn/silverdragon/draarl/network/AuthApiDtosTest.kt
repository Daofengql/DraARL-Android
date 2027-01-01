package cn.silverdragon.draarl.network

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthApiDtosTest {
    @Test
    fun `captcha parser keeps legacy image and compatibility defaults`() {
        val captcha = AuthApiResponseMapper.captcha(
            JSONObject("""{"data":{"captcha_id":"captcha-1","image_base64":"legacy-image"}}""")
        )
        val registration = AuthApiResponseMapper.registrationConfig(JSONObject("""{"data":{}}"""))

        assertEquals("captcha-1", captcha.id)
        assertEquals("legacy-image", captcha.imageBase64)
        assertEquals(300, captcha.expiresInSeconds)
        assertTrue(registration.requiresEmailVerification)
    }

    @Test
    fun `login parser reports missing token as mapping exception`() {
        val error = assertThrows(ApiException::class.java) {
            AuthApiResponseMapper.login(
                JSONObject("""{"data":{"user":{"id":1,"username":"operator"}}}""")
            )
        }

        assertEquals(500, error.code)
        assertTrue(error.message.contains("token"))
    }

    @Test
    fun `geetest captcha parser accepts valid public config and rejects invalid id`() {
        val gtId = "0123456789abcdef0123456789abcdef"
        val captcha = AuthApiResponseMapper.captcha(
            JSONObject(
                """{"data":{"captcha_id":"gt.2.abc","provider":"geetest","expire":300,""" +
                    """"public_config":{"captcha_id":"$gtId"}}}"""
            )
        )
        assertEquals("geetest", captcha.provider)
        assertEquals(gtId, captcha.geetestCaptchaId)
        assertEquals("", captcha.imageBase64)
        assertEquals(300, captcha.expiresInSeconds)

        assertThrows(ApiException::class.java) {
            AuthApiResponseMapper.captcha(
                JSONObject(
                    """{"data":{"captcha_id":"gt.2.abc","provider":"geetest",""" +
                        """"public_config":{"captcha_id":"bad"}}}"""
                )
            )
        }
    }

    @Test
    fun `vendor captcha result parser maps proof fields`() {
        val result = AuthApiResponseMapper.vendorCaptchaResult(
            JSONObject("""{"data":{"captcha_id":"gt.2.abc","captcha_code":"proof-xyz","expire":120}}""")
        )
        assertEquals("gt.2.abc", result.captchaId)
        assertEquals("proof-xyz", result.captchaCode)
        assertEquals(120, result.expiresInSeconds)
    }
}
