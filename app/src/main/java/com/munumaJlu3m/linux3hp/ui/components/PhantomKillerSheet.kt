package com.munumaJlu3m.linux3hp.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.provider.Settings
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.munumaJlu3m.linux3hp.core.PhantomKillerHelper
import com.munumaJlu3m.linux3hp.ui.theme.LocalMonoPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PhantomKillerSheet(
    rootAvailable: Boolean,
    onDismiss: () -> Unit
) {
    val palette = LocalMonoPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var refreshTick by remember { mutableIntStateOf(0) }
    var resultText by remember { mutableStateOf<String?>(null) }

    val status = remember(refreshTick, rootAvailable) {
        PhantomKillerHelper.inspect(context, rootAvailable)
    }

    fun copy(label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
        resultText = "Copied: $label"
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
            Text(
                text = stringResource(R.string.phantom_title),
                style = MaterialTheme.typography.titleLarge,
                color = palette.textPrimary
            )

            Text(
                text = stringResource(R.string.phantom_desc),
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surfaceElevated)
                    .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StatusLine("Android 12+", if (status.android12Plus) "Affected" else "Not needed")
                StatusLine(
                    "Phantom Monitor",
                    when (status.monitoringEnabled) {
                        false -> "DISABLED"
                        true -> "ACTIVE"
                        null -> "UNKNOWN"
                    }
                )
                StatusLine(
                    "Shizuku",
                    when {
                        status.shizukuAuthorized -> "AUTHORIZED"
                        status.shizukuRunning -> "RUNNING"
                        status.shizukuInstalled -> "INSTALLED"
                        else -> "NOT INSTALLED"
                    }
                )
                StatusLine("Root", if (status.rootAvailable) "AVAILABLE" else "NO")
            }

            if (status.shizukuRunning && !status.shizukuAuthorized) {
                PillButton(stringResource(R.string.phantom_request_shizuku), filled = true) {
                    PhantomKillerHelper.requestShizukuPermission()
                    refreshTick++
                }
            }

            if (status.shizukuAuthorized) {
                PillButton(stringResource(R.string.phantom_apply_shizuku), filled = true) {
                    scope.launch {
                        val res = withContext(Dispatchers.IO) { PhantomKillerHelper.applyViaShizuku() }
                        resultText = res.getOrElse { it.message ?: "Shizuku error" }
                        refreshTick++
                    }
                }
            }

            if (status.rootAvailable) {
                PillButton(stringResource(R.string.phantom_apply_root), filled = !status.shizukuAuthorized) {
                    scope.launch {
                        val res = withContext(Dispatchers.IO) { PhantomKillerHelper.applyViaRoot() }
                        resultText = res.getOrElse { it.message ?: "Root error" }
                        refreshTick++
                    }
                }
            }

            PillButton(stringResource(R.string.phantom_open_dev_opts), filled = false) {
                runCatching {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surfaceElevated)
                    .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                    .clickable { copy("Wireless ADB cmd", PhantomKillerHelper.DISABLE_COMMAND) }
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Wireless ADB (tap to copy)",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.textSecondary
                )
                Text(
                    text = PhantomKillerHelper.DISABLE_COMMAND,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = palette.textPrimary
                )
            }

            if (!resultText.isNullOrBlank()) {
                Text(
                    text = resultText.orEmpty(),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary
                )
            }
        }
    }
}

@Composable
private fun StatusLine(label: String, value: String) {
    val palette = LocalMonoPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = palette.textPrimary
        )
    }
}

@Composable
private fun PillButton(label: String, filled: Boolean, onClick: () -> Unit) {
    val palette = LocalMonoPalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(999.dp))
            .background(if (filled) palette.accentBg else palette.surfaceElevated)
            .border(1.dp, palette.border, RoundedCornerShape(999.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (filled) palette.accentFg else palette.textPrimary
        )
    }
}
