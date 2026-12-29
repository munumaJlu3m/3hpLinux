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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.munumaJlu3m.linux3hp.R
import com.munumaJlu3m.linux3hp.core.AppLanguage
import com.munumaJlu3m.linux3hp.core.BsdDisplayMode
import com.munumaJlu3m.linux3hp.core.DistroStatus
import com.munumaJlu3m.linux3hp.core.InstalledInstance
import com.munumaJlu3m.linux3hp.core.ResourceSample
import com.munumaJlu3m.linux3hp.core.SharedFolder
import com.munumaJlu3m.linux3hp.core.SnapshotEntry
import com.munumaJlu3m.linux3hp.core.StorageLocation
import com.munumaJlu3m.linux3hp.core.StorageManager
import com.munumaJlu3m.linux3hp.core.StorageVolumeOption
import com.munumaJlu3m.linux3hp.ui.theme.LocalMonoPalette
import java.io.File

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DistroInfoSheet(
    instance: InstalledInstance,
    language: AppLanguage,
    freeDeviceBytes: Long,
    resourceHistory: List<ResourceSample>,
    storageVolumes: List<StorageVolumeOption>,
    storageManager: StorageManager,
    guestBaseDir: File,
    defaultSftpPort: Int,
    onRefreshStats: (String) -> Unit,
    onLaunch: (forceCli: Boolean) -> Unit,
    onStop: () -> Unit,
    onClone: () -> Unit,
    onCompress: () -> Unit,
    onDecompress: () -> Unit,
    onCleanCache: () -> Unit,
    onCreateSnapshot: (String) -> Unit,
    onRestoreSnapshot: (SnapshotEntry) -> Unit,
    onDeleteSnapshot: (SnapshotEntry) -> Unit,
    onExportToUri: (Uri) -> Unit,
    onMoveStorage: (StorageLocation, String?) -> Unit,
    onUpdateInstance: ((InstalledInstance) -> InstalledInstance) -> Unit,
    onAddSharedFolder: (SharedFolder) -> Unit,
    onRemoveSharedFolder: (String) -> Unit,
    onSyncSharedFolder: (SharedFolder) -> Unit,
    onOpenTaskManager: () -> Unit,
    onOpenDoctor: () -> Unit,
    onUninstall: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalMonoPalette.current
    val neverText = stringResource(R.string.stats_never)
    val unlimitedText = stringResource(R.string.quota_unlimited)

    var showFiles by remember { mutableStateOf(false) }
    var showSharedFolders by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zstd")
    ) { uri: Uri? ->
        if (uri != null) {
            onExportToUri(uri)
        }
    }

    LaunchedEffect(instance.instanceId) {
        onRefreshStats(instance.instanceId)
    }

    val latestSample = resourceHistory.lastOrNull()
    val cpuValues = resourceHistory.map { it.cpuPercent }
    val ramValues = resourceHistory.map { it.ramUsedMb }
    val fpsValues = resourceHistory.map { it.fps }
    val maxRam = (latestSample?.ramTotalMb ?: 4096f).coerceAtLeast(ramValues.maxOrNull() ?: 512f)

    AppSheet(
        onDismiss = onDismiss,
        title = instance.displayName
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                DistroGlyph(distroId = instance.distroId, family = instance.family, size = 48.dp)
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${instance.distroName} ${instance.release}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textPrimary
                    )
                    if (instance.isCompressed && instance.originalDiskBytes > 0L) {
                        val saved = (instance.originalDiskBytes - instance.compressedBytes).coerceAtLeast(0L)
                        val pct = ((saved * 100L) / instance.originalDiskBytes).toInt().coerceIn(0, 99)
                        Text(
                            text = stringResource(R.string.stats_saved_fmt, formatByteSize(saved), pct),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.statusRunning
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(100.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.border, RoundedCornerShape(100.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = when {
                            instance.isCompressed -> stringResource(R.string.tag_compressed)
                            instance.isSuspended -> stringResource(R.string.tag_paused)
                            instance.status == DistroStatus.RUNNING -> stringResource(R.string.tag_running)
                            else -> instance.arch.prootArch
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (instance.status == DistroStatus.RUNNING && !instance.isSuspended) {
                            palette.statusRunning
                        } else {
                            palette.textSecondary
                        }
                    )
                }
            }

            if (instance.quotaExceeded) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.statusError, RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.stats_quota_exceeded),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.statusError
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SparklineCard(
                    label = stringResource(R.string.stats_cpu),
                    valueText = "${(latestSample?.cpuPercent ?: 0f).toInt()}%",
                    values = cpuValues,
                    maxValue = 100f,
                    modifier = Modifier.weight(1f)
                )
                SparklineCard(
                    label = stringResource(R.string.stats_ram),
                    valueText = "${(latestSample?.ramUsedMb ?: 0f).toInt()} MB",
                    values = ramValues,
                    maxValue = maxRam,
                    modifier = Modifier.weight(1f)
                )
                SparklineCard(
                    label = stringResource(R.string.stats_fps),
                    valueText = "${(latestSample?.fps ?: 0f).toInt()}",
                    values = fpsValues,
                    maxValue = 60f,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile(
                    label = stringResource(R.string.stats_time_spent),
                    value = formatUsageDuration(instance.totalUsageMillis),
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = stringResource(R.string.stats_launch_count),
                    value = instance.launchCount.toString(),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MetricTile(
                    label = stringResource(R.string.stats_disk_used),
                    value = formatByteSize(instance.diskBytes),
                    modifier = Modifier.weight(1f)
                )
                MetricTile(
                    label = stringResource(R.string.stats_quota),
                    value = if (instance.quotaGb > 0) "${instance.quotaGb} GB" else unlimitedText,
                    modifier = Modifier.weight(1f)
                )
            }

            if (instance.quotaGb > 0) {
                val quotaBytes = instance.quotaGb.toLong() * 1024L * 1024L * 1024L
                val fraction = (instance.diskBytes.toFloat() / quotaBytes.toFloat()).coerceIn(0f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(100.dp)),
                        color = if (instance.quotaExceeded) palette.statusError else palette.textPrimary,
                        trackColor = palette.border,
                        gapSize = 0.dp,
                        drawStopIndicator = {}
                    )
                    Text(
                        text = stringResource(R.string.free_space_fmt, formatByteSize(freeDeviceBytes)),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textTertiary
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ActionChip(stringResource(R.string.action_files)) { showFiles = true }
                ActionChip(stringResource(R.string.action_tasks)) { onOpenTaskManager() }
                ActionChip(stringResource(R.string.action_doctor)) { onOpenDoctor() }
                if (!instance.family.isBsd) {
                    ActionChip(stringResource(R.string.action_shared_folders)) { showSharedFolders = true }
                }
                ActionChip(stringResource(R.string.action_snapshot)) {
                    onCreateSnapshot("Snap ${instance.snapshots.size + 1}")
                }
                ActionChip(stringResource(R.string.action_clone)) {
                    onClone()
                    onDismiss()
                }
                ActionChip(stringResource(R.string.action_export_archive)) {
                    val safeName = instance.displayName.replace(Regex("[^a-zA-Z0-9_-]"), "_")
                    exportLauncher.launch("$safeName.tar.zst")
                }
                if (instance.status != DistroStatus.RUNNING) {
                    ActionChip(
                        stringResource(
                            if (instance.isCompressed) R.string.action_decompress else R.string.action_compress
                        )
                    ) {
                        if (instance.isCompressed) onDecompress() else onCompress()
                        onDismiss()
                    }
                    if (!instance.isCompressed && !instance.family.isBsd) {
                        ActionChip(stringResource(R.string.action_clean_cache)) {
                            onCleanCache()
                        }
                    }
                }
            }

            if (storageVolumes.size > 1 && instance.status != DistroStatus.RUNNING) {
                FlowOptionGroup(
                    title = stringResource(R.string.setup_step_storage),
                    options = storageVolumes.map { vol ->
                        val locLabel = stringResource(
                            if (vol.isRemovable) R.string.storage_external else R.string.storage_internal
                        )
                        vol to "$locLabel (${formatByteSize(vol.freeBytes)})"
                    },
                    selected = storageVolumes.firstOrNull {
                        (instance.storageLocation == StorageLocation.INTERNAL && it.location == StorageLocation.INTERNAL) ||
                            (instance.storageLocation == StorageLocation.EXTERNAL && it.path == instance.externalRootPath)
                    } ?: storageVolumes.first(),
                    onSelect = { vol ->
                        onMoveStorage(
                            vol.location,
                            if (vol.location == StorageLocation.EXTERNAL) vol.path else null
                        )
                    }
                )
            }

            if (instance.family.isBsd) {
                OptionGroup(
                    title = stringResource(R.string.setup_step_bsd_display),
                    options = listOf(
                        BsdDisplayMode.VNC_GUI to stringResource(R.string.bsd_display_vnc),
                        BsdDisplayMode.CONSOLE to stringResource(R.string.bsd_display_console)
                    ),
                    selected = instance.bsdDisplayMode,
                    onSelect = { mode -> onUpdateInstance { it.copy(bsdDisplayMode = mode) } }
                )
                FlowOptionGroup(
                    title = stringResource(R.string.setup_step_qemu_ram),
                    options = listOf(512, 1024, 2048, 3072, 4096).map { it to "$it MB" },
                    selected = instance.qemuRamMb,
                    onSelect = { ram -> onUpdateInstance { it.copy(qemuRamMb = ram) } }
                )
                FlowOptionGroup(
                    title = stringResource(R.string.setup_step_qemu_cpu),
                    options = listOf(1, 2, 4, 6).map { it to "$it" },
                    selected = instance.qemuCpuCores,
                    onSelect = { cpu -> onUpdateInstance { it.copy(qemuCpuCores = cpu) } }
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.surfaceElevated)
                    .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.stats_snapshots),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textSecondary
                )
                if (instance.snapshots.isEmpty()) {
                    Text(
                        text = stringResource(R.string.stats_snapshots_empty),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textTertiary
                    )
                } else {
                    instance.snapshots.forEach { snap ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = snap.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = palette.textPrimary
                                )
                                Text(
                                    text = "${formatByteSize(snap.sizeBytes)} · ${formatTimestamp(snap.createdAtMillis, language, neverText)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textTertiary
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.Restore,
                                    contentDescription = stringResource(R.string.action_restore),
                                    tint = palette.textPrimary,
                                    modifier = Modifier
                                        .size(19.dp)
                                        .clickable {
                                            onRestoreSnapshot(snap)
                                            onDismiss()
                                        }
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = stringResource(R.string.action_delete),
                                    tint = palette.textSecondary,
                                    modifier = Modifier
                                        .size(19.dp)
                                        .clickable { onDeleteSnapshot(snap) }
                                )
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.surfaceElevated)
                    .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            ) {
                StatLine(
                    label = stringResource(R.string.stats_last_launched),
                    value = formatTimestamp(instance.lastLaunchedAtMillis, language, neverText)
                )
                HorizontalDivider(color = palette.border)
                StatLine(
                    label = stringResource(R.string.stats_installed_at),
                    value = formatTimestamp(instance.createdAtMillis, language, neverText)
                )
                HorizontalDivider(color = palette.border)
                StatLine(
                    label = stringResource(R.string.stats_environment),
                    value = if (instance.family.isBsd) {
                        val deLabel = stringResource(desktopEnvRes(instance.desktopEnv))
                        val modeLabel = stringResource(
                            if (instance.bsdDisplayMode == BsdDisplayMode.VNC_GUI) R.string.bsd_display_vnc
                            else R.string.bsd_display_console
                        )
                        "$deLabel · $modeLabel"
                    } else {
                        stringResource(desktopEnvRes(instance.desktopEnv))
                    }
                )
                HorizontalDivider(color = palette.border)
                StatLine(
                    label = stringResource(R.string.stats_browser),
                    value = stringResource(browserRes(instance.browser))
                )
                HorizontalDivider(color = palette.border)
                StatLine(
                    label = stringResource(R.string.stats_shell),
                    value = instance.shell.id
                )
                HorizontalDivider(color = palette.border)
                StatLine(
                    label = stringResource(R.string.stats_terminal),
                    value = terminalDisplayName(instance.terminal)
                )
                HorizontalDivider(color = palette.border)
                StatLine(
                    label = stringResource(R.string.stats_engine),
                    value = stringResource(runtimeRes(instance.runtimeBackend))
                )
                HorizontalDivider(color = palette.border)
                StatLine(
                    label = stringResource(R.string.stats_graphics),
                    value = stringResource(gpuRes(instance.gpuBackend))
                )
                HorizontalDivider(color = palette.border)
                StatLine(
                    label = stringResource(R.string.stats_storage),
                    value = stringResource(
                        if (instance.storageLocation == StorageLocation.EXTERNAL) R.string.storage_external
                        else R.string.storage_internal
                    )
                )
                HorizontalDivider(color = palette.border)
                StatLine(
                    label = stringResource(R.string.stats_fastfetch),
                    value = stringResource(
                        if (instance.fastfetchInstalled) R.string.stats_fastfetch_ready
                        else R.string.stats_fastfetch_auto
                    )
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (instance.status == DistroStatus.RUNNING) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(100.dp))
                            .background(palette.accentBg)
                            .clickable {
                                onStop()
                                onDismiss()
                            }
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.action_stop),
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.accentFg
                        )
                    }
                } else {
                    if (instance.isReady) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(100.dp))
                                .background(palette.accentBg)
                                .clickable {
                                    onDismiss()
                                    if (instance.isCompressed) onDecompress() else onLaunch(false)
                                }
                                .padding(vertical = 13.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(
                                    if (instance.isCompressed) R.string.action_decompress else R.string.action_launch
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.accentFg
                            )
                        }
                    }
                    if (instance.isReady && instance.isGraphical && !instance.isCompressed) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(100.dp))
                                .background(palette.surfaceElevated)
                                .border(1.dp, palette.border, RoundedCornerShape(100.dp))
                                .clickable {
                                    onDismiss()
                                    onLaunch(true)
                                }
                                .padding(vertical = 13.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(R.string.action_terminal),
                                style = MaterialTheme.typography.labelLarge,
                                color = palette.textPrimary
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(100.dp))
                            .background(palette.surfaceElevated)
                            .border(1.dp, palette.border, RoundedCornerShape(100.dp))
                            .clickable {
                                onDismiss()
                                onUninstall()
                            }
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.action_delete),
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.textPrimary
                        )
                    }
                }
            }
        }
    }

    if (showFiles) {
        FileManagerSheet(
            instance = instance,
            guestBaseDir = guestBaseDir,
            defaultSftpPort = defaultSftpPort,
            onDismiss = { showFiles = false }
        )
    }

    if (showSharedFolders) {
        SharedFoldersSheet(
            instance = instance,
            storageManager = storageManager,
            onAddFolder = onAddSharedFolder,
            onRemoveFolder = onRemoveSharedFolder,
            onSyncFolder = onSyncSharedFolder,
            onDismiss = { showSharedFolders = false }
        )
    }
}

@Composable
private fun ActionChip(label: String, onClick: () -> Unit) {
    val palette = LocalMonoPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(100.dp))
            .background(palette.surfaceElevated)
            .border(1.dp, palette.border, RoundedCornerShape(100.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = palette.textPrimary
        )
    }
}

@Composable
private fun MetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalMonoPalette.current
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfaceElevated)
            .border(1.dp, palette.border, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = palette.textPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun StatLine(
    label: String,
    value: String
) {
    val palette = LocalMonoPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = palette.textSecondary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = palette.textPrimary
        )
    }
}
