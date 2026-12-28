package com.munumaJlu3m.linux3hp.x11

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.PointF
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.Region
import android.graphics.drawable.ColorDrawable
import android.opengl.GLES20
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.InputType
import android.view.Choreographer
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.WindowInsets
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.CursorAnchorInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.SurroundingText
import android.widget.FrameLayout
import androidx.annotation.Keep
import androidx.core.math.MathUtils
import dalvik.annotation.optimization.CriticalNative
import dalvik.annotation.optimization.FastNative
import java.nio.charset.StandardCharsets.UTF_8

@Keep
@SuppressLint("ViewConstructor", "WrongConstant")
class X11SurfaceView(
    context: Context,
    @JvmField val activity: X11BridgeHost
) : FrameLayout(context) {

    @Keep
    object CriticalNativeProbe {
        @CriticalNative
        @JvmStatic
        external fun probe(value: Long): Boolean
    }

    private class HoleSurfaceView(context: Context) : SurfaceView(context) {
        private val hole = Rect()
        private val location = IntArray(2)

        fun setHole(rect: Rect) {
            if (hole == rect) return
            hole.set(rect)
            invalidate()
        }

        private fun punchHole(canvas: Canvas) {
            if (hole.isEmpty) return
            canvas.save()
            canvas.clipRect(hole)
            canvas.drawColor(0, PorterDuff.Mode.CLEAR)
            canvas.restore()
        }

        override fun draw(canvas: Canvas) {
            punchHole(canvas)
        }

        override fun dispatchDraw(canvas: Canvas) {
            punchHole(canvas)
        }

        override fun gatherTransparentRegion(region: Region?): Boolean {
            if (region != null && !hole.isEmpty) {
                getLocationInWindow(location)
                region.op(
                    location[0] + hole.left,
                    location[1] + hole.top,
                    location[0] + hole.right,
                    location[1] + hole.bottom,
                    Region.Op.UNION
                )
            }
            return true
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
    private val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    private var nativeContext: Long = 0L
    private var lastClipboardTimestamp = System.currentTimeMillis()
    private var rendererZoom = 100f
    private var obscuredBottom = 0
    private var committedText = false

    private val targetDimensions = Point(1280, 720)
    private val availableRect = Rect()
    private val viewport = Rect()
    private val inputViewport = Rect()
    private val inputTransform = Matrix()
    private var inputSourceLeft = 0f
    private var inputSourceTop = 0f
    private var inputSourceWidth = 0f
    private var inputSourceHeight = 0f

    var touchController: X11TouchController? = null
    var onSpecialModifiersReset: (() -> Unit)? = null
    var activeModifiersProvider: (() -> Int)? = null

    private val pictureView = HoleSurfaceView(context)

    fun captureSurfaceView(): SurfaceView = pictureView
    private val cursorView = HoleSurfaceView(context)
    private val cursorState = IntArray(6)
    private var lastSentSurface: Surface? = null
    private var lastSentWidth = -1
    private var lastSentHeight = -1
    private var lastSentCursorSurface: Surface? = null
    private var pointerCaptureRequested = false
    private var lastCapturedButtonState = 0
    private var frameCounter = 0
    private var lastFpsWallMs = System.currentTimeMillis()
    @Volatile var currentFps: Float = 0f
        private set

    private val cursorPlacer = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            placeCursor()
            frameCounter++
            val now = System.currentTimeMillis()
            if (now - lastFpsWallMs >= 1000L) {
                currentFps = frameCounter * 1000f / (now - lastFpsWallMs).coerceAtLeast(1L)
                frameCounter = 0
                lastFpsWallMs = now
                activity.onFrameRendered?.invoke()
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun dispatchWindowIfChanged(surface: Surface?, width: Int, height: Int) {
        if (surface == lastSentSurface && width == lastSentWidth && height == lastSentHeight) return
        if (activity.dispatchWindowChanged(surface)) {
            lastSentSurface = surface
            lastSentWidth = width
            lastSentHeight = height
        }
    }

    private fun dispatchCursorIfChanged(surface: Surface?) {
        if (surface == lastSentCursorSurface) return
        if (activity.dispatchCursorWindowChanged(surface)) {
            lastSentCursorSurface = surface
        }
    }

    private val surfaceCallback = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) {}

        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            dispatchWindowIfChanged(holder.surface, width, height)
            updateViewport()
        }

        override fun surfaceDestroyed(holder: SurfaceHolder) {
            dispatchWindowIfChanged(null, -1, -1)
        }
    }

    private val cursorSurfaceCallback = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) {}

        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
            dispatchCursorIfChanged(holder.surface)
        }

        override fun surfaceDestroyed(holder: SurfaceHolder) {
            dispatchCursorIfChanged(null)
        }
    }

    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
        checkForClipboardChange()
    }

    private val inputConnection = object : BaseInputConnection(this, false) {
        private var currentComposingText: CharSequence? = null
        private var batchEditNesting = 0
        private var currentPos = 1
        private var requestedPos = -1
        private var resetCursorPosition = false

        override fun getEditable(): Editable? = null

        override fun beginBatchEdit(): Boolean {
            synchronized(this) {
                if (batchEditNesting >= 0) {
                    batchEditNesting++
                    if (batchEditNesting == 1) {
                        resetCursorPosition = false
                        requestedPos = -1
                    }
                    return true
                }
            }
            return false
        }

        override fun endBatchEdit(): Boolean {
            synchronized(this) {
                if (batchEditNesting > 0) {
                    batchEditNesting--
                    if (batchEditNesting == 0) {
                        sendCursorPosition()
                        requestedPos = -1
                    }
                    return batchEditNesting > 0
                }
            }
            return false
        }

        private fun sendCursorPosition() {
            if (resetCursorPosition) {
                imm.updateSelection(this@X11SurfaceView, -1, -1, -1, -1)
                currentPos = 1
            }
            imm.updateSelection(this@X11SurfaceView, currentPos, currentPos, -1, -1)
        }

        override fun getTextBeforeCursor(length: Int, flags: Int): CharSequence = " "
        override fun getTextAfterCursor(length: Int, flags: Int): CharSequence = " "
        override fun setComposingRegion(start: Int, end: Int): Boolean = true

        override fun getSurroundingText(beforeLength: Int, afterLength: Int, flags: Int): SurroundingText? {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                SurroundingText(if (beforeLength == 0 || afterLength == 0) " " else "  ", 1, 1, -1)
            } else {
                null
            }
        }

        private fun sendKey(code: Int) {
            this@X11SurfaceView.sendKeyEvent(0, code, true)
            this@X11SurfaceView.sendKeyEvent(0, code, false)
        }

        override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
            val safeBefore = beforeLength.coerceIn(0, 64)
            val safeAfter = afterLength.coerceIn(0, 64)
            if (requestedPos != -1 && requestedPos > currentPos && safeBefore > 0) {
                requestedPos -= safeBefore
                return true
            }
            repeat(safeBefore) { sendKey(KeyEvent.KEYCODE_DEL) }
            repeat(safeAfter) { sendKey(KeyEvent.KEYCODE_FORWARD_DEL) }
            currentPos -= safeBefore
            if (currentPos <= 1) resetCursorPosition = true
            return true
        }

        override fun deleteSurroundingTextInCodePoints(beforeLength: Int, afterLength: Int): Boolean =
            deleteSurroundingText(beforeLength, afterLength)

        private fun replaceText(newText: CharSequence?, reuse: Boolean): Boolean {
            val oldText = currentComposingText?.toString().orEmpty()
            val target = newText?.toString().orEmpty()
            if (oldText.isNotEmpty() && target.isNotEmpty() &&
                (oldText.startsWith(target) || target.startsWith(oldText))
            ) {
                repeat((oldText.length - target.length).coerceAtLeast(0)) {
                    sendKey(KeyEvent.KEYCODE_DEL)
                }
                if (target.length > oldText.length) {
                    sendTextEvent(target.substring(oldText.length).toByteArray(UTF_8))
                }
            } else {
                repeat(oldText.length) { sendKey(KeyEvent.KEYCODE_DEL) }
                if (target.isNotEmpty()) {
                    sendTextEvent(target.toByteArray(UTF_8))
                }
            }
            currentComposingText = if (reuse) newText else null
            onSpecialModifiersReset?.invoke()
            committedText = true
            return true
        }

        override fun setSelection(start: Int, end: Int): Boolean {
            if (batchEditNesting == 0) {
                if (start == end) {
                    if (start < 1) sendKey(KeyEvent.KEYCODE_DPAD_LEFT)
                    else if (start > 1) sendKey(KeyEvent.KEYCODE_DPAD_RIGHT)
                }
                imm.updateSelection(this@X11SurfaceView, -1, -1, -1, -1)
                imm.updateSelection(this@X11SurfaceView, 1, 1, -1, -1)
                currentPos = 1
            } else if (batchEditNesting > 0 && start == end && start > currentPos) {
                requestedPos = start
            }
            return true
        }

        override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean =
            replaceText(text, true)

        override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
            val len = text?.length ?: 0
            if (newCursorPosition > 0) {
                currentPos = (newCursorPosition - 1 + currentPos + len).coerceAtLeast(1)
            } else {
                resetCursorPosition = true
            }
            if (batchEditNesting == 0) sendCursorPosition()
            return replaceText(text, false)
        }

        override fun finishComposingText(): Boolean {
            currentComposingText = null
            return true
        }

        override fun sendKeyEvent(event: KeyEvent): Boolean =
            this@X11SurfaceView.dispatchKeyEvent(event)

        override fun requestCursorUpdates(cursorUpdateMode: Int): Boolean {
            imm.updateCursorAnchorInfo(
                this@X11SurfaceView,
                CursorAnchorInfo.Builder()
                    .setComposingText(-1, null)
                    .setSelectionRange(currentPos, currentPos)
                    .build()
            )
            return true
        }
    }

    init {
        pictureView.holder.addCallback(surfaceCallback)
        cursorView.holder.addCallback(cursorSurfaceCallback)
        cursorView.holder.setFormat(PixelFormat.TRANSLUCENT)
        cursorView.setZOrderMediaOverlay(true)
        addView(pictureView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(cursorView, LayoutParams(32, 32))
        nativeContext = nativeInit()
        setFiltering(nativeContext, GLES20.GL_LINEAR)
        setFollowCursorPan(nativeContext, true)
        setClipboardSyncEnabled(nativeContext, activity.clipboardSyncEnabled, activity.clipboardSyncEnabled)
        isFocusable = true
        isFocusableInTouchMode = true
        background = object : ColorDrawable(Color.TRANSPARENT) {
            override fun isStateful(): Boolean = true
            override fun hasFocusStateSpecified(): Boolean = true
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        Choreographer.getInstance().postFrameCallback(cursorPlacer)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        Choreographer.getInstance().removeFrameCallback(cursorPlacer)
        runCatching { clipboard.removePrimaryClipChangedListener(clipboardListener) }
        dispatchWindowIfChanged(null, -1, -1)
        dispatchCursorIfChanged(null)
        if (nativeContext != 0L) {
            nativeDestroy(nativeContext)
            nativeContext = 0L
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        updateViewport()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val controller = touchController
        if (controller != null) {
            return controller.onTouchEvent(event)
        }
        return super.onTouchEvent(event)
    }

    override fun onGenericMotionEvent(event: MotionEvent): Boolean {
        val controller = touchController
        if (controller != null && controller.onGenericMotionEvent(event)) {
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    override fun onCapturedPointerEvent(event: MotionEvent): Boolean {
        val dx = event.x
        val dy = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_HOVER_MOVE -> {
                sendMouseEvent(dx, dy, 0, false, true)
            }
            MotionEvent.ACTION_BUTTON_PRESS, MotionEvent.ACTION_DOWN -> {
                val changed = event.buttonState and lastCapturedButtonState.inv()
                lastCapturedButtonState = event.buttonState
                if (changed and MotionEvent.BUTTON_PRIMARY != 0) sendMouseEvent(0f, 0f, 1, true, true)
                if (changed and MotionEvent.BUTTON_TERTIARY != 0) sendMouseEvent(0f, 0f, 2, true, true)
                if (changed and MotionEvent.BUTTON_SECONDARY != 0) sendMouseEvent(0f, 0f, 3, true, true)
            }
            MotionEvent.ACTION_BUTTON_RELEASE, MotionEvent.ACTION_UP -> {
                val released = lastCapturedButtonState and event.buttonState.inv()
                lastCapturedButtonState = event.buttonState
                if (released and MotionEvent.BUTTON_PRIMARY != 0) sendMouseEvent(0f, 0f, 1, false, true)
                if (released and MotionEvent.BUTTON_TERTIARY != 0) sendMouseEvent(0f, 0f, 2, false, true)
                if (released and MotionEvent.BUTTON_SECONDARY != 0) sendMouseEvent(0f, 0f, 3, false, true)
            }
            MotionEvent.ACTION_SCROLL -> {
                val v = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
                val h = event.getAxisValue(MotionEvent.AXIS_HSCROLL)
                sendMouseWheelEvent(h * 20f, -v * 20f)
            }
        }
        return true
    }

    fun setPointerCaptureActive(active: Boolean) {
        pointerCaptureRequested = active
        if (active) {
            requestFocus()
            requestPointerCapture()
        } else {
            releasePointerCapture()
        }
    }

    fun isPointerCaptureActive(): Boolean = pointerCaptureRequested && hasPointerCapture()

    override fun dispatchKeyEventPreIme(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) return false
        val isDown = event.action == KeyEvent.ACTION_DOWN
        if (event.action == KeyEvent.ACTION_DOWN || event.action == KeyEvent.ACTION_UP) {
            if (event.unicodeChar != 0 && !event.isCtrlPressed && !event.isAltPressed) {
                if (isDown) {
                    val str = String(Character.toChars(event.unicodeChar))
                    sendTextEvent(str.toByteArray(UTF_8))
                }
                return true
            }
            sendKeyEvent(event.scanCode, event.keyCode, isDown)
            return true
        }
        return super.dispatchKeyEventPreIme(event)
    }

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
            InputType.TYPE_TEXT_VARIATION_NORMAL
        outAttrs.actionLabel = "↵"
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN
        return inputConnection
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) {
            requestFocus()
        }
        if (activity.clipboardSyncEnabled && hasWindowFocus) {
            clipboard.addPrimaryClipChangedListener(clipboardListener)
            checkForClipboardChange()
        } else {
            clipboard.removePrimaryClipChangedListener(clipboardListener)
        }
    }

    fun sendSurface() {
        val surface = pictureView.holder.surface
        val cursorSurface = cursorView.holder.surface
        val validSurface = if (surface != null && surface.isValid) surface else null
        dispatchWindowIfChanged(validSurface, pictureView.width, pictureView.height)
        dispatchCursorIfChanged(if (cursorSurface != null && cursorSurface.isValid) cursorSurface else null)
        updateViewport()
    }

    fun setKeyboardVisible(visible: Boolean) {
        if (visible) {
            requestFocus()
            imm.showSoftInput(this, 0)
        } else {
            imm.hideSoftInputFromWindow(windowToken, 0)
        }
    }

    fun toggleKeyboardVisible() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val insets = rootWindowInsets
            setKeyboardVisible(insets == null || !insets.isVisible(WindowInsets.Type.ime()))
        } else {
            setKeyboardVisible(true)
        }
    }

    fun setObscuredBottom(height: Int) {
        if (obscuredBottom == height) return
        obscuredBottom = height
        updateViewport()
    }

    fun updateScalePercent(percent: Int) {
        activity.displayScalePercent = percent
        updateViewport()
    }

    fun connect(fd: Int) {
        if (nativeContext != 0L) connect(nativeContext, fd)
    }

    fun isConnected(): Boolean = nativeContext != 0L && connected(nativeContext)

    fun adjustRendererZoomByFactor(factor: Float): Int {
        rendererZoom = MathUtils.clamp(rendererZoom * factor, 100f, 400f)
        if (nativeContext != 0L) setRendererZoom(nativeContext, Math.round(rendererZoom))
        return Math.round(rendererZoom)
    }

    fun resetRendererZoom() {
        rendererZoom = 100f
        if (nativeContext != 0L) setRendererZoom(nativeContext, 100)
    }

    fun setPinchZoomFocus(sourceX: Float, sourceY: Float, fracX: Float, fracY: Float) {
        if (nativeContext != 0L) setZoomAnchor(nativeContext, sourceX, sourceY, fracX, fracY)
    }

    fun clearPinchZoomFocus() {
        if (nativeContext != 0L) clearZoomAnchor(nativeContext)
    }

    fun getScreenSize(): Point = Point(targetDimensions)

    fun getInputViewport(): Rect = Rect(inputViewport)

    fun getInputMatrix(): Matrix = Matrix(inputTransform)

    fun sendMouseEvent(x: Float, y: Float, whichButton: Int, buttonDown: Boolean, relative: Boolean) {
        if (nativeContext != 0L) sendMouseEvent(nativeContext, x, y, whichButton, buttonDown, relative)
    }

    fun sendMouseWheelEvent(deltaX: Float, deltaY: Float) {
        sendMouseEvent(deltaX, deltaY, 4, false, true)
    }

    fun sendTouchEvent(action: Int, id: Int, x: Int, y: Int) {
        if (nativeContext != 0L) sendTouchEvent(nativeContext, action, id, x, y)
    }

    fun sendKeyEvent(scanCode: Int, keyCode: Int, keyDown: Boolean): Boolean {
        if (nativeContext == 0L) return false
        return sendKeyEvent(nativeContext, scanCode, keyCode, keyDown)
    }

    fun sendTextEvent(text: ByteArray) {
        if (nativeContext != 0L) sendTextEvent(nativeContext, text)
    }

    @Keep
    fun resetIme() {
        if (!committedText || !isAttachedToWindow) return
        postDelayed({
            if (!isAttachedToWindow) return@postDelayed
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                imm.invalidateInput(this)
            } else {
                imm.restartInput(this)
            }
        }, 10L)
    }

    @Keep
    fun setRendererViewport(
        viewportLeft: Int,
        viewportTop: Int,
        viewportWidth: Int,
        viewportHeight: Int,
        sourceLeft: Float,
        sourceTop: Float,
        sourceWidth: Float,
        sourceHeight: Float
    ) {
        mainHandler.post {
            inputViewport.set(
                viewportLeft,
                viewportTop,
                viewportLeft + viewportWidth,
                viewportTop + viewportHeight
            )
            inputSourceLeft = sourceLeft
            inputSourceTop = sourceTop
            inputSourceWidth = sourceWidth
            inputSourceHeight = sourceHeight
            updateInputTransform()
        }
    }

    @Keep
    fun setClipboardText(text: String) {
        mainHandler.post {
            runCatching {
                clipboard.setPrimaryClip(ClipData.newPlainText("3hpLinux", text))
                lastClipboardTimestamp = System.currentTimeMillis() + 150L
            }
        }
    }

    @Keep
    fun requestClipboard() {
        val desc = if (activity.clipboardSyncEnabled) clipboard.primaryClipDescription else null
        val isText = desc != null && (
            desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) ||
                desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML)
            )
        val clip = if (isText) clipboard.text else null
        val text = clip?.toString().orEmpty()
        if (nativeContext != 0L) sendClipboardEvent(nativeContext, text.toByteArray(UTF_8))
    }

    @Keep
    fun onSyncReply(serial: Int) {}

    private fun checkForClipboardChange() {
        val desc = clipboard.primaryClipDescription ?: return
        val ts = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) desc.timestamp else lastClipboardTimestamp + 1
        if (activity.clipboardSyncEnabled &&
            lastClipboardTimestamp < ts &&
            desc.mimeTypeCount == 1 &&
            (desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) ||
                desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML))
        ) {
            lastClipboardTimestamp = ts
            if (nativeContext != 0L) sendClipboardAnnounce(nativeContext)
        }
    }

    private fun placeCursor() {
        if (nativeContext == 0L || inputSourceWidth <= 0f || inputSourceHeight <= 0f ||
            !getCursorState(nativeContext, cursorState)
        ) {
            return
        }
        val scaleX = inputViewport.width() / inputSourceWidth
        val scaleY = inputViewport.height() / inputSourceHeight
        val w = maxOf(32, (Math.round(cursorState[4] * scaleX) + 31) / 32 * 32)
        val h = maxOf(32, (Math.round(cursorState[5] * scaleY) + 31) / 32 * 32)
        val params = cursorView.layoutParams
        if (params.width != w || params.height != h) {
            params.width = w
            params.height = h
            cursorView.layoutParams = params
        }
        cursorView.translationX = Math.round(
            inputViewport.left + (cursorState[0] - cursorState[2] - inputSourceLeft) * scaleX
        ).toFloat()
        cursorView.translationY = Math.round(
            inputViewport.top + (cursorState[1] - cursorState[3] - inputSourceTop) * scaleY
        ).toFloat()
    }

    private fun updateInputTransform() {
        pictureView.setHole(inputViewport)
        inputTransform.reset()
        if (inputViewport.width() > 0 && inputViewport.height() > 0) {
            inputTransform.postTranslate(-inputViewport.left.toFloat(), -inputViewport.top.toFloat())
            inputTransform.postScale(
                inputSourceWidth / inputViewport.width().toFloat(),
                inputSourceHeight / inputViewport.height().toFloat()
            )
            inputTransform.postTranslate(inputSourceLeft, inputSourceTop)
        }
    }

    private fun updateViewport() {
        if (nativeContext == 0L) return
        val surfaceW = measuredWidth
        val surfaceH = measuredHeight
        if (surfaceW <= 0 || surfaceH <= 0) return

        availableRect.set(0, 0, surfaceW, surfaceH)
        val scale = activity.displayScalePercent.coerceIn(50, 200)
        val rawW = (surfaceW * 100 / scale).coerceAtLeast(320)
        val rawH = (surfaceH * 100 / scale).coerceAtLeast(240)
        val roundedW = maxOf(8, rawW - rawW % 8)
        targetDimensions.set(if (roundedW == 1360 && rawH == 768) 1366 else roundedW, rawH)

        var drawW = surfaceW
        var drawH = surfaceH
        if (targetDimensions.x > 0 && targetDimensions.y > 0) {
            if (drawW.toLong() * targetDimensions.y > drawH.toLong() * targetDimensions.x) {
                drawW = (drawH.toLong() * targetDimensions.x / targetDimensions.y).toInt()
            } else {
                drawH = (drawW.toLong() * targetDimensions.y / targetDimensions.x).toInt()
            }
        }

        val visibleH = (surfaceH - obscuredBottom).coerceAtLeast(0)
        val left = (surfaceW - drawW) / 2
        val top = ((visibleH - drawH) / 2).coerceAtLeast(0)
        viewport.set(left, top, left + drawW, top + drawH)
        val hiddenBottom = (viewport.bottom - visibleH).coerceAtLeast(0)

        if ((rendererZoom == 100f && hiddenBottom == 0) || inputSourceWidth == 0f || inputSourceHeight == 0f) {
            inputViewport.set(viewport)
            inputSourceLeft = 0f
            inputSourceTop = 0f
            inputSourceWidth = targetDimensions.x.toFloat()
            inputSourceHeight = targetDimensions.y.toFloat()
        }

        setViewport(
            nativeContext,
            viewport.left,
            viewport.top,
            viewport.width(),
            viewport.height(),
            targetDimensions.x,
            targetDimensions.y,
            hiddenBottom
        )
        updateInputTransform()
        val rate = display?.refreshRate?.toInt() ?: 60
        sendWindowChange(nativeContext, targetDimensions.x, targetDimensions.y, rate, "builtin")
    }

    @FastNative
    private external fun nativeInit(): Long

    @FastNative
    private external fun nativeDestroy(ptr: Long)

    @FastNative
    private external fun setFiltering(ptr: Long, filtering: Int)

    @FastNative
    private external fun setClipboardSyncEnabled(ptr: Long, enabled: Boolean, ignored: Boolean)

    @FastNative
    private external fun sendClipboardAnnounce(ptr: Long)

    @FastNative
    private external fun sendClipboardEvent(ptr: Long, text: ByteArray)

    @FastNative
    private external fun sendWindowChange(ptr: Long, width: Int, height: Int, framerate: Int, name: String)

    @FastNative
    private external fun setViewport(
        ptr: Long,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
        expectedWidth: Int,
        expectedHeight: Int,
        hiddenBottom: Int
    )

    @FastNative
    private external fun setRendererZoom(ptr: Long, percent: Int)

    @FastNative
    private external fun setZoomAnchor(ptr: Long, sourceX: Float, sourceY: Float, fracX: Float, fracY: Float)

    @FastNative
    private external fun clearZoomAnchor(ptr: Long)

    @FastNative
    private external fun setFollowCursorPan(ptr: Long, enabled: Boolean)

    @FastNative
    private external fun getCursorPosition(ptr: Long): Long

    @FastNative
    private external fun getCursorState(ptr: Long, state: IntArray): Boolean

    @FastNative
    private external fun sendSync(ptr: Long, serial: Int)

    @FastNative
    private external fun sendMouseEvent(
        ptr: Long,
        x: Float,
        y: Float,
        whichButton: Int,
        buttonDown: Boolean,
        relative: Boolean
    )

    @FastNative
    private external fun sendTouchEvent(ptr: Long, action: Int, id: Int, x: Int, y: Int)

    @FastNative
    private external fun sendStylusEvent(
        ptr: Long,
        x: Float,
        y: Float,
        pressure: Int,
        tiltX: Int,
        tiltY: Int,
        orientation: Int,
        buttons: Int,
        eraser: Boolean,
        mouseMode: Boolean
    )

    @FastNative
    private external fun requestStylusEnabled(ptr: Long, enabled: Boolean)

    @FastNative
    private external fun sendLockKeysState(ptr: Long, state: Int)

    @FastNative
    private external fun sendKeyEvent(ptr: Long, scanCode: Int, keyCode: Int, keyDown: Boolean): Boolean

    @FastNative
    private external fun sendTextEvent(ptr: Long, text: ByteArray)

    companion object {
        init {
            System.loadLibrary("Xlorie")
        }

        @FastNative
        @JvmStatic
        private external fun connect(ptr: Long, fd: Int)

        @CriticalNative
        @JvmStatic
        private external fun connected(ptr: Long): Boolean

        @FastNative
        @JvmStatic
        private external fun startLogcat(ptr: Long, fd: Int)

        @CriticalNative
        @JvmStatic
        private external fun requestConnection(ptr: Long): Boolean

        @CriticalNative
        @JvmStatic
        external fun getLastInputTimestamp(): Long

        @CriticalNative
        @JvmStatic
        external fun markUserActivity()
    }
}
