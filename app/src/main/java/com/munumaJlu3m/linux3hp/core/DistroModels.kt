package com.munumaJlu3m.linux3hp.core

import android.os.Build

enum class AppLanguage(val code: String, val nativeName: String) {
    EN("en", "English"),
    RU("ru", "Русский"),
    ES("es", "Español"),
    ZH("zh-rCN", "中文"),
    DE("de", "Deutsch");

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code == code } ?: EN
    }
}

enum class DistroCategory {
    ALL,
    DAILY,
    DEBIAN_BASED,
    RPM_BASED,
    ROLLING,
    MINIMAL,
    BSD
}

enum class DistroFamily {
    APK,
    DEB,
    ARCH,
    DNF,
    ZYPPER,
    XBPS,
    GENTOO,
    ALT_APT,
    SLACKWARE,
    PLAMO,
    OPKG,
    FREEBSD,
    NETBSD;

    val isBsd: Boolean
        get() = this == FREEBSD || this == NETBSD
}

enum class DesktopEnv(val id: String, val isGraphical: Boolean) {
    CLI("cli", false),
    XFCE("xfce", true),
    LXQT("lxqt", true),
    MATE("mate", true),
    LXDE("lxde", true),
    OPENBOX("openbox", true),
    I3("i3", true),
    CRUOR_WM("cruorwm", true)
}

enum class StarterBrowser(val id: String, val isCli: Boolean = false) {
    NONE("none"),
    FIREFOX("firefox"),
    CHROMIUM("chromium"),
    FALKON("falkon"),
    MIDORI("midori"),
    EPIPHANY("epiphany"),
    QUTEBROWSER("qutebrowser"),
    BADWOLF("badwolf"),
    DILLO("dillo"),
    NETSURF("netsurf"),
    W3M("w3m", isCli = true),
    LINKS("links", isCli = true),
    LYNX("lynx", isCli = true)
}

enum class ShellOption(val id: String, val binaryPath: String) {
    BASH("bash", "/bin/bash"),
    ZSH("zsh", "/bin/zsh"),
    FISH("fish", "/usr/bin/fish"),
    SH("sh", "/bin/sh")
}

enum class TerminalOption(val id: String, val executable: String) {
    XFCE4_TERMINAL("xfce4-terminal", "xfce4-terminal"),
    ALACRITTY("alacritty", "alacritty"),
    KITTY("kitty", "kitty"),
    FOOT("foot", "foot"),
    WEZTERM("wezterm", "wezterm"),
    KONSOLE("konsole", "konsole"),
    TILIX("tilix", "tilix"),
    TERMINATOR("terminator", "terminator"),
    MATE_TERMINAL("mate-terminal", "mate-terminal"),
    SAKURA("sakura", "sakura"),
    RXVT_UNICODE("urxvt", "urxvt"),
    ST("st", "st"),
    LXTERMINAL("lxterminal", "lxterminal"),
    XTERM("xterm", "xterm")
}

enum class GpuBackend {
    ZINK_TURNIP,
    VIRGL,
    LLVMPIPE
}

enum class GpuVendor {
    ADRENO,
    MALI,
    XCLIPSE,
    POWERVR,
    INTEL,
    SOFTWARE,
    UNKNOWN
}

data class DetectedGpuInfo(
    val vendor: GpuVendor,
    val glVendor: String,
    val glRenderer: String,
    val glVersion: String,
    val hasKgsl: Boolean,
    val hasMaliNode: Boolean,
    val hasDriNode: Boolean
)

data class GpuDriverProfile(
    val id: String,
    val name: String,
    val backend: GpuBackend,
    val version: String,
    val vendor: GpuVendor,
    val icdPath: String? = null,
    val libDir: String? = null,
    val isBuiltIn: Boolean = false
)

enum class MirrorKind {
    LXC,
    ALPINE,
    DEBIAN,
    ARCH,
    FREEBSD,
    NETBSD
}

data class MirrorEndpoint(
    val id: String,
    val name: String,
    val baseUrl: String,
    val probeUrl: String,
    val kind: MirrorKind,
    val latencyMs: Long = -1L,
    val speedKbps: Long = -1L,
    val ok: Boolean = false,
    val tested: Boolean = false
)

enum class HidpiProfile {
    AUTO,
    PHONE,
    TABLET,
    EXTERNAL_MONITOR,
    CUSTOM
}

enum class FontProfile(val terminalSp: Float, val uiScale: Float) {
    COMPACT(10.5f, 0.85f),
    STANDARD(12.5f, 1.0f),
    COMFORTABLE(14.5f, 1.15f),
    HIDPI_EXTERNAL(16.5f, 1.35f)
}

data class HidpiSpec(
    val dpi: Int,
    val scaleFactor: Float,
    val gdkScale: Int,
    val gdkDpiScale: Float,
    val qtScale: Float,
    val cursorSize: Int,
    val terminalFontSp: Float,
    val profileLabel: String
)

data class UsbDeviceInfo(
    val deviceName: String,
    val deviceId: Int,
    val vendorId: Int,
    val productId: Int,
    val productName: String,
    val manufacturerName: String,
    val deviceClass: Int,
    val isSerialAdapter: Boolean,
    val isMassStorage: Boolean,
    val hasPermission: Boolean
)

enum class PackageInstallKind(val label: String) {
    DEB(".deb"),
    APPIMAGE(".AppImage"),
    FLATPAK(".flatpak"),
    UNKNOWN("package")
}

data class PendingPackageInstall(
    val uriString: String,
    val fileName: String,
    val kind: PackageInstallKind,
    val sizeBytes: Long
)

enum class StreamMode {
    AUTO_H264,
    MJPEG
}

enum class PowerProfile(val maxFps: Int, val streamFps: Int, val bitrateBps: Int, val pollIntervalMs: Long) {
    PERFORMANCE(60, 60, 4_500_000, 1_000L),
    BALANCED(60, 30, 2_500_000, 1_500L),
    BATTERY_SAVER(24, 15, 1_200_000, 3_000L)
}

enum class KeyboardLayoutProfile(val xkbCode: String, val shortLabel: String) {
    US("us", "US"),
    RU("ru", "RU"),
    DE("de", "DE"),
    ES("es", "ES");

    fun next(): KeyboardLayoutProfile {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

data class ThermalSnapshot(
    val batteryTempC: Float = 0f,
    val batteryLevel: Int = 100,
    val isCharging: Boolean = false,
    val androidThermalStatus: Int = 0,
    val throttled: Boolean = false,
    val effectiveMaxFps: Int = 60,
    val effectiveStreamFps: Int = 30,
    val effectiveBitrateBps: Int = 2_500_000,
    val reason: String = ""
)

data class ProcessEntry(
    val pid: Int,
    val name: String,
    val command: String,
    val state: String,
    val nice: Int,
    val rssMb: Float,
    val isGuest: Boolean
)

data class OpenPortEntry(
    val protocol: String,
    val address: String,
    val port: Int,
    val serviceLabel: String
)

enum class DiagnosticStatus {
    OK,
    WARN,
    FAIL
}

data class DiagnosticCheck(
    val id: String,
    val title: String,
    val detail: String,
    val status: DiagnosticStatus,
    val canAutoFix: Boolean = false
)

enum class RuntimeBackend {
    PROOT,
    CHROOT,
    QEMU
}

enum class StorageLocation {
    INTERNAL,
    EXTERNAL
}

enum class BsdDisplayMode {
    VNC_GUI,
    CONSOLE
}

enum class HardwareKeyBinding {
    NONE,
    ESC,
    TAB,
    CTRL_C,
    CTRL_D,
    CTRL_Z,
    ALT_TAB,
    WORKSPACE_PREV,
    WORKSPACE_NEXT,
    TOGGLE_KEYPAD,
    TOGGLE_MOUSE_PAD,
    SCROLL_UP,
    SCROLL_DOWN,
    LEFT_CLICK,
    RIGHT_CLICK
}

enum class ThemeMode {
    SYSTEM,
    DARK,
    LIGHT
}

enum class InputMode {
    TOUCHPAD,
    DIRECT_TOUCH
}

enum class DistroStatus {
    QUEUED,
    DOWNLOADING,
    EXTRACTING,
    CONFIGURING,
    INSTALLED,
    RUNNING,
    ERROR
}

enum class DeviceArch(
    val prootArch: String,
    val lxcArch: String,
    val alpineAssetArch: String,
    val freebsdArch: String,
    val freebsdDirArch: String,
    val netbsdArch: String,
    val fastfetchArch: String
) {
    ARM64("arm64", "arm64", "aarch64", "arm64-aarch64", "aarch64", "evbarm-aarch64", "aarch64"),
    X86_64("x86_64", "amd64", "x86_64", "amd64", "amd64", "amd64", "amd64");

    companion object {
        fun detect(abis: Array<String> = Build.SUPPORTED_ABIS ?: emptyArray()): DeviceArch {
            return if (abis.any { it.contains("arm64") || it.contains("aarch64") }) ARM64 else X86_64
        }
    }
}

data class SharedFolder(
    val id: String,
    val name: String,
    val hostPath: String,
    val guestMountName: String,
    val safUri: String? = null,
    val readOnly: Boolean = false
)

data class SnapshotEntry(
    val id: String,
    val name: String,
    val createdAtMillis: Long,
    val sizeBytes: Long,
    val archivePath: String
)

data class ResourceSample(
    val timestampMillis: Long,
    val cpuPercent: Float,
    val ramUsedMb: Float,
    val ramTotalMb: Float,
    val fps: Float
)

data class SftpConfig(
    val host: String = "127.0.0.1",
    val port: Int = 2222,
    val username: String = "root",
    val password: String = "",
    val remotePath: String = "/"
)

data class DistroSpec(
    val id: String,
    val name: String,
    val release: String,
    val shortCode: String,
    val family: DistroFamily,
    val category: DistroCategory,
    val lxcAlias: String,
    val lxcRelease: String,
    val approxCliMb: Int,
    val approxDesktopMb: Int,
    val isBuiltIn: Boolean = false,
    val supportsArm64: Boolean = true,
    val supportsX86_64: Boolean = true,
    val supportsGraphical: Boolean = true
) {
    fun supportsArch(arch: DeviceArch): Boolean = when (arch) {
        DeviceArch.ARM64 -> supportsArm64
        DeviceArch.X86_64 -> supportsX86_64
    }
}

data class ResolvedArtifact(
    val url: String,
    val isBundledAsset: Boolean,
    val assetPath: String?,
    val archiveExtension: String,
    val releaseLabel: String,
    val expectedSha256: String?
)

data class InstallRequest(
    val spec: DistroSpec,
    val instanceName: String,
    val quotaGb: Int,
    val desktopEnv: DesktopEnv,
    val browser: StarterBrowser,
    val shell: ShellOption,
    val terminal: TerminalOption,
    val gpuBackend: GpuBackend,
    val runtimeBackend: RuntimeBackend,
    val storageLocation: StorageLocation = StorageLocation.INTERNAL,
    val externalRootPath: String? = null,
    val hardQuotaImage: Boolean = false,
    val qemuRamMb: Int = 1024,
    val qemuCpuCores: Int = 2,
    val bsdDisplayMode: BsdDisplayMode = BsdDisplayMode.VNC_GUI,
    val audioEnabled: Boolean = true,
    val slimInstall: Boolean = true
)

data class InstalledInstance(
    val instanceId: String,
    val distroId: String,
    val displayName: String,
    val distroName: String,
    val release: String,
    val family: DistroFamily,
    val arch: DeviceArch,
    val desktopEnv: DesktopEnv,
    val browser: StarterBrowser,
    val shell: ShellOption,
    val terminal: TerminalOption,
    val gpuBackend: GpuBackend,
    val runtimeBackend: RuntimeBackend,
    val quotaGb: Int,
    val fastfetchInstalled: Boolean,
    val createdAtMillis: Long,
    val lastLaunchedAtMillis: Long,
    val totalUsageMillis: Long,
    val launchCount: Long,
    val diskBytes: Long = 0L,
    val status: DistroStatus = DistroStatus.INSTALLED,
    val progress: Float = 1f,
    val detail: String = "",
    val errorMessage: String? = null,
    val storageLocation: StorageLocation = StorageLocation.INTERNAL,
    val externalRootPath: String? = null,
    val hardQuotaImage: Boolean = false,
    val sharedFolders: List<SharedFolder> = emptyList(),
    val snapshots: List<SnapshotEntry> = emptyList(),
    val qemuRamMb: Int = 1024,
    val qemuCpuCores: Int = 2,
    val bsdDisplayMode: BsdDisplayMode = BsdDisplayMode.VNC_GUI,
    val vncPort: Int = 5900,
    val audioEnabled: Boolean = true,
    val isSuspended: Boolean = false,
    val quotaExceeded: Boolean = false,
    val slimInstall: Boolean = false,
    val isCompressed: Boolean = false,
    val compressedBytes: Long = 0L,
    val originalDiskBytes: Long = 0L
) {
    val isGraphical: Boolean
        get() = if (family.isBsd) {
            bsdDisplayMode == BsdDisplayMode.VNC_GUI
        } else {
            desktopEnv.isGraphical
        }

    val isReady: Boolean
        get() = status == DistroStatus.INSTALLED || status == DistroStatus.RUNNING

    val isBusy: Boolean
        get() = status == DistroStatus.QUEUED ||
            status == DistroStatus.DOWNLOADING ||
            status == DistroStatus.EXTRACTING ||
            status == DistroStatus.CONFIGURING
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val language: AppLanguage = AppLanguage.EN,
    val defaultGpu: GpuBackend = GpuBackend.LLVMPIPE,
    val defaultRuntime: RuntimeBackend = RuntimeBackend.PROOT,
    val defaultInputMode: InputMode = InputMode.TOUCHPAD,
    val seccompEnabled: Boolean = true,
    val keepScreenOn: Boolean = true,
    val clipboardSync: Boolean = true,
    val floatingKeysVisible: Boolean = true,
    val displayScalePercent: Int = 100,
    val onboardingCompleted: Boolean = false,
    val autoSuspendOnBackground: Boolean = true,
    val audioEnabled: Boolean = true,
    val volumeUpBinding: HardwareKeyBinding = HardwareKeyBinding.CTRL_C,
    val volumeDownBinding: HardwareKeyBinding = HardwareKeyBinding.TAB,
    val gamepadMappingEnabled: Boolean = true,
    val pointerCaptureInDesktopMode: Boolean = true,
    val defaultQemuRamMb: Int = 1024,
    val defaultQemuCpuCores: Int = 2,
    val virtualDesktopCount: Int = 4,
    val globalSharedFolders: List<SharedFolder> = emptyList(),
    val selectedGpuDriverId: String = "builtin_llvmpipe",
    val customGpuDrivers: List<GpuDriverProfile> = emptyList(),
    val selectedLxcMirrorUrl: String = MirrorResolver.LXC_STREAMS_BASE,
    val hidpiProfile: HidpiProfile = HidpiProfile.AUTO,
    val fontProfile: FontProfile = FontProfile.STANDARD,
    val remoteCastPort: Int = 8080,
    val remoteCastPin: String = "",
    val adbBridgePort: Int = 5037,
    val remoteStreamMode: StreamMode = StreamMode.AUTO_H264,
    val powerProfile: PowerProfile = PowerProfile.BALANCED,
    val thermalThresholdC: Int = 42,
    val keyboardLayout: KeyboardLayoutProfile = KeyboardLayoutProfile.US,
    val fullscreenWorkspace: Boolean = true,
    val autoFastestMirror: Boolean = true
)

data class ActiveSession(
    val instanceId: String,
    val displayName: String,
    val distroName: String,
    val desktopEnv: DesktopEnv,
    val runtimeBackend: RuntimeBackend,
    val gpuBackend: GpuBackend,
    val pid: Int,
    val masterFd: Int,
    val isDesktop: Boolean,
    val startedAtMillis: Long,
    val isBsd: Boolean = false,
    val bsdDisplayMode: BsdDisplayMode = BsdDisplayMode.VNC_GUI,
    val vncPort: Int = 5900,
    val sshPort: Int = 2222,
    val audioPort: Int = 0,
    val isSuspended: Boolean = false,
    val activeWorkspaceIndex: Int = 0
)
