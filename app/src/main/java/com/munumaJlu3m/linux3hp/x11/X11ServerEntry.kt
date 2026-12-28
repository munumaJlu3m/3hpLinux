package com.munumaJlu3m.linux3hp.x11

import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.view.Surface
import androidx.annotation.Keep
import dalvik.annotation.optimization.CriticalNative

@Keep
class X11ServerEntry(
    private val onClientActivity: (() -> Unit)? = null
) : IX11CmdEntry.Stub() {
    private val handler = Handler(Looper.getMainLooper())

    @Volatile
    var isServerReady: Boolean = false
        private set

    external fun start(args: Array<String>): Boolean

    external override fun getXConnection(): ParcelFileDescriptor?

    external override fun windowChanged(surface: Surface?)

    external override fun cursorWindowChanged(surface: Surface?)

    external override fun getLogcatOutput(): ParcelFileDescriptor?

    external override fun reportFatalError(message: String?)

    override fun isProbing(): Boolean = false

    override fun probeDrawn(pixel: Int) {}

    @Keep
    fun sendBroadcast() {
        isServerReady = true
        onClientActivity?.invoke()
    }

    @Keep
    fun sendBroadcastDelayed() {
        handler.postDelayed({
            isServerReady = true
            onClientActivity?.invoke()
        }, 250L)
    }

    @Keep
    fun setDocumentTag(tag: String?) {}

    companion object {
        init {
            System.loadLibrary("Xlorie")
        }

        @CriticalNative
        @JvmStatic
        external fun connected(): Boolean
    }
}
