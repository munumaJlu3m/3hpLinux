package com.munumaJlu3m.linux3hp.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.munumaJlu3m.linux3hp.R
import com.munumaJlu3m.linux3hp.core.RemoteDisplayServer
import com.munumaJlu3m.linux3hp.core.StreamMode
import com.munumaJlu3m.linux3hp.ui.theme.LocalMonoPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteDisplaySheet(
    isRunning: Boolean,
    port: Int,
    viewerCount: Int,
    initialPin: String,
    streamMode: StreamMode,
    effectiveFps: Int,
    onSelectStreamMode: (StreamMode) -> Unit,
    onStart: (port: Int, pin: String) -> Unit,
    onStop: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalMonoPalette.current
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var pinInput by remember(initialPin) { mutableStateOf(initialPin) }
    val ips = remember(isRunning) { RemoteDisplayServer.localIpv4Addresses() }
    val wifiUrl = "http://${ips.firstOrNull() ?: "127.0.0.1"}:$port"
    val usbCmd = "adb forward tcp:$port tcp:$port"
    val usbUrl = "http://127.0.0.1:$port"

    fun copy(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.cast_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.textPrimary
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(if (isRunning) palette.accentBg else palette.surfaceElevated)
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = if (isRunning) "LIVE · $viewerCount" else "OFF",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isRunning) palette.accentFg else palette.textSecondary
                    )
                }
            }

            Text(
                text = stringResource(R.string.cast_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )

            OptionGroup(
                title = stringResource(R.string.cast_codec_label),
                options = listOf(
                    StreamMode.AUTO_H264 to "H.264 (${effectiveFps} FPS)",
                    StreamMode.MJPEG to "MJPEG"
                ),
                selected = streamMode,
                onSelect = onSelectStreamMode
            )

            OutlinedTextField(
                value = pinInput,
                onValueChange = { pinInput = it.filter { ch -> ch.isDigit() || ch.isLetter() }.take(12) },
                singleLine = true,
                placeholder = { Text(stringResource(R.string.cast_pin_hint)) },
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.textPrimary,
                    unfocusedBorderColor = palette.border,
                    focusedTextColor = palette.textPrimary,
                    unfocusedTextColor = palette.textPrimary,
                    cursorColor = palette.textPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (isRunning) palette.surfaceElevated else palette.accentBg)
                    .border(1.dp, palette.textPrimary, RoundedCornerShape(999.dp))
                    .clickable {
                        if (isRunning) onStop() else onStart(port, pinInput)
                    }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isRunning) stringResource(R.string.cast_stop) else stringResource(R.string.cast_start),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isRunning) palette.textPrimary else palette.accentFg
                )
            }

            CastInfoRow(
                label = "Wi-Fi",
                value = wifiUrl,
                onCopy = { copy("Wi-Fi URL", wifiUrl) }
            )
            CastInfoRow(
                label = "USB (ADB)",
                value = "$usbCmd\n$usbUrl",
                onCopy = { copy("ADB Forward", usbCmd) }
            )
        }
    }
}

@Composable
private fun CastInfoRow(
    label: String,
    value: String,
    onCopy: () -> Unit
) {
    val palette = LocalMonoPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfaceElevated)
            .border(1.dp, palette.border, RoundedCornerShape(16.dp))
            .clickable { onCopy() }
            .padding(14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = palette.textSecondary
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                color = palette.textPrimary
            )
        }
        Icon(
            imageVector = Icons.Rounded.ContentCopy,
            contentDescription = null,
            tint = palette.textSecondary
        )
    }
}
