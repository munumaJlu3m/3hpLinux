package com.munumaJlu3m.linux3hp.ui.screens

import android.app.Presentation
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.view.Display
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView
import com.munumaJlu3m.linux3hp.x11.X11BridgeHost
import com.munumaJlu3m.linux3hp.x11.X11SurfaceView

class ExternalDisplayHost(
    private val context: Context,
    private val onExternalDisplayChanged: (Display?) -> Unit
) {
    private val displayManager =
        context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager

    private val listener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = notifyCurrent()
        override fun onDisplayRemoved(displayId: Int) = notifyCurrent()
        override fun onDisplayChanged(displayId: Int) = notifyCurrent()
    }

    fun start() {
        displayManager.registerDisplayListener(listener, null)
        notifyCurrent()
    }

    fun stop() {
        displayManager.unregisterDisplayListener(listener)
    }

    fun findExternalDisplay(): Display? =
        displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION).firstOrNull()

    private fun notifyCurrent() {
        onExternalDisplayChanged(findExternalDisplay())
    }
}

class ExternalDisplayPresentation(
    outerContext: Context,
    display: Display,
    private val labelText: String,
    private val bridgeHost: X11BridgeHost? = null,
    private val x11ConnectionFd: Int = -1
) : Presentation(outerContext, display) {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val container = FrameLayout(context).apply {
            setBackgroundColor(android.graphics.Color.BLACK)
        }
        if (bridgeHost != null && x11ConnectionFd >= 0) {
            val surfaceView = X11SurfaceView(context, bridgeHost)
            container.addView(
                surfaceView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
            surfaceView.connect(x11ConnectionFd)
            surfaceView.sendSurface()
        } else {
            val textView = TextView(context).apply {
                text = labelText
                setTextColor(android.graphics.Color.WHITE)
                textSize = 20f
                gravity = Gravity.CENTER
            }
            container.addView(
                textView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }
        setContentView(container)
    }
}
