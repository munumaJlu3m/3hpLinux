package com.munumaJlu3m.linux3hp.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.munumaJlu3m.linux3hp.R
import com.munumaJlu3m.linux3hp.core.ActiveSession
import com.munumaJlu3m.linux3hp.core.AppSettings
import com.munumaJlu3m.linux3hp.core.DetectedGpuInfo
import com.munumaJlu3m.linux3hp.core.DiagnosticCheck
import com.munumaJlu3m.linux3hp.core.DiagnosticsDoctor
import com.munumaJlu3m.linux3hp.core.DistroFamily
import com.munumaJlu3m.linux3hp.core.DistroStatus
import com.munumaJlu3m.linux3hp.core.GpuDriverManager
import com.munumaJlu3m.linux3hp.core.GpuDriverProfile
import com.munumaJlu3m.linux3hp.core.InstalledInstance
import com.munumaJlu3m.linux3hp.core.MirrorEndpoint
import com.munumaJlu3m.linux3hp.core.ProcessPortManager
import com.munumaJlu3m.linux3hp.core.ResourceSample
import com.munumaJlu3m.linux3hp.core.RuntimeEngine
import com.munumaJlu3m.linux3hp.core.SharedFolder
import com.munumaJlu3m.linux3hp.core.SnapshotEntry
import com.munumaJlu3m.linux3hp.core.StorageBreakdown
import com.munumaJlu3m.linux3hp.core.StorageLocation
import com.munumaJlu3m.linux3hp.core.StorageManager
import com.munumaJlu3m.linux3hp.core.StorageVolumeOption
import com.munumaJlu3m.linux3hp.core.ThemeMode
import com.munumaJlu3m.linux3hp.core.ThermalSnapshot
import com.munumaJlu3m.linux3hp.core.UsbPassthroughManager
import com.munumaJlu3m.linux3hp.ui.components.DiagnosticsSheet
import com.munumaJlu3m.linux3hp.ui.components.DistroGlyph
import com.munumaJlu3m.linux3hp.ui.components.DistroInfoSheet
import com.munumaJlu3m.linux3hp.ui.components.GpuDriversSheet
import com.munumaJlu3m.linux3hp.ui.components.InfoGlyphButton
import com.munumaJlu3m.linux3hp.ui.components.MirrorBenchmarkSheet
import com.munumaJlu3m.linux3hp.ui.components.PhantomKillerSheet
import com.munumaJlu3m.linux3hp.ui.components.SettingsSheet
import com.munumaJlu3m.linux3hp.ui.components.TaskManagerSheet
import com.munumaJlu3m.linux3hp.ui.components.UsbDevicesSheet
import com.munumaJlu3m.linux3hp.ui.components.desktopEnvRes
import com.munumaJlu3m.linux3hp.ui.components.formatByteSize
import com.munumaJlu3m.linux3hp.ui.theme.LocalMonoPalette
import kotlinx.coroutines.delay

@Composable
fun HomeScreen(
    settings: AppSettings,
    rootAvailable: Boolean,
    instances: List<InstalledInstance>,
    activeSession: ActiveSession?,
    freeDeviceBytes: Long,
    resourceHistory: List<ResourceSample>,
    statusMessage: String?,
    storageVolumes: List<StorageVolumeOption>,
    storageManager: StorageManager,
    runtimeEngine: RuntimeEngine,
    detectedGpu: DetectedGpuInfo?,
    gpuDrivers: List<GpuDriverProfile>,
    gpuDriverManager: GpuDriverManager,
    mirrorResults: List<MirrorEndpoint>,
    benchmarkingMirrors: Boolean,
    usbManager: UsbPassthroughManager,
    thermalSnapshot: ThermalSnapshot,
    processPortManager: ProcessPortManager,
    doctor: DiagnosticsDoctor,
    onRunDiagnostics: (String?) -> List<DiagnosticCheck>,
    onRunDoctorAutoFix: (String?) -> String,
    onActionMessage: (String) -> Unit,
    onClearStatusMessage: () -> Unit,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onOpenInstallSetup: () -> Unit,
    onImportArchive: (Uri) -> Unit,
    onPickPackageUri: (Uri) -> Unit,
    onImportGpuDriverZip: (Uri) -> Unit,
    onDownloadGpuDriverZip: (String, String) -> Unit,
    onRemoveCustomGpuDriver: (GpuDriverProfile) -> Unit,
    onRunMirrorBenchmark: () -> Unit,
    onCancelInstall: (String) -> Unit,
    onLaunchInstance: (String, forceCli: Boolean) -> Unit,
    onOpenInSplit: (String) -> Unit,
    onToggleSuspend: () -> Unit,
    onUninstallInstance: (String) -> Unit,
    onCloneInstance: (String) -> Unit,
    onCompressInstance: (String) -> Unit,
    onDecompressInstance: (String) -> Unit,
    onCleanInstanceCache: (String) -> Unit,
    computeAppStorage: () -> StorageBreakdown,
    onClearAppCache: ((Long) -> Unit) -> Unit,
    onCreateSnapshot: (String, String) -> Unit,
    onRestoreSnapshot: (String, SnapshotEntry) -> Unit,
    onDeleteSnapshot: (String, SnapshotEntry) -> Unit,
    onExportInstance: (String, Uri) -> Unit,
    onMoveStorage: (String, StorageLocation, String?) -> Unit,
    onUpdateInstance: (String, (InstalledInstance) -> InstalledInstance) -> Unit,
    onAddSharedFolder: (String, SharedFolder) -> Unit,
    onRemoveSharedFolder: (String, String) -> Unit,
    onSyncSharedFolder: (String, SharedFolder) -> Unit,
    onRefreshInstanceStats: (String) -> Unit,
    onOpenWorkspace: () -> Unit,
    onStopSession: () -> Unit
) {
    val palette = LocalMonoPalette.current
    val systemDark = isSystemInDarkTheme()
    val effectiveDark = when (settings.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }

    var showSettings by remember { mutableStateOf(false) }
    var showGpuDrivers by remember { mutableStateOf(false) }
    var showMirrors by remember { mutableStateOf(false) }
    var showUsbDevices by remember { mutableStateOf(false) }
    var showTaskManager by remember { mutableStateOf(false) }
    var showDoctorForId by remember { mutableStateOf<String?>(null) }
    var showDoctorSheet by remember { mutableStateOf(false) }
    var showPhantomKiller by remember { mutableStateOf(false) }
    var infoInstanceId by remember { mutableStateOf<String?>(null) }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            onImportArchive(uri)
        }
    }

    val packageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            onPickPackageUri(uri)
        }
    }

    LaunchedEffect(statusMessage) {
        if (!statusMessage.isNullOrBlank()) {
            delay(3_500L)
            onClearStatusMessage()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp, vertical = 18.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                color = palette.textPrimary
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                CircleHeaderButton(
                    icon = Icons.Rounded.Archive,
                    onClick = { packageLauncher.launch(arrayOf("*/*")) }
                )
                CircleHeaderButton(
                    icon = Icons.Rounded.FileOpen,
                    onClick = { importLauncher.launch(arrayOf("*/*")) }
                )
                CircleHeaderButton(
                    icon = if (effectiveDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    onClick = {
                        val next = if (effectiveDark) ThemeMode.LIGHT else ThemeMode.DARK
                        onUpdateSettings { it.copy(themeMode = next) }
                    }
                )
                CircleHeaderButton(
                    icon = Icons.Rounded.Settings,
                    onClick = { showSettings = true }
                )
            }
        }

        if (!statusMessage.isNullOrBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.surfaceElevated)
                    .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                    .clickable(onClick = onClearStatusMessage)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = statusMessage,
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (activeSession != null) {
            ActiveSessionBanner(
                session = activeSession,
                onOpen = onOpenWorkspace,
                onToggleSuspend = onToggleSuspend,
                onStop = onStopSession,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
            )
        }

        if (instances.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    DistroGlyph(distroId = "alpine", family = DistroFamily.APK, size = 64.dp)
                    Text(
                        text = stringResource(R.string.home_empty_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = stringResource(R.string.home_empty_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    InstallCtaPill(
                        onClick = onOpenInstallSetup,
                        modifier = Modifier.fillMaxWidth(0.78f)
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.home_installed_header),
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.textSecondary
                )
                Text(
                    text = instances.size.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textTertiary
                )
            }

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(instances, key = { it.instanceId }) { instance ->
                    InstalledInstanceCard(
                        instance = instance,
                        onLaunch = { forceCli -> onLaunchInstance(instance.instanceId, forceCli) },
                        onCancel = { onCancelInstall(instance.instanceId) },
                        onOpenInfo = { infoInstanceId = instance.instanceId },
                        onOpenActive = onOpenWorkspace,
                        onOpenSplit = { onOpenInSplit(instance.instanceId) },
                        onClone = { onCloneInstance(instance.instanceId) },
                        onCompress = { onCompressInstance(instance.instanceId) },
                        onDecompress = { onDecompressInstance(instance.instanceId) },
                        onUninstall = { onUninstallInstance(instance.instanceId) }
                    )
                }
            }

            HorizontalDivider(color = palette.border)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.background)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                InstallCtaPill(
                    onClick = onOpenInstallSetup,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    if (showSettings) {
        SettingsSheet(
            settings = settings,
            rootAvailable = rootAvailable,
            thermalSnapshot = thermalSnapshot,
            computeStorage = computeAppStorage,
            onClearCache = onClearAppCache,
            onUpdate = onUpdateSettings,
            onOpenGpuDrivers = {
                showSettings = false
                showGpuDrivers = true
            },
            onOpenMirrors = {
                showSettings = false
                showMirrors = true
            },
            onOpenUsbDevices = {
                showSettings = false
                showUsbDevices = true
            },
            onOpenTaskManager = {
                showSettings = false
                showTaskManager = true
            },
            onOpenDoctor = {
                showSettings = false
                showDoctorForId = activeSession?.instanceId ?: instances.firstOrNull()?.instanceId
                showDoctorSheet = true
            },
            onOpenPhantomKiller = {
                showSettings = false
                showPhantomKiller = true
            },
            onDismiss = { showSettings = false }
        )
    }

    if (showTaskManager) {
        TaskManagerSheet(
            processPortManager = processPortManager,
            onActionMessage = onActionMessage,
            onDismiss = { showTaskManager = false }
        )
    }

    if (showDoctorSheet) {
        DiagnosticsSheet(
            instanceId = showDoctorForId,
            doctor = doctor,
            runChecksProvider = { onRunDiagnostics(showDoctorForId) },
            onAutoFix = { onRunDoctorAutoFix(showDoctorForId) },
            onDismiss = { showDoctorSheet = false }
        )
    }

    if (showPhantomKiller) {
        PhantomKillerSheet(
            rootAvailable = rootAvailable,
            onDismiss = { showPhantomKiller = false }
        )
    }

    if (showGpuDrivers) {
        val recommended = detectedGpu?.let { gpuDriverManager.recommendedProfileId(it) }
        GpuDriversSheet(
            detectedGpu = detectedGpu,
            drivers = gpuDrivers,
            selectedDriverId = settings.selectedGpuDriverId,
            recommendedDriverId = recommended,
            onSelectDriver = { profile ->
                onUpdateSettings {
                    it.copy(
                        selectedGpuDriverId = profile.id,
                        defaultGpu = profile.backend
                    )
                }
            },
            onImportZip = onImportGpuDriverZip,
            onDownloadUrl = onDownloadGpuDriverZip,
            onRemoveCustom = onRemoveCustomGpuDriver,
            onDismiss = { showGpuDrivers = false }
        )
    }

    if (showMirrors) {
        MirrorBenchmarkSheet(
            mirrors = mirrorResults,
            selectedLxcMirrorUrl = settings.selectedLxcMirrorUrl,
            isBenchmarking = benchmarkingMirrors,
            onRunBenchmark = onRunMirrorBenchmark,
            onSelectLxcMirror = { url ->
                onUpdateSettings { it.copy(selectedLxcMirrorUrl = url) }
            },
            onDismiss = { showMirrors = false }
        )
    }

    if (showUsbDevices) {
        UsbDevicesSheet(
            usbManager = usbManager,
            adbPort = settings.adbBridgePort,
            onDismiss = { showUsbDevices = false }
        )
    }

    val selectedForInfo = infoInstanceId?.let { targetId ->
        instances.firstOrNull { it.instanceId == targetId }
    }
    if (selectedForInfo != null) {
        val guestBase = if (selectedForInfo.family.isBsd) {
            runtimeEngine.instanceDir(selectedForInfo)
        } else {
            runtimeEngine.rootfsDir(selectedForInfo)
        }
        val sshPort = 2222 + ((selectedForInfo.instanceId.hashCode() and 0x7FFF) % 100)
        DistroInfoSheet(
            instance = selectedForInfo,
            language = settings.language,
            freeDeviceBytes = freeDeviceBytes,
            resourceHistory = resourceHistory,
            storageVolumes = storageVolumes,
            storageManager = storageManager,
            guestBaseDir = guestBase,
            defaultSftpPort = sshPort,
            onRefreshStats = onRefreshInstanceStats,
            onLaunch = { forceCli -> onLaunchInstance(selectedForInfo.instanceId, forceCli) },
            onStop = onStopSession,
            onClone = { onCloneInstance(selectedForInfo.instanceId) },
            onCompress = { onCompressInstance(selectedForInfo.instanceId) },
            onDecompress = { onDecompressInstance(selectedForInfo.instanceId) },
            onCleanCache = { onCleanInstanceCache(selectedForInfo.instanceId) },
            onCreateSnapshot = { label -> onCreateSnapshot(selectedForInfo.instanceId, label) },
            onRestoreSnapshot = { snap -> onRestoreSnapshot(selectedForInfo.instanceId, snap) },
            onDeleteSnapshot = { snap -> onDeleteSnapshot(selectedForInfo.instanceId, snap) },
            onExportToUri = { uri -> onExportInstance(selectedForInfo.instanceId, uri) },
            onMoveStorage = { loc, ext -> onMoveStorage(selectedForInfo.instanceId, loc, ext) },
            onUpdateInstance = { transform -> onUpdateInstance(selectedForInfo.instanceId, transform) },
            onAddSharedFolder = { folder -> onAddSharedFolder(selectedForInfo.instanceId, folder) },
            onRemoveSharedFolder = { folderId -> onRemoveSharedFolder(selectedForInfo.instanceId, folderId) },
            onSyncSharedFolder = { folder -> onSyncSharedFolder(selectedForInfo.instanceId, folder) },
            onOpenTaskManager = {
                infoInstanceId = null
                showTaskManager = true
            },
            onOpenDoctor = {
                val targetId = selectedForInfo.instanceId
                infoInstanceId = null
                showDoctorForId = targetId
                showDoctorSheet = true
            },
            onUninstall = {
                infoInstanceId = null
                onUninstallInstance(selectedForInfo.instanceId)
            },
            onDismiss = { infoInstanceId = null }
        )
    }
}

@Composable
private fun InstallCtaPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalMonoPalette.current
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(100.dp))
            .background(palette.accentBg)
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = null,
            tint = palette.accentFg,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.size(8.dp))
        Text(
            text = stringResource(R.string.action_install_distro),
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            color = palette.accentFg
        )
    }
}

@Composable
private fun CircleHeaderButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    val palette = LocalMonoPalette.current
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(palette.surface)
            .border(1.dp, palette.border, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = palette.textPrimary,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun ActiveSessionBanner(
    session: ActiveSession,
    onOpen: () -> Unit,
    onToggleSuspend: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalMonoPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(palette.surfaceElevated)
            .border(1.dp, palette.textPrimary, RoundedCornerShape(20.dp))
            .clickable(onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.weight(1f)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(if (session.isSuspended) palette.textSecondary else palette.statusRunning)
            )
            Column {
                Text(
                    text = session.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (session.isSuspended) {
                        stringResource(R.string.tag_paused)
                    } else if (session.isBsd) {
                        stringResource(R.string.tag_bsd_vm)
                    } else {
                        stringResource(desktopEnvRes(session.desktopEnv))
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(palette.surface)
                    .border(1.dp, palette.border, CircleShape)
                    .clickable(onClick = onToggleSuspend),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (session.isSuspended) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    contentDescription = null,
                    tint = palette.textPrimary,
                    modifier = Modifier.size(16.dp)
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(100.dp))
                    .background(palette.surface)
                    .border(1.dp, palette.border, RoundedCornerShape(100.dp))
                    .clickable(onClick = onStop)
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = stringResource(R.string.action_stop),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textPrimary
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(100.dp))
                    .background(palette.accentBg)
                    .clickable(onClick = onOpen)
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Text(
                    text = stringResource(R.string.action_open),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.accentFg
                )
            }
        }
    }
}

@Composable
private fun InstalledInstanceCard(
    instance: InstalledInstance,
    onLaunch: (forceCli: Boolean) -> Unit,
    onCancel: () -> Unit,
    onOpenInfo: () -> Unit,
    onOpenActive: () -> Unit,
    onOpenSplit: () -> Unit,
    onClone: () -> Unit,
    onCompress: () -> Unit,
    onDecompress: () -> Unit,
    onUninstall: () -> Unit
) {
    val palette = LocalMonoPalette.current
    var menuOpen by remember { mutableStateOf(false) }
    val borderColor = if (instance.status == DistroStatus.RUNNING) palette.textPrimary else palette.border
    val envLabel = if (instance.family.isBsd) {
        stringResource(R.string.tag_bsd_vm)
    } else {
        stringResource(desktopEnvRes(instance.desktopEnv))
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(palette.surface)
            .border(1.dp, borderColor, RoundedCornerShape(22.dp))
            .clickable(enabled = instance.isReady) {
                if (instance.status == DistroStatus.RUNNING) onOpenActive() else onLaunch(false)
            }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            DistroGlyph(distroId = instance.distroId, family = instance.family, size = 42.dp)

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (instance.status == DistroStatus.RUNNING) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(if (instance.isSuspended) palette.textSecondary else palette.statusRunning)
                        )
                    }
                    Text(
                        text = instance.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val meta = buildString {
                    append(instance.distroName)
                    if (instance.release.isNotBlank()) {
                        append(' ')
                        append(instance.release)
                    }
                    append(" · ")
                    append(envLabel)
                    if (instance.storageLocation == StorageLocation.EXTERNAL) {
                        append(" · SD")
                    }
                    if (instance.isCompressed) {
                        append(" · ")
                        append(stringResource(R.string.tag_compressed))
                    }
                    if (instance.diskBytes > 0L && instance.isReady) {
                        append(" · ")
                        append(formatByteSize(instance.diskBytes))
                    }
                }
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (instance.isBusy) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.border, CircleShape)
                        .clickable(onClick = onCancel),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.action_cancel),
                        tint = palette.textPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    InfoGlyphButton(onClick = onOpenInfo, size = 32.dp)

                    when (instance.status) {
                        DistroStatus.RUNNING -> {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(100.dp))
                                    .background(palette.accentBg)
                                    .clickable(onClick = onOpenActive)
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.action_open),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.accentFg
                                )
                            }
                        }
                        DistroStatus.INSTALLED -> {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(100.dp))
                                    .background(palette.accentBg)
                                    .clickable {
                                        if (instance.isCompressed) onDecompress() else onLaunch(false)
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = stringResource(
                                        if (instance.isCompressed) R.string.action_decompress else R.string.action_launch
                                    ),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.accentFg
                                )
                            }
                        }
                        else -> {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(100.dp))
                                    .background(palette.surfaceElevated)
                                    .border(1.dp, palette.border, RoundedCornerShape(100.dp))
                                    .clickable(onClick = onUninstall)
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.action_delete),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = palette.textPrimary
                                )
                            }
                        }
                    }

                    if (instance.isReady) {
                        Box {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .clickable { menuOpen = true },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = null,
                                    tint = palette.textSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            DropdownMenu(
                                expanded = menuOpen,
                                onDismissRequest = { menuOpen = false },
                                containerColor = palette.surfaceElevated
                            ) {
                                if (instance.isGraphical && !instance.isCompressed) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_terminal), color = palette.textPrimary) },
                                        onClick = {
                                            menuOpen = false
                                            onLaunch(true)
                                        }
                                    )
                                }
                                if (!instance.family.isBsd && !instance.isCompressed) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_open_split), color = palette.textPrimary) },
                                        onClick = {
                                            menuOpen = false
                                            onOpenSplit()
                                        }
                                    )
                                }
                                if (instance.status != DistroStatus.RUNNING) {
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_clone), color = palette.textPrimary) },
                                        onClick = {
                                            menuOpen = false
                                            onClone()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                stringResource(
                                                    if (instance.isCompressed) R.string.action_decompress else R.string.action_compress
                                                ),
                                                color = palette.textPrimary
                                            )
                                        },
                                        onClick = {
                                            menuOpen = false
                                            if (instance.isCompressed) onDecompress() else onCompress()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(stringResource(R.string.action_delete), color = palette.textPrimary) },
                                        onClick = {
                                            menuOpen = false
                                            onUninstall()
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (instance.isBusy) {
            val phaseLabel = when {
                instance.detail == "Clone" -> stringResource(R.string.state_cloning)
                instance.detail.startsWith("Compress") -> stringResource(R.string.state_compressing)
                instance.detail.startsWith("Decompress") -> stringResource(R.string.state_decompressing)
                instance.status == DistroStatus.DOWNLOADING -> stringResource(R.string.state_downloading)
                instance.status == DistroStatus.EXTRACTING -> stringResource(R.string.state_extracting)
                else -> stringResource(R.string.state_configuring)
            }
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                LinearProgressIndicator(
                    progress = { instance.progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(100.dp)),
                    color = palette.textPrimary,
                    trackColor = palette.border,
                    gapSize = 0.dp,
                    drawStopIndicator = {}
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = phaseLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary
                    )
                    Text(
                        text = instance.detail.ifBlank { "${(instance.progress * 100).toInt()}%" },
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(start = 12.dp),
                        textAlign = TextAlign.End
                    )
                }
            }
        }

        if (instance.status == DistroStatus.ERROR && !instance.errorMessage.isNullOrBlank()) {
            Text(
                text = instance.errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
