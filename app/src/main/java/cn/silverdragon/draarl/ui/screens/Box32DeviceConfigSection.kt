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
import androidx.compose.material3.Slider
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
import cn.silverdragon.draarl.data.BLE_KEY_OPTIONS
import cn.silverdragon.draarl.data.Box32ConfigValues
import cn.silverdragon.draarl.data.IntConfigOption
import cn.silverdragon.draarl.data.OLED_BRIGHTNESS_MAX
import cn.silverdragon.draarl.data.OLED_BRIGHTNESS_MIN
import cn.silverdragon.draarl.data.OLED_BRIGHTNESS_STEP
import cn.silverdragon.draarl.data.OLED_SLEEP_OPTIONS
import cn.silverdragon.draarl.data.normalizeOledBrightness
import kotlin.math.roundToInt

@Composable
internal fun Box32DeviceConfigSection(values: Box32ConfigValues, onChange: (Box32ConfigValues) -> Unit) {
    val brightnessSteps = (OLED_BRIGHTNESS_MAX - OLED_BRIGHTNESS_MIN) / OLED_BRIGHTNESS_STEP - 1
    HorizontalDivider()
    Text("屏幕与蓝牙 PTT", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    Column {
        Row(Modifier.fillMaxWidth()) {
            Text("OLED 亮度", modifier = Modifier.weight(1f))
            Text(
                "${values.oledBrightness}%",
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
        Slider(
            value = values.oledBrightness.toFloat(),
            onValueChange = { onChange(values.copy(oledBrightness = normalizeOledBrightness(it.roundToInt()))) },
            valueRange = OLED_BRIGHTNESS_MIN.toFloat()..OLED_BRIGHTNESS_MAX.toFloat(),
            steps = brightnessSteps
        )
    }
    IntOptionDropdown(
        label = "自动息屏",
        selectedText = oledSleepLabel(values.oledSleepSeconds),
        options = OLED_SLEEP_OPTIONS,
        enabled = true,
        onSelect = { onChange(values.copy(oledSleepSeconds = it)) }
    )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("BLE 蓝牙 PTT")
            Text(
                "通过蓝牙键盘按键远程触发 PTT",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = values.bleEnabled,
            onCheckedChange = { onChange(values.copy(bleEnabled = it)) }
        )
    }
    IntOptionDropdown(
        label = "BLE 按键",
        selectedText = bleKeyLabel(values.bleKey),
        options = BLE_KEY_OPTIONS,
        enabled = values.bleEnabled,
        onSelect = { onChange(values.copy(bleKey = it)) }
    )
}

@Composable
private fun IntOptionDropdown(
    label: String,
    selectedText: String,
    options: List<IntConfigOption>,
    enabled: Boolean,
    onSelect: (Int) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedButton(
            onClick = { expanded = true },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("$label：$selectedText")
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            modifier = Modifier.heightIn(max = 320.dp)
        ) {
            options.forEach { option ->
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

private fun oledSleepLabel(seconds: Int): String =
    OLED_SLEEP_OPTIONS.firstOrNull { it.value == seconds }?.label ?: "$seconds 秒"

private fun bleKeyLabel(key: Int): String = BLE_KEY_OPTIONS.firstOrNull { it.value == key }?.label ?: "HID $key"
