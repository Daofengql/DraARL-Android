package cn.silverdragon.draarl.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import cn.silverdragon.draarl.AppController
import cn.silverdragon.draarl.data.QrPayload
import cn.silverdragon.draarl.ui.components.CommandStyle
import cn.silverdragon.draarl.ui.components.DraarlAction
import cn.silverdragon.draarl.ui.components.DraarlDialog
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions

@Composable
internal fun rememberQrScannerHost(controller: AppController, onBindCode: (String) -> Unit): () -> Unit {
    val launcher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val raw = result.contents ?: return@rememberLauncherForActivityResult
        when (val payload = QrPayload.parse(raw)) {
            is QrPayload.WebLogin -> controller.scanWebQrLogin(payload.token)
            is QrPayload.DeviceBind -> onBindCode(payload.code)
            is QrPayload.WifiProvision -> controller.openWifiProvision(payload)
            null -> controller.showNotice("无法识别的二维码")
        }
    }

    return {
        launcher.launch(
            ScanOptions()
                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                .setPrompt("对准设备配网、绑定或 Web 登录二维码")
                .setBeepEnabled(true)
                .setOrientationLocked(true)
        )
    }
}

@Composable
internal fun QrLoginConfirmDialogHost(controller: AppController) {
    controller.qrLoginScan?.let { info ->
        DraarlDialog(
            title = "确认登录 Web 控制台",
            onDismissRequest = { controller.dismissWebQrLogin(reject = true) },
            dismissAction = DraarlAction(
                label = "取消",
                onClick = { controller.dismissWebQrLogin(reject = true) },
                enabled = !controller.qrLoginBusy
            ),
            confirmAction = DraarlAction(
                label = if (controller.qrLoginBusy) "确认中..." else "确认登录",
                onClick = controller::confirmWebQrLogin,
                enabled = !controller.qrLoginBusy,
                style = CommandStyle.PRIMARY
            )
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "您正在授权网页端登录当前账号，请核对以下信息：",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                if (info.clientIp.isNotBlank()) {
                    Text("IP 地址：${info.clientIp}", style = MaterialTheme.typography.bodySmall)
                }
                if (info.ipLocation.isNotBlank()) {
                    Text("归属地：${info.ipLocation}", style = MaterialTheme.typography.bodySmall)
                }
                if (info.userAgent.isNotBlank()) {
                    Text(
                        "设备/浏览器：${info.userAgent}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
