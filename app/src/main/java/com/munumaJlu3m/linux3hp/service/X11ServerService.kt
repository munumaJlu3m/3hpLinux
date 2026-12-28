package com.munumaJlu3m.linux3hp.service

import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.system.Os
import android.view.Surface
import com.munumaJlu3m.linux3hp.core.ArchiveExtractor
import com.munumaJlu3m.linux3hp.core.RuntimeEngine
import com.munumaJlu3m.linux3hp.x11.IX11CmdEntry
import com.munumaJlu3m.linux3hp.x11.X11ServerEntry

class X11ServerService : Service() {
    private var entry: X11ServerEntry? = null
    private var started = false

    private val binderWrapper = object : IX11CmdEntry.Stub() {
        override fun getXConnection(): ParcelFileDescriptor? {
            val target = entry ?: return null
            if (!target.isServerReady) return null
            return target.xConnection
        }

        override fun getLogcatOutput(): ParcelFileDescriptor? {
            val target = entry ?: return null
            if (!target.isServerReady) return null
            return target.logcatOutput
        }

        override fun reportFatalError(message: String?) {
            entry?.reportFatalError(message)
        }

        override fun windowChanged(surface: Surface?) {
            val target = entry ?: return
            if (target.isServerReady) {
                target.windowChanged(surface)
            }
        }

        override fun cursorWindowChanged(surface: Surface?) {
            val target = entry ?: return
            if (target.isServerReady) {
                target.cursorWindowChanged(surface)
            }
        }

        override fun isProbing(): Boolean = false

        override fun probeDrawn(pixel: Int) {}
    }

    override fun onBind(intent: Intent?): IBinder {
        ensureServerStarted()
        return binderWrapper
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureServerStarted()
        return START_NOT_STICKY
    }

    @Synchronized
    private fun ensureServerStarted() {
        if (started && entry != null) return
        val engine = RuntimeEngine(applicationContext)
        val tmpDir = engine.x11TmpDir()
        val xkbDir = ArchiveExtractor(applicationContext).ensureXkbExtracted()
        Os.setenv("TMPDIR", tmpDir.absolutePath, true)
        Os.setenv("XKB_CONFIG_ROOT", xkbDir.absolutePath, true)
        val server = X11ServerEntry {
            sendBroadcast(Intent(ACTION_X11_CLIENT_READY).setPackage(packageName))
        }
        val ok = server.start(arrayOf(":0", "-ac"))
        if (ok) {
            entry = server
            started = true
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        started = false
        entry = null
    }

    companion object {
        const val ACTION_X11_CLIENT_READY = "com.munumaJlu3m.linux3hp.ACTION_X11_CLIENT_READY"
    }
}
