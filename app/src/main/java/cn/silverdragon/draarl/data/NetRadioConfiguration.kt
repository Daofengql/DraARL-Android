package cn.silverdragon.draarl.data

const val NET_RADIO_TOT_MIN = 15
const val NET_RADIO_TOT_MAX = 180
const val NET_RADIO_TOT_DEFAULT = 60

data class NetRadioConfigValues(
    val pttToggleMode: Boolean = false,
    val volDownAsPtt: Boolean = false,
    val speakerphone: Boolean = true,
    val rogerBeep: Boolean = true,
    val ttsEnabled: Boolean = true,
    val totSeconds: Int = NET_RADIO_TOT_DEFAULT
)

@Suppress("MagicNumber")
val NET_RADIO_TOT_OPTIONS: List<IntConfigOption> = listOf(
    IntConfigOption(15, "15 秒"),
    IntConfigOption(30, "30 秒"),
    IntConfigOption(45, "45 秒"),
    IntConfigOption(60, "60 秒（默认）"),
    IntConfigOption(90, "90 秒"),
    IntConfigOption(120, "120 秒"),
    IntConfigOption(180, "180 秒")
)

private const val GHOST_MODEL_MIN = 100
private const val GHOST_MODEL_MAX = 105
private const val PLATFORM_MODEL_MIN = 236
private const val PLATFORM_MODEL_MAX = 239

fun supportsNetRadioDeviceConfig(model: Int): Boolean = model == MODEL_NET_RADIO

fun supportsSelfSwitchControl(model: Int): Boolean =
    model !in GHOST_MODEL_MIN..GHOST_MODEL_MAX && model !in PLATFORM_MODEL_MIN..PLATFORM_MODEL_MAX

fun normalizeTotSeconds(value: Int?): Int =
    value?.coerceIn(NET_RADIO_TOT_MIN, NET_RADIO_TOT_MAX) ?: NET_RADIO_TOT_DEFAULT
