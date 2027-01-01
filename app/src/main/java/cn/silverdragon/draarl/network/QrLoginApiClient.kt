package cn.silverdragon.draarl.network

import org.json.JSONObject

data class QrLoginScanInfo(
    val token: String,
    val clientIp: String,
    val ipLocation: String,
    val userAgent: String,
    val expiresIn: Int
)

interface QrLoginApi {
    fun scanQrLogin(token: String): QrLoginScanInfo

    fun confirmQrLogin(token: String)

    fun rejectQrLogin(token: String)
}

internal class QrLoginApiClient(private val requester: ApiJsonRequester) : QrLoginApi {
    override fun scanQrLogin(token: String): QrLoginScanInfo {
        val response = requester.execute(
            method = "POST",
            path = "/api/auth/qr/scan",
            body = JSONObject().put("token", token.trim()),
            requiresAuth = true
        )
        val data = response.requireObject("data")
        return QrLoginScanInfo(
            token = token.trim(),
            clientIp = data.optStringClean("client_ip"),
            ipLocation = data.optStringClean("ip_location"),
            userAgent = data.optStringClean("user_agent"),
            expiresIn = data.optInt("expires_in")
        )
    }

    override fun confirmQrLogin(token: String) {
        requester.execute(
            method = "POST",
            path = "/api/auth/qr/confirm",
            body = JSONObject().put("token", token.trim()),
            requiresAuth = true
        )
    }

    override fun rejectQrLogin(token: String) {
        requester.execute(
            method = "POST",
            path = "/api/auth/qr/reject",
            body = JSONObject().put("token", token.trim()),
            requiresAuth = true
        )
    }
}
