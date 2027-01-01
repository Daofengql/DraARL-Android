package cn.silverdragon.draarl.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import cn.silverdragon.draarl.AppController
import cn.silverdragon.draarl.data.RegistrationResult
import cn.silverdragon.draarl.ui.components.CommandButton
import cn.silverdragon.draarl.ui.components.CommandStyle
import cn.silverdragon.draarl.ui.components.DraarlIconButton
import cn.silverdragon.draarl.ui.components.DraarlIconButtonOptions
import cn.silverdragon.draarl.ui.components.InlineNotice
import cn.silverdragon.draarl.ui.components.StatusTone
import cn.silverdragon.draarl.ui.theme.appColors
import cn.silverdragon.draarl.ui.theme.dataTypography
import kotlinx.coroutines.delay

@Composable
internal fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    visible: Boolean,
    onVisibleChange: (Boolean) -> Unit,
    imeAction: ImeAction
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        leadingIcon = { Icon(Icons.Default.Lock, contentDescription = null) },
        trailingIcon = {
            DraarlIconButton(
                icon = if (visible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                label = if (visible) "隐藏密码" else "显示密码",
                onClick = { onVisibleChange(!visible) }
            )
        },
        singleLine = true,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = imeAction)
    )
}

internal data class AuthCaptchaFieldOptions(
    val enabled: Boolean,
    val keyboardActions: KeyboardActions = KeyboardActions.Default
)

private data class GeetestCaptchaUiState(
    val verified: Boolean,
    val loading: Boolean,
    val verifying: Boolean,
    val error: String,
    val enabled: Boolean
)

@Composable
internal fun AuthCaptchaField(
    controller: AppController,
    captchaBitmap: androidx.compose.ui.graphics.ImageBitmap?,
    value: String,
    onValueChange: (String) -> Unit,
    options: AuthCaptchaFieldOptions
) {
    val auth = controller.publicAuth
    if (!auth.isGeetestCaptcha) {
        CaptchaRow(
            value = value,
            onValueChange = onValueChange,
            captchaBitmap = captchaBitmap,
            loading = auth.captchaLoading,
            enabled = options.enabled,
            onRefresh = auth::loadCaptcha,
            keyboardActions = options.keyboardActions
        )
        return
    }

    var showDialog by remember { mutableStateOf(false) }
    var openWhenReady by remember { mutableStateOf(false) }

    LaunchedEffect(auth.vendorCaptchaCode, auth.isGeetestCaptcha) {
        if (auth.isGeetestCaptcha) onValueChange(auth.vendorCaptchaCode)
    }
    LaunchedEffect(auth.captchaId, auth.captchaLoading) {
        val hasChallenge = auth.isGeetestCaptcha && auth.geetestCaptchaId.isNotBlank()
        if (openWhenReady && !auth.captchaLoading && hasChallenge) {
            openWhenReady = false
            showDialog = true
        }
    }
    LaunchedEffect(auth.vendorCaptchaCode, auth.vendorCaptchaExpiresInSeconds) {
        if (auth.vendorCaptchaCode.isNotBlank()) {
            val ttlMillis = (auth.vendorCaptchaExpiresInSeconds.coerceAtLeast(10) - 5) * 1_000L
            delay(ttlMillis)
            auth.reportVendorCaptchaError("安全验证已过期，请重新验证")
        }
    }

    GeetestCaptchaStatusBar(
        state = GeetestCaptchaUiState(
            verified = value.isNotBlank(),
            loading = auth.captchaLoading,
            verifying = auth.vendorCaptchaVerifying,
            error = auth.vendorCaptchaError,
            enabled = options.enabled
        ),
        onStart = {
            if (auth.vendorCaptchaError.isNotBlank() || auth.geetestCaptchaId.isBlank()) {
                openWhenReady = true
                auth.loadCaptcha()
            } else {
                showDialog = true
            }
        },
        onRefresh = {
            openWhenReady = false
            showDialog = false
            auth.loadCaptcha()
        }
    )

    if (showDialog && auth.geetestCaptchaId.isNotBlank()) {
        GeetestCaptchaDialog(
            geetestCaptchaId = auth.geetestCaptchaId,
            onProof = { proofJson ->
                showDialog = false
                auth.verifyVendorCaptchaProof(proofJson)
            },
            onError = { message ->
                showDialog = false
                auth.reportVendorCaptchaError(message)
            },
            onDismiss = { showDialog = false }
        )
    }
}

@Composable
private fun GeetestCaptchaStatusBar(state: GeetestCaptchaUiState, onStart: () -> Unit, onRefresh: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when {
            state.verified -> Surface(
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.appColors.statusConnected)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize().padding(start = 14.dp, end = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.appColors.statusConnected
                        )
                        Text(
                            text = "已完成安全验证",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.appColors.statusConnected
                        )
                    }
                    DraarlIconButton(
                        icon = Icons.Default.Refresh,
                        label = "重新进行安全验证",
                        onClick = onRefresh,
                        options = DraarlIconButtonOptions(enabled = state.enabled)
                    )
                }
            }

            else -> {
                val buttonEnabled = state.enabled && !state.loading && !state.verifying
                OutlinedButton(
                    onClick = onStart,
                    enabled = buttonEnabled,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    border = if (state.error.isNotBlank()) {
                        BorderStroke(1.dp, MaterialTheme.colorScheme.error)
                    } else {
                        ButtonDefaults.outlinedButtonBorder(enabled = buttonEnabled)
                    }
                ) {
                    when {
                        state.loading || state.verifying -> {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(if (state.verifying) "正在核验安全结果..." else "正在加载安全验证...")
                        }

                        state.error.isNotBlank() -> {
                            Icon(Icons.Default.Refresh, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("验证未通过，点击重新验证")
                        }

                        else -> {
                            Icon(Icons.Default.VerifiedUser, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("点击完成安全验证")
                        }
                    }
                }
            }
        }
        if (state.error.isNotBlank()) {
            InlineNotice(text = state.error, tone = StatusTone.ERROR)
        }
    }
}

@Composable
internal fun CaptchaRow(
    value: String,
    onValueChange: (String) -> Unit,
    captchaBitmap: androidx.compose.ui.graphics.ImageBitmap?,
    loading: Boolean,
    enabled: Boolean,
    onRefresh: () -> Unit,
    keyboardActions: KeyboardActions
) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier.weight(1f),
            label = { Text("图片验证码") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = keyboardActions
        )
        Spacer(Modifier.width(12.dp))
        Surface(
            modifier = Modifier.width(150.dp).height(56.dp),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Box(
                modifier = Modifier.fillMaxSize().clickable(
                    enabled = enabled && !loading,
                    role = Role.Button,
                    onClickLabel = "刷新图片验证码",
                    onClick = onRefresh
                ),
                contentAlignment = Alignment.Center
            ) {
                when {
                    loading -> CircularProgressIndicator(modifier = Modifier.height(22.dp), strokeWidth = 2.dp)

                    captchaBitmap != null -> Image(
                        bitmap = captchaBitmap,
                        contentDescription = "图片验证码",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit
                    )

                    else -> Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Refresh, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("获取验证码", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}

@Composable
internal fun RegistrationSuccess(result: RegistrationResult?, onLogin: () -> Unit) {
    AuthSuccessNotice(title = "注册成功", detail = "账号已创建，请等待管理员审核。")
    if (!result?.devicePassword.isNullOrBlank()) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            shape = MaterialTheme.shapes.small,
            color = MaterialTheme.appColors.warningContainer,
            contentColor = MaterialTheme.appColors.onWarningContainer,
            border = BorderStroke(1.dp, MaterialTheme.appColors.warning)
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("设备准入密码（仅显示一次）", fontWeight = FontWeight.SemiBold)
                Text(result?.devicePassword.orEmpty(), style = MaterialTheme.dataTypography.value)
                Text("请立即保存，审核通过后可在设备管理中重新生成。")
            }
        }
    }
    AuthLoginCommand(onLogin)
}

@Composable
internal fun AuthSuccessNotice(title: String, detail: String) {
    Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    InlineNotice(
        text = detail,
        modifier = Modifier.padding(top = 10.dp),
        tone = StatusTone.CONNECTED
    )
}

@Composable
internal fun AuthLoginCommand(onLogin: () -> Unit) {
    CommandButton(
        label = "返回登录",
        onClick = onLogin,
        modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
        style = CommandStyle.PRIMARY
    )
}

@Composable
internal fun AuthErrorNotice(message: String) {
    InlineNotice(
        text = message,
        modifier = Modifier.padding(top = 12.dp),
        tone = StatusTone.ERROR
    )
}

internal fun decodeCaptcha(value: String): Bitmap? {
    if (value.isBlank()) return null
    return runCatching {
        val encoded = value.substringAfter("base64,", value)
        val bytes = Base64.decode(encoded, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }.getOrNull()
}
