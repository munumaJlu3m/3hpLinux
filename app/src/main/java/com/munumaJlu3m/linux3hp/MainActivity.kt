package com.munumaJlu3m.linux3hp

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.munumaJlu3m.linux3hp.core.AppLanguage
import com.munumaJlu3m.linux3hp.core.HardwareKeyBinding
import com.munumaJlu3m.linux3hp.core.PackageInstallerBridge
import com.munumaJlu3m.linux3hp.core.PendingPackageInstall
import com.munumaJlu3m.linux3hp.core.PendingSharePayload
import com.munumaJlu3m.linux3hp.core.SettingsStore
import com.munumaJlu3m.linux3hp.core.ShareBridge
import com.munumaJlu3m.linux3hp.core.withAppLanguage
import com.munumaJlu3m.linux3hp.ui.components.PackageInstallDialog
import com.munumaJlu3m.linux3hp.ui.components.PtyInputHostView
import com.munumaJlu3m.linux3hp.ui.components.ShareTargetDialog
import com.munumaJlu3m.linux3hp.ui.screens.HomeScreen
import com.munumaJlu3m.linux3hp.ui.screens.InstallSetupScreen
import com.munumaJlu3m.linux3hp.ui.screens.WelcomeScreen
import com.munumaJlu3m.linux3hp.ui.screens.WorkspaceController
import com.munumaJlu3m.linux3hp.ui.screens.WorkspaceScreen
import com.munumaJlu3m.linux3hp.ui.theme.AppTheme
import com.munumaJlu3m.linux3hp.x11.X11SurfaceView
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    private val workspaceController = WorkspaceController()
    private val pendingShare = mutableStateOf<PendingSharePayload?>(null)
    private val pendingPackage = mutableStateOf<PendingPackageInstall?>(null)
    @Volatile
    private var inWorkspaceFlag = false
    @Volatile
    private var fullscreenWorkspaceFlag = true
    private var attachedLanguage: AppLanguage = AppLanguage.EN

    override fun attachBaseContext(newBase: Context) {
        val lang = runCatching { SettingsStore(newBase).loadSettings().language }.getOrDefault(AppLanguage.EN)
        attachedLanguage = lang
        super.attachBaseContext(newBase.withAppLanguage(lang))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val coordinator = (application as App).coordinator
        pendingShare.value = ShareBridge.extractPayload(intent)
        pendingPackage.value = PackageInstallerBridge.extractPendingPackage(this, intent)

        setContent {
            val settings by coordinator.settings.collectAsState()
            val rootAvailable by coordinator.rootAvailable.collectAsState()
            val instances by coordinator.instances.collectAsState()
            val activeSession by coordinator.activeSession.collectAsState()
            val secondarySession by coordinator.secondarySession.collectAsState()
            val terminalVersion by coordinator.terminalVersion.collectAsState()
            val secondaryTerminalVersion by coordinator.secondaryTerminalVersion.collectAsState()
            val resourceHistory by coordinator.resourceHistory.collectAsState()
            val statusMessage by coordinator.statusMessage.collectAsState()
            val detectedGpu by coordinator.detectedGpu.collectAsState()
            val mirrorResults by coordinator.mirrorResults.collectAsState()
            val benchmarkingMirrors by coordinator.benchmarkingMirrors.collectAsState()
            val thermalSnapshot by coordinator.thermalSnapshot.collectAsState()

            val baseContext = LocalContext.current
            val localizedContext = remember(baseContext, settings.language) {
                baseContext.withAppLanguage(settings.language)
            }
            LaunchedEffect(settings.language) {
                if (settings.language != attachedLanguage) {
                    coordinator.settingsStore.saveSettingsNow(settings)
                    recreate()
                }
            }
            val storageVolumes = remember(instances.size) { coordinator.storageVolumes() }
            val gpuDrivers = remember(settings.customGpuDrivers) { coordinator.allGpuDrivers() }

            var inWorkspace by remember { mutableStateOf(false) }
            var showInstallSetup by remember { mutableStateOf(false) }
            val currentShare by pendingShare
            val currentPackage by pendingPackage

            LaunchedEffect(activeSession) {
                if (activeSession == null) {
                    inWorkspace = false
                }
            }

            SideEffect {
                inWorkspaceFlag = inWorkspace && activeSession != null
                fullscreenWorkspaceFlag = settings.fullscreenWorkspace
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedContext.resources.configuration,
                LocalActivityResultRegistryOwner provides this@MainActivity,
                LocalOnBackPressedDispatcherOwner provides this@MainActivity
            ) {
                AppTheme(themeMode = settings.themeMode) {
                    val session = activeSession
                    when {
                        !settings.onboardingCompleted -> {
                            WelcomeScreen(
                                onFinish = {
                                    coordinator.updateSettings { it.copy(onboardingCompleted = true) }
                                }
                            )
                        }
                        inWorkspace && session != null -> {
                            WorkspaceScreen(
                                session = session,
                                secondarySession = secondarySession,
                                availableInstances = instances,
                                settings = settings,
                                thermalSnapshot = thermalSnapshot,
                                processPortManager = coordinator.processPortManager,
                                terminalBuffer = coordinator.terminalBuffer,
                                terminalVersion = terminalVersion,
                                secondaryTerminalBuffer = coordinator.secondaryTerminalBuffer,
                                secondaryTerminalVersion = secondaryTerminalVersion,
                                workspaceController = workspaceController,
                                onSendPtyBytes = coordinator::writeToPty,
                                onSendSecondaryPtyBytes = coordinator::writeToSecondaryPty,
                                onLaunchSecondary = coordinator::launchSecondaryInstance,
                                onStopSecondary = coordinator::stopSecondarySession,
                                onUpdateCastSettings = { port, pin, mode ->
                                    coordinator.updateSettings {
                                        it.copy(remoteCastPort = port, remoteCastPin = pin, remoteStreamMode = mode)
                                    }
                                },
                                onSwitchKeyboardLayout = coordinator::switchKeyboardLayout,
                                onRunBsdSetup = { coordinator.runBsdProvisionScript(session.instanceId) },
                                onActionMessage = coordinator::setStatusMessage,
                                onFpsUpdate = coordinator::updateLiveFps,
                                onWorkspaceChanged = coordinator::setActiveWorkspaceIndex,
                                onToggleSuspend = coordinator::toggleSuspendActiveSession,
                                onMinimize = { inWorkspace = false },
                                onStopSession = {
                                    inWorkspace = false
                                    coordinator.stopSecondarySession()
                                    coordinator.stopActiveSession()
                                }
                            )
                        }
                        showInstallSetup -> {
                            InstallSetupScreen(
                                settings = settings,
                                rootAvailable = rootAvailable,
                                freeDeviceBytes = coordinator.availableStorageBytes(),
                                storageVolumes = storageVolumes,
                                defaultNameProvider = coordinator::defaultInstanceName,
                                onBack = { showInstallSetup = false },
                                onStartInstall = { request ->
                                    coordinator.installDistro(request)
                                    showInstallSetup = false
                                }
                            )
                        }
                        else -> {
                            HomeScreen(
                                settings = settings,
                                rootAvailable = rootAvailable,
                                instances = instances,
                                activeSession = session,
                                freeDeviceBytes = coordinator.availableStorageBytes(),
                                resourceHistory = resourceHistory,
                                statusMessage = statusMessage,
                                storageVolumes = storageVolumes,
                                storageManager = coordinator.storageManager,
                                runtimeEngine = coordinator.runtimeEngine,
                                detectedGpu = detectedGpu,
                                gpuDrivers = gpuDrivers,
                                gpuDriverManager = coordinator.gpuDriverManager,
                                mirrorResults = mirrorResults,
                                benchmarkingMirrors = benchmarkingMirrors,
                                usbManager = coordinator.usbPassthroughManager,
                                thermalSnapshot = thermalSnapshot,
                                processPortManager = coordinator.processPortManager,
                                doctor = coordinator.diagnosticsDoctor,
                                onRunDiagnostics = coordinator::runDiagnostics,
                                onRunDoctorAutoFix = coordinator::runDoctorAutoFix,
                                onActionMessage = coordinator::setStatusMessage,
                                onClearStatusMessage = coordinator::clearStatusMessage,
                                onUpdateSettings = { transform ->
                                    val prevLang = coordinator.settings.value.language
                                    coordinator.updateSettings(transform)
                                    val next = coordinator.settings.value
                                    if (next.language != prevLang) {
                                        coordinator.settingsStore.saveSettingsNow(next)
                                    }
                                },
                                onOpenInstallSetup = { showInstallSetup = true },
                                onImportArchive = coordinator::importInstanceFromUri,
                                onPickPackageUri = { uri ->
                                    val pkg = PackageInstallerBridge.inspectUri(this@MainActivity, uri)
                                    pendingPackage.value = pkg
                                },
                                onImportGpuDriverZip = coordinator::importGpuDriverZip,
                                onDownloadGpuDriverZip = coordinator::downloadGpuDriverZip,
                                onRemoveCustomGpuDriver = coordinator::removeCustomGpuDriver,
                                onRunMirrorBenchmark = coordinator::benchmarkMirrors,
                                onCancelInstall = coordinator::cancelInstall,
                                onLaunchInstance = { instanceId, forceCli ->
                                    val target = instances.firstOrNull { it.instanceId == instanceId }
                                    requestNotificationPermissionIfNeeded()
                                    coordinator.launchInstance(instanceId, forceCli)
                                    if (target?.isCompressed != true) {
                                        inWorkspace = true
                                    }
                                },
                                onOpenInSplit = { instanceId ->
                                    requestNotificationPermissionIfNeeded()
                                    if (session == null) {
                                        coordinator.launchInstance(instanceId, forceCli = true)
                                    } else {
                                        coordinator.launchSecondaryInstance(instanceId)
                                    }
                                    inWorkspace = true
                                },
                                onToggleSuspend = coordinator::toggleSuspendActiveSession,
                                onUninstallInstance = coordinator::uninstallInstance,
                                onCloneInstance = coordinator::cloneInstance,
                                onCompressInstance = coordinator::compressInstance,
                                onDecompressInstance = coordinator::decompressInstance,
                                onCleanInstanceCache = coordinator::cleanInstanceCache,
                                computeAppStorage = coordinator::computeAppStorage,
                                onClearAppCache = coordinator::clearAppCaches,
                                onCreateSnapshot = coordinator::createSnapshot,
                                onRestoreSnapshot = coordinator::restoreSnapshot,
                                onDeleteSnapshot = coordinator::deleteSnapshot,
                                onExportInstance = coordinator::exportInstanceToUri,
                                onMoveStorage = coordinator::moveInstanceStorage,
                                onUpdateInstance = coordinator::updateInstanceConfig,
                                onAddSharedFolder = coordinator::addSharedFolder,
                                onRemoveSharedFolder = coordinator::removeSharedFolder,
                                onSyncSharedFolder = coordinator::syncSafFolder,
                                onRefreshInstanceStats = coordinator::refreshInstanceDiskStats,
                                onOpenWorkspace = {
                                    if (session != null) {
                                        inWorkspace = true
                                    }
                                },
                                onStopSession = {
                                    inWorkspace = false
                                    coordinator.stopActiveSession()
                                }
                            )
                        }
                    }

                    val sharePayload = currentShare
                    if (sharePayload != null && instances.any { it.isReady }) {
                        ShareTargetDialog(
                            instances = instances,
                            onPick = { target ->
                                coordinator.deliverSharedPayload(target.instanceId, sharePayload)
                                pendingShare.value = null
                            },
                            onDismiss = { pendingShare.value = null }
                        )
                    }

                    val pkgPending = currentPackage
                    if (pkgPending != null) {
                        PackageInstallDialog(
                            pending = pkgPending,
                            instances = instances,
                            onSelectInstance = { targetId ->
                                coordinator.installPackageIntoInstance(pkgPending, targetId) {
                                    inWorkspace = true
                                }
                                pendingPackage.value = null
                            },
                            onDismiss = { pendingPackage.value = null }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val payload = ShareBridge.extractPayload(intent)
        if (payload != null) {
            pendingShare.value = payload
        }
        val pkg = PackageInstallerBridge.extractPendingPackage(this, intent)
        if (pkg != null) {
            pendingPackage.value = pkg
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && inWorkspaceFlag && fullscreenWorkspaceFlag) {
            applyImmersiveMode(true)
        }
    }

    fun applyImmersiveMode(enabled: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (enabled) {
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    override fun onStart() {
        super.onStart()
        (application as App).coordinator.onAppForegrounded()
    }

    override fun onStop() {
        super.onStop()
        (application as App).coordinator.onAppBackgrounded()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val coordinator = (application as App).coordinator
        val settings = coordinator.settings.value

        if (inWorkspaceFlag && event.action == KeyEvent.ACTION_DOWN) {
            if (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP && settings.volumeUpBinding != HardwareKeyBinding.NONE) {
                if (workspaceController.executeBinding(settings.volumeUpBinding)) return true
            }
            if (event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN && settings.volumeDownBinding != HardwareKeyBinding.NONE) {
                if (workspaceController.executeBinding(settings.volumeDownBinding)) return true
            }
            if (settings.gamepadMappingEnabled && isGamepadEvent(event)) {
                val handled = handleGamepadKey(event.keyCode)
                if (handled) return true
            }
        }

        val focused = currentFocus
        if ((focused is PtyInputHostView || focused is X11SurfaceView) &&
            event.keyCode != KeyEvent.KEYCODE_BACK &&
            focused.dispatchKeyEvent(event)
        ) {
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        val coordinator = (application as App).coordinator
        if (inWorkspaceFlag &&
            coordinator.settings.value.gamepadMappingEnabled &&
            (event.source and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK &&
            event.action == MotionEvent.ACTION_MOVE
        ) {
            val lx = event.getAxisValue(MotionEvent.AXIS_X)
            val ly = event.getAxisValue(MotionEvent.AXIS_Y)
            val ry = event.getAxisValue(MotionEvent.AXIS_RZ)
            if (abs(lx) > 0.15f || abs(ly) > 0.15f) {
                workspaceController.x11View?.sendMouseEvent(lx * 18f, ly * 18f, 0, false, true)
                workspaceController.vncClient?.movePointerRelative((lx * 18f).toInt(), (ly * 18f).toInt())
            }
            if (abs(ry) > 0.25f) {
                workspaceController.x11View?.sendMouseWheelEvent(0f, -ry * 24f)
                workspaceController.vncClient?.sendWheel(up = ry < 0f)
            }
            return true
        }
        return super.dispatchGenericMotionEvent(event)
    }

    private fun isGamepadEvent(event: KeyEvent): Boolean {
        val src = event.source
        return (src and InputDevice.SOURCE_GAMEPAD) == InputDevice.SOURCE_GAMEPAD ||
            (src and InputDevice.SOURCE_JOYSTICK) == InputDevice.SOURCE_JOYSTICK
    }

    private fun handleGamepadKey(keyCode: Int): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_BUTTON_A -> workspaceController.executeBinding(HardwareKeyBinding.LEFT_CLICK)
        KeyEvent.KEYCODE_BUTTON_B -> workspaceController.executeBinding(HardwareKeyBinding.ESC)
        KeyEvent.KEYCODE_BUTTON_X -> workspaceController.executeBinding(HardwareKeyBinding.TAB)
        KeyEvent.KEYCODE_BUTTON_Y -> workspaceController.executeBinding(HardwareKeyBinding.RIGHT_CLICK)
        KeyEvent.KEYCODE_BUTTON_L1 -> workspaceController.executeBinding(HardwareKeyBinding.WORKSPACE_PREV)
        KeyEvent.KEYCODE_BUTTON_R1 -> workspaceController.executeBinding(HardwareKeyBinding.WORKSPACE_NEXT)
        KeyEvent.KEYCODE_BUTTON_START -> workspaceController.executeBinding(HardwareKeyBinding.TOGGLE_KEYPAD)
        KeyEvent.KEYCODE_BUTTON_SELECT -> workspaceController.executeBinding(HardwareKeyBinding.TOGGLE_MOUSE_PAD)
        else -> false
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
