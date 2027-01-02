package cn.silverdragon.draarl.ui.screens

import cn.silverdragon.draarl.tools.provision.Box32ScanNetwork

internal data class WifiProvisionActions(
    val onBack: () -> Unit,
    val onClearScanError: () -> Unit,
    val onClearControllerFeedback: () -> Unit,
    val onScanQr: () -> Unit,
    val onConnectDirect: () -> Unit,
    val onOpenSystemWifi: () -> Unit,
    val onCopyPassword: (String) -> Unit,
    val onRefreshStatus: () -> Unit,
    val onScanNearbyWifi: () -> Unit,
    val onPickNetwork: (Box32ScanNetwork) -> Unit,
    val onManualAddWifi: () -> Unit,
    val onConnectSaved: (String) -> Unit,
    val onDeleteSaved: (String) -> Unit,
    val onToggleAdvanced: () -> Unit,
    val onSaveAdvanced: (Boolean, Boolean, String, String) -> Unit,
    val onDisconnect: () -> Unit,
    val onBindCode: (String) -> Unit
)
