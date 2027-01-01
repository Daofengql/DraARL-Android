package cn.silverdragon.draarl.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import cn.silverdragon.draarl.data.NET_RADIO_TOT_OPTIONS
import cn.silverdragon.draarl.data.NetRadioConfigValues

@Composable
internal fun NetRadioDeviceConfigSection(values: NetRadioConfigValues, onChange: (NetRadioConfigValues) -> Unit) {
    HorizontalDivider()
    Text("公网对讲机本地行为", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    NetRadioSwitchRow("点按切换发射", "开启后按一次开始发射，再按一次停止", values.pttToggleMode) {
        onChange(values.copy(pttToggleMode = it))
    }
    NetRadioSwitchRow("音量下键作 PTT", "无专用 PTT 键或单手操作时使用", values.volDownAsPtt) {
        onChange(values.copy(volDownAsPtt = it))
    }
    NetRadioSwitchRow("外放扬声器", "关闭后使用听筒播放语音", values.speakerphone) {
        onChange(values.copy(speakerphone = it))
    }
    NetRadioSwitchRow("PTT 提示音", "开始或结束发射时播放提示音", values.rogerBeep) {
        onChange(values.copy(rogerBeep = it))
    }
    NetRadioSwitchRow("TTS 语音播报", "切组或连接状态变化时语音提示", values.ttsEnabled) {
        onChange(values.copy(ttsEnabled = it))
    }
    TotSecondsDropdown(
        selectedSeconds = values.totSeconds,
        onSelect = { onChange(values.copy(totSeconds = it)) }
    )
}

@Composable
private fun NetRadioSwitchRow(title: String, detail: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun TotSecondsDropdown(selectedSeconds: Int, onSelect: (Int) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    val selectedLabel = NET_RADIO_TOT_OPTIONS.firstOrNull { it.value == selectedSeconds }?.label
        ?: "$selectedSeconds 秒"
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
            Text("发射超时保护 (TOT)：$selectedLabel")
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 320.dp)
        ) {
            NET_RADIO_TOT_OPTIONS.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option.label) },
                    onClick = {
                        expanded = false
                        onSelect(option.value)
                    }
                )
            }
        }
    }
}
