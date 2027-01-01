package cn.silverdragon.draarl.data

import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

sealed interface QrPayload {
    data class WebLogin(val token: String) : QrPayload

    data class DeviceBind(val code: String) : QrPayload

    companion object {
        private val HEX_64 = Regex("^[0-9a-fA-F]{64}$")
        private val DIGITS_6 = Regex("^\\d{6}$")

        fun parse(raw: String): QrPayload? {
            val trimmed = raw.trim()
            return when {
                trimmed.isEmpty() -> null
                DIGITS_6.matches(trimmed) -> DeviceBind(trimmed)
                else -> parseUri(trimmed)
            }
        }

        fun parseDeepLink(raw: String): QrPayload? {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return null
            return parseUri(trimmed)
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
