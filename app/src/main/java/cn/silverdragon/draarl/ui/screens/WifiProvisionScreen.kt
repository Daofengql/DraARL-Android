package cn.silverdragon.draarl.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Router
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import cn.silverdragon.draarl.data.QrPayload
import cn.silverdragon.draarl.tools.provision.Box32ProvisionTarget
import cn.silverdragon.draarl.tools.provision.Box32ProvisionUiState
import cn.silverdragon.draarl.tools.provision.ProvisionConnectionPhase
import cn.silverdragon.draarl.tools.provision.WifiProvisionController
import cn.silverdragon.draarl.ui.components.CommandButton
import cn.silverdragon.draarl.ui.components.CommandStyle
import cn.silverdragon.draarl.ui.components.DraarlAction
import cn.silverdragon.draarl.ui.components.DraarlDialog
import cn.silverdragon.draarl.ui.components.DraarlSettingsGroup
import cn.silverdragon.draarl.ui.components.DraarlSettingsSectionTitle
import cn.silverdragon.draarl.ui.components.InlineNotice
import cn.silverdragon.draarl.ui.components.StatusTone
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

@Composable
internal fun WifiProvisionScreen(provision: WifiProvisionController, onBack: () -> Unit, onBindCode: (String) -> Unit) {
    val context = LocalContext.current
    val state = provision.uiState
    var scanError by remember { mutableStateOf("") }
    var dialogInitialSsid by remember { mutableStateOf<String?>(null) }
    var dialogRequirePassword by remember { mutableStateOf(true) }
    var showAdvanced by remember { mutableStateOf(false) }

    val qrLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val raw = result.contents ?: return@rememberLauncherForActivityResult
        when (val payload = QrPayload.parse(raw)) {
            is QrPayload.WifiProvision -> {
                scanError = ""
                provision.startFromQr(payload)
            }

            is QrPayload.DeviceBind -> {
                scanError = ""
                provision.disconnect()
                onBindCode(payload.code)
            }

            else -> scanError = "未识别到有效的 Wi-Fi 配网二维码，请扫描 Box32 屏幕上的配网二维码"
        }
    }

    val actions = WifiProvisionActions(
        onBack = onBack,
        onClearScanError = { scanError = "" },
        onClearControllerFeedback = provision::clearFeedback,
        onScanQr = {
            scanError = ""
            qrLauncher.launch(
                ScanOptions()
                    .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                    .setPrompt("对准 Box32 屏幕上的配网二维码")
                    .setBeepEnabled(true)
                    .setOrientationLocked(true)
            )
        },
        onConnectDirect = provision::connectDirect,
        onOpenSystemWifi = { context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS)) },
        onCopyPassword = { password -> copyToolText(context, "设备热点密码", password) },
        onRefreshStatus = provision::refreshStatus,
        onScanNearbyWifi = provision::scanNearbyWifi,
        onPickNetwork = { network ->
            dialogInitialSsid = network.ssid
            dialogRequirePassword = network.secure
        },
        onManualAddWifi = {
            dialogInitialSsid = ""
            dialogRequirePassword = true
        },
        onConnectSaved = provision::connectSavedProfile,
        onDeleteSaved = provision::deleteSavedProfile,
        onToggleAdvanced = { showAdvanced = !showAdvanced },
        onSaveAdvanced = provision::saveAdvancedSettings,
        onDisconnect = provision::disconnect,
        onBindCode = { code ->
            provision.disconnect()
            onBindCode(code)
        }
    )

    WifiProvisionContent(state = state, scanError = scanError, showAdvanced = showAdvanced, actions = actions)

    dialogInitialSsid?.let { initialSsid ->
        WifiCredentialDialog(
            initialSsid = initialSsid,
            requirePassword = dialogRequirePassword,
            busy = state.busy,
            onDismiss = { dialogInitialSsid = null },
            onSubmit = { ssid, password ->
                dialogInitialSsid = null
                provision.saveAndConnectWifi(ssid, password)
            }
        )
    }
}

@Composable
internal fun WifiProvisionContent(
    state: Box32ProvisionUiState,
    scanError: String,
    showAdvanced: Boolean,
    actions: WifiProvisionActions
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { ToolHeader("扫码配网", actions.onBack) }
        if (scanError.isNotBlank()) item { ToolError(scanError, actions.onClearScanError) }
        if (state.error.isNotBlank()) item { ToolError(state.error, actions.onClearControllerFeedback) }
        if (state.message.isNotBlank()) {
            item {
                InlineNotice(
                    text = state.message,
                    modifier = Modifier.padding(horizontal = 16.dp),
                    tone = StatusTone.CONNECTED
                )
            }
        }
        val device = state.device
        if (device == null || state.phase != ProvisionConnectionPhase.CONNECTED) {
            item { DisconnectedProvisionCard(state = state, actions = actions) }
        } else {
            item { ProvisionDeviceStatusCard(device, state.busy, actions) }
            item { ProvisionNearbyWifiCard(state, device, actions) }
            item { ProvisionSavedProfilesCard(device.profiles, state.busy, actions) }
            item { ProvisionAdvancedNetworkCard(device, showAdvanced, state.busy, actions) }
        }
    }
}

@Composable
private fun DisconnectedProvisionCard(state: Box32ProvisionUiState, actions: WifiProvisionActions) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        DraarlSettingsSectionTitle("Box32 扫码配网")
        DraarlSettingsGroup {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "扫描 Box32 屏幕上的配网二维码，App 将自动连接设备热点并为您配置 Wi-Fi 或 4G。",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    "首次开机自动显示二维码，或进入 OLED 的 MENU → NETWORK → WiFi → SETUP QR。旧版 BoxV1 请继续使用浏览器蓝牙配网。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                CommandButton(
                    label = if (state.phase == ProvisionConnectionPhase.CONNECTING_AP) {
                        "正在连接设备热点…"
                    } else {
                        "扫描 Box32 配网二维码"
                    },
                    onClick = actions.onScanQr,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.busy,
                    loading = state.phase == ProvisionConnectionPhase.CONNECTING_AP,
                    style = CommandStyle.PRIMARY,
                    leadingIcon = Icons.Default.QrCodeScanner
                )
                CommandButton(
                    label = "已连上设备热点？直接读取设备",
                    onClick = actions.onConnectDirect,
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !state.busy,
                    loading = state.phase == ProvisionConnectionPhase.LOADING_DEVICE,
                    style = CommandStyle.SECONDARY,
                    leadingIcon = Icons.Default.Router
                )
            }
        }
        state.target?.let { target ->
            ManualTargetHintCard(target = target, busy = state.busy, actions = actions)
        }
    }
}

@Composable
private fun ManualTargetHintCard(target: Box32ProvisionTarget, busy: Boolean, actions: WifiProvisionActions) {
    DraarlSettingsGroup {
        Column(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("手动连接备用步骤", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text("热点名称：${target.ssid}", style = MaterialTheme.typography.bodySmall)
            if (target.password.isNotEmpty()) {
                Text("热点密码：${target.password}", style = MaterialTheme.typography.bodySmall)
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (target.password.isNotEmpty()) {
                    CommandButton(
                        label = "复制密码",
                        onClick = { actions.onCopyPassword(target.password) },
                        modifier = Modifier.weight(1f),
                        enabled = !busy
                    )
                }
                CommandButton(
                    label = "Wi-Fi 设置",
                    onClick = actions.onOpenSystemWifi,
                    modifier = Modifier.weight(1f),
                    enabled = !busy
                )
            }
            CommandButton(
                label = "我已手动连上，读取设备",
                onClick = actions.onConnectDirect,
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
                style = CommandStyle.PRIMARY
            )
        }
    }
}

@Composable
private fun WifiCredentialDialog(
    initialSsid: String,
    requirePassword: Boolean,
    busy: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String, String) -> Unit
) {
    var ssid by remember(initialSsid) { mutableStateOf(initialSsid) }
    var password by remember(initialSsid) { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }

    DraarlDialog(
        title = if (initialSsid.isBlank()) "手动添加 Wi-Fi" else "连接 $initialSsid",
        onDismissRequest = onDismiss,
        dismissAction = DraarlAction("取消", onDismiss, enabled = !busy),
        confirmAction = DraarlAction(
            label = "保存并连接",
            onClick = { onSubmit(ssid, password) },
            enabled = !busy && ssid.isNotBlank(),
            style = CommandStyle.PRIMARY
        )
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = ssid,
                onValueChange = { ssid = it },
                label = { Text("Wi-Fi 名称（SSID）") },
                singleLine = true,
                readOnly = initialSsid.isNotBlank(),
                modifier = Modifier.fillMaxWidth()
            )
            if (requirePassword || initialSsid.isBlank()) {
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Wi-Fi 密码（开放网络可留空）") },
                    singleLine = true,
                    visualTransformation = if (showPassword) {
                        VisualTransformation.None
                    } else {
                        PasswordVisualTransformation()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("显示密码", style = MaterialTheme.typography.bodySmall)
                    Switch(checked = showPassword, onCheckedChange = { showPassword = it })
                }
            } else {
                Text(
                    "该网络为开放网络，无需输入密码。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
