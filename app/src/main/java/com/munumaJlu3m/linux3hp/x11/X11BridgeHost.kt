package com.munumaJlu3m.linux3hp.x11

import android.view.Surface
import androidx.annotation.Keep

@Keep
class X11BridgeHost(
    var displayScalePercent: Int = 100,
    var clipboardSyncEnabled: Boolean = true,
    var onWindowSurfaceChanged: ((Surface?) -> Boolean)? = null,
    var onCursorSurfaceChanged: ((Surface?) -> Boolean)? = null,
    var onConnectionStateChanged: (() -> Unit)? = null,
    var onFrameRendered: (() -> Unit)? = null
) {
    @JvmField
    var lastServerHeartbeat: Long = 0L

    @Keep
    fun clientConnectedStateChanged() {
        onConnectionStateChanged?.invoke()
    }

    fun dispatchWindowChanged(surface: Surface?): Boolean =
        onWindowSurfaceChanged?.invoke(surface) == true

    fun dispatchCursorWindowChanged(surface: Surface?): Boolean =
        onCursorSurfaceChanged?.invoke(surface) == true

    companion object {
        @Keep
        @JvmStatic
        external fun nativeSetLaunchWindowingModeFreeform(options: Any)
    }
}
