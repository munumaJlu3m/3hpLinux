package com.munumaJlu3m.linux3hp.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.munumaJlu3m.linux3hp.service.LinuxSessionService
import com.munumaJlu3m.linux3hp.service.X11ServerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

class SessionCoordinator(
    private val context: Context,
    val settingsStore: SettingsStore,
    val runtimeEngine: RuntimeEngine,
    private val installer: RootfsInstaller,
    val storageManager: StorageManager,
    private val snapshotManager: SnapshotManager,
    private val audioServer: AudioServer,
    private val resourceMonitor: ResourceMonitor,
    val gpuDriverManager: GpuDriverManager,
    val usbPassthroughManager: UsbPassthroughManager,
    private val powerThermalManager: PowerThermalManager,
    val processPortManager: ProcessPortManager,
    val diagnosticsDoctor: DiagnosticsDoctor
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val cancelFlags = ConcurrentHashMap<String, AtomicBoolean>()

    private val _settings = MutableStateFlow(settingsStore.loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _rootAvailable = MutableStateFlow(false)
    val rootAvailable: StateFlow<Boolean> = _rootAvailable.asStateFlow()

    private val _instances = MutableStateFlow<List<InstalledInstance>>(emptyList())
    val instances: StateFlow<List<InstalledInstance>> = _instances.asStateFlow()

    private val _activeSession = MutableStateFlow<ActiveSession?>(null)
    val activeSession: StateFlow<ActiveSession?> = _activeSession.asStateFlow()

    private val _terminalVersion = MutableStateFlow(0L)
    val terminalVersion: StateFlow<Long> = _terminalVersion.asStateFlow()

    private val _resourceHistory = MutableStateFlow<List<ResourceSample>>(emptyList())
    val resourceHistory: StateFlow<List<ResourceSample>> = _resourceHistory.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _secondarySession = MutableStateFlow<ActiveSession?>(null)
    val secondarySession: StateFlow<ActiveSession?> = _secondarySession.asStateFlow()

    private val _secondaryTerminalVersion = MutableStateFlow(0L)
    val secondaryTerminalVersion: StateFlow<Long> = _secondaryTerminalVersion.asStateFlow()

    private val _detectedGpu = MutableStateFlow<DetectedGpuInfo?>(null)
    val detectedGpu: StateFlow<DetectedGpuInfo?> = _detectedGpu.asStateFlow()

    private val _mirrorResults = MutableStateFlow<List<MirrorEndpoint>>(MirrorBenchmark.defaultMirrors())
    val mirrorResults: StateFlow<List<MirrorEndpoint>> = _mirrorResults.asStateFlow()

    private val _benchmarkingMirrors = MutableStateFlow(false)
    val benchmarkingMirrors: StateFlow<Boolean> = _benchmarkingMirrors.asStateFlow()

    private val _thermalSnapshot = MutableStateFlow(ThermalSnapshot())
    val thermalSnapshot: StateFlow<ThermalSnapshot> = _thermalSnapshot.asStateFlow()

    private var thermalPausedSecondary = false
    private val sessionSeq = AtomicLong(0L)
    @Volatile
    private var currentSessionToken = 0L
    @Volatile
    private var currentSecondaryToken = 0L
    private var autoSuspendedSecondaryByLifecycle = false

    val terminalBuffer = TerminalBuffer()
    val secondaryTerminalBuffer = TerminalBuffer()

    private var ptyOut: FileOutputStream? = null
    private var ptyMasterPfd: ParcelFileDescriptor? = null
    private var secondaryPtyOut: FileOutputStream? = null
    private var secondaryPtyMasterPfd: ParcelFileDescriptor? = null
    private var virglProcess: Process? = null
    private var usageTickerJob: Job? = null
    private var monitorJob: Job? = null
    private var quotaGuardJob: Job? = null
    private var outboxJob: Job? = null
    private var lastUsageFlushAtMillis = 0L
    private var autoSuspendedByLifecycle = false

    @Volatile
    private var liveFps: Float = 0f

    init {
        loadInitialInstances()
        scope.launch {
            _rootAvailable.value = RootDetector.isRootAvailable()
            _detectedGpu.value = gpuDriverManager.detectGpu()
        }
        startMonitorLoop()
    }

    private fun loadInitialInstances() {
        val loaded = settingsStore.loadInstances().map { item ->
            val extRoot = if (item.storageLocation == StorageLocation.EXTERNAL) item.externalRootPath else null
            runtimeEngine.registerInstanceRoot(item.instanceId, extRoot)
            val instDir = runtimeEngine.instanceDir(item.instanceId, extRoot)
            val diskPresent = if (item.isCompressed) {
                snapshotManager.compressedArchiveFile(item).exists()
            } else if (item.family.isBsd) {
                runtimeEngine.bsdDiskFile(item.instanceId, extRoot).exists()
            } else {
                File(runtimeEngine.rootfsDir(item.instanceId, extRoot), "bin").exists()
            }
            val actualBytes = if (instDir.exists()) installer.calculateDirectorySize(instDir) else 0L
            val validSnaps = item.snapshots.filter { File(it.archivePath).exists() }
            if (diskPresent && item.status != DistroStatus.ERROR) {
                item.copy(
                    status = DistroStatus.INSTALLED,
                    progress = 1f,
                    diskBytes = actualBytes,
                    snapshots = validSnaps,
                    isSuspended = false
                )
            } else if (!diskPresent && item.status == DistroStatus.INSTALLED) {
                item.copy(
                    status = DistroStatus.ERROR,
                    diskBytes = actualBytes,
                    snapshots = validSnaps,
                    errorMessage = "Missing files"
                )
            } else {
                item.copy(diskBytes = actualBytes, snapshots = validSnaps, isSuspended = false)
            }
        }
        _instances.value = loaded
        settingsStore.saveInstances(loaded)
    }

    private fun startMonitorLoop() {
        monitorJob?.cancel()
        monitorJob = scope.launch {
            while (isActive) {
                val s = _settings.value
                val thermal = powerThermalManager.sample(s.powerProfile, s.thermalThresholdC)
                _thermalSnapshot.value = thermal

                val sec = _secondarySession.value
                if (sec == null) {
                    thermalPausedSecondary = false
                } else if (thermal.throttled && !sec.isSuspended) {
                    PtyBridge.signalProcessGroup(sec.pid, 19)
                    _secondarySession.value = sec.copy(isSuspended = true)
                    thermalPausedSecondary = true
                    _statusMessage.value = "Thermal throttle (${String.format(Locale.US, "%.1f", thermal.batteryTempC)}°C): secondary paused"
                } else if (!thermal.throttled && thermalPausedSecondary && sec.isSuspended) {
                    PtyBridge.signalProcessGroup(sec.pid, 18)
                    _secondarySession.value = sec.copy(isSuspended = false)
                    thermalPausedSecondary = false
                }

                val sample = resourceMonitor.sample(_activeSession.value?.pid, liveFps)
                _resourceHistory.update { current ->
                    val next = current + sample
                    if (next.size > 40) next.takeLast(40) else next
                }
                delay(if (thermal.throttled) 3_000L else s.powerProfile.pollIntervalMs)
            }
        }
    }

    fun currentAudioPort(): Int = audioServer.listeningPort

    fun switchKeyboardLayout(layout: KeyboardLayoutProfile, isX11Desktop: Boolean) {
        updateSettings { it.copy(keyboardLayout = layout) }
        val active = _activeSession.value
        if (active != null && !active.isBsd) {
            if (isX11Desktop) {
                writeToPty("setxkbmap ${layout.xkbCode} 2>/dev/null || true\n".toByteArray())
            }
            diagnosticsDoctor.appendBootLog(active.instanceId, "Keyboard layout set to ${layout.xkbCode}")
        }
    }

    fun runDiagnostics(instanceId: String?): List<DiagnosticCheck> {
        val target = instanceId?.let { id -> _instances.value.firstOrNull { it.instanceId == id } }
        return diagnosticsDoctor.runChecks(target, audioServer.listeningPort)
    }

    fun runDoctorAutoFix(instanceId: String?): String {
        val target = instanceId?.let { id -> _instances.value.firstOrNull { it.instanceId == id } }
        val msg = diagnosticsDoctor.autoFixAll(target)
        _statusMessage.value = msg
        return msg
    }

    fun setStatusMessage(msg: String) {
        _statusMessage.value = msg
    }

    fun updateLiveFps(fps: Float) {
        liveFps = fps.coerceAtLeast(0f)
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun availableStorageBytes(): Long = installer.availableStorageBytes()

    fun computeAppStorage(): StorageBreakdown =
        storageManager.computeAppStorage(_instances.value, runtimeEngine)

    fun clearAppCaches(onDone: (Long) -> Unit = {}) {
        scope.launch {
            val freed = storageManager.clearAppCaches()
            withContext(Dispatchers.Main) { onDone(freed) }
        }
    }

    fun cleanInstanceCache(instanceId: String) {
        val item = _instances.value.firstOrNull { it.instanceId == instanceId } ?: return
        if (item.isCompressed) return
        if (_activeSession.value?.instanceId == instanceId || _secondarySession.value?.instanceId == instanceId) {
            _statusMessage.value = "Stop running session before cleaning cache"
            return
        }
        scope.launch {
            val freed = storageManager.cleanInstanceCache(item, runtimeEngine)
            val bytes = installer.calculateDirectorySize(runtimeEngine.instanceDir(item))
            updateInstance(instanceId) { it.copy(diskBytes = bytes) }
            settingsStore.saveInstances(_instances.value)
            val mb = freed / (1024f * 1024f)
            _statusMessage.value = "Reclaimed ${String.format(Locale.US, "%.1f MB", mb)}"
        }
    }

    fun storageVolumes(): List<StorageVolumeOption> = storageManager.availableVolumes()

    fun defaultInstanceName(spec: DistroSpec): String {
        val base = "${spec.name} ${spec.release}".trim()
        val existing = _instances.value.map { it.displayName }.toSet()
        if (base !in existing) return base
        var idx = 2
        while ("$base ($idx)" in existing) idx++
        return "$base ($idx)"
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        var snapshot: AppSettings? = null
        _settings.update { prev ->
            transform(prev).also { snapshot = it }
        }
        snapshot?.let(settingsStore::saveSettings)
    }

    fun updateInstanceConfig(instanceId: String, transform: (InstalledInstance) -> InstalledInstance) {
        updateInstance(instanceId, transform)
        settingsStore.saveInstances(_instances.value)
    }

    fun refreshInstanceDiskStats(instanceId: String) {
        scope.launch {
            val item = _instances.value.firstOrNull { it.instanceId == instanceId } ?: return@launch
            val bytes = installer.calculateDirectorySize(runtimeEngine.instanceDir(item))
            updateInstance(instanceId) { it.copy(diskBytes = bytes) }
            settingsStore.saveInstances(_instances.value)
        }
    }

    fun installDistro(request: InstallRequest): String {
        val arch = DeviceArch.detect()
        val instanceId = "${request.spec.id}_${System.currentTimeMillis()}"
        val cleanName = request.instanceName.trim().ifBlank { defaultInstanceName(request.spec) }
        val extRoot = if (request.storageLocation == StorageLocation.EXTERNAL) {
            request.externalRootPath ?: storageManager.defaultExternalRoot()?.absolutePath
        } else {
            null
        }
        val effectiveLocation = if (!extRoot.isNullOrBlank()) StorageLocation.EXTERNAL else StorageLocation.INTERNAL
        runtimeEngine.registerInstanceRoot(instanceId, extRoot)

        val sanitizedRequest = request.copy(
            instanceName = cleanName,
            runtimeBackend = if (request.spec.family.isBsd) RuntimeBackend.QEMU else request.runtimeBackend,
            storageLocation = effectiveLocation,
            externalRootPath = extRoot
        )
        val initialStatus = if (request.spec.isBuiltIn) DistroStatus.EXTRACTING else DistroStatus.DOWNLOADING
        val now = System.currentTimeMillis()
        val draft = InstalledInstance(
            instanceId = instanceId,
            distroId = sanitizedRequest.spec.id,
            displayName = sanitizedRequest.instanceName,
            distroName = sanitizedRequest.spec.name,
            release = sanitizedRequest.spec.release,
            family = sanitizedRequest.spec.family,
            arch = arch,
            desktopEnv = if (sanitizedRequest.spec.supportsGraphical) sanitizedRequest.desktopEnv else DesktopEnv.CLI,
            browser = sanitizedRequest.browser,
            shell = sanitizedRequest.shell,
            terminal = sanitizedRequest.terminal,
            gpuBackend = sanitizedRequest.gpuBackend,
            runtimeBackend = sanitizedRequest.runtimeBackend,
            quotaGb = sanitizedRequest.quotaGb,
            fastfetchInstalled = false,
            createdAtMillis = now,
            lastLaunchedAtMillis = 0L,
            totalUsageMillis = 0L,
            launchCount = 0L,
            diskBytes = 0L,
            status = initialStatus,
            progress = 0f,
            detail = "",
            storageLocation = effectiveLocation,
            externalRootPath = extRoot,
            qemuRamMb = sanitizedRequest.qemuRamMb,
            qemuCpuCores = sanitizedRequest.qemuCpuCores,
            bsdDisplayMode = sanitizedRequest.bsdDisplayMode,
            vncPort = 5900 + ((instanceId.hashCode() and 0x7FFF) % 90),
            audioEnabled = sanitizedRequest.audioEnabled
        )
        _instances.update { listOf(draft) + it }
        settingsStore.saveInstances(_instances.value)

        val cancelFlag = AtomicBoolean(false)
        cancelFlags[instanceId] = cancelFlag

        scope.launch {
            try {
                val installed = installer.install(
                    instanceId = instanceId,
                    request = sanitizedRequest,
                    seccompEnabled = _settings.value.seccompEnabled,
                    cancelled = cancelFlag,
                    onState = { status, progress, detail ->
                        updateInstance(instanceId) {
                            it.copy(
                                status = status,
                                progress = progress,
                                detail = detail,
                                errorMessage = null
                            )
                        }
                    },
                    onLog = { line ->
                        diagnosticsDoctor.appendBootLog(instanceId, line)
                        val bytes = "$line\n".toByteArray()
                        terminalBuffer.append(bytes, bytes.size)
                        _terminalVersion.value = terminalBuffer.version
                    },
                    preferredLxcBase = _settings.value.selectedLxcMirrorUrl,
                    autoFastestMirror = _settings.value.autoFastestMirror
                )
                updateInstance(instanceId) { installed }
                settingsStore.saveInstances(_instances.value)
            } catch (t: Throwable) {
                if (cancelFlag.get()) {
                    _instances.update { list -> list.filterNot { it.instanceId == instanceId } }
                    settingsStore.saveInstances(_instances.value)
                } else {
                    updateInstance(instanceId) {
                        it.copy(
                            status = DistroStatus.ERROR,
                            progress = 0f,
                            detail = "",
                            errorMessage = t.message ?: "Error"
                        )
                    }
                    settingsStore.saveInstances(_instances.value)
                }
            } finally {
                cancelFlags.remove(instanceId)
            }
        }
        return instanceId
    }

    fun cancelInstall(instanceId: String) {
        cancelFlags[instanceId]?.set(true)
    }

    fun uninstallInstance(instanceId: String) {
        val item = _instances.value.firstOrNull { it.instanceId == instanceId } ?: return
        val activeToStop = _activeSession.value?.takeIf { it.instanceId == instanceId }
        val secondaryToStop = _secondarySession.value?.takeIf { it.instanceId == instanceId }
        scope.launch {
            if (activeToStop != null) {
                terminateSessionBlocking(activeToStop)
            }
            if (secondaryToStop != null) {
                terminateSecondaryBlocking(secondaryToStop)
            }
            val extRoot = if (item.storageLocation == StorageLocation.EXTERNAL) item.externalRootPath else null
            snapshotManager.deleteAllSnapshots(instanceId)
            installer.uninstall(instanceId, extRoot)
            _instances.update { list -> list.filterNot { it.instanceId == instanceId } }
            settingsStore.saveInstances(_instances.value)
        }
    }

    fun cloneInstance(instanceId: String) {
        val source = _instances.value.firstOrNull { it.instanceId == instanceId } ?: return
        if (!source.isReady) return
        if (_activeSession.value?.instanceId == instanceId || _secondarySession.value?.instanceId == instanceId) {
            _statusMessage.value = "Stop running session before cloning"
            return
        }
        val newId = "${source.distroId}_${System.currentTimeMillis()}"
        val extRoot = if (source.storageLocation == StorageLocation.EXTERNAL) source.externalRootPath else null
        runtimeEngine.registerInstanceRoot(newId, extRoot)
        val draft = source.copy(
            instanceId = newId,
            displayName = "${source.displayName} (Copy)",
            status = DistroStatus.CONFIGURING,
            progress = 0.1f,
            detail = "Clone",
            createdAtMillis = System.currentTimeMillis(),
            lastLaunchedAtMillis = 0L,
            totalUsageMillis = 0L,
            launchCount = 0L,
            snapshots = emptyList(),
            vncPort = 5900 + ((newId.hashCode() and 0x7FFF) % 90)
        )
        _instances.update { listOf(draft) + it }
        settingsStore.saveInstances(_instances.value)

        val cancelFlag = AtomicBoolean(false)
        cancelFlags[newId] = cancelFlag

        scope.launch {
            val dstDir = runtimeEngine.instanceDir(newId, extRoot)
            try {
                val srcDir = runtimeEngine.instanceDir(source)
                storageManager.copyDirectoryPreservingLinks(
                    src = srcDir,
                    dst = dstDir,
                    skipNames = setOf("proot_tmp"),
                    isCancelled = { cancelFlag.get() }
                )
                if (cancelFlag.get()) throw InterruptedException("Cancelled")
                val bytes = installer.calculateDirectorySize(dstDir)
                updateInstance(newId) {
                    it.copy(status = DistroStatus.INSTALLED, progress = 1f, detail = "", diskBytes = bytes)
                }
                settingsStore.saveInstances(_instances.value)
                _statusMessage.value = "Cloned: ${draft.displayName}"
            } catch (t: Throwable) {
                if (cancelFlag.get()) {
                    dstDir.deleteRecursively()
                    runtimeEngine.registerInstanceRoot(newId, null)
                    _instances.update { list -> list.filterNot { it.instanceId == newId } }
                    settingsStore.saveInstances(_instances.value)
                    _statusMessage.value = "Clone cancelled"
                } else {
                    updateInstance(newId) {
                        it.copy(status = DistroStatus.ERROR, errorMessage = t.message ?: "Clone failed")
                    }
                    settingsStore.saveInstances(_instances.value)
                }
            } finally {
                cancelFlags.remove(newId)
            }
        }
    }

    fun compressInstance(instanceId: String) {
        val item = _instances.value.firstOrNull { it.instanceId == instanceId } ?: return
        if (!item.isReady || item.isCompressed) return
        if (_activeSession.value?.instanceId == instanceId || _secondarySession.value?.instanceId == instanceId) {
            _statusMessage.value = "Stop running session before compressing"
            return
        }
        val origBytes = installer.calculateDirectorySize(runtimeEngine.instanceDir(item)).coerceAtLeast(item.diskBytes)
        val cancelFlag = AtomicBoolean(false)
        cancelFlags[instanceId] = cancelFlag
        updateInstance(instanceId) { it.copy(status = DistroStatus.CONFIGURING, progress = 0f, detail = "Compress .tar.zst") }
        scope.launch {
            try {
                val compressedBytes = snapshotManager.compressInstance(
                    instance = item,
                    isCancelled = { cancelFlag.get() }
                ) { p ->
                    updateInstance(instanceId) { it.copy(progress = p, detail = "${(p * 100).toInt()}%") }
                }
                updateInstance(instanceId) {
                    it.copy(
                        status = DistroStatus.INSTALLED,
                        progress = 1f,
                        detail = "",
                        isCompressed = true,
                        compressedBytes = compressedBytes,
                        originalDiskBytes = origBytes,
                        diskBytes = compressedBytes
                    )
                }
                settingsStore.saveInstances(_instances.value)
                val pct = if (origBytes > 0L) (((origBytes - compressedBytes) * 100L) / origBytes).coerceAtLeast(0L) else 0L
                _statusMessage.value = "Compressed (-$pct%)"
            } catch (t: Throwable) {
                updateInstance(instanceId) {
                    it.copy(status = DistroStatus.INSTALLED, progress = 1f, detail = "")
                }
                if (!cancelFlag.get()) {
                    _statusMessage.value = t.message ?: "Compression failed"
                }
            } finally {
                cancelFlags.remove(instanceId)
            }
        }
    }

    fun decompressInstance(instanceId: String, onDone: (() -> Unit)? = null) {
        val item = _instances.value.firstOrNull { it.instanceId == instanceId } ?: return
        if (!item.isReady || !item.isCompressed) {
            onDone?.invoke()
            return
        }
        val cancelFlag = AtomicBoolean(false)
        cancelFlags[instanceId] = cancelFlag
        updateInstance(instanceId) { it.copy(status = DistroStatus.EXTRACTING, progress = 0f, detail = "Decompress") }
        scope.launch {
            try {
                snapshotManager.decompressInstance(
                    instance = item,
                    isCancelled = { cancelFlag.get() }
                ) { p ->
                    updateInstance(instanceId) { it.copy(progress = p, detail = "${(p * 100).toInt()}%") }
                }
                val bytes = installer.calculateDirectorySize(runtimeEngine.instanceDir(item))
                updateInstance(instanceId) {
                    it.copy(
                        status = DistroStatus.INSTALLED,
                        progress = 1f,
                        detail = "",
                        isCompressed = false,
                        compressedBytes = 0L,
                        originalDiskBytes = 0L,
                        diskBytes = bytes
                    )
                }
                settingsStore.saveInstances(_instances.value)
                onDone?.invoke()
            } catch (t: Throwable) {
                updateInstance(instanceId) {
                    it.copy(status = DistroStatus.INSTALLED, progress = 1f, detail = "")
                }
                if (!cancelFlag.get()) {
                    _statusMessage.value = t.message ?: "Decompress failed"
                }
            } finally {
                cancelFlags.remove(instanceId)
            }
        }
    }

    fun createSnapshot(instanceId: String, label: String) {
        val item = _instances.value.firstOrNull { it.instanceId == instanceId } ?: return
        if (!item.isReady) return
        if (_activeSession.value?.instanceId == instanceId || _secondarySession.value?.instanceId == instanceId) {
            _statusMessage.value = "Stop running session before snapshot"
            return
        }
        updateInstance(instanceId) { it.copy(status = DistroStatus.CONFIGURING, progress = 0f, detail = ".tar.zst") }
        scope.launch {
            try {
                val snap = snapshotManager.createSnapshot(item, label) { p ->
                    updateInstance(instanceId) { it.copy(progress = p, detail = "${(p * 100).toInt()}%") }
                }
                updateInstance(instanceId) {
                    it.copy(
                        status = DistroStatus.INSTALLED,
                        progress = 1f,
                        detail = "",
                        snapshots = listOf(snap) + it.snapshots
                    )
                }
                settingsStore.saveInstances(_instances.value)
                _statusMessage.value = "Snapshot saved: ${snap.name}"
            } catch (t: Throwable) {
                updateInstance(instanceId) {
                    it.copy(status = DistroStatus.INSTALLED, progress = 1f, detail = "", errorMessage = t.message)
                }
                _statusMessage.value = t.message ?: "Snapshot failed"
            }
        }
    }

    fun restoreSnapshot(instanceId: String, snapshot: SnapshotEntry) {
        val item = _instances.value.firstOrNull { it.instanceId == instanceId } ?: return
        val activeToStop = _activeSession.value?.takeIf { it.instanceId == instanceId }
        val secondaryToStop = _secondarySession.value?.takeIf { it.instanceId == instanceId }
        updateInstance(instanceId) { it.copy(status = DistroStatus.EXTRACTING, progress = 0f, detail = snapshot.name) }
        scope.launch {
            if (activeToStop != null) terminateSessionBlocking(activeToStop)
            if (secondaryToStop != null) terminateSecondaryBlocking(secondaryToStop)
            try {
                snapshotManager.restoreSnapshot(item, snapshot) { p ->
                    updateInstance(instanceId) { it.copy(progress = p, detail = "${(p * 100).toInt()}%") }
                }
                val bytes = installer.calculateDirectorySize(runtimeEngine.instanceDir(item))
                updateInstance(instanceId) {
                    it.copy(
                        status = DistroStatus.INSTALLED,
                        progress = 1f,
                        detail = "",
                        diskBytes = bytes,
                        quotaExceeded = false
                    )
                }
                settingsStore.saveInstances(_instances.value)
                _statusMessage.value = "Restored: ${snapshot.name}"
            } catch (t: Throwable) {
                updateInstance(instanceId) {
                    it.copy(status = DistroStatus.INSTALLED, progress = 1f, detail = "", errorMessage = t.message)
                }
                _statusMessage.value = t.message ?: "Restore failed"
            }
        }
    }

    fun deleteSnapshot(instanceId: String, snapshot: SnapshotEntry) {
        scope.launch {
            snapshotManager.deleteSnapshot(snapshot)
            updateInstance(instanceId) {
                it.copy(snapshots = it.snapshots.filterNot { s -> s.id == snapshot.id })
            }
            settingsStore.saveInstances(_instances.value)
        }
    }

    fun exportInstanceToUri(instanceId: String, uri: Uri) {
        val item = _instances.value.firstOrNull { it.instanceId == instanceId } ?: return
        if (_activeSession.value?.instanceId == instanceId || _secondarySession.value?.instanceId == instanceId) {
            _statusMessage.value = "Stop running session before export"
            return
        }
        updateInstance(instanceId) { it.copy(status = DistroStatus.CONFIGURING, progress = 0f, detail = "Export .tar.zst") }
        scope.launch {
            try {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    snapshotManager.exportToUriStream(item, out) { p ->
                        updateInstance(instanceId) { it.copy(progress = p, detail = "${(p * 100).toInt()}%") }
                    }
                } ?: throw IllegalStateException("Cannot open export target")
                updateInstance(instanceId) { it.copy(status = DistroStatus.INSTALLED, progress = 1f, detail = "") }
                _statusMessage.value = "Exported .tar.zst"
            } catch (t: Throwable) {
                updateInstance(instanceId) { it.copy(status = DistroStatus.INSTALLED, progress = 1f, detail = "") }
                _statusMessage.value = t.message ?: "Export failed"
            }
        }
    }

    fun importInstanceFromUri(uri: Uri) {
        val newId = "import_${System.currentTimeMillis()}"
        val placeholder = InstalledInstance(
            instanceId = newId,
            distroId = "alpine",
            displayName = "Importing…",
            distroName = "Archive",
            release = ".tar.zst",
            family = DistroFamily.APK,
            arch = DeviceArch.detect(),
            desktopEnv = DesktopEnv.CLI,
            browser = StarterBrowser.NONE,
            shell = ShellOption.SH,
            terminal = TerminalOption.XTERM,
            gpuBackend = _settings.value.defaultGpu,
            runtimeBackend = RuntimeBackend.PROOT,
            quotaGb = 8,
            fastfetchInstalled = false,
            createdAtMillis = System.currentTimeMillis(),
            lastLaunchedAtMillis = 0L,
            totalUsageMillis = 0L,
            launchCount = 0L,
            status = DistroStatus.EXTRACTING,
            progress = 0f,
            detail = ".tar.zst"
        )
        _instances.update { listOf(placeholder) + it }

        scope.launch {
            try {
                val targetDir = runtimeEngine.instanceDir(newId, null)
                val imported = context.contentResolver.openInputStream(uri)?.use { input ->
                    snapshotManager.importFromStream(input, newId, targetDir) { p ->
                        updateInstance(newId) { it.copy(progress = p, detail = "${(p * 100).toInt()}%") }
                    }
                } ?: throw IllegalStateException("Cannot read archive")
                val bytes = installer.calculateDirectorySize(targetDir)
                updateInstance(newId) { imported.copy(diskBytes = bytes) }
                settingsStore.saveInstances(_instances.value)
                _statusMessage.value = "Imported: ${imported.displayName}"
            } catch (t: Throwable) {
                _instances.update { list -> list.filterNot { it.instanceId == newId } }
                _statusMessage.value = t.message ?: "Import failed"
            }
        }
    }

    fun moveInstanceStorage(instanceId: String, targetLocation: StorageLocation, targetExternalRoot: String?) {
        val item = _instances.value.firstOrNull { it.instanceId == instanceId } ?: return
        if (_activeSession.value?.instanceId == instanceId || _secondarySession.value?.instanceId == instanceId) {
            _statusMessage.value = "Stop running session before moving storage"
            return
        }
        val cleanExt = if (targetLocation == StorageLocation.EXTERNAL) targetExternalRoot else null
        if (item.storageLocation == targetLocation && item.externalRootPath == cleanExt) return

        updateInstance(instanceId) { it.copy(status = DistroStatus.CONFIGURING, progress = 0.25f, detail = "Moving…") }
        scope.launch {
            val srcDir = runtimeEngine.instanceDir(item)
            val dstDir = runtimeEngine.instanceDir(instanceId, cleanExt)
            val ok = storageManager.moveInstanceDirectory(srcDir, dstDir)
            if (ok) {
                runtimeEngine.registerInstanceRoot(instanceId, cleanExt)
                val bytes = installer.calculateDirectorySize(dstDir)
                updateInstance(instanceId) {
                    it.copy(
                        storageLocation = targetLocation,
                        externalRootPath = cleanExt,
                        status = DistroStatus.INSTALLED,
                        progress = 1f,
                        detail = "",
                        diskBytes = bytes
                    )
                }
                settingsStore.saveInstances(_instances.value)
                _statusMessage.value = "Storage moved"
            } else {
                updateInstance(instanceId) {
                    it.copy(status = DistroStatus.INSTALLED, progress = 1f, detail = "")
                }
                _statusMessage.value = "Storage move failed"
            }
        }
    }

    fun addSharedFolder(instanceId: String, folder: SharedFolder) {
        updateInstanceConfig(instanceId) { item ->
            val updated = item.sharedFolders.filterNot { it.guestMountName == folder.guestMountName } + folder
            item.copy(sharedFolders = updated)
        }
        if (!folder.safUri.isNullOrBlank() && folder.hostPath.isBlank()) {
            syncSafFolder(instanceId, folder)
        }
    }

    fun removeSharedFolder(instanceId: String, folderId: String) {
        updateInstanceConfig(instanceId) { item ->
            item.copy(sharedFolders = item.sharedFolders.filterNot { it.id == folderId })
        }
    }

    fun syncSafFolder(instanceId: String, folder: SharedFolder) {
        val uriText = folder.safUri ?: return
        val item = _instances.value.firstOrNull { it.instanceId == instanceId } ?: return
        scope.launch {
            val bridgeDir = File(runtimeEngine.instanceDir(item), "shared_bridge/${folder.guestMountName}")
            runCatching {
                storageManager.syncSafFolderIntoBridge(Uri.parse(uriText), bridgeDir)
                _statusMessage.value = "Synced: /mnt/shared/${folder.guestMountName}"
            }.onFailure {
                _statusMessage.value = it.message ?: "Sync failed"
            }
        }
    }

    fun deliverSharedPayload(instanceId: String, payload: PendingSharePayload) {
        val item = _instances.value.firstOrNull { it.instanceId == instanceId } ?: return
        scope.launch {
            val info = ShareBridge.deliverToInstance(context, runtimeEngine, item, payload)
            _statusMessage.value = "Shared to ${item.displayName}: $info"
        }
    }

    fun allGpuDrivers(): List<GpuDriverProfile> =
        gpuDriverManager.allProfiles(_settings.value.customGpuDrivers)

    fun importGpuDriverZip(uri: Uri) {
        scope.launch {
            runCatching {
                val profile = gpuDriverManager.importDriverZip(uri)
                updateSettings {
                    it.copy(
                        customGpuDrivers = it.customGpuDrivers + profile,
                        selectedGpuDriverId = profile.id,
                        defaultGpu = profile.backend
                    )
                }
                _statusMessage.value = "Driver added: ${profile.name}"
            }.onFailure {
                _statusMessage.value = it.message ?: "Driver import failed"
            }
        }
    }

    fun downloadGpuDriverZip(url: String, label: String) {
        scope.launch {
            runCatching {
                val profile = gpuDriverManager.downloadDriverZip(url.trim(), label.trim())
                updateSettings {
                    it.copy(
                        customGpuDrivers = it.customGpuDrivers + profile,
                        selectedGpuDriverId = profile.id,
                        defaultGpu = profile.backend
                    )
                }
                _statusMessage.value = "Driver installed: ${profile.name}"
            }.onFailure {
                _statusMessage.value = it.message ?: "Driver download failed"
            }
        }
    }

    fun removeCustomGpuDriver(profile: GpuDriverProfile) {
        gpuDriverManager.removeCustomDriver(profile)
        updateSettings {
            val remaining = it.customGpuDrivers.filterNot { d -> d.id == profile.id }
            val nextId = if (it.selectedGpuDriverId == profile.id) "builtin_llvmpipe" else it.selectedGpuDriverId
            it.copy(customGpuDrivers = remaining, selectedGpuDriverId = nextId)
        }
    }

    fun benchmarkMirrors() {
        if (_benchmarkingMirrors.value) return
        scope.launch {
            _benchmarkingMirrors.value = true
            runCatching {
                val results = MirrorBenchmark.benchmarkAll()
                _mirrorResults.value = results
                val bestLxc = results.firstOrNull { it.kind == MirrorKind.LXC && it.ok }
                if (bestLxc != null) {
                    updateSettings { it.copy(selectedLxcMirrorUrl = bestLxc.baseUrl) }
                    val speedStr = if (bestLxc.speedKbps >= 1024L) {
                        String.format(Locale.US, "%.1f MB/s", bestLxc.speedKbps / 1024f)
                    } else if (bestLxc.speedKbps > 0L) {
                        "${bestLxc.speedKbps} KB/s"
                    } else {
                        "${bestLxc.latencyMs} ms"
                    }
                    _statusMessage.value = "Fastest: ${bestLxc.name} ($speedStr)"
                }
            }
            _benchmarkingMirrors.value = false
        }
    }

    fun installPackageIntoInstance(
        pending: PendingPackageInstall,
        instanceId: String,
        onOpenWorkspace: () -> Unit
    ) {
        val item = _instances.value.firstOrNull { it.instanceId == instanceId } ?: return
        if (item.family.isBsd) {
            _statusMessage.value = "Select a Linux container for packages"
            return
        }
        scope.launch {
            runCatching {
                val guestPath = PackageInstallerBridge.stagePackage(context, pending, runtimeEngine.rootfsDir(item))
                val cmd = PackageInstallerBridge.buildInstallCommand(guestPath, pending.kind, item.family)
                if (_activeSession.value?.instanceId == instanceId) {
                    writeToPty("$cmd\n".toByteArray())
                } else {
                    launchInstance(instanceId, forceCli = true)
                    delay(1_200L)
                    writeToPty("$cmd\n".toByteArray())
                }
                _statusMessage.value = "Installing ${pending.fileName}"
                withContext(Dispatchers.Main) {
                    onOpenWorkspace()
                }
            }.onFailure {
                _statusMessage.value = it.message ?: "Package install failed"
            }
        }
    }

    private fun buildExtraRuntimeEnv(): List<String> {
        val s = _settings.value
        val activeDriver = gpuDriverManager.allProfiles(s.customGpuDrivers)
            .firstOrNull { it.id == s.selectedGpuDriverId }
        val hidpi = HidpiScaler.compute(
            configuration = context.resources.configuration,
            hidpiProfile = s.hidpiProfile,
            fontProfile = s.fontProfile,
            customScalePercent = s.displayScalePercent
        )
        return buildList {
            addAll(gpuDriverManager.buildEnvOverrides(activeDriver))
            addAll(HidpiScaler.guestEnv(hidpi))
            val serialPort = usbPassthroughManager.serialBridgePort
            if (serialPort > 0) {
                add("THREEP_USB_SERIAL_PORT=$serialPort")
            }
            add("ADB_SERVER_SOCKET=tcp:127.0.0.1:${s.adbBridgePort}")
            add("THREEP_XKB_LAYOUT=${s.keyboardLayout.xkbCode}")
            add("XKB_DEFAULT_LAYOUT=${s.keyboardLayout.xkbCode}")
        }
    }

    fun launchSecondaryInstance(instanceId: String) {
        val instance = _instances.value.firstOrNull { it.instanceId == instanceId } ?: return
        if (!instance.isReady || instance.family.isBsd) return
        if (_secondarySession.value?.instanceId == instanceId) return
        val prevSecondary = _secondarySession.value

        val shellCommand =
            "if [ -x '${instance.shell.binaryPath}' ]; then exec '${instance.shell.binaryPath}' -l; " +
                "elif [ -x /bin/bash ]; then exec /bin/bash -l; else exec /bin/sh -l; fi"

        scope.launch {
            if (prevSecondary != null) {
                terminateSecondaryBlocking(prevSecondary)
            }
            val token = sessionSeq.incrementAndGet()
            currentSecondaryToken = token
            secondaryTerminalBuffer.clear()
            _secondaryTerminalVersion.value = secondaryTerminalBuffer.version
            val launchSpec = runtimeEngine.buildLaunchCommand(
                instance = instance,
                shellCommand = shellCommand,
                seccompEnabled = _settings.value.seccompEnabled,
                withDisplay = false,
                audioPort = 0,
                globalSharedFolders = _settings.value.globalSharedFolders,
                sshPort = 2322,
                extraEnv = buildExtraRuntimeEnv()
            )
            val result = PtyBridge.createSubprocess(
                cmd = launchSpec.executable,
                cwd = launchSpec.workingDir,
                args = launchSpec.args,
                env = launchSpec.env,
                rows = 24,
                cols = 72
            ) ?: run {
                _statusMessage.value = "Failed to start split session"
                return@launch
            }
            if (result.size < 2) return@launch
            val masterFd = result[0]
            val pid = result[1]
            val pfd = ParcelFileDescriptor.adoptFd(masterFd)
            secondaryPtyMasterPfd = pfd
            secondaryPtyOut = FileOutputStream(pfd.fileDescriptor)
            _secondarySession.value = ActiveSession(
                instanceId = instanceId,
                displayName = instance.displayName,
                distroName = instance.distroName,
                desktopEnv = DesktopEnv.CLI,
                runtimeBackend = instance.runtimeBackend,
                gpuBackend = instance.gpuBackend,
                pid = pid,
                masterFd = masterFd,
                isDesktop = false,
                startedAtMillis = System.currentTimeMillis()
            )
            launch {
                val input = FileInputStream(pfd.fileDescriptor)
                val buf = ByteArray(8192)
                try {
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        secondaryTerminalBuffer.append(buf, n)
                        _secondaryTerminalVersion.value = secondaryTerminalBuffer.version
                    }
                } catch (_: Throwable) {
                }
            }
            PtyBridge.waitForProcess(pid)
            cleanupSecondarySession(token)
        }
    }

    fun writeToSecondaryPty(data: ByteArray) {
        scope.launch {
            runCatching {
                secondaryPtyOut?.write(data)
                secondaryPtyOut?.flush()
            }
        }
    }

    fun stopSecondarySession() {
        val sec = _secondarySession.value ?: return
        scope.launch {
            terminateSecondaryBlocking(sec)
        }
    }

    private suspend fun terminateSecondaryBlocking(sec: ActiveSession) {
        val token = currentSecondaryToken
        if (sec.isSuspended) PtyBridge.signalProcessGroup(sec.pid, 18)
        PtyBridge.signalProcessGroup(sec.pid, 15)
        delay(120L)
        PtyBridge.signalProcessGroup(sec.pid, 9)
        cleanupSecondarySession(token)
    }

    @Synchronized
    private fun cleanupSecondarySession(token: Long) {
        if (currentSecondaryToken != token) return
        currentSecondaryToken = 0L
        thermalPausedSecondary = false
        autoSuspendedSecondaryByLifecycle = false
        runCatching { secondaryPtyOut?.close() }
        runCatching { secondaryPtyMasterPfd?.close() }
        secondaryPtyOut = null
        secondaryPtyMasterPfd = null
        _secondarySession.value = null
    }

    fun launchInstance(instanceId: String, forceCli: Boolean = false) {
        val instance = _instances.value.firstOrNull { it.instanceId == instanceId } ?: return
        if (!instance.isReady) return
        if (instance.isCompressed) {
            decompressInstance(instanceId) { launchInstance(instanceId, forceCli) }
            return
        }
        if (_activeSession.value?.instanceId == instanceId) return
        val prevSession = _activeSession.value

        val isDesktop = !forceCli && instance.isGraphical
        val sshPort = 2222 + ((instanceId.hashCode() and 0x7FFF) % 100)
        val audioActive = _settings.value.audioEnabled && instance.audioEnabled && !instance.family.isBsd
        val shellCommand = when {
            instance.family.isBsd -> "exec /vm/boot-vm.sh"
            isDesktop -> "/etc/3hplinux-xsession.sh"
            else ->
                "if [ -x '${instance.shell.binaryPath}' ]; then exec '${instance.shell.binaryPath}' -l; " +
                    "elif [ -x /bin/bash ]; then exec /bin/bash -l; else exec /bin/sh -l; fi"
        }

        scope.launch {
            if (prevSession != null) {
                terminateSessionBlocking(prevSession)
            }
            val token = sessionSeq.incrementAndGet()
            currentSessionToken = token
            terminalBuffer.clear()
            _terminalVersion.value = terminalBuffer.version
            liveFps = 0f

            val audioPort = if (audioActive) audioServer.start() else 0

            if (isDesktop && !instance.family.isBsd) {
                context.startService(Intent(context, X11ServerService::class.java))
                virglProcess = runtimeEngine.startVirglServerIfNeeded(instance.gpuBackend)
            }

            val launchSpec = runtimeEngine.buildLaunchCommand(
                instance = instance,
                shellCommand = shellCommand,
                seccompEnabled = _settings.value.seccompEnabled,
                withDisplay = isDesktop && !instance.family.isBsd,
                audioPort = audioPort,
                globalSharedFolders = _settings.value.globalSharedFolders,
                sshPort = sshPort,
                extraEnv = buildExtraRuntimeEnv()
            )
            diagnosticsDoctor.appendBootLog(
                instanceId,
                "Launching ${instance.displayName} (${instance.runtimeBackend.name}, ${instance.desktopEnv.id}, xkb=${_settings.value.keyboardLayout.xkbCode})"
            )

            val result = PtyBridge.createSubprocess(
                cmd = launchSpec.executable,
                cwd = launchSpec.workingDir,
                args = launchSpec.args,
                env = launchSpec.env,
                rows = 32,
                cols = 96
            )
            if (result == null || result.size < 2) {
                currentSessionToken = 0L
                audioServer.stop()
                virglProcess?.destroyForcibly()
                virglProcess = null
                _statusMessage.value = "Failed to start subprocess"
                diagnosticsDoctor.appendBootLog(instanceId, "ERROR: PtyBridge.createSubprocess failed")
                return@launch
            }

            val masterFd = result[0]
            val pid = result[1]
            val pfd = ParcelFileDescriptor.adoptFd(masterFd)
            ptyMasterPfd = pfd
            ptyOut = FileOutputStream(pfd.fileDescriptor)

            val startNow = System.currentTimeMillis()
            lastUsageFlushAtMillis = startNow
            autoSuspendedByLifecycle = false
            updateInstance(instanceId) {
                it.copy(
                    status = DistroStatus.RUNNING,
                    lastLaunchedAtMillis = startNow,
                    launchCount = it.launchCount + 1L,
                    isSuspended = false
                )
            }
            settingsStore.saveInstances(_instances.value)

            val session = ActiveSession(
                instanceId = instanceId,
                displayName = instance.displayName,
                distroName = instance.distroName,
                desktopEnv = instance.desktopEnv,
                runtimeBackend = instance.runtimeBackend,
                gpuBackend = instance.gpuBackend,
                pid = pid,
                masterFd = masterFd,
                isDesktop = isDesktop,
                startedAtMillis = startNow,
                isBsd = instance.family.isBsd,
                bsdDisplayMode = instance.bsdDisplayMode,
                vncPort = instance.vncPort,
                sshPort = sshPort,
                audioPort = audioPort,
                isSuspended = false
            )
            _activeSession.value = session
            LinuxSessionService.start(context, instance.displayName)

            usageTickerJob?.cancel()
            usageTickerJob = scope.launch {
                while (isActive) {
                    delay(5_000L)
                    flushUsageTime(instanceId)
                }
            }

            quotaGuardJob?.cancel()
            if (instance.quotaGb > 0 && !instance.hardQuotaImage && !instance.family.isBsd) {
                quotaGuardJob = scope.launch {
                    val limitBytes = instance.quotaGb.toLong() * 1024L * 1024L * 1024L
                    while (isActive) {
                        delay(10_000L)
                        val bytes = installer.calculateDirectorySize(runtimeEngine.instanceDir(instance))
                        val exceeded = bytes > limitBytes
                        val prevExceeded = _instances.value.firstOrNull { it.instanceId == instanceId }?.quotaExceeded == true
                        updateInstance(instanceId) { it.copy(diskBytes = bytes, quotaExceeded = exceeded) }
                        if (exceeded != prevExceeded) {
                            settingsStore.saveInstances(_instances.value)
                        }
                        if (exceeded && _activeSession.value?.isSuspended == false) {
                            _statusMessage.value = "Storage limit exceeded (${instance.quotaGb} GB)"
                            suspendActiveSession()
                        }
                    }
                }
            }

            outboxJob?.cancel()
            if (!instance.family.isBsd) {
                outboxJob = scope.launch {
                    val outbox = runtimeEngine.outboxDir()
                    val guestRootfs = runtimeEngine.rootfsDir(instance)
                    while (isActive) {
                        ShareBridge.pollOutboxShareIntents(context, outbox, guestRootfs)
                        delay(1_500L)
                    }
                }
            }

            launch {
                val input = FileInputStream(pfd.fileDescriptor)
                val buf = ByteArray(8192)
                try {
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        terminalBuffer.append(buf, n)
                        _terminalVersion.value = terminalBuffer.version
                    }
                } catch (_: Throwable) {
                }
            }

            PtyBridge.waitForProcess(pid)
            cleanupSession(instanceId, token, instance.runtimeBackend, instance.externalRootPath)
        }
    }

    fun runBsdProvisionScript(instanceId: String) {
        val instance = _instances.value.firstOrNull { it.instanceId == instanceId } ?: return
        if (!instance.family.isBsd) return
        val scriptFile = File(runtimeEngine.instanceDir(instance), "provision-bsd.sh")
        val scriptText = if (scriptFile.exists()) {
            scriptFile.readText()
        } else {
            val spec = DistroCatalog.byId(instance.distroId) ?: return
            RootfsInstaller.buildBsdProvisionScript(
                InstallRequest(
                    spec = spec,
                    instanceName = instance.displayName,
                    quotaGb = instance.quotaGb,
                    desktopEnv = instance.desktopEnv,
                    browser = instance.browser,
                    shell = instance.shell,
                    terminal = instance.terminal,
                    gpuBackend = instance.gpuBackend,
                    runtimeBackend = instance.runtimeBackend,
                    qemuRamMb = instance.qemuRamMb,
                    qemuCpuCores = instance.qemuCpuCores,
                    bsdDisplayMode = instance.bsdDisplayMode,
                    audioEnabled = instance.audioEnabled
                )
            )
        }.trimEnd()
        val payload = "cat << 'THREEP_BSD_EOF' > /root/provision-bsd.sh\n$scriptText\nTHREEP_BSD_EOF\nchmod +x /root/provision-bsd.sh && sh /root/provision-bsd.sh\n"
        writeToPty(payload.toByteArray())
        _statusMessage.value = "Sent BSD desktop setup script to console"
    }

    fun writeToPty(data: ByteArray) {
        scope.launch {
            runCatching {
                ptyOut?.write(data)
                ptyOut?.flush()
            }
        }
    }

    fun resizePty(rows: Int, cols: Int) {
        val fd = _activeSession.value?.masterFd ?: return
        PtyBridge.setPtyWindowSize(fd, rows, cols)
    }

    fun setActiveWorkspaceIndex(index: Int) {
        _activeSession.update { it?.copy(activeWorkspaceIndex = index.coerceIn(0, 3)) }
    }

    fun toggleSuspendActiveSession() {
        val session = _activeSession.value ?: return
        if (session.isSuspended) resumeActiveSession() else suspendActiveSession()
    }

    fun suspendActiveSession() {
        val session = _activeSession.value ?: return
        if (session.isSuspended) return
        PtyBridge.signalProcessGroup(session.pid, 19)
        _activeSession.value = session.copy(isSuspended = true)
        updateInstance(session.instanceId) { it.copy(isSuspended = true) }
    }

    fun resumeActiveSession() {
        val session = _activeSession.value ?: return
        if (!session.isSuspended) return
        PtyBridge.signalProcessGroup(session.pid, 18)
        _activeSession.value = session.copy(isSuspended = false)
        updateInstance(session.instanceId) { it.copy(isSuspended = false) }
    }

    fun onAppBackgrounded() {
        val autoSuspend = _settings.value.autoSuspendOnBackground
        val session = _activeSession.value
        if (session != null &&
            autoSuspend &&
            session.runtimeBackend == RuntimeBackend.PROOT &&
            !audioServer.isStreaming &&
            !session.isSuspended
        ) {
            autoSuspendedByLifecycle = true
            suspendActiveSession()
        }
        val sec = _secondarySession.value
        if (sec != null && autoSuspend && sec.runtimeBackend == RuntimeBackend.PROOT && !sec.isSuspended) {
            PtyBridge.signalProcessGroup(sec.pid, 19)
            _secondarySession.value = sec.copy(isSuspended = true)
            autoSuspendedSecondaryByLifecycle = true
        }
    }

    fun onAppForegrounded() {
        if (autoSuspendedByLifecycle) {
            autoSuspendedByLifecycle = false
            resumeActiveSession()
        }
        if (autoSuspendedSecondaryByLifecycle) {
            autoSuspendedSecondaryByLifecycle = false
            val sec = _secondarySession.value
            if (sec != null && sec.isSuspended && !thermalPausedSecondary) {
                PtyBridge.signalProcessGroup(sec.pid, 18)
                _secondarySession.value = sec.copy(isSuspended = false)
            }
        }
    }

    fun stopActiveSession() {
        val session = _activeSession.value ?: return
        scope.launch {
            terminateSessionBlocking(session)
        }
    }

    private suspend fun terminateSessionBlocking(session: ActiveSession) {
        val token = currentSessionToken
        if (session.isSuspended) {
            PtyBridge.signalProcessGroup(session.pid, 18)
        }
        PtyBridge.signalProcessGroup(session.pid, 15)
        delay(150L)
        PtyBridge.signalProcessGroup(session.pid, 9)
        val item = _instances.value.firstOrNull { it.instanceId == session.instanceId }
        val extRoot = if (item?.storageLocation == StorageLocation.EXTERNAL) item.externalRootPath else null
        cleanupSession(session.instanceId, token, session.runtimeBackend, extRoot)
    }

    @Synchronized
    private fun flushUsageTime(instanceId: String) {
        val now = System.currentTimeMillis()
        val delta = (now - lastUsageFlushAtMillis).coerceAtLeast(0L)
        if (delta == 0L) return
        lastUsageFlushAtMillis = now
        updateInstance(instanceId) {
            it.copy(totalUsageMillis = it.totalUsageMillis + delta)
        }
        settingsStore.saveInstances(_instances.value)
    }

    @Synchronized
    private fun cleanupSession(
        instanceId: String,
        token: Long,
        runtimeBackend: RuntimeBackend,
        externalRootPath: String?
    ) {
        if (currentSessionToken != token || _activeSession.value?.instanceId != instanceId) return
        currentSessionToken = 0L
        usageTickerJob?.cancel()
        usageTickerJob = null
        quotaGuardJob?.cancel()
        quotaGuardJob = null
        outboxJob?.cancel()
        outboxJob = null
        autoSuspendedByLifecycle = false
        liveFps = 0f
        flushUsageTime(instanceId)

        runCatching { ptyOut?.close() }
        runCatching { ptyMasterPfd?.close() }
        ptyOut = null
        ptyMasterPfd = null
        runCatching { virglProcess?.destroyForcibly() }
        virglProcess = null
        audioServer.stop()
        if (runtimeBackend == RuntimeBackend.CHROOT) {
            runtimeEngine.unmountChroot(instanceId, externalRootPath)
        }
        val bytes = installer.calculateDirectorySize(runtimeEngine.instanceDir(instanceId, externalRootPath))
        updateInstance(instanceId) {
            it.copy(status = DistroStatus.INSTALLED, isSuspended = false, diskBytes = bytes)
        }
        settingsStore.saveInstances(_instances.value)
        _activeSession.value = null
        LinuxSessionService.stop(context)
    }

    private fun updateInstance(instanceId: String, transform: (InstalledInstance) -> InstalledInstance) {
        _instances.update { list ->
            list.map { if (it.instanceId == instanceId) transform(it) else it }
        }
    }
}
