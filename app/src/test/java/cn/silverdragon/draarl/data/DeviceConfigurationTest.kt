package cn.silverdragon.draarl.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceConfigurationTest {
    @Test
    fun netRadioModelCapabilitiesAndKeysMatchServer() {
        assertEquals("公网对讲机", deviceModelName(MODEL_NET_RADIO))
        assertFalse(supportsFrequencyConfig(MODEL_NET_RADIO))
        assertFalse(supportsAudioConfig(MODEL_NET_RADIO))
        assertFalse(supportsBoardIoPolarityConfig(MODEL_NET_RADIO))
        assertFalse(supportsBox32DeviceConfig(MODEL_NET_RADIO))
        assertTrue(supportsNetRadioDeviceConfig(MODEL_NET_RADIO))
        assertTrue(supportsRemoteDeviceConfig(MODEL_NET_RADIO))
        assertEquals(
            setOf(
                "dac_volume",
                "ptt_toggle_mode",
                "vol_down_as_ptt",
                "speakerphone",
                "roger_beep",
                "tts_enabled",
                "tot_seconds"
            ),
            deviceConfigKeys(MODEL_NET_RADIO)
        )
    }

    @Test
    fun normalizeTotSecondsClampsToValidRange() {
        assertEquals(NET_RADIO_TOT_DEFAULT, normalizeTotSeconds(null))
        assertEquals(NET_RADIO_TOT_MIN, normalizeTotSeconds(5))
        assertEquals(NET_RADIO_TOT_MAX, normalizeTotSeconds(999))
        assertEquals(90, normalizeTotSeconds(90))
    }
}
