package cn.silverdragon.draarl.data

import kotlin.math.roundToInt

const val MODEL_BOX_V1_RF = 1
const val MODEL_BOX_V1_EX = 2
const val MODEL_BOX32_ANA = 3
const val MODEL_BOX32_ANA_E = 4
const val MODEL_NET_RADIO = 5

const val OLED_BRIGHTNESS_MIN = 10
const val OLED_BRIGHTNESS_MAX = 100
const val OLED_BRIGHTNESS_STEP = 10
const val OLED_BRIGHTNESS_DEFAULT = 50
const val OLED_SLEEP_MIN_S = 0
const val OLED_SLEEP_MAX_S = 600
const val OLED_SLEEP_STEP_S = 15
const val OLED_SLEEP_DEFAULT_S = 0
const val BLE_KEY_DEFAULT = 104

/** Configuration and capabilities are read together to avoid using a stale device-list model. */
data class DeviceConfiguration(
    val values: Map<String, String>,
    val model: Int? = null,
    val supportedKeys: Set<String>? = null
)

data class IntConfigOption(val value: Int, val label: String)

data class Box32ConfigValues(
    val oledBrightness: Int = OLED_BRIGHTNESS_DEFAULT,
    val oledSleepSeconds: Int = OLED_SLEEP_DEFAULT_S,
    val bleEnabled: Boolean = false,
    val bleKey: Int = BLE_KEY_DEFAULT
)

fun supportsFrequencyConfig(model: Int): Boolean = model == MODEL_BOX_V1_RF || model == MODEL_BOX32_ANA

fun supportsAudioConfig(model: Int): Boolean = model in MODEL_BOX_V1_RF..MODEL_BOX32_ANA_E

fun supportsBoardIoPolarityConfig(model: Int): Boolean = model == MODEL_BOX_V1_EX

fun supportsBox32DeviceConfig(model: Int): Boolean = model == MODEL_BOX32_ANA || model == MODEL_BOX32_ANA_E

fun supportsRemoteDeviceConfig(model: Int): Boolean = supportsAudioConfig(model) || supportsNetRadioDeviceConfig(model)

fun deviceConfigKeys(model: Int): Set<String> {
    val audio = setOf("adc_gain_db", "adc_volume", "dac_volume")
    val radio = setOf(
        "rx_freq",
        "tx_freq",
        "rx_ctcss",
        "tx_ctcss",
        "rx_tone_mode",
        "rx_tone_value",
        "tx_tone_mode",
        "tx_tone_value",
        "sql_level",
        "power_level",
        "tx_bandwidth"
    )
    val boardIo = setOf("sql_active_high", "ptt_active_high")
    val box32 = setOf("oled_brightness", "oled_sleep_s", "ble_enabled", "ble_key")
    val netRadio = setOf(
        "dac_volume",
        "ptt_toggle_mode",
        "vol_down_as_ptt",
        "speakerphone",
        "roger_beep",
        "tts_enabled",
        "tot_seconds"
    )
    return when (model) {
        MODEL_BOX_V1_RF -> audio + radio
        MODEL_BOX_V1_EX -> audio + boardIo
        MODEL_BOX32_ANA -> audio + radio + box32
        MODEL_BOX32_ANA_E -> audio + box32
        MODEL_NET_RADIO -> netRadio
        else -> emptySet()
    }
}

@Suppress("MagicNumber")
val OLED_SLEEP_OPTIONS: List<IntConfigOption> = listOf(
    IntConfigOption(0, "常亮"),
    IntConfigOption(15, "15 秒"),
    IntConfigOption(30, "30 秒"),
    IntConfigOption(45, "45 秒"),
    IntConfigOption(60, "60 秒"),
    IntConfigOption(90, "90 秒"),
    IntConfigOption(120, "2 分钟"),
    IntConfigOption(180, "3 分钟"),
    IntConfigOption(300, "5 分钟"),
    IntConfigOption(600, "10 分钟")
)

@Suppress("MagicNumber")
val BLE_KEY_OPTIONS: List<IntConfigOption> = buildList {
    for (i in 0 until 12) add(IntConfigOption(58 + i, "F${i + 1}"))
    for (i in 0 until 12) add(IntConfigOption(104 + i, "F${i + 13}"))
    for (i in 0 until 26) add(IntConfigOption(4 + i, ('A' + i).toString()))
    for (i in 0 until 9) add(IntConfigOption(30 + i, (i + 1).toString()))
    add(IntConfigOption(39, "0"))
    add(IntConfigOption(44, "空格"))
    add(IntConfigOption(40, "Enter"))
    add(IntConfigOption(41, "Esc"))
    add(IntConfigOption(42, "Backspace"))
    add(IntConfigOption(43, "Tab"))
    add(IntConfigOption(79, "右方向键"))
    add(IntConfigOption(80, "左方向键"))
    add(IntConfigOption(81, "下方向键"))
    add(IntConfigOption(82, "上方向键"))
}

fun normalizeOledBrightness(value: Int?): Int {
    if (value == null) return OLED_BRIGHTNESS_DEFAULT
    val clamped = value.coerceIn(OLED_BRIGHTNESS_MIN, OLED_BRIGHTNESS_MAX)
    val rounded = (clamped.toFloat() / OLED_BRIGHTNESS_STEP).roundToInt() * OLED_BRIGHTNESS_STEP
    return rounded.coerceIn(OLED_BRIGHTNESS_MIN, OLED_BRIGHTNESS_MAX)
}

fun normalizeOledSleepSeconds(value: Int?): Int {
    if (value == null) return OLED_SLEEP_DEFAULT_S
    val clamped = value.coerceIn(OLED_SLEEP_MIN_S, OLED_SLEEP_MAX_S)
    val rounded = (clamped.toFloat() / OLED_SLEEP_STEP_S).roundToInt() * OLED_SLEEP_STEP_S
    return rounded.coerceIn(OLED_SLEEP_MIN_S, OLED_SLEEP_MAX_S)
}

@Suppress("MagicNumber")
fun isValidBleKey(key: Int): Boolean = key in 0x04..0x2C || key in 0x3A..0x45 || key in 0x4F..0x52 || key in 0x68..0x73

fun normalizeBleKey(value: Int?): Int = value?.takeIf(::isValidBleKey) ?: BLE_KEY_DEFAULT
