package cn.silverdragon.draarl.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CellTower
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cn.silverdragon.draarl.tools.provision.Box32DeviceStatus
import cn.silverdragon.draarl.tools.provision.Box32ProvisionUiState
import cn.silverdragon.draarl.tools.provision.Box32ScanNetwork
import cn.silverdragon.draarl.tools.provision.Box32WifiProfile
import cn.silverdragon.draarl.ui.components.CommandButton
import cn.silverdragon.draarl.ui.components.CommandStyle
import cn.silverdragon.draarl.ui.components.DraarlSettingsGroup
import cn.silverdragon.draarl.ui.components.DraarlSettingsSectionTitle
import cn.silverdragon.draarl.ui.components.StatusIndicator
import cn.silverdragon.draarl.ui.components.StatusTone

@Composable
internal fun ProvisionDeviceStatusCard(device: Box32DeviceStatus, busy: Boolean, actions: WifiProvisionActions) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DraarlSettingsSectionTitle("已连接设备")
        DraarlSettingsGroup {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ProvisionDeviceHeaderRow(device)
                Text(
                    deviceNetworkSummary(device),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (device.bindingCode.isNotBlank()) {
                    ProvisionBindingBanner(device.bindingCode, actions.onBindCode)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CommandButton(
                        label = "刷新状态",
                        onClick = actions.onRefreshStatus,
                        modifier = Modifier.weight(1f),
                        enabled = !busy,
                        leadingIcon = Icons.Default.Refresh
                    )
                    CommandButton(
                        label = "断开热点",
                        onClick = actions.onDisconnect,
                        modifier = Modifier.weight(1f),
                        enabled = !busy,
                        style = CommandStyle.DANGER,
                        leadingIcon = Icons.Default.WifiOff
                    )
                }
            }
        }
    }
}

@Composable
private fun ProvisionDeviceHeaderRow(device: Box32DeviceStatus) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "${device.model.ifBlank { "Box32" }} ${device.version}".trim(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            if (device.mac.isNotBlank()) {
                Text(
                    "MAC ${device.mac}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        val online = device.wifiConnected || device.link == "cellular"
        StatusIndicator(
            text = deviceLinkLabel(device),
            tone = if (online) StatusTone.CONNECTED else StatusTone.WARNING
        )
    }
}

@Composable
private fun ProvisionBindingBanner(bindingCode: String, onBindCode: (String) -> Unit) {
    HorizontalDivider()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text("设备待绑定", style = MaterialTheme.typography.labelLarge)
            Text(
                "绑定码：$bindingCode",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
        Button(
            onClick = { onBindCode(bindingCode) },
            shape = MaterialTheme.shapes.small,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
        ) {
            Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(6.dp))
            Text("去绑定")
        }
    }
}

@Composable
internal fun ProvisionNearbyWifiCard(
    state: Box32ProvisionUiState,
    device: Box32DeviceStatus,
    actions: WifiProvisionActions
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DraarlSettingsSectionTitle("配置 Wi-Fi（仅支持 2.4 GHz）")
        DraarlSettingsGroup {
            Column(
                modifier = Modifier.fillMaxWidth().padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CommandButton(
                        label = if (state.scanningWifi) "扫描中…" else "扫描附近 Wi-Fi",
                        onClick = actions.onScanNearbyWifi,
                        modifier = Modifier.weight(1f),
                        enabled = device.wifiEnabled && !state.scanningWifi && !state.busy,
                        loading = state.scanningWifi,
                        style = CommandStyle.PRIMARY,
                        leadingIcon = Icons.Default.Wifi
                    )
                    CommandButton(
                        label = "手动输入",
                        onClick = actions.onManualAddWifi,
                        modifier = Modifier.weight(1f),
                        enabled = !state.busy
                    )
                }
                Text(
                    "户外如连接本机热点，建议直接点击「手动输入」填写手机热点名称和密码。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (state.scannedNetworks.isNotEmpty()) {
                    HorizontalDivider()
                    val savedSsids = device.profiles.mapTo(mutableSetOf(), Box32WifiProfile::ssid)
                    state.scannedNetworks.forEachIndexed { index, network ->
                        NearbyNetworkRow(
                            network = network,
                            saved = network.ssid in savedSsids,
                            enabled = !state.busy,
                            onClick = { actions.onPickNetwork(network) }
                        )
                        if (index < state.scannedNetworks.lastIndex) HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun NearbyNetworkRow(network: Box32ScanNetwork, saved: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(enabled = enabled, onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (network.secure) Icons.Default.Lock else Icons.Default.LockOpen,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(network.ssid, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            val statusText = when {
                saved -> "已保存"
                network.secure -> "需要密码"
                else -> "开放网络"
            }
            Text(
                "$statusText · ${network.rssi} dBm",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text("配置", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
internal fun ProvisionSavedProfilesCard(
    profiles: List<Box32WifiProfile>,
    busy: Boolean,
    actions: WifiProvisionActions
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DraarlSettingsSectionTitle("已保存网络（${profiles.size} / 8）")
        DraarlSettingsGroup {
            if (profiles.isEmpty()) {
                Text(
                    "尚未保存任何 Wi-Fi 网络。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(14.dp)
                )
            } else {
                Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
                    profiles.forEachIndexed { index, profile ->
                        SavedProfileRow(
                            profile = profile,
                            busy = busy,
                            onConnect = { actions.onConnectSaved(profile.ssid) },
                            onDelete = { actions.onDeleteSaved(profile.ssid) }
                        )
                        if (index < profiles.lastIndex) HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedProfileRow(profile: Box32WifiProfile, busy: Boolean, onConnect: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(profile.ssid, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            val detail = if (profile.connected) {
                val rssiText = profile.rssi?.let { " · $it dBm" }.orEmpty()
                "当前已连接$rssiText"
            } else {
                "断网后自动重连"
            }
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!profile.connected) {
            OutlinedButton(
                onClick = onConnect,
                enabled = !busy,
                shape = MaterialTheme.shapes.small,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text("连接")
            }
        }
        IconButton(onClick = onDelete, enabled = !busy) {
            Icon(Icons.Default.Delete, contentDescription = "删除 ${profile.ssid}")
        }
    }
}

@Composable
internal fun ProvisionAdvancedNetworkCard(
    device: Box32DeviceStatus,
    expanded: Boolean,
    busy: Boolean,
    actions: WifiProvisionActions
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        DraarlSettingsGroup {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable(onClick = actions.onToggleAdvanced),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.CellTower,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("4G / 服务器高级设置", style = MaterialTheme.typography.titleSmall)
                    }
                    Text(
                        if (expanded) "收起" else "展开",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                if (expanded) {
                    HorizontalDivider()
                    AdvancedNetworkFormBody(device = device, busy = busy, onSave = actions.onSaveAdvanced)
                }
            }
        }
    }
}

@Composable
private fun AdvancedNetworkFormBody(
    device: Box32DeviceStatus,
    busy: Boolean,
    onSave: (Boolean, Boolean, String, String) -> Unit
) {
    var wifiEnabled by remember(device.wifiEnabled) { mutableStateOf(device.wifiEnabled) }
    var cellularEnabled by remember(device.cellularEnabled) { mutableStateOf(device.cellularEnabled) }
    var apiUrl by remember(device.apiUrl) { mutableStateOf(device.apiUrl) }
    var apn by remember(device.apn) { mutableStateOf(device.apn) }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text("启用 Wi-Fi", style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = wifiEnabled,
            onCheckedChange = { checked ->
                wifiEnabled = checked
                if (checked) cellularEnabled = false
            },
            enabled = !busy
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text("启用 4G（开启后关闭 Wi-Fi 并重启）", style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = cellularEnabled,
            onCheckedChange = { checked ->
                cellularEnabled = checked
                if (checked) wifiEnabled = false
            },
            enabled = !busy
        )
    }
    OutlinedTextField(
        value = apiUrl,
        onValueChange = { apiUrl = it },
        label = { Text("服务器地址") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        enabled = !busy
    )
    OutlinedTextField(
        value = apn,
        onValueChange = { apn = it },
        label = { Text("4G APN（默认 auto）") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        enabled = !busy
    )
    CommandButton(
        label = "保存高级设置",
        onClick = { onSave(wifiEnabled, cellularEnabled, apiUrl, apn) },
        modifier = Modifier.fillMaxWidth(),
        enabled = !busy,
        style = CommandStyle.PRIMARY
    )
}

private fun deviceLinkLabel(device: Box32DeviceStatus): String = when {
    device.wifiConnected -> "Wi-Fi 已连"
    device.link == "cellular" -> "4G 在线"
    device.restarting -> "重启中"
    else -> "等待联网"
}

private fun deviceNetworkSummary(device: Box32DeviceStatus): String = when {
    device.wifiConnected -> "已连接 ${device.wifiSsid} · IP ${device.ip} · ${device.wifiRssi} dBm"
    device.link == "cellular" -> "4G 已联网 · IP ${device.ip} ${device.cellularOperator}".trim()
    device.serverBound && device.callsign.isNotBlank() -> "当前未连外网 · 已绑定 ${device.callsign}"
    else -> "当前通过配网热点 ${device.setupSsid.ifBlank { "192.168.4.1" }} 连接"
}
