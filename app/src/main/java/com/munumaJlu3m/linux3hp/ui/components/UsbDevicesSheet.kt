package com.munumaJlu3m.linux3hp.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.munumaJlu3m.linux3hp.R
import com.munumaJlu3m.linux3hp.core.UsbDeviceInfo
import com.munumaJlu3m.linux3hp.core.UsbPassthroughManager
import com.munumaJlu3m.linux3hp.ui.theme.LocalMonoPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsbDevicesSheet(
    usbManager: UsbPassthroughManager,
    adbPort: Int,
    onDismiss: () -> Unit
) {
    val palette = LocalMonoPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var refreshTick by remember { mutableIntStateOf(0) }
    var devices by remember { mutableStateOf<List<UsbDeviceInfo>>(emptyList()) }
    var adbLive by remember { mutableStateOf(false) }

    LaunchedEffect(refreshTick) {
        devices = usbManager.listDevices()
        adbLive = withContext(Dispatchers.IO) { usbManager.isLocalAdbListening(adbPort) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.statusBarsPadding(),
        containerColor = palette.surface,
        contentColor = palette.textPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 22.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.usb_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.textPrimary
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.border, RoundedCornerShape(999.dp))
                        .clickable { refreshTick++ }
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.usb_refresh),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textPrimary
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surfaceElevated)
                    .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "ADB 127.0.0.1:$adbPort · " + if (adbLive) "ONLINE" else "OFFLINE",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textPrimary
                )
                Text(
                    text = "3hp-usb-serial ${if (usbManager.serialBridgePort > 0) usbManager.serialBridgePort else 4720} /dev/ttyUSB0",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = palette.textSecondary
                )
            }

            if (devices.isEmpty()) {
                Text(
                    text = stringResource(R.string.usb_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary
                )
            } else {
                devices.forEach { dev ->
                    val bridged = usbManager.bridgedDeviceName == dev.deviceName && usbManager.serialBridgePort > 0
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(palette.surfaceElevated)
                            .border(1.dp, if (bridged) palette.textPrimary else palette.border, RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = dev.productName,
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = palette.textPrimary
                                )
                                val tag = when {
                                    dev.isSerialAdapter -> "Serial / ESP32 / Arduino"
                                    dev.isMassStorage -> "Mass Storage"
                                    else -> "USB Class ${dev.deviceClass}"
                                }
                                Text(
                                    text = String.format("%04X:%04X · %s", dev.vendorId, dev.productId, tag),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textSecondary
                                )
                            }
                            if (dev.isSerialAdapter) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(if (bridged) palette.surface else palette.accentBg)
                                        .border(1.dp, palette.textPrimary, RoundedCornerShape(999.dp))
                                        .clickable {
                                            when {
                                                !dev.hasPermission -> usbManager.requestPermission(dev.deviceName)
                                                bridged -> usbManager.stopSerialBridge()
                                                else -> usbManager.startSerialBridge(dev.deviceName)
                                            }
                                            refreshTick++
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp)
                                ) {
                                    Text(
                                        text = when {
                                            !dev.hasPermission -> stringResource(R.string.usb_grant)
                                            bridged -> "Stop :${usbManager.serialBridgePort}"
                                            else -> stringResource(R.string.usb_bridge)
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (bridged) palette.textPrimary else palette.accentFg
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
