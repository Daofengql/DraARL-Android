package cn.silverdragon.draarl.ui.screens

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.net.http.SslError
import android.os.Handler
import android.os.Looper
import android.webkit.JavascriptInterface
import android.webkit.SslErrorHandler
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.Keep
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import cn.silverdragon.draarl.AppConfig
import java.net.URI
import java.util.concurrent.atomic.AtomicBoolean
import org.json.JSONException
import org.json.JSONObject

private const val GEETEST_BRIDGE_NAME = "DraarlGeetestBridge"
private const val GEETEST_SDK_URL = "https://static.geetest.com/v4/gt4.js"
private const val GEETEST_CSP =
    "default-src 'none'; " +
        "script-src 'unsafe-inline' 'unsafe-eval' https://*.geetest.com https://*.geevisit.com; " +
        "style-src 'unsafe-inline' https://*.geetest.com https://*.geevisit.com; " +
        "img-src data: blob: https://*.geetest.com https://*.geevisit.com https://*.gtimg.com; " +
        "font-src data: https://*.geetest.com https://*.geevisit.com; " +
        "connect-src https://*.geetest.com https://*.geevisit.com; " +
        "frame-src https://*.geetest.com https://*.geevisit.com;"
private const val GEETEST_READY_TIMEOUT_MS = 15_000L
private const val MAX_GEETEST_PROOF_LEN = 8_192
private const val MAX_GEETEST_OUTPUT_LEN = 4_096
private const val MAX_GEETEST_PASS_TOKEN_LEN = 1_024
private const val MAX_GEETEST_GEN_TIME_LEN = 20
private val GEETEST_HEX_32 = Regex("^[a-fA-F0-9]{32}$")

internal fun isValidGeetestCaptchaId(captchaId: String): Boolean = GEETEST_HEX_32.matches(captchaId)

internal fun isValidGeetestProofJson(raw: String): Boolean {
    val json = if (raw.isNotEmpty() && raw.length <= MAX_GEETEST_PROOF_LEN) {
        try {
            JSONObject(raw)
        } catch (_: JSONException) {
            null
        }
    } else {
        null
    }
    return json != null && hasValidGeetestProofFields(json)
}

private fun hasValidGeetestProofFields(json: JSONObject): Boolean {
    val lotNumber = json.optString("lot_number", "")
    val captchaOutput = json.optString("captcha_output", "")
    val passToken = json.optString("pass_token", "")
    val genTime = json.optString("gen_time", "")
    val validLengths = GEETEST_HEX_32.matches(lotNumber) &&
        captchaOutput.length in 1..MAX_GEETEST_OUTPUT_LEN &&
        passToken.length in 1..MAX_GEETEST_PASS_TOKEN_LEN &&
        genTime.length in 1..MAX_GEETEST_GEN_TIME_LEN
    val hasControlChars = (captchaOutput + passToken + genTime).any { ch ->
        ch == '\u0000' || ch == '\r' || ch == '\n'
    }
    val parsedStamp = genTime.toLongOrNull() ?: 0L
    return validLengths && !hasControlChars && parsedStamp > 0L
}

internal fun isAllowedGeetestNavigationUrl(url: String?, baseOrigin: String): Boolean {
    val target = if (!url.isNullOrBlank() && url != "about:blank") {
        runCatching { URI(url) }.getOrNull()
    } else {
        null
    }
    val origin = target?.let { runCatching { URI(baseOrigin) }.getOrNull() }
    val sameHttpsHost = target != null &&
        origin != null &&
        target.scheme.equals("https", ignoreCase = true) &&
        target.host != null &&
        target.host.equals(origin.host, ignoreCase = true)
    return url == "about:blank" || sameHttpsHost
}

internal fun buildGeetestHtml(geetestCaptchaId: String): String {
    require(isValidGeetestCaptchaId(geetestCaptchaId)) { "Invalid GeeTest captchaId" }
    val safeId = JSONObject.quote(geetestCaptchaId)
    return """
        <!DOCTYPE html>
        <html lang="zh-CN">
        <head>
          <meta charset="utf-8" />
          <meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no" />
          <meta name="referrer" content="strict-origin-when-cross-origin" />
          <meta
            http-equiv="Content-Security-Policy"
            content="$GEETEST_CSP"
          />
          <style>
            html, body {
              margin: 0;
              padding: 0;
              width: 100%;
              height: 100%;
              background: transparent;
              overflow: hidden;
            }
          </style>
          <script src="$GEETEST_SDK_URL" referrerpolicy="strict-origin-when-cross-origin"></script>
        </head>
        <body>
          <script>
            (function () {
              var bridge = window.$GEETEST_BRIDGE_NAME;
              var sent = false;
              function sendError(msg) {
                if (sent || !bridge) return;
                sent = true;
                bridge.onError(String(msg || '极验服务暂时不可用，请重试'));
              }
              if (typeof window.initGeetest4 !== 'function') {
                sendError('极验验证组件加载失败，请检查网络后重试');
                return;
              }
              window.initGeetest4({
                captchaId: $safeId,
                product: 'bind',
                language: 'zho',
                protocol: 'https://',
                timeout: 15000,
                hideSuccess: true,
                offlineCb: function () { sendError('极验服务暂时不可用，请重试'); },
                onError: function () { sendError('极验服务暂时不可用，请重试'); }
              }, function (widget) {
                widget.onReady(function () {
                  if (bridge) bridge.onReady();
                  widget.showCaptcha();
                }).onSuccess(function () {
                  if (sent) return;
                  var result = widget.getValidate();
                  if (!result) {
                    sendError('未获取到安全验证结果，请重试');
                    return;
                  }
                  sent = true;
                  var payload = JSON.stringify({
                    lot_number: result.lot_number,
                    captcha_output: result.captcha_output,
                    pass_token: result.pass_token,
                    gen_time: result.gen_time
                  });
                  if (bridge) bridge.onSuccess(payload);
                }).onClose(function () {
                  if (!sent && bridge) bridge.onClose();
                }).onError(function () {
                  sendError('极验服务暂时不可用，请重试');
                });
              });
            })();
          </script>
        </body>
        </html>
    """.trimIndent()
}

private class GeetestBridgeCallbacks(
    val onReady: () -> Unit,
    val onSuccess: (String) -> Unit,
    val onError: (String) -> Unit,
    val onClose: () -> Unit
)

@Keep
private class GeetestJsBridge(private val mainHandler: Handler, private val callbacks: GeetestBridgeCallbacks) {
    private val completed = AtomicBoolean(false)

    @Keep
    @JavascriptInterface
    fun onReady() {
        mainHandler.post {
            if (!completed.get()) callbacks.onReady()
        }
    }

    @Keep
    @JavascriptInterface
    fun onSuccess(proofJson: String?) {
        val raw = proofJson.orEmpty()
        if (!completed.compareAndSet(false, true)) return
        mainHandler.post {
            if (isValidGeetestProofJson(raw)) {
                callbacks.onSuccess(raw)
            } else {
                callbacks.onError("安全验证参数无效，请重试")
            }
        }
    }

    @Keep
    @JavascriptInterface
    fun onError(message: String?) {
        if (!completed.compareAndSet(false, true)) return
        val safeMsg = message?.take(120)?.trim().orEmpty().ifBlank { "极验服务暂时不可用，请重试" }
        mainHandler.post { callbacks.onError(safeMsg) }
    }

    @Keep
    @JavascriptInterface
    fun onClose() {
        if (!completed.compareAndSet(false, true)) return
        mainHandler.post { callbacks.onClose() }
    }
}

@Composable
internal fun GeetestCaptchaDialog(
    geetestCaptchaId: String,
    onProof: (String) -> Unit,
    onError: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val currentOnProof by rememberUpdatedState(onProof)
    val currentOnError by rememberUpdatedState(onError)
    val currentOnDismiss by rememberUpdatedState(onDismiss)
    var ready by remember(geetestCaptchaId) { mutableStateOf(false) }

    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val disposed = remember(geetestCaptchaId) { AtomicBoolean(false) }
    val timeoutFired = remember(geetestCaptchaId) { AtomicBoolean(false) }
    val timeoutRunnable = remember(geetestCaptchaId) {
        Runnable {
            if (!disposed.get() && timeoutFired.compareAndSet(false, true)) {
                currentOnError("安全验证组件加载超时，请重试")
            }
        }
    }

    val webView = remember(context, geetestCaptchaId) {
        createHardenedGeetestWebView(
            context = context,
            geetestCaptchaId = geetestCaptchaId,
            mainHandler = mainHandler,
            callbacks = GeetestBridgeCallbacks(
                onReady = {
                    mainHandler.removeCallbacks(timeoutRunnable)
                    if (!disposed.get()) ready = true
                },
                onSuccess = { proofJson ->
                    mainHandler.removeCallbacks(timeoutRunnable)
                    if (!disposed.get()) currentOnProof(proofJson)
                },
                onError = { message ->
                    mainHandler.removeCallbacks(timeoutRunnable)
                    if (!disposed.get()) currentOnError(message)
                },
                onClose = {
                    mainHandler.removeCallbacks(timeoutRunnable)
                    if (!disposed.get()) currentOnDismiss()
                }
            )
        )
    }

    DisposableEffect(webView) {
        mainHandler.postDelayed(timeoutRunnable, GEETEST_READY_TIMEOUT_MS)
        onDispose {
            disposed.set(true)
            mainHandler.removeCallbacks(timeoutRunnable)
            webView.removeJavascriptInterface(GEETEST_BRIDGE_NAME)
            webView.stopLoading()
            webView.loadUrl("about:blank")
            webView.clearHistory()
            webView.removeAllViews()
            webView.destroy()
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            dismissOnBackPress = true,
            dismissOnClickOutside = true,
            usePlatformDefaultWidth = false
        )
    ) {
        GeetestDialogContent(webView = webView, ready = ready, onDismiss = onDismiss)
    }
}

@Composable
private fun GeetestDialogContent(webView: WebView, ready: Boolean, onDismiss: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { webView },
            modifier = Modifier.fillMaxSize()
        )
        if (!ready) {
            Surface(
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 32.dp),
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 4.dp
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = "正在加载安全验证组件...",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = onDismiss) {
                        Text("取消")
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun createHardenedGeetestWebView(
    context: Context,
    geetestCaptchaId: String,
    mainHandler: Handler,
    callbacks: GeetestBridgeCallbacks
): WebView = WebView(context).apply {
    setBackgroundColor(Color.TRANSPARENT)
    settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        setSupportMultipleWindows(false)
        javaScriptCanOpenWindowsAutomatically = false
        builtInZoomControls = false
        displayZoomControls = false
        mediaPlaybackRequiresUserGesture = true
        cacheMode = WebSettings.LOAD_DEFAULT
    }
    webViewClient = createGeetestWebViewClient(AppConfig.BASE_URL, callbacks.onError)
    addJavascriptInterface(GeetestJsBridge(mainHandler = mainHandler, callbacks = callbacks), GEETEST_BRIDGE_NAME)
    if (!isValidGeetestCaptchaId(geetestCaptchaId)) {
        mainHandler.post { callbacks.onError("极验配置无效，请联系管理员") }
    } else {
        loadDataWithBaseURL(
            AppConfig.BASE_URL,
            buildGeetestHtml(geetestCaptchaId),
            "text/html",
            "UTF-8",
            null
        )
    }
}

private fun createGeetestWebViewClient(baseOrigin: String, onError: (String) -> Unit): WebViewClient =
    object : WebViewClient() {
        override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
            if (request?.isForMainFrame != true) return false
            return !isAllowedGeetestNavigationUrl(request.url?.toString(), baseOrigin)
        }

        override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
            if (request?.isForMainFrame == true) {
                onError("安全验证加载失败，请检查网络后重试")
            }
        }

        override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
            handler?.cancel()
            onError("安全验证 SSL 校验失败")
        }
    }
