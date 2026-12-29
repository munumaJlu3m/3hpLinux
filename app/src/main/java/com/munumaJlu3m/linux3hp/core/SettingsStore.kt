package com.munumaJlu3m.linux3hp.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class SettingsStore(context: Context) {

    private val prefs = context.getSharedPreferences("3hplinux_prefs", Context.MODE_PRIVATE)

    fun loadSettings(): AppSettings {
        val theme = parseEnum(prefs.getString(KEY_THEME, null), ThemeMode.DARK)
        val language = AppLanguage.fromCode(prefs.getString(KEY_LANGUAGE, null))
        val gpu = parseEnum(prefs.getString(KEY_GPU, null), GpuBackend.LLVMPIPE)
        val runtime = parseEnum(prefs.getString(KEY_RUNTIME, null), RuntimeBackend.PROOT)
        val input = parseEnum(prefs.getString(KEY_INPUT, null), InputMode.TOUCHPAD)
        val seccomp = prefs.getBoolean(KEY_SECCOMP, true)
        val keepScreenOn = prefs.getBoolean(KEY_KEEP_SCREEN_ON, true)
        val clipboardSync = prefs.getBoolean(KEY_CLIPBOARD_SYNC, true)
        val floatingKeysVisible = prefs.getBoolean(KEY_FLOATING_KEYS, true)
        val scale = prefs.getInt(KEY_DISPLAY_SCALE, 100).coerceIn(60, 200)
        val onboarded = prefs.getBoolean(KEY_ONBOARDED, false)
        val autoSuspend = prefs.getBoolean(KEY_AUTO_SUSPEND, true)
        val audioEnabled = prefs.getBoolean(KEY_AUDIO_ENABLED, true)
        val volUp = parseEnum(prefs.getString(KEY_VOL_UP, null), HardwareKeyBinding.CTRL_C)
        val volDown = parseEnum(prefs.getString(KEY_VOL_DOWN, null), HardwareKeyBinding.TAB)
        val gamepad = prefs.getBoolean(KEY_GAMEPAD, true)
        val pointerCapture = prefs.getBoolean(KEY_POINTER_CAPTURE, true)
        val qemuRam = prefs.getInt(KEY_QEMU_RAM, 1024).coerceIn(512, 8192)
        val qemuCpu = prefs.getInt(KEY_QEMU_CPU, 2).coerceIn(1, 8)
        val vDesktops = prefs.getInt(KEY_VDESKTOPS, 4).coerceIn(2, 4)
        val globalFolders = parseSharedFolders(prefs.getString(KEY_GLOBAL_FOLDERS, null))
        val selectedGpuDriverId = prefs.getString(KEY_GPU_DRIVER_ID, null) ?: "builtin_llvmpipe"
        val customGpuDrivers = parseGpuDrivers(prefs.getString(KEY_CUSTOM_GPU_DRIVERS, null))
        val selectedMirrorUrl = prefs.getString(KEY_LXC_MIRROR_URL, null) ?: MirrorResolver.LXC_STREAMS_BASE
        val hidpiProfile = parseEnum(prefs.getString(KEY_HIDPI_PROFILE, null), HidpiProfile.AUTO)
        val fontProfile = parseEnum(prefs.getString(KEY_FONT_PROFILE, null), FontProfile.STANDARD)
        val remoteCastPort = prefs.getInt(KEY_REMOTE_CAST_PORT, 8080).coerceIn(1024, 65535)
        val remoteCastPin = prefs.getString(KEY_REMOTE_CAST_PIN, null).orEmpty()
        val adbBridgePort = prefs.getInt(KEY_ADB_BRIDGE_PORT, 5037).coerceIn(1024, 65535)
        val streamMode = parseEnum(prefs.getString(KEY_STREAM_MODE, null), StreamMode.AUTO_H264)
        val powerProfile = parseEnum(prefs.getString(KEY_POWER_PROFILE, null), PowerProfile.BALANCED)
        val thermalThreshold = prefs.getInt(KEY_THERMAL_THRESHOLD, 42).coerceIn(35, 52)
        val kbLayout = parseEnum(prefs.getString(KEY_KB_LAYOUT, null), KeyboardLayoutProfile.US)
        val fullscreenWorkspace = prefs.getBoolean(KEY_FULLSCREEN_WORKSPACE, true)
        val autoFastestMirror = prefs.getBoolean(KEY_AUTO_FASTEST_MIRROR, true)

        return AppSettings(
            themeMode = theme,
            language = language,
            defaultGpu = gpu,
            defaultRuntime = runtime,
            defaultInputMode = input,
            seccompEnabled = seccomp,
            keepScreenOn = keepScreenOn,
            clipboardSync = clipboardSync,
            floatingKeysVisible = floatingKeysVisible,
            displayScalePercent = scale,
            onboardingCompleted = onboarded,
            autoSuspendOnBackground = autoSuspend,
            audioEnabled = audioEnabled,
            volumeUpBinding = volUp,
            volumeDownBinding = volDown,
            gamepadMappingEnabled = gamepad,
            pointerCaptureInDesktopMode = pointerCapture,
            defaultQemuRamMb = qemuRam,
            defaultQemuCpuCores = qemuCpu,
            virtualDesktopCount = vDesktops,
            globalSharedFolders = globalFolders,
            selectedGpuDriverId = selectedGpuDriverId,
            customGpuDrivers = customGpuDrivers,
            selectedLxcMirrorUrl = selectedMirrorUrl,
            hidpiProfile = hidpiProfile,
            fontProfile = fontProfile,
            remoteCastPort = remoteCastPort,
            remoteCastPin = remoteCastPin,
            adbBridgePort = adbBridgePort,
            remoteStreamMode = streamMode,
            powerProfile = powerProfile,
            thermalThresholdC = thermalThreshold,
            keyboardLayout = kbLayout,
            fullscreenWorkspace = fullscreenWorkspace,
            autoFastestMirror = autoFastestMirror
        )
    }

    fun saveSettings(settings: AppSettings) {
        buildSettingsEditor(settings).apply()
    }

    fun saveSettingsNow(settings: AppSettings) {
        buildSettingsEditor(settings).commit()
    }

    private fun buildSettingsEditor(settings: AppSettings) =
        prefs.edit()
            .putString(KEY_THEME, settings.themeMode.name)
            .putString(KEY_LANGUAGE, settings.language.code)
            .putString(KEY_GPU, settings.defaultGpu.name)
            .putString(KEY_RUNTIME, settings.defaultRuntime.name)
            .putString(KEY_INPUT, settings.defaultInputMode.name)
            .putBoolean(KEY_SECCOMP, settings.seccompEnabled)
            .putBoolean(KEY_KEEP_SCREEN_ON, settings.keepScreenOn)
            .putBoolean(KEY_CLIPBOARD_SYNC, settings.clipboardSync)
            .putBoolean(KEY_FLOATING_KEYS, settings.floatingKeysVisible)
            .putInt(KEY_DISPLAY_SCALE, settings.displayScalePercent)
            .putBoolean(KEY_ONBOARDED, settings.onboardingCompleted)
            .putBoolean(KEY_AUTO_SUSPEND, settings.autoSuspendOnBackground)
            .putBoolean(KEY_AUDIO_ENABLED, settings.audioEnabled)
            .putString(KEY_VOL_UP, settings.volumeUpBinding.name)
            .putString(KEY_VOL_DOWN, settings.volumeDownBinding.name)
            .putBoolean(KEY_GAMEPAD, settings.gamepadMappingEnabled)
            .putBoolean(KEY_POINTER_CAPTURE, settings.pointerCaptureInDesktopMode)
            .putInt(KEY_QEMU_RAM, settings.defaultQemuRamMb)
            .putInt(KEY_QEMU_CPU, settings.defaultQemuCpuCores)
            .putInt(KEY_VDESKTOPS, settings.virtualDesktopCount)
            .putString(KEY_GLOBAL_FOLDERS, serializeSharedFolders(settings.globalSharedFolders).toString())
            .putString(KEY_GPU_DRIVER_ID, settings.selectedGpuDriverId)
            .putString(KEY_CUSTOM_GPU_DRIVERS, serializeGpuDrivers(settings.customGpuDrivers).toString())
            .putString(KEY_LXC_MIRROR_URL, settings.selectedLxcMirrorUrl)
            .putString(KEY_HIDPI_PROFILE, settings.hidpiProfile.name)
            .putString(KEY_FONT_PROFILE, settings.fontProfile.name)
            .putInt(KEY_REMOTE_CAST_PORT, settings.remoteCastPort)
            .putString(KEY_REMOTE_CAST_PIN, settings.remoteCastPin)
            .putInt(KEY_ADB_BRIDGE_PORT, settings.adbBridgePort)
            .putString(KEY_STREAM_MODE, settings.remoteStreamMode.name)
            .putString(KEY_POWER_PROFILE, settings.powerProfile.name)
            .putInt(KEY_THERMAL_THRESHOLD, settings.thermalThresholdC)
            .putString(KEY_KB_LAYOUT, settings.keyboardLayout.name)
            .putBoolean(KEY_FULLSCREEN_WORKSPACE, settings.fullscreenWorkspace)
            .putBoolean(KEY_AUTO_FASTEST_MIRROR, settings.autoFastestMirror)

    fun loadInstances(): List<InstalledInstance> {
        val raw = prefs.getString(KEY_INSTANCES, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    deserializeInstance(obj)?.let(::add)
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun saveInstances(instances: List<InstalledInstance>) {
        val array = JSONArray()
        instances.forEach { array.put(serializeInstance(it)) }
        prefs.edit().putString(KEY_INSTANCES, array.toString()).apply()
    }

    fun serializeInstance(item: InstalledInstance): JSONObject =
        JSONObject().apply {
            put("instanceId", item.instanceId)
            put("distroId", item.distroId)
            put("displayName", item.displayName)
            put("distroName", item.distroName)
            put("release", item.release)
            put("family", item.family.name)
            put("arch", item.arch.name)
            put("desktopEnv", item.desktopEnv.name)
            put("browser", item.browser.name)
            put("shell", item.shell.name)
            put("terminal", item.terminal.name)
            put("gpuBackend", item.gpuBackend.name)
            put("runtimeBackend", item.runtimeBackend.name)
            put("quotaGb", item.quotaGb)
            put("fastfetchInstalled", item.fastfetchInstalled)
            put("createdAtMillis", item.createdAtMillis)
            put("lastLaunchedAtMillis", item.lastLaunchedAtMillis)
            put("totalUsageMillis", item.totalUsageMillis)
            put("launchCount", item.launchCount)
            put("diskBytes", item.diskBytes)
            put("status", item.status.name)
            put("errorMessage", item.errorMessage)
            put("storageLocation", item.storageLocation.name)
            put("externalRootPath", item.externalRootPath)
            put("hardQuotaImage", item.hardQuotaImage)
            put("sharedFolders", serializeSharedFolders(item.sharedFolders))
            put("snapshots", serializeSnapshots(item.snapshots))
            put("qemuRamMb", item.qemuRamMb)
            put("qemuCpuCores", item.qemuCpuCores)
            put("bsdDisplayMode", item.bsdDisplayMode.name)
            put("vncPort", item.vncPort)
            put("audioEnabled", item.audioEnabled)
            put("quotaExceeded", item.quotaExceeded)
            put("slimInstall", item.slimInstall)
            put("isCompressed", item.isCompressed)
            put("compressedBytes", item.compressedBytes)
            put("originalDiskBytes", item.originalDiskBytes)
        }

    fun deserializeInstance(obj: JSONObject): InstalledInstance? {
        val instanceId = obj.optString("instanceId")
        val distroId = obj.optString("distroId")
        if (instanceId.isBlank() || distroId.isBlank()) return null
        val savedStatus = parseEnum(obj.optString("status"), DistroStatus.INSTALLED)
        val restoredStatus = when (savedStatus) {
            DistroStatus.RUNNING -> DistroStatus.INSTALLED
            DistroStatus.QUEUED,
            DistroStatus.DOWNLOADING,
            DistroStatus.EXTRACTING,
            DistroStatus.CONFIGURING -> DistroStatus.ERROR
            else -> savedStatus
        }
        return InstalledInstance(
            instanceId = instanceId,
            distroId = distroId,
            displayName = obj.optString("displayName", distroId),
            distroName = obj.optString("distroName", distroId),
            release = obj.optString("release", ""),
            family = parseEnum(obj.optString("family"), DistroFamily.APK),
            arch = parseEnum(obj.optString("arch"), DeviceArch.detect()),
            desktopEnv = parseEnum(obj.optString("desktopEnv"), DesktopEnv.CLI),
            browser = parseEnum(obj.optString("browser"), StarterBrowser.NONE),
            shell = parseEnum(obj.optString("shell"), ShellOption.SH),
            terminal = parseEnum(obj.optString("terminal"), TerminalOption.XFCE4_TERMINAL),
            gpuBackend = parseEnum(obj.optString("gpuBackend"), GpuBackend.LLVMPIPE),
            runtimeBackend = parseEnum(obj.optString("runtimeBackend"), RuntimeBackend.PROOT),
            quotaGb = obj.optInt("quotaGb", 8),
            fastfetchInstalled = obj.optBoolean("fastfetchInstalled", false),
            createdAtMillis = obj.optLong("createdAtMillis", System.currentTimeMillis()),
            lastLaunchedAtMillis = obj.optLong("lastLaunchedAtMillis", 0L),
            totalUsageMillis = obj.optLong("totalUsageMillis", 0L),
            launchCount = obj.optLong("launchCount", 0L),
            diskBytes = obj.optLong("diskBytes", 0L),
            status = restoredStatus,
            progress = if (restoredStatus == DistroStatus.INSTALLED) 1f else 0f,
            errorMessage = if (restoredStatus == DistroStatus.ERROR) {
                obj.optString("errorMessage").takeIf { it.isNotBlank() }
            } else {
                null
            },
            storageLocation = parseEnum(obj.optString("storageLocation"), StorageLocation.INTERNAL),
            externalRootPath = obj.optString("externalRootPath").takeIf { it.isNotBlank() },
            hardQuotaImage = obj.optBoolean("hardQuotaImage", false),
            sharedFolders = parseSharedFoldersArray(obj.optJSONArray("sharedFolders")),
            snapshots = parseSnapshotsArray(obj.optJSONArray("snapshots")),
            qemuRamMb = obj.optInt("qemuRamMb", 1024).coerceIn(512, 8192),
            qemuCpuCores = obj.optInt("qemuCpuCores", 2).coerceIn(1, 8),
            bsdDisplayMode = parseEnum(obj.optString("bsdDisplayMode"), BsdDisplayMode.VNC_GUI),
            vncPort = obj.optInt("vncPort", 5900),
            audioEnabled = obj.optBoolean("audioEnabled", true),
            isSuspended = false,
            quotaExceeded = obj.optBoolean("quotaExceeded", false),
            slimInstall = obj.optBoolean("slimInstall", false),
            isCompressed = obj.optBoolean("isCompressed", false),
            compressedBytes = obj.optLong("compressedBytes", 0L),
            originalDiskBytes = obj.optLong("originalDiskBytes", 0L)
        )
    }

    private fun serializeSharedFolders(list: List<SharedFolder>): JSONArray {
        val arr = JSONArray()
        list.forEach { folder ->
            arr.put(
                JSONObject().apply {
                    put("id", folder.id)
                    put("name", folder.name)
                    put("hostPath", folder.hostPath)
                    put("guestMountName", folder.guestMountName)
                    put("safUri", folder.safUri)
                    put("readOnly", folder.readOnly)
                }
            )
        }
        return arr
    }

    private fun parseSharedFolders(raw: String?): List<SharedFolder> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching { parseSharedFoldersArray(JSONArray(raw)) }.getOrDefault(emptyList())
    }

    private fun parseSharedFoldersArray(arr: JSONArray?): List<SharedFolder> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                val hostPath = obj.optString("hostPath")
                val guestName = obj.optString("guestMountName")
                if (id.isBlank() || guestName.isBlank()) continue
                add(
                    SharedFolder(
                        id = id,
                        name = obj.optString("name", guestName),
                        hostPath = hostPath,
                        guestMountName = guestName,
                        safUri = obj.optString("safUri").takeIf { it.isNotBlank() },
                        readOnly = obj.optBoolean("readOnly", false)
                    )
                )
            }
        }
    }

    private fun serializeSnapshots(list: List<SnapshotEntry>): JSONArray {
        val arr = JSONArray()
        list.forEach { snap ->
            arr.put(
                JSONObject().apply {
                    put("id", snap.id)
                    put("name", snap.name)
                    put("createdAtMillis", snap.createdAtMillis)
                    put("sizeBytes", snap.sizeBytes)
                    put("archivePath", snap.archivePath)
                }
            )
        }
        return arr
    }

    private fun parseSnapshotsArray(arr: JSONArray?): List<SnapshotEntry> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id")
                val path = obj.optString("archivePath")
                if (id.isBlank() || path.isBlank()) continue
                add(
                    SnapshotEntry(
                        id = id,
                        name = obj.optString("name", id),
                        createdAtMillis = obj.optLong("createdAtMillis", 0L),
                        sizeBytes = obj.optLong("sizeBytes", 0L),
                        archivePath = path
                    )
                )
            }
        }
    }

    private fun serializeGpuDrivers(list: List<GpuDriverProfile>): JSONArray {
        val arr = JSONArray()
        list.forEach { d ->
            arr.put(
                JSONObject().apply {
                    put("id", d.id)
                    put("name", d.name)
                    put("backend", d.backend.name)
                    put("version", d.version)
                    put("vendor", d.vendor.name)
                    put("icdPath", d.icdPath)
                    put("libDir", d.libDir)
                    put("isBuiltIn", d.isBuiltIn)
                }
            )
        }
        return arr
    }

    private fun parseGpuDrivers(raw: String?): List<GpuDriverProfile> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    if (id.isBlank()) continue
                    add(
                        GpuDriverProfile(
                            id = id,
                            name = obj.optString("name", id),
                            backend = parseEnum(obj.optString("backend"), GpuBackend.ZINK_TURNIP),
                            version = obj.optString("version", "Custom"),
                            vendor = parseEnum(obj.optString("vendor"), GpuVendor.UNKNOWN),
                            icdPath = obj.optString("icdPath").takeIf { it.isNotBlank() },
                            libDir = obj.optString("libDir").takeIf { it.isNotBlank() },
                            isBuiltIn = obj.optBoolean("isBuiltIn", false)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, fallback: T): T {
        if (raw.isNullOrBlank()) return fallback
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }

    companion object {
        private const val KEY_THEME = "theme_mode"
        private const val KEY_LANGUAGE = "language_code"
        private const val KEY_GPU = "default_gpu"
        private const val KEY_RUNTIME = "default_runtime"
        private const val KEY_INPUT = "input_mode"
        private const val KEY_SECCOMP = "seccomp_enabled"
        private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"
        private const val KEY_CLIPBOARD_SYNC = "clipboard_sync"
        private const val KEY_FLOATING_KEYS = "floating_keys_visible"
        private const val KEY_DISPLAY_SCALE = "display_scale_percent"
        private const val KEY_ONBOARDED = "has_completed_onboarding"
        private const val KEY_AUTO_SUSPEND = "auto_suspend_bg"
        private const val KEY_AUDIO_ENABLED = "audio_enabled"
        private const val KEY_VOL_UP = "volume_up_binding"
        private const val KEY_VOL_DOWN = "volume_down_binding"
        private const val KEY_GAMEPAD = "gamepad_mapping_enabled"
        private const val KEY_POINTER_CAPTURE = "pointer_capture_desktop"
        private const val KEY_QEMU_RAM = "default_qemu_ram_mb"
        private const val KEY_QEMU_CPU = "default_qemu_cpu_cores"
        private const val KEY_VDESKTOPS = "virtual_desktop_count"
        private const val KEY_GLOBAL_FOLDERS = "global_shared_folders_json"
        private const val KEY_GPU_DRIVER_ID = "selected_gpu_driver_id"
        private const val KEY_CUSTOM_GPU_DRIVERS = "custom_gpu_drivers_json"
        private const val KEY_LXC_MIRROR_URL = "selected_lxc_mirror_url"
        private const val KEY_HIDPI_PROFILE = "hidpi_profile"
        private const val KEY_FONT_PROFILE = "font_profile"
        private const val KEY_REMOTE_CAST_PORT = "remote_cast_port"
        private const val KEY_REMOTE_CAST_PIN = "remote_cast_pin"
        private const val KEY_ADB_BRIDGE_PORT = "adb_bridge_port"
        private const val KEY_STREAM_MODE = "remote_stream_mode"
        private const val KEY_POWER_PROFILE = "power_profile"
        private const val KEY_THERMAL_THRESHOLD = "thermal_threshold_c"
        private const val KEY_KB_LAYOUT = "keyboard_layout_profile"
        private const val KEY_FULLSCREEN_WORKSPACE = "fullscreen_workspace"
        private const val KEY_AUTO_FASTEST_MIRROR = "auto_fastest_mirror"
        private const val KEY_INSTANCES = "installed_instances_json"
    }
}
