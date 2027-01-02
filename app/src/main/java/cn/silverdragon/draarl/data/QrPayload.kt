package cn.silverdragon.draarl.data

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

sealed interface QrPayload {
    data class WebLogin(val token: String) : QrPayload

    data class DeviceBind(val code: String) : QrPayload

    data class WifiProvision(
        val ssid: String,
        val password: String,
        val security: String = SECURITY_WPA,
        val hidden: Boolean = false
    ) : QrPayload

    companion object {
        const val SECURITY_WPA = "WPA"
        const val SECURITY_NOPASS = "nopass"
        private const val WIFI_PREFIX = "WIFI:"
        private const val MAX_SSID_BYTES = 32
        private const val MAX_PASSWORD_BYTES = 63
        private val HEX_64 = Regex("^[0-9a-fA-F]{64}$")
        private val DIGITS_6 = Regex("^\\d{6}$")

        fun parse(raw: String): QrPayload? {
            val trimmed = raw.trim()
            return when {
                trimmed.isEmpty() -> null
                DIGITS_6.matches(trimmed) -> DeviceBind(trimmed)
                trimmed.startsWith(WIFI_PREFIX, ignoreCase = true) -> parseWifiQr(trimmed)
                else -> parseUri(trimmed)
            }
        }

        fun parseDeepLink(raw: String): QrPayload? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            return parseUri(trimmed)
        }

        private fun parseWifiQr(trimmed: String): WifiProvision? {
            val fields = parseWifiFields(trimmed.substring(WIFI_PREFIX.length))
            val ssid = fields["S"].orEmpty()
            val password = fields["P"].orEmpty()
            val ssidBytes = ssid.toByteArray(StandardCharsets.UTF_8).size
            val passwordBytes = password.toByteArray(StandardCharsets.UTF_8).size
            if (ssidBytes !in 1..MAX_SSID_BYTES || passwordBytes > MAX_PASSWORD_BYTES) return null
            val rawType = fields["T"].orEmpty().trim()
            val security = when {
                rawType.equals(SECURITY_NOPASS, ignoreCase = true) -> SECURITY_NOPASS
                password.isEmpty() && rawType.isEmpty() -> SECURITY_NOPASS
                rawType.isEmpty() -> SECURITY_WPA
                else -> rawType.uppercase()
            }
            val hidden = fields["H"].equals("true", ignoreCase = true)
            return WifiProvision(
                ssid = ssid,
                password = password,
                security = security,
                hidden = hidden
            )
        }

        private fun parseWifiFields(body: String): Map<String, String> {
            val result = mutableMapOf<String, String>()
            val token = StringBuilder()
            var escaped = false
            for (ch in body) {
                when {
                    escaped -> {
                        token.append(ch)
                        escaped = false
                    }

                    ch == '\\' -> escaped = true

                    ch == ';' -> {
                        storeWifiField(token.toString(), result)
                        token.setLength(0)
                    }

                    else -> token.append(ch)
                }
            }
            if (escaped) token.append('\\')
            if (token.isNotEmpty()) storeWifiField(token.toString(), result)
            return result
        }

        private fun storeWifiField(entry: String, out: MutableMap<String, String>) {
            val colon = entry.indexOf(':')
            if (colon <= 0) return
            val key = entry.substring(0, colon).trim().uppercase()
            val value = entry.substring(colon + 1)
            if (key.isNotEmpty()) out[key] = value
        }

        private fun parseUri(trimmed: String): QrPayload? {
            val uri = runCatching { URI(trimmed) }.getOrNull()
                ?.takeIf { it.scheme.equals("draarl", ignoreCase = true) }
                ?: return null
            val params = parseQuery(uri.rawQuery.orEmpty())
            return when (uri.host?.lowercase()) {
                "qr-login" -> params["token"]
                    ?.takeIf(HEX_64::matches)
                    ?.lowercase()
                    ?.let(::WebLogin)

                "bind" -> params["code"]
                    ?.takeIf(DIGITS_6::matches)
                    ?.let(::DeviceBind)

                else -> null
            }
        }

        private fun parseQuery(rawQuery: String): Map<String, String> {
            if (rawQuery.isBlank()) return emptyMap()
            return rawQuery.split('&').mapNotNull { pair ->
                val idx = pair.indexOf('=')
                if (idx <= 0) {
                    null
                } else {
                    val key = URLDecoder.decode(pair.substring(0, idx), StandardCharsets.UTF_8.name())
                    val value = URLDecoder.decode(pair.substring(idx + 1), StandardCharsets.UTF_8.name())
                    key to value
                }
            }.toMap()
        }
    }
}
