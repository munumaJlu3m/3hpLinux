package com.munumaJlu3m.linux3hp.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileOpen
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.munumaJlu3m.linux3hp.R
import com.munumaJlu3m.linux3hp.core.DetectedGpuInfo
import com.munumaJlu3m.linux3hp.core.GpuDriverProfile
import com.munumaJlu3m.linux3hp.ui.theme.LocalMonoPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GpuDriversSheet(
    detectedGpu: DetectedGpuInfo?,
    drivers: List<GpuDriverProfile>,
    selectedDriverId: String,
    recommendedDriverId: String?,
    onSelectDriver: (GpuDriverProfile) -> Unit,
    onImportZip: (Uri) -> Unit,
    onDownloadUrl: (String, String) -> Unit,
    onRemoveCustom: (GpuDriverProfile) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalMonoPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var urlInput by remember { mutableStateOf("") }
    var nameInput by remember { mutableStateOf("") }

    val zipLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) onImportZip(uri)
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
            Text(
                text = stringResource(R.string.gpu_manager_title),
                style = MaterialTheme.typography.titleLarge,
                color = palette.textPrimary
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.surfaceElevated)
                    .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = detectedGpu?.vendor?.name ?: "DETECTING",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = palette.textPrimary
                )
                Text(
                    text = "${detectedGpu?.glVendor.orEmpty()} · ${detectedGpu?.glRenderer.orEmpty()}",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
                val nodes = buildList {
                    if (detectedGpu?.hasKgsl == true) add("kgsl")
                    if (detectedGpu?.hasMaliNode == true) add("mali0")
                    if (detectedGpu?.hasDriNode == true) add("dri")
                }.ifEmpty { listOf("software") }.joinToString(" · ")
                Text(
                    text = nodes,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary
                )
            }

            drivers.forEach { profile ->
                val active = profile.id == selectedDriverId
                val recommended = profile.id == recommendedDriverId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (active) palette.accentBg else palette.surfaceElevated)
                        .border(1.dp, if (active) palette.accentBg else palette.border, RoundedCornerShape(16.dp))
                        .clickable { onSelectDriver(profile) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = profile.name,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = if (active) palette.accentFg else palette.textPrimary
                            )
                            if (recommended) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .border(
                                            1.dp,
                                            if (active) palette.accentFg else palette.textPrimary,
                                            RoundedCornerShape(999.dp)
                                        )
                                        .padding(horizontal = 7.dp, vertical = 2.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.gpu_recommended),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (active) palette.accentFg else palette.textSecondary
                                    )
                                }
                            }
                        }
                        Text(
                            text = "${profile.backend.name} · ${profile.version}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (active) palette.accentFg.copy(alpha = 0.78f) else palette.textSecondary
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (!profile.isBuiltIn) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = null,
                                tint = if (active) palette.accentFg else palette.textSecondary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { onRemoveCustom(profile) }
                                    .padding(6.dp)
                            )
                        }
                        if (active) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = palette.accentFg
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.surfaceElevated)
                    .border(1.dp, palette.border, RoundedCornerShape(999.dp))
                    .clickable { zipLauncher.launch(arrayOf("application/zip", "*/*")) }
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(imageVector = Icons.Rounded.FileOpen, contentDescription = null, tint = palette.textPrimary)
                Text(
                    text = "  ${stringResource(R.string.gpu_import_zip)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textPrimary
                )
            }

            val fieldColors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = palette.textPrimary,
                unfocusedBorderColor = palette.border,
                focusedTextColor = palette.textPrimary,
                unfocusedTextColor = palette.textPrimary,
                cursorColor = palette.textPrimary
            )
            OutlinedTextField(
                value = nameInput,
                onValueChange = { nameInput = it },
                singleLine = true,
                placeholder = { Text("Turnip 25.x") },
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                singleLine = true,
                placeholder = { Text("https://.../turnip.zip") },
                shape = RoundedCornerShape(14.dp),
                colors = fieldColors,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (urlInput.isNotBlank()) palette.accentBg else palette.surfaceElevated)
                    .clickable(enabled = urlInput.isNotBlank()) {
                        onDownloadUrl(urlInput, nameInput)
                        urlInput = ""
                        nameInput = ""
                    }
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Download,
                    contentDescription = null,
                    tint = if (urlInput.isNotBlank()) palette.accentFg else palette.textSecondary
                )
                Text(
                    text = "  ${stringResource(R.string.gpu_download_zip)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (urlInput.isNotBlank()) palette.accentFg else palette.textSecondary
                )
            }
        }
    }
}
