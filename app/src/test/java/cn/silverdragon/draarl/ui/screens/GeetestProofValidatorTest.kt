package cn.silverdragon.draarl.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class GeetestProofValidatorTest {
    @Test
    fun validatesGeetestCaptchaIdAndProofPayloadStrictly() {
        val gtId = "0123456789abcdef0123456789abcdef"
        assertTrue(isValidGeetestCaptchaId(gtId))
        assertFalse(isValidGeetestCaptchaId("short"))
        assertFalse(isValidGeetestCaptchaId("0123456789abcdef0123456789abcdeg"))

        val valid = """{"lot_number":"$gtId","captcha_output":"out","pass_token":"pass","gen_time":"1700000000"}"""
        assertTrue(isValidGeetestProofJson(valid))
        assertFalse(isValidGeetestProofJson(""))
        assertFalse(isValidGeetestProofJson("{invalid"))
        assertFalse(
            isValidGeetestProofJson(
                """{"lot_number":"bad","captcha_output":"out","pass_token":"pass","gen_time":"1700000000"}"""
            )
        )
        assertFalse(
            isValidGeetestProofJson(
                """{"lot_number":"$gtId","captcha_output":"out","pass_token":"pass","gen_time":"0"}"""
            )
        )
        assertFalse(
            isValidGeetestProofJson(
                """{"lot_number":"$gtId","captcha_output":"a\nb","pass_token":"pass","gen_time":"1700000000"}"""
            )
        )
    }

    @Test
    fun allowsOnlyBlankOrSameHttpsOriginNavigation() {
        val origin = "https://ptt.4l2.cn"
        assertTrue(isAllowedGeetestNavigationUrl("about:blank", origin))
        assertTrue(isAllowedGeetestNavigationUrl("https://ptt.4l2.cn/login", origin))
        assertFalse(isAllowedGeetestNavigationUrl("http://ptt.4l2.cn/login", origin))
        assertFalse(isAllowedGeetestNavigationUrl("https://evil.example/phish", origin))
        assertFalse(isAllowedGeetestNavigationUrl("javascript:alert(1)", origin))
        assertFalse(isAllowedGeetestNavigationUrl(null, origin))
    }

    @Test
    fun buildsGeetestHtmlOnlyForValidHexId() {
        val gtId = "0123456789abcdef0123456789abcdef"
        val html = buildGeetestHtml(gtId)
        assertTrue(html.contains("https://static.geetest.com/v4/gt4.js"))
        assertTrue(html.contains("\"$gtId\""))
        assertTrue(html.contains("DraarlGeetestBridge"))

        val ex = assertThrows(IllegalArgumentException::class.java) {
            buildGeetestHtml("\";alert(1);//")
        }
        assertEquals("Invalid GeeTest captchaId", ex.message)
    }
}
