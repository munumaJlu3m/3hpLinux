package com.munumaJlu3m.linux3hp.ui.screens

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.KeyEvent
import android.view.PixelCopy
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Cast
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Mouse
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.VerticalSplit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.munumaJlu3m.linux3hp.R
import com.munumaJlu3m.linux3hp.core.ActiveSession
import com.munumaJlu3m.linux3hp.core.AppSettings
import com.munumaJlu3m.linux3hp.core.BsdDisplayMode
import com.munumaJlu3m.linux3hp.core.HardwareKeyBinding
import com.munumaJlu3m.linux3hp.core.HidpiScaler
import com.munumaJlu3m.linux3hp.core.InputMode
import com.munumaJlu3m.linux3hp.core.InstalledInstance
import com.munumaJlu3m.linux3hp.core.KeyboardLayoutProfile
import com.munumaJlu3m.linux3hp.core.ProcessPortManager
import com.munumaJlu3m.linux3hp.core.RemoteDisplayServer
import com.munumaJlu3m.linux3hp.core.RemoteInputEvent
import com.munumaJlu3m.linux3hp.core.StreamMode
import com.munumaJlu3m.linux3hp.core.TerminalBuffer
import com.munumaJlu3m.linux3hp.core.TerminalFrameRenderer
import com.munumaJlu3m.linux3hp.core.ThermalSnapshot
import com.munumaJlu3m.linux3hp.service.X11ServerService
import com.munumaJlu3m.linux3hp.ui.components.FloatingKeyPad
import com.munumaJlu3m.linux3hp.ui.components.PtyInputHostView
import com.munumaJlu3m.linux3hp.ui.components.RemoteDisplaySheet
import com.munumaJlu3m.linux3hp.ui.components.SpecialKeyAction
import com.munumaJlu3m.linux3hp.ui.components.TaskManagerSheet
import com.munumaJlu3m.linux3hp.ui.components.TerminalView
import com.munumaJlu3m.linux3hp.ui.components.VirtualMousePad
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import com.munumaJlu3m.linux3hp.ui.theme.LocalMonoPalette
import com.munumaJlu3m.linux3hp.vnc.VncClient
import com.munumaJlu3m.linux3hp.vnc.VncSurfaceView
import com.munumaJlu3m.linux3hp.x11.IX11CmdEntry
import com.munumaJlu3m.linux3hp.x11.X11BridgeHost
import com.munumaJlu3m.linux3hp.x11.X11SurfaceView
import com.munumaJlu3m.linux3hp.x11.X11TouchController
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

class WorkspaceController {
    var x11View: X11SurfaceView? = null
    var vncClient: VncClient? = null
    var sendPtyBytes: ((ByteArray) -> Unit)? = null
    var switchWorkspace: ((Int) -> Unit)? = null
    var toggleKeyPad: (() -> Unit)? = null
    var toggleMousePad: (() -> Unit)? = null
    var isTerminalOverlay: Boolean = false
    var activeWorkspace: Int = 0
    var workspaceCount: Int = 4

    fun executeBinding(binding: HardwareKeyBinding): Boolean {
        when (binding) {
            HardwareKeyBinding.NONE -> return false
            HardwareKeyBinding.ESC -> {
                if (!isTerminalOverlay && x11View != null) {
                    x11View?.sendKeyEvent(0, KeyEvent.KEYCODE_ESCAPE, true)
                    x11View?.sendKeyEvent(0, KeyEvent.KEYCODE_ESCAPE, false)
                } else if (!isTerminalOverlay && vncClient != null) {
                    vncClient?.sendAndroidKey(KeyEvent.KEYCODE_ESCAPE, 0, true)
                    vncClient?.sendAndroidKey(KeyEvent.KEYCODE_ESCAPE, 0, false)
                } else {
                    sendPtyBytes?.invoke(byteArrayOf(0x1B))
                }
            }
            HardwareKeyBinding.TAB -> {
                if (!isTerminalOverlay && x11View != null) {
                    x11View?.sendKeyEvent(0, KeyEvent.KEYCODE_TAB, true)
                    x11View?.sendKeyEvent(0, KeyEvent.KEYCODE_TAB, false)
                } else if (!isTerminalOverlay && vncClient != null) {
                    vncClient?.sendAndroidKey(KeyEvent.KEYCODE_TAB, 0, true)
                    vncClient?.sendAndroidKey(KeyEvent.KEYCODE_TAB, 0, false)
                } else {
                    sendPtyBytes?.invoke(byteArrayOf(0x09))
                }
            }
            HardwareKeyBinding.CTRL_C -> sendCtrlCombo(KeyEvent.KEYCODE_C, 0x03)
            HardwareKeyBinding.CTRL_D -> sendCtrlCombo(KeyEvent.KEYCODE_D, 0x04)
            HardwareKeyBinding.CTRL_Z -> sendCtrlCombo(KeyEvent.KEYCODE_Z, 0x1A)
            HardwareKeyBinding.ALT_TAB -> {
                if (!isTerminalOverlay && x11View != null) {
                    x11View?.let { v ->
                        v.sendKeyEvent(0, KeyEvent.KEYCODE_ALT_LEFT, true)
                        v.sendKeyEvent(0, KeyEvent.KEYCODE_TAB, true)
                        v.sendKeyEvent(0, KeyEvent.KEYCODE_TAB, false)
                        v.sendKeyEvent(0, KeyEvent.KEYCODE_ALT_LEFT, false)
                    }
                } else if (!isTerminalOverlay && vncClient != null) {
                    vncClient?.let { v ->
                        v.sendAndroidKey(KeyEvent.KEYCODE_ALT_LEFT, 0, true)
                        v.sendAndroidKey(KeyEvent.KEYCODE_TAB, 0, true)
                        v.sendAndroidKey(KeyEvent.KEYCODE_TAB, 0, false)
                        v.sendAndroidKey(KeyEvent.KEYCODE_ALT_LEFT, 0, false)
                    }
                }
            }
            HardwareKeyBinding.WORKSPACE_PREV -> {
                switchWorkspace?.invoke((activeWorkspace - 1 + workspaceCount) % workspaceCount)
            }
            HardwareKeyBinding.WORKSPACE_NEXT -> {
                switchWorkspace?.invoke((activeWorkspace + 1) % workspaceCount)
            }
            HardwareKeyBinding.TOGGLE_KEYPAD -> toggleKeyPad?.invoke()
            HardwareKeyBinding.TOGGLE_MOUSE_PAD -> toggleMousePad?.invoke()
            HardwareKeyBinding.SCROLL_UP -> {
                if (!isTerminalOverlay && x11View != null) {
                    x11View?.sendMouseWheelEvent(0f, 32f)
                } else if (!isTerminalOverlay && vncClient != null) {
                    vncClient?.sendWheel(up = true)
                }
            }
            HardwareKeyBinding.SCROLL_DOWN -> {
                if (!isTerminalOverlay && x11View != null) {
                    x11View?.sendMouseWheelEvent(0f, -32f)
                } else if (!isTerminalOverlay && vncClient != null) {
                    vncClient?.sendWheel(up = false)
                }
            }
            HardwareKeyBinding.LEFT_CLICK -> {
                if (!isTerminalOverlay && x11View != null) {
                    x11View?.sendMouseEvent(0f, 0f, 1, true, true)
                    x11View?.sendMouseEvent(0f, 0f, 1, false, true)
                } else if (!isTerminalOverlay && vncClient != null) {
                    vncClient?.sendPointerButton(1, true)
                    vncClient?.sendPointerButton(1, false)
                }
            }
            HardwareKeyBinding.RIGHT_CLICK -> {
                if (!isTerminalOverlay && x11View != null) {
                    x11View?.sendMouseEvent(0f, 0f, 3, true, true)
                    x11View?.sendMouseEvent(0f, 0f, 3, false, true)
                } else if (!isTerminalOverlay && vncClient != null) {
                    vncClient?.sendPointerButton(4, true)
                    vncClient?.sendPointerButton(4, false)
                }
            }
        }
        return true
    }

    private fun sendCtrlCombo(keyCode: Int, ptyByte: Byte) {
        if (!isTerminalOverlay && x11View != null) {
            x11View?.sendKeyEvent(0, KeyEvent.KEYCODE_CTRL_LEFT, true)
            x11View?.sendKeyEvent(0, keyCode, true)
            x11View?.sendKeyEvent(0, keyCode, false)
            x11View?.sendKeyEvent(0, KeyEvent.KEYCODE_CTRL_LEFT, false)
        } else if (!isTerminalOverlay && vncClient != null) {
            vncClient?.sendAndroidKey(KeyEvent.KEYCODE_CTRL_LEFT, 0, true)
            vncClient?.sendAndroidKey(keyCode, 0, true)
            vncClient?.sendAndroidKey(keyCode, 0, false)
            vncClient?.sendAndroidKey(KeyEvent.KEYCODE_CTRL_LEFT, 0, false)
        } else {
            sendPtyBytes?.invoke(byteArrayOf(ptyByte))
        }
    }
}

@Composable
fun WorkspaceScreen(
    session: ActiveSession,
    secondarySession: ActiveSession?,
    availableInstances: List<InstalledInstance>,
    settings: AppSettings,
    thermalSnapshot: ThermalSnapshot,
    processPortManager: ProcessPortManager,
    terminalBuffer: TerminalBuffer,
    terminalVersion: Long,
    secondaryTerminalBuffer: TerminalBuffer,
    secondaryTerminalVersion: Long,
    workspaceController: WorkspaceController,
    onSendPtyBytes: (ByteArray) -> Unit,
    onSendSecondaryPtyBytes: (ByteArray) -> Unit,
    onLaunchSecondary: (String) -> Unit,
    onStopSecondary: () -> Unit,
    onUpdateCastSettings: (port: Int, pin: String, mode: StreamMode) -> Unit,
    onSwitchKeyboardLayout: (KeyboardLayoutProfile, isX11Desktop: Boolean) -> Unit,
    onRunBsdSetup: () -> Unit = {},
    onActionMessage: (String) -> Unit,
    onFpsUpdate: (Float) -> Unit,
    onWorkspaceChanged: (Int) -> Unit,
    onToggleSuspend: () -> Unit,
    onMinimize: () -> Unit,
    onStopSession: () -> Unit
) {
    val palette = LocalMonoPalette.current
    val context = LocalContext.current
    val hostView = LocalView.current
    val configuration = LocalConfiguration.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val fullscreenMode = settings.fullscreenWorkspace

    DisposableEffect(fullscreenMode, hostView) {
        val window = (hostView.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        if (controller != null) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (fullscreenMode) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    DisposableEffect(settings.keepScreenOn, hostView) {
        val window = (hostView.context as? Activity)?.window
        if (settings.keepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val hidpiSpec = remember(configuration, settings.hidpiProfile, settings.fontProfile, settings.displayScalePercent) {
        HidpiScaler.compute(
            configuration = configuration,
            hidpiProfile = settings.hidpiProfile,
            fontProfile = settings.fontProfile,
            customScalePercent = settings.displayScalePercent
        )
    }

    val isBsdVnc = session.isBsd && session.bsdDisplayMode == BsdDisplayMode.VNC_GUI
    val isX11Desktop = session.isDesktop && !session.isBsd
    val hasGraphics = isX11Desktop || isBsdVnc

    var showTerminalOverlay by remember(session.instanceId, hasGraphics) { mutableStateOf(!hasGraphics) }
    var inputMode by remember { mutableStateOf(settings.defaultInputMode) }
    var showKeyPad by remember { mutableStateOf(settings.floatingKeysVisible) }
    var showMousePad by remember { mutableStateOf(false) }
    var pointerCaptureOn by remember { mutableStateOf(false) }
    var showCastSheet by remember { mutableStateOf(false) }
    var showTaskManager by remember { mutableStateOf(false) }
    var showSplitPicker by remember { mutableStateOf(false) }
    var showHudMenu by remember { mutableStateOf(false) }
    var secondaryFocused by remember { mutableStateOf(false) }
    var castRunning by remember { mutableStateOf(false) }
    var castPort by remember(settings.remoteCastPort) { mutableStateOf(settings.remoteCastPort) }
    var castMode by remember(settings.remoteStreamMode) { mutableStateOf(settings.remoteStreamMode) }
    var castViewers by remember { mutableStateOf(0) }
    var ctrlActive by remember { mutableStateOf(false) }
    var altActive by remember { mutableStateOf(false) }
    var shiftActive by remember { mutableStateOf(false) }
    var x11Ready by remember { mutableStateOf(false) }

    var x11ViewRef by remember { mutableStateOf<X11SurfaceView?>(null) }
    var vncClientRef by remember { mutableStateOf<VncClient?>(null) }
    var ptyHostRef by remember { mutableStateOf<PtyInputHostView?>(null) }
    var cmdBinder by remember { mutableStateOf<IX11CmdEntry?>(null) }
    var vncCursorX by remember { mutableFloatStateOf(400f) }
    var vncCursorY by remember { mutableFloatStateOf(300f) }
    val activeSendBytes: (ByteArray) -> Unit = { data ->
        if (secondarySession != null && secondaryFocused) {
            onSendSecondaryPtyBytes(data)
        } else {
            onSendPtyBytes(data)
        }
    }

    val latestIsX11 = rememberUpdatedState(isX11Desktop)
    val latestIsBsdVnc = rememberUpdatedState(isBsdVnc)
    val latestShowTerminal = rememberUpdatedState(showTerminalOverlay)
    val latestSendBytes = rememberUpdatedState(activeSendBytes)
    val latestX11View = rememberUpdatedState(x11ViewRef)
    val latestVncClient = rememberUpdatedState(vncClientRef)

    val remoteServer = remember(session.instanceId) {
        RemoteDisplayServer(
            bitmapProvider = {
                val x11Desk = latestIsX11.value
                val bsdVnc = latestIsBsdVnc.value
                val termOverlay = latestShowTerminal.value
                when {
                    x11Desk && !termOverlay -> {
                        val view = latestX11View.value
                        val surfView = view?.captureSurfaceView()
                        if (view != null && surfView != null && surfView.width > 0 && surfView.height > 0 && surfView.holder.surface.isValid) {
                            val targetW = surfView.width.coerceAtMost(960)
                            val targetH = (surfView.height * targetW / surfView.width.coerceAtLeast(1)).coerceAtLeast(1)
                            val alignedW = ((targetW / 16) * 16).coerceAtLeast(320)
                            val alignedH = ((targetH / 16) * 16).coerceAtLeast(240)
                            val bmp = Bitmap.createBitmap(alignedW, alignedH, Bitmap.Config.ARGB_8888)
                            val latch = CountDownLatch(1)
                            var ok = false
                            runCatching {
                                PixelCopy.request(
                                    surfView,
                                    bmp,
                                    PixelCopy.OnPixelCopyFinishedListener { result ->
                                        ok = result == PixelCopy.SUCCESS
                                        latch.countDown()
                                    },
                                    mainHandler
                                )
                                latch.await(110L, TimeUnit.MILLISECONDS)
                            }
                            if (ok && !bmp.isRecycled) bmp else {
                                if (!bmp.isRecycled) bmp.recycle()
                                TerminalFrameRenderer.renderToBitmap(terminalBuffer)
                            }
                        } else {
                            TerminalFrameRenderer.renderToBitmap(terminalBuffer)
                        }
                    }
                    bsdVnc && !termOverlay -> {
                        val client = latestVncClient.value
                        if (client != null) {
                            synchronized(client.bitmapLock) {
                                client.framebuffer?.takeIf { !it.isRecycled }?.let {
                                    runCatching { it.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
                                }
                            }
                        } else {
                            null
                        }
                    }
                    else -> TerminalFrameRenderer.renderToBitmap(terminalBuffer)
                }
            },
            inputHandler = { evt: RemoteInputEvent ->
                val x11Desk = latestIsX11.value
                val bsdVnc = latestIsBsdVnc.value
                val termOverlay = latestShowTerminal.value
                val sendBytes = latestSendBytes.value
                when (evt.type) {
                    "move" -> {
                        if (x11Desk) {
                            mainHandler.post {
                                latestX11View.value?.let { v ->
                                    v.sendMouseEvent(evt.normX * v.width, evt.normY * v.height, 0, false, false)
                                }
                            }
                        } else if (bsdVnc) {
                            latestVncClient.value?.let { c ->
                                c.sendPointerMove((evt.normX * c.width).roundToInt(), (evt.normY * c.height).roundToInt())
                            }
                        }
                    }
                    "down", "up" -> {
                        val down = evt.type == "down"
                        if (x11Desk) {
                            mainHandler.post {
                                latestX11View.value?.let { v ->
                                    v.sendMouseEvent(evt.normX * v.width, evt.normY * v.height, evt.button, down, false)
                                }
                            }
                        } else if (bsdVnc) {
                            val bit = when (evt.button) { 2 -> 2; 3 -> 4; else -> 1 }
                            latestVncClient.value?.let { c ->
                                c.sendPointerMove((evt.normX * c.width).roundToInt(), (evt.normY * c.height).roundToInt())
                                c.sendPointerButton(bit, down)
                            }
                        }
                    }
                    "wheel" -> {
                        if (x11Desk) {
                            mainHandler.post {
                                latestX11View.value?.sendMouseWheelEvent(0f, if (evt.wheelUp) 36f else -36f)
                            }
                        } else if (bsdVnc) {
                            latestVncClient.value?.sendWheel(evt.wheelUp)
                        }
                    }
                    "text" -> {
                        if (!termOverlay && x11Desk) {
                            mainHandler.post {
                                latestX11View.value?.sendTextEvent(evt.text.toByteArray())
                            }
                        } else if (!termOverlay && bsdVnc) {
                            latestVncClient.value?.sendText(evt.text)
                        } else {
                            sendBytes(evt.text.toByteArray())
                        }
                    }
                    "key" -> {
                        val code = when (evt.key) {
                            "Enter" -> KeyEvent.KEYCODE_ENTER
                            "Tab" -> KeyEvent.KEYCODE_TAB
                            "Escape" -> KeyEvent.KEYCODE_ESCAPE
                            "Backspace" -> KeyEvent.KEYCODE_DEL
                            "Delete" -> KeyEvent.KEYCODE_FORWARD_DEL
                            "Insert" -> KeyEvent.KEYCODE_INSERT
                            "Home" -> KeyEvent.KEYCODE_MOVE_HOME
                            "End" -> KeyEvent.KEYCODE_MOVE_END
                            "PageUp" -> KeyEvent.KEYCODE_PAGE_UP
                            "PageDown" -> KeyEvent.KEYCODE_PAGE_DOWN
                            "ArrowUp" -> KeyEvent.KEYCODE_DPAD_UP
                            "ArrowDown" -> KeyEvent.KEYCODE_DPAD_DOWN
                            "ArrowLeft" -> KeyEvent.KEYCODE_DPAD_LEFT
                            "ArrowRight" -> KeyEvent.KEYCODE_DPAD_RIGHT
                            "Super", "Meta" -> KeyEvent.KEYCODE_META_LEFT
                            " ", "Space" -> KeyEvent.KEYCODE_SPACE
                            "F1" -> KeyEvent.KEYCODE_F1
                            "F2" -> KeyEvent.KEYCODE_F2
                            "F3" -> KeyEvent.KEYCODE_F3
                            "F4" -> KeyEvent.KEYCODE_F4
                            "F5" -> KeyEvent.KEYCODE_F5
                            "F6" -> KeyEvent.KEYCODE_F6
                            "F7" -> KeyEvent.KEYCODE_F7
                            "F8" -> KeyEvent.KEYCODE_F8
                            "F9" -> KeyEvent.KEYCODE_F9
                            "F10" -> KeyEvent.KEYCODE_F10
                            "F12" -> KeyEvent.KEYCODE_F12
                            else -> 0
                        }
                        if (evt.key.startsWith("ctrl_") || evt.key.startsWith("combo_")) {
                            val ch = evt.key.substringAfter('_').firstOrNull()?.lowercaseChar()?.code ?: 0
                            val useCtrl = evt.key.startsWith("ctrl_") || evt.ctrl
                            val useAlt = evt.alt
                            val useShift = evt.shift
                            val useMeta = evt.meta
                            if (ch in 'a'.code..'z'.code || ch in '0'.code..'9'.code) {
                                val kc = if (ch in 'a'.code..'z'.code) {
                                    KeyEvent.KEYCODE_A + (ch - 'a'.code)
                                } else {
                                    KeyEvent.KEYCODE_0 + (ch - '0'.code)
                                }
                                if (!termOverlay && x11Desk) {
                                    mainHandler.post {
                                        latestX11View.value?.let { v ->
                                            if (useCtrl) v.sendKeyEvent(0, KeyEvent.KEYCODE_CTRL_LEFT, true)
                                            if (useAlt) v.sendKeyEvent(0, KeyEvent.KEYCODE_ALT_LEFT, true)
                                            if (useShift) v.sendKeyEvent(0, KeyEvent.KEYCODE_SHIFT_LEFT, true)
                                            if (useMeta) v.sendKeyEvent(0, KeyEvent.KEYCODE_META_LEFT, true)
                                            v.sendKeyEvent(0, kc, true)
                                            v.sendKeyEvent(0, kc, false)
                                            if (useMeta) v.sendKeyEvent(0, KeyEvent.KEYCODE_META_LEFT, false)
                                            if (useShift) v.sendKeyEvent(0, KeyEvent.KEYCODE_SHIFT_LEFT, false)
                                            if (useAlt) v.sendKeyEvent(0, KeyEvent.KEYCODE_ALT_LEFT, false)
                                            if (useCtrl) v.sendKeyEvent(0, KeyEvent.KEYCODE_CTRL_LEFT, false)
                                        }
                                    }
                                } else if (!termOverlay && bsdVnc) {
                                    latestVncClient.value?.let { c ->
                                        if (useCtrl) c.sendAndroidKey(KeyEvent.KEYCODE_CTRL_LEFT, 0, true)
                                        if (useAlt) c.sendAndroidKey(KeyEvent.KEYCODE_ALT_LEFT, 0, true)
                                        if (useShift) c.sendAndroidKey(KeyEvent.KEYCODE_SHIFT_LEFT, 0, true)
                                        c.sendAndroidKey(kc, 0, true)
                                        c.sendAndroidKey(kc, 0, false)
                                        if (useShift) c.sendAndroidKey(KeyEvent.KEYCODE_SHIFT_LEFT, 0, false)
                                        if (useAlt) c.sendAndroidKey(KeyEvent.KEYCODE_ALT_LEFT, 0, false)
                                        if (useCtrl) c.sendAndroidKey(KeyEvent.KEYCODE_CTRL_LEFT, 0, false)
                                    }
                                } else if (useCtrl && ch in 'a'.code..'z'.code) {
                                    sendBytes(byteArrayOf((ch - 'a'.code + 1).toByte()))
                                } else if (useAlt && ch in 32..126) {
                                    sendBytes(byteArrayOf(0x1B, ch.toByte()))
                                }
                            }
                        } else if (code != 0) {
                            if (!termOverlay && x11Desk) {
                                mainHandler.post {
                                    latestX11View.value?.let { v ->
                                        if (evt.down) {
                                            if (evt.ctrl) v.sendKeyEvent(0, KeyEvent.KEYCODE_CTRL_LEFT, true)
                                            if (evt.alt) v.sendKeyEvent(0, KeyEvent.KEYCODE_ALT_LEFT, true)
                                            if (evt.shift) v.sendKeyEvent(0, KeyEvent.KEYCODE_SHIFT_LEFT, true)
                                            if (evt.meta) v.sendKeyEvent(0, KeyEvent.KEYCODE_META_LEFT, true)
                                        }
                                        v.sendKeyEvent(0, code, evt.down)
                                        if (!evt.down) {
                                            if (evt.meta) v.sendKeyEvent(0, KeyEvent.KEYCODE_META_LEFT, false)
                                            if (evt.shift) v.sendKeyEvent(0, KeyEvent.KEYCODE_SHIFT_LEFT, false)
                                            if (evt.alt) v.sendKeyEvent(0, KeyEvent.KEYCODE_ALT_LEFT, false)
                                            if (evt.ctrl) v.sendKeyEvent(0, KeyEvent.KEYCODE_CTRL_LEFT, false)
                                        }
                                    }
                                }
                            } else if (!termOverlay && bsdVnc) {
                                latestVncClient.value?.let { c ->
                                    if (evt.down) {
                                        if (evt.ctrl) c.sendAndroidKey(KeyEvent.KEYCODE_CTRL_LEFT, 0, true)
                                        if (evt.alt) c.sendAndroidKey(KeyEvent.KEYCODE_ALT_LEFT, 0, true)
                                        if (evt.shift) c.sendAndroidKey(KeyEvent.KEYCODE_SHIFT_LEFT, 0, true)
                                    }
                                    c.sendAndroidKey(code, 0, evt.down)
                                    if (!evt.down) {
                                        if (evt.shift) c.sendAndroidKey(KeyEvent.KEYCODE_SHIFT_LEFT, 0, false)
                                        if (evt.alt) c.sendAndroidKey(KeyEvent.KEYCODE_ALT_LEFT, 0, false)
                                        if (evt.ctrl) c.sendAndroidKey(KeyEvent.KEYCODE_CTRL_LEFT, 0, false)
                                    }
                                }
                            } else if (evt.down) {
                                val seq = when (code) {
                                    KeyEvent.KEYCODE_ENTER -> "\r"
                                    KeyEvent.KEYCODE_TAB -> "\t"
                                    KeyEvent.KEYCODE_ESCAPE -> "\u001b"
                                    KeyEvent.KEYCODE_DEL -> "\u007f"
                                    KeyEvent.KEYCODE_FORWARD_DEL -> "\u001b[3~"
                                    KeyEvent.KEYCODE_MOVE_HOME -> "\u001b[H"
                                    KeyEvent.KEYCODE_MOVE_END -> "\u001b[F"
                                    KeyEvent.KEYCODE_PAGE_UP -> "\u001b[5~"
                                    KeyEvent.KEYCODE_PAGE_DOWN -> "\u001b[6~"
                                    KeyEvent.KEYCODE_DPAD_UP -> "\u001b[A"
                                    KeyEvent.KEYCODE_DPAD_DOWN -> "\u001b[B"
                                    KeyEvent.KEYCODE_DPAD_RIGHT -> "\u001b[C"
                                    KeyEvent.KEYCODE_DPAD_LEFT -> "\u001b[D"
                                    KeyEvent.KEYCODE_SPACE -> " "
                                    else -> ""
                                }
                                if (seq.isNotEmpty()) sendBytes(seq.toByteArray())
                            }
                        }
                    }
                }
            }
        )
    }

    LaunchedEffect(castRunning, thermalSnapshot.effectiveStreamFps, thermalSnapshot.effectiveBitrateBps) {
        if (castRunning) {
            remoteServer.applyThermalLimit(
                fps = thermalSnapshot.effectiveStreamFps,
                bitrateBps = thermalSnapshot.effectiveBitrateBps
            )
        }
        while (castRunning) {
            castViewers = remoteServer.viewerCount
            delay(1_000L)
        }
    }

    val bridgeHost = remember {
        X11BridgeHost(
            displayScalePercent = settings.displayScalePercent,
            clipboardSyncEnabled = settings.clipboardSync
        )
    }

    LaunchedEffect(settings.displayScalePercent, settings.clipboardSync) {
        bridgeHost.displayScalePercent = settings.displayScalePercent
        bridgeHost.clipboardSyncEnabled = settings.clipboardSync
    }

    fun switchVirtualWorkspace(idx: Int) {
        val target = idx.coerceIn(0, settings.virtualDesktopCount - 1)
        onWorkspaceChanged(target)
        val fnKey = KeyEvent.KEYCODE_F1 + target
        if (isX11Desktop && !showTerminalOverlay) {
            x11ViewRef?.let { v ->
                v.sendKeyEvent(0, KeyEvent.KEYCODE_CTRL_LEFT, true)
                v.sendKeyEvent(0, KeyEvent.KEYCODE_ALT_LEFT, true)
                v.sendKeyEvent(0, fnKey, true)
                v.sendKeyEvent(0, fnKey, false)
                v.sendKeyEvent(0, KeyEvent.KEYCODE_ALT_LEFT, false)
                v.sendKeyEvent(0, KeyEvent.KEYCODE_CTRL_LEFT, false)
            }
        } else if (isBsdVnc && !showTerminalOverlay) {
            vncClientRef?.let { v ->
                v.sendAndroidKey(KeyEvent.KEYCODE_CTRL_LEFT, 0, true)
                v.sendAndroidKey(KeyEvent.KEYCODE_ALT_LEFT, 0, true)
                v.sendAndroidKey(fnKey, 0, true)
                v.sendAndroidKey(fnKey, 0, false)
                v.sendAndroidKey(KeyEvent.KEYCODE_ALT_LEFT, 0, false)
                v.sendAndroidKey(KeyEvent.KEYCODE_CTRL_LEFT, 0, false)
            }
        }
    }

    LaunchedEffect(
        x11ViewRef,
        vncClientRef,
        showTerminalOverlay,
        session.activeWorkspaceIndex,
        settings.virtualDesktopCount,
        onSendPtyBytes,
        secondarySession
    ) {
        workspaceController.x11View = x11ViewRef
        workspaceController.vncClient = vncClientRef
        workspaceController.sendPtyBytes = onSendPtyBytes
        workspaceController.isTerminalOverlay = showTerminalOverlay
        workspaceController.activeWorkspace = session.activeWorkspaceIndex
        workspaceController.workspaceCount = settings.virtualDesktopCount
        workspaceController.switchWorkspace = ::switchVirtualWorkspace
        workspaceController.toggleKeyPad = { showKeyPad = !showKeyPad }
        workspaceController.toggleMousePad = { showMousePad = !showMousePad }
    }

    DisposableEffect(Unit) {
        var presentation: ExternalDisplayPresentation? = null
        val extHost = ExternalDisplayHost(context) { extDisplay ->
            if (extDisplay == null) {
                runCatching { presentation?.dismiss() }
                presentation = null
            } else if (x11ViewRef == null && !isBsdVnc && presentation == null) {
                presentation = ExternalDisplayPresentation(context, extDisplay, session.displayName).also {
                    runCatching { it.show() }
                }
            }
        }
        extHost.start()
        onDispose {
            runCatching { presentation?.dismiss() }
            presentation = null
            remoteServer.stop()
            extHost.stop()
            workspaceController.x11View = null
            workspaceController.vncClient = null
            workspaceController.sendPtyBytes = null
            workspaceController.switchWorkspace = null
            workspaceController.toggleKeyPad = null
            workspaceController.toggleMousePad = null
        }
    }

    fun tryBindX11() {
        val binder = cmdBinder ?: return
        val view = x11ViewRef ?: return
        if (view.isConnected()) {
            x11Ready = true
            return
        }
        runCatching {
            val pfd = binder.xConnection
            if (pfd != null) {
                view.connect(pfd.detachFd())
                view.sendSurface()
                x11Ready = true
            }
        }
    }

    if (isX11Desktop) {
        LaunchedEffect(cmdBinder, x11ViewRef, x11Ready) {
            while (!x11Ready) {
                tryBindX11()
                if (x11Ready) break
                delay(120L)
            }
        }

        DisposableEffect(Unit) {
            bridgeHost.onWindowSurfaceChanged = { surface ->
                val binder = cmdBinder
                if (binder != null) {
                    runCatching { binder.windowChanged(surface) }.isSuccess
                } else {
                    false
                }
            }
            bridgeHost.onCursorSurfaceChanged = { surface ->
                val binder = cmdBinder
                if (binder != null) {
                    runCatching { binder.cursorWindowChanged(surface) }.isSuccess
                } else {
                    false
                }
            }
            bridgeHost.onConnectionStateChanged = {
                x11Ready = x11ViewRef?.isConnected() == true
            }
            bridgeHost.onFrameRendered = {
                x11ViewRef?.currentFps?.let(onFpsUpdate)
            }

            val conn = object : ServiceConnection {
                override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                    cmdBinder = IX11CmdEntry.Stub.asInterface(service)
                    tryBindX11()
                }

                override fun onServiceDisconnected(name: ComponentName?) {
                    cmdBinder = null
                    x11Ready = false
                }
            }

            val receiver = object : BroadcastReceiver() {
                override fun onReceive(ctx: Context?, intent: Intent?) {
                    tryBindX11()
                    x11ViewRef?.sendSurface()
                }
            }

            val filter = IntentFilter(X11ServerService.ACTION_X11_CLIENT_READY)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter)
            }

            val svcIntent = Intent(context, X11ServerService::class.java)
            context.bindService(svcIntent, conn, Context.BIND_AUTO_CREATE)

            onDispose {
                runCatching { context.unregisterReceiver(receiver) }
                runCatching { context.unbindService(conn) }
                cmdBinder = null
            }
        }
    }

    BackHandler {
        if (showMousePad) {
            showMousePad = false
        } else if (showKeyPad) {
            showKeyPad = false
        } else {
            onMinimize()
        }
    }

    fun dispatchSpecialKey(action: SpecialKeyAction) {
        if (!showTerminalOverlay && isX11Desktop) {
            val view = x11ViewRef ?: return
            if (ctrlActive) view.sendKeyEvent(0, KeyEvent.KEYCODE_CTRL_LEFT, true)
            if (altActive) view.sendKeyEvent(0, KeyEvent.KEYCODE_ALT_LEFT, true)
            if (shiftActive) view.sendKeyEvent(0, KeyEvent.KEYCODE_SHIFT_LEFT, true)
            view.sendKeyEvent(0, action.keyCode, true)
            view.sendKeyEvent(0, action.keyCode, false)
            if (shiftActive) view.sendKeyEvent(0, KeyEvent.KEYCODE_SHIFT_LEFT, false)
            if (altActive) view.sendKeyEvent(0, KeyEvent.KEYCODE_ALT_LEFT, false)
            if (ctrlActive) view.sendKeyEvent(0, KeyEvent.KEYCODE_CTRL_LEFT, false)
        } else if (!showTerminalOverlay && isBsdVnc) {
            val client = vncClientRef ?: return
            if (ctrlActive) client.sendAndroidKey(KeyEvent.KEYCODE_CTRL_LEFT, 0, true)
            if (altActive) client.sendAndroidKey(KeyEvent.KEYCODE_ALT_LEFT, 0, true)
            if (shiftActive) client.sendAndroidKey(KeyEvent.KEYCODE_SHIFT_LEFT, 0, true)
            client.sendAndroidKey(action.keyCode, 0, true)
            client.sendAndroidKey(action.keyCode, 0, false)
            if (shiftActive) client.sendAndroidKey(KeyEvent.KEYCODE_SHIFT_LEFT, 0, false)
            if (altActive) client.sendAndroidKey(KeyEvent.KEYCODE_ALT_LEFT, 0, false)
            if (ctrlActive) client.sendAndroidKey(KeyEvent.KEYCODE_CTRL_LEFT, 0, false)
        } else {
            val bytes = if (altActive && action.ptySequence.isNotEmpty()) {
                byteArrayOf(0x1B) + action.ptySequence
            } else {
                action.ptySequence
            }
            activeSendBytes(bytes)
        }
        ctrlActive = false
        altActive = false
        shiftActive = false
    }

    fun toggleModifier(keyCode: Int, active: Boolean, setter: (Boolean) -> Unit) {
        val next = !active
        setter(next)
        if (!showTerminalOverlay && isX11Desktop) {
            x11ViewRef?.sendKeyEvent(0, keyCode, next)
        } else if (!showTerminalOverlay && isBsdVnc) {
            vncClientRef?.sendAndroidKey(keyCode, 0, next)
        }
    }

    val rootBg = if (isX11Desktop && x11Ready && !showTerminalOverlay) {
        Color.Transparent
    } else {
        palette.background
    }

    var rootWidthPx by remember { mutableIntStateOf(0) }
    var rootHeightPx by remember { mutableIntStateOf(0) }
    val surfaceInsets = if (fullscreenMode) WindowInsets(0, 0, 0, 0) else WindowInsets.safeDrawing
    val topBarInsets = if (fullscreenMode) WindowInsets.displayCutout else WindowInsets.statusBars.union(WindowInsets.displayCutout)
    val bottomChromeInsets = if (fullscreenMode) WindowInsets.displayCutout else WindowInsets.navigationBars

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(rootBg)
            .onSizeChanged {
                rootWidthPx = it.width
                rootHeightPx = it.height
            }
            .imePadding()
    ) {
        if (isX11Desktop) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(surfaceInsets)
            ) {
                AndroidView(
                    factory = { ctx ->
                        X11SurfaceView(ctx, bridgeHost).also { view ->
                            val controller = X11TouchController(ctx, view, inputMode)
                            view.touchController = controller
                            view.onSpecialModifiersReset = {
                                if (ctrlActive) view.sendKeyEvent(0, KeyEvent.KEYCODE_CTRL_LEFT, false)
                                if (altActive) view.sendKeyEvent(0, KeyEvent.KEYCODE_ALT_LEFT, false)
                                if (shiftActive) view.sendKeyEvent(0, KeyEvent.KEYCODE_SHIFT_LEFT, false)
                                ctrlActive = false
                                altActive = false
                                shiftActive = false
                            }
                            x11ViewRef = view
                            val binder = cmdBinder
                            if (binder != null && !view.isConnected()) {
                                runCatching {
                                    val pfd = binder.xConnection
                                    if (pfd != null) {
                                        view.connect(pfd.detachFd())
                                        view.sendSurface()
                                        x11Ready = true
                                    }
                                }
                            }
                        }
                    },
                    update = { view ->
                        view.touchController?.inputMode = inputMode
                        view.updateScalePercent(settings.displayScalePercent)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }

            if (x11Ready && !showTerminalOverlay && !fullscreenMode) {
                Spacer(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .windowInsetsTopHeight(topBarInsets)
                        .background(palette.background)
                )
                Spacer(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .windowInsetsBottomHeight(WindowInsets.navigationBars)
                        .background(palette.background)
                )
            }

            if (!x11Ready && !showTerminalOverlay) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(palette.background),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = palette.textPrimary
                        )
                        Text(
                            text = stringResource(R.string.x11_connecting),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textSecondary
                        )
                    }
                }
            }
        } else if (isBsdVnc) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(surfaceInsets)
            ) {
                VncSurfaceView(
                    port = session.vncPort,
                    inputMode = inputMode,
                    onClientReady = { client -> vncClientRef = client },
                    onFpsUpdate = onFpsUpdate
                )
            }
        }

        AnimatedVisibility(visible = showTerminalOverlay || !hasGraphics) {
            if (secondarySession == null) {
                TerminalView(
                    buffer = terminalBuffer,
                    version = terminalVersion,
                    onSendBytes = onSendPtyBytes,
                    ctrlActive = ctrlActive,
                    altActive = altActive,
                    onConsumeModifiers = {
                        ctrlActive = false
                        altActive = false
                        shiftActive = false
                    },
                    onHostViewReady = { ptyHostRef = it },
                    fontSizeSp = hidpiSpec.terminalFontSp,
                    fullscreenMode = fullscreenMode
                )
            } else {
                val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
                val primaryBorder = if (!secondaryFocused) palette.textPrimary else palette.border
                val secondaryBorder = if (secondaryFocused) palette.textPrimary else palette.border
                val primaryPane: @Composable (Modifier) -> Unit = { mod ->
                    Box(
                        modifier = mod
                            .border(1.dp, primaryBorder)
                            .clickable { secondaryFocused = false }
                    ) {
                        TerminalView(
                            buffer = terminalBuffer,
                            version = terminalVersion,
                            onSendBytes = onSendPtyBytes,
                            ctrlActive = ctrlActive,
                            altActive = altActive,
                            onConsumeModifiers = {
                                ctrlActive = false
                                altActive = false
                                shiftActive = false
                            },
                            onHostViewReady = { if (!secondaryFocused) ptyHostRef = it },
                            fontSizeSp = hidpiSpec.terminalFontSp,
                            fullscreenMode = fullscreenMode
                        )
                    }
                }
                val secondaryPane: @Composable (Modifier) -> Unit = { mod ->
                    Box(
                        modifier = mod
                            .border(1.dp, secondaryBorder)
                            .clickable { secondaryFocused = true }
                    ) {
                        TerminalView(
                            buffer = secondaryTerminalBuffer,
                            version = secondaryTerminalVersion,
                            onSendBytes = onSendSecondaryPtyBytes,
                            ctrlActive = ctrlActive,
                            altActive = altActive,
                            onConsumeModifiers = {
                                ctrlActive = false
                                altActive = false
                                shiftActive = false
                            },
                            onHostViewReady = { if (secondaryFocused) ptyHostRef = it },
                            fontSizeSp = hidpiSpec.terminalFontSp,
                            fullscreenMode = fullscreenMode
                        )
                    }
                }
                if (isLandscape) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        primaryPane(Modifier.weight(1f).fillMaxSize())
                        secondaryPane(Modifier.weight(1f).fillMaxSize())
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        primaryPane(Modifier.weight(1f).fillMaxWidth())
                        secondaryPane(Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
        }

        var hudOffsetX by remember { mutableFloatStateOf(0f) }
        var hudOffsetY by remember { mutableFloatStateOf(0f) }

        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(topBarInsets)
                .padding(top = if (hasGraphics) 34.dp else 10.dp)
                .offset { IntOffset(hudOffsetX.roundToInt(), hudOffsetY.roundToInt()) }
                .pointerInput(rootWidthPx, rootHeightPx) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        val maxX = if (rootWidthPx > 0) (rootWidthPx * 0.42f) else 600f
                        val maxY = if (rootHeightPx > 0) (rootHeightPx * 0.78f) else 1200f
                        hudOffsetX = (hudOffsetX + dragAmount.x).coerceIn(-maxX, maxX)
                        hudOffsetY = (hudOffsetY + dragAmount.y).coerceIn(-48f, maxY)
                    }
                }
                .clip(RoundedCornerShape(100.dp))
                .background(palette.surface.copy(alpha = 0.90f))
                .border(1.dp, palette.border, RoundedCornerShape(100.dp))
                .padding(horizontal = 8.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HudIconButton(
                icon = Icons.AutoMirrored.Rounded.ArrowBack,
                active = false,
                onClick = onMinimize
            )

            if (hasGraphics) {
                HudIconButton(
                    icon = if (inputMode == InputMode.TOUCHPAD) Icons.Rounded.Mouse else Icons.Rounded.TouchApp,
                    active = inputMode == InputMode.TOUCHPAD,
                    onClick = {
                        inputMode = if (inputMode == InputMode.TOUCHPAD) {
                            InputMode.DIRECT_TOUCH
                        } else {
                            InputMode.TOUCHPAD
                        }
                    }
                )
            }

            HudIconButton(
                icon = if (session.isSuspended) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                active = session.isSuspended,
                onClick = onToggleSuspend
            )

            HudIconButton(
                icon = Icons.Rounded.Keyboard,
                active = showKeyPad,
                onClick = { showKeyPad = !showKeyPad }
            )

            Box {
                HudIconButton(
                    icon = Icons.Rounded.MoreHoriz,
                    active = showHudMenu,
                    onClick = { showHudMenu = true }
                )
                DropdownMenu(
                    expanded = showHudMenu,
                    onDismissRequest = { showHudMenu = false },
                    containerColor = palette.surface
                ) {
                    if (hasGraphics) {
                        DropdownMenuItem(
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Terminal,
                                    contentDescription = null,
                                    tint = palette.textPrimary
                                )
                            },
                            text = {
                                Text(
                                    text = stringResource(
                                        if (showTerminalOverlay) R.string.hud_desktop_view
                                        else R.string.hud_host_console
                                    ),
                                    color = palette.textPrimary
                                )
                            },
                            onClick = {
                                showHudMenu = false
                                showTerminalOverlay = !showTerminalOverlay
                            }
                        )
                    }
                    if (session.isBsd && session.desktopEnv.isGraphical) {
                        DropdownMenuItem(
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    tint = palette.textPrimary
                                )
                            },
                            text = { Text(stringResource(R.string.hud_run_bsd_setup), color = palette.textPrimary) },
                            onClick = {
                                showHudMenu = false
                                showTerminalOverlay = true
                                onRunBsdSetup()
                            }
                        )
                    }
                    if (isX11Desktop && settings.pointerCaptureInDesktopMode) {
                        DropdownMenuItem(
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.NearMe,
                                    contentDescription = null,
                                    tint = palette.textPrimary
                                )
                            },
                            text = { Text(stringResource(R.string.settings_pointer_capture), color = palette.textPrimary) },
                            onClick = {
                                showHudMenu = false
                                pointerCaptureOn = !pointerCaptureOn
                                x11ViewRef?.setPointerCaptureActive(pointerCaptureOn)
                            }
                        )
                    }
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.VerticalSplit,
                                contentDescription = null,
                                tint = palette.textPrimary
                            )
                        },
                        text = { Text(stringResource(R.string.action_open_split), color = palette.textPrimary) },
                        onClick = {
                            showHudMenu = false
                            if (secondarySession != null) {
                                onStopSecondary()
                                secondaryFocused = false
                            } else {
                                showSplitPicker = true
                            }
                        }
                    )
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Cast,
                                contentDescription = null,
                                tint = palette.textPrimary
                            )
                        },
                        text = { Text(stringResource(R.string.cast_title), color = palette.textPrimary) },
                        onClick = {
                            showHudMenu = false
                            showCastSheet = true
                        }
                    )
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Memory,
                                contentDescription = null,
                                tint = palette.textPrimary
                            )
                        },
                        text = { Text(stringResource(R.string.task_manager_title), color = palette.textPrimary) },
                        onClick = {
                            showHudMenu = false
                            showTaskManager = true
                        }
                    )
                    HorizontalDivider(color = palette.border)
                    DropdownMenuItem(
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = null,
                                tint = palette.statusError
                            )
                        },
                        text = { Text(stringResource(R.string.action_stop), color = palette.statusError) },
                        onClick = {
                            showHudMenu = false
                            onStopSession()
                        }
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = showMousePad && hasGraphics && !showTerminalOverlay,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(bottomChromeInsets)
                .padding(start = 14.dp, end = 14.dp, bottom = if (showKeyPad) 104.dp else 14.dp)
        ) {
            VirtualMousePad(
                onMove = { dx, dy ->
                    if (isX11Desktop) {
                        x11ViewRef?.sendMouseEvent(dx, dy, 0, false, true)
                    } else if (isBsdVnc) {
                        vncClientRef?.let { client ->
                            vncCursorX = (vncCursorX + dx).coerceIn(0f, client.width.toFloat().coerceAtLeast(1f))
                            vncCursorY = (vncCursorY + dy).coerceIn(0f, client.height.toFloat().coerceAtLeast(1f))
                            client.sendPointerMove(vncCursorX.roundToInt(), vncCursorY.roundToInt())
                        }
                    }
                },
                onLeftClick = {
                    if (isX11Desktop) {
                        x11ViewRef?.sendMouseEvent(0f, 0f, 1, true, true)
                        x11ViewRef?.sendMouseEvent(0f, 0f, 1, false, true)
                    } else if (isBsdVnc) {
                        vncClientRef?.sendPointerButton(1, true)
                        vncClientRef?.sendPointerButton(1, false)
                    }
                },
                onMiddleClick = {
                    if (isX11Desktop) {
                        x11ViewRef?.sendMouseEvent(0f, 0f, 2, true, true)
                        x11ViewRef?.sendMouseEvent(0f, 0f, 2, false, true)
                    } else if (isBsdVnc) {
                        vncClientRef?.sendPointerButton(2, true)
                        vncClientRef?.sendPointerButton(2, false)
                    }
                },
                onRightClick = {
                    if (isX11Desktop) {
                        x11ViewRef?.sendMouseEvent(0f, 0f, 3, true, true)
                        x11ViewRef?.sendMouseEvent(0f, 0f, 3, false, true)
                    } else if (isBsdVnc) {
                        vncClientRef?.sendPointerButton(4, true)
                        vncClientRef?.sendPointerButton(4, false)
                    }
                },
                onScrollUp = {
                    if (isX11Desktop) {
                        x11ViewRef?.sendMouseWheelEvent(0f, 32f)
                    } else if (isBsdVnc) {
                        vncClientRef?.sendWheel(up = true)
                    }
                },
                onScrollDown = {
                    if (isX11Desktop) {
                        x11ViewRef?.sendMouseWheelEvent(0f, -32f)
                    } else if (isBsdVnc) {
                        vncClientRef?.sendWheel(up = false)
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        AnimatedVisibility(
            visible = showKeyPad,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .windowInsetsPadding(bottomChromeInsets)
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            FloatingKeyPad(
                ctrlActive = ctrlActive,
                altActive = altActive,
                shiftActive = shiftActive,
                activeWorkspace = session.activeWorkspaceIndex,
                workspaceCount = settings.virtualDesktopCount,
                showMousePadToggle = hasGraphics && !showTerminalOverlay,
                mousePadOpen = showMousePad,
                keyboardLayout = settings.keyboardLayout,
                onCycleKeyboardLayout = {
                    onSwitchKeyboardLayout(
                        settings.keyboardLayout.next(),
                        isX11Desktop && !showTerminalOverlay
                    )
                },
                onToggleCtrl = {
                    toggleModifier(KeyEvent.KEYCODE_CTRL_LEFT, ctrlActive) { ctrlActive = it }
                },
                onToggleAlt = {
                    toggleModifier(KeyEvent.KEYCODE_ALT_LEFT, altActive) { altActive = it }
                },
                onToggleShift = {
                    toggleModifier(KeyEvent.KEYCODE_SHIFT_LEFT, shiftActive) { shiftActive = it }
                },
                onSwitchWorkspace = ::switchVirtualWorkspace,
                onToggleMousePad = { showMousePad = !showMousePad },
                onSendSpecialKey = ::dispatchSpecialKey,
                onToggleIme = {
                    if (!showTerminalOverlay && isX11Desktop) {
                        x11ViewRef?.toggleKeyboardVisible()
                    } else {
                        ptyHostRef?.toggleKeyboard()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (showCastSheet) {
            RemoteDisplaySheet(
                isRunning = castRunning,
                port = castPort,
                viewerCount = castViewers,
                initialPin = settings.remoteCastPin,
                streamMode = castMode,
                effectiveFps = thermalSnapshot.effectiveStreamFps,
                onSelectStreamMode = { mode ->
                    castMode = mode
                    remoteServer.streamMode = mode
                    onUpdateCastSettings(castPort, settings.remoteCastPin, mode)
                },
                onStart = { chosenPort, pin ->
                    val actual = remoteServer.start(
                        port = chosenPort,
                        pin = pin,
                        title = session.displayName,
                        mode = castMode,
                        fps = thermalSnapshot.effectiveStreamFps,
                        bitrateBps = thermalSnapshot.effectiveBitrateBps
                    )
                    castPort = actual
                    castRunning = true
                    onUpdateCastSettings(actual, pin, castMode)
                },
                onStop = {
                    remoteServer.stop()
                    castRunning = false
                    castViewers = 0
                },
                onDismiss = { showCastSheet = false }
            )
        }

        if (showTaskManager) {
            TaskManagerSheet(
                processPortManager = processPortManager,
                onActionMessage = onActionMessage,
                onDismiss = { showTaskManager = false }
            )
        }

        if (showSplitPicker) {
            val splitCandidates = availableInstances.filter { it.isReady && !it.family.isBsd && it.instanceId != session.instanceId }
            AlertDialog(
                onDismissRequest = { showSplitPicker = false },
                containerColor = palette.surface,
                titleContentColor = palette.textPrimary,
                textContentColor = palette.textSecondary,
                title = { Text(stringResource(R.string.split_pick_title)) },
                text = {
                    if (splitCandidates.isEmpty()) {
                        Text(stringResource(R.string.split_no_second))
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            splitCandidates.forEach { item ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(palette.surfaceElevated)
                                        .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                                        .clickable {
                                            showSplitPicker = false
                                            showTerminalOverlay = true
                                            onLaunchSecondary(item.instanceId)
                                            secondaryFocused = true
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(item.displayName, color = palette.textPrimary)
                                    Text(stringResource(R.string.action_open), color = palette.textSecondary)
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showSplitPicker = false }) {
                        Text(stringResource(R.string.action_cancel), color = palette.textPrimary)
                    }
                }
            )
        }
    }
}

@Composable
private fun HudIconButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    active: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalMonoPalette.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(if (active) palette.accentBg else palette.surfaceElevated)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) palette.accentFg else palette.textPrimary,
            modifier = Modifier.size(17.dp)
        )
    }
}
