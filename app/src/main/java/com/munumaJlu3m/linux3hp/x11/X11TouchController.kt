package com.munumaJlu3m.linux3hp.x11

import android.content.Context
import android.view.InputDevice
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewConfiguration
import com.munumaJlu3m.linux3hp.core.InputMode
import kotlin.math.abs
import kotlin.math.hypot

class X11TouchController(
    context: Context,
    private val view: X11SurfaceView,
    var inputMode: InputMode = InputMode.TOUCHPAD
) {
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val tapTimeout = 220L
    private val doubleTapTimeout = 260L

    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private var lastY = 0f
    private var downTime = 0L
    private var lastTapTime = 0L
    private var maxPointersSeen = 0
    private var movedBeyondSlop = false
    private var isDragHoldingLeft = false
    private var isPinching = false

    private var twoFingerLastX = 0f
    private var twoFingerLastY = 0f
    private var scrollAccumX = 0f
    private var scrollAccumY = 0f

    private val scaleDetector = ScaleGestureDetector(
        context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(detector: ScaleGestureDetector): Boolean {
                isPinching = true
                return true
            }

            override fun onScale(detector: ScaleGestureDetector): Boolean {
                val factor = detector.scaleFactor
                if (factor.isFinite() && factor > 0f) {
                    view.adjustRendererZoomByFactor(factor)
                }
                return true
            }

            override fun onScaleEnd(detector: ScaleGestureDetector) {
                view.clearPinchZoomFocus()
            }
        }
    )

    fun onGenericMotionEvent(event: MotionEvent): Boolean {
        val source = event.source
        if ((source and InputDevice.SOURCE_MOUSE) != InputDevice.SOURCE_MOUSE &&
            (source and InputDevice.SOURCE_TOUCHPAD) != InputDevice.SOURCE_TOUCHPAD
        ) {
            return false
        }
        val mapped = mapPoint(event.x, event.y)
        when (event.actionMasked) {
            MotionEvent.ACTION_HOVER_MOVE -> {
                view.sendMouseEvent(mapped[0], mapped[1], 0, false, false)
                return true
            }
            MotionEvent.ACTION_SCROLL -> {
                val vScroll = event.getAxisValue(MotionEvent.AXIS_VSCROLL)
                val hScroll = event.getAxisValue(MotionEvent.AXIS_HSCROLL)
                if (vScroll != 0f || hScroll != 0f) {
                    view.sendMouseWheelEvent(-hScroll * 60f, -vScroll * 60f)
                }
                return true
            }
            MotionEvent.ACTION_BUTTON_PRESS -> {
                val btn = mapMouseButton(event.actionButton)
                if (btn != 0) view.sendMouseEvent(mapped[0], mapped[1], btn, true, false)
                return true
            }
            MotionEvent.ACTION_BUTTON_RELEASE -> {
                val btn = mapMouseButton(event.actionButton)
                if (btn != 0) view.sendMouseEvent(mapped[0], mapped[1], btn, false, false)
                return true
            }
        }
        return false
    }

    fun onTouchEvent(event: MotionEvent): Boolean {
        if ((event.source and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE) {
            return handleDirectMouseTouch(event)
        }
        if (inputMode == InputMode.DIRECT_TOUCH) {
            return handleDirectTouch(event)
        }
        return handleTouchpad(event)
    }

    private fun handleDirectMouseTouch(event: MotionEvent): Boolean {
        val mapped = mapPoint(event.x, event.y)
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                view.sendMouseEvent(mapped[0], mapped[1], 0, false, false)
                view.sendMouseEvent(mapped[0], mapped[1], 1, true, false)
                true
            }
            MotionEvent.ACTION_MOVE -> {
                view.sendMouseEvent(mapped[0], mapped[1], 0, false, false)
                true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                view.sendMouseEvent(mapped[0], mapped[1], 0, false, false)
                view.sendMouseEvent(mapped[0], mapped[1], 1, false, false)
                true
            }
            else -> false
        }
    }

    private fun handleDirectTouch(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        if (event.pointerCount >= 2 && isPinching) {
            if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
                isPinching = false
            }
            return true
        }
        val idx = event.actionIndex
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val pt = mapPoint(event.getX(0), event.getY(0))
                view.sendMouseEvent(pt[0], pt[1], 0, false, false)
                view.sendMouseEvent(pt[0], pt[1], 1, true, false)
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                val pt = mapPoint(event.getX(idx), event.getY(idx))
                view.sendMouseEvent(pt[0], pt[1], 1, false, false)
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isPinching && event.pointerCount == 1) {
                    val pt = mapPoint(event.getX(0), event.getY(0))
                    view.sendMouseEvent(pt[0], pt[1], 0, false, false)
                }
            }
            MotionEvent.ACTION_UP -> {
                if (!isPinching) {
                    val pt = mapPoint(event.getX(0), event.getY(0))
                    view.sendMouseEvent(pt[0], pt[1], 0, false, false)
                    view.sendMouseEvent(pt[0], pt[1], 1, false, false)
                }
                isPinching = false
            }
            MotionEvent.ACTION_CANCEL -> {
                view.sendMouseEvent(0f, 0f, 1, false, true)
                isPinching = false
            }
        }
        return true
    }

    private fun handleTouchpad(event: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                activePointerId = event.getPointerId(0)
                downX = event.x
                downY = event.y
                lastX = event.x
                lastY = event.y
                downTime = event.eventTime
                maxPointersSeen = 1
                movedBeyondSlop = false
                isPinching = false
                scrollAccumX = 0f
                scrollAccumY = 0f
                if (downTime - lastTapTime <= doubleTapTimeout) {
                    isDragHoldingLeft = true
                    view.sendMouseEvent(0f, 0f, 1, true, true)
                }
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                maxPointersSeen = maxOf(maxPointersSeen, event.pointerCount)
                if (event.pointerCount == 2) {
                    twoFingerLastX = (event.getX(0) + event.getX(1)) * 0.5f
                    twoFingerLastY = (event.getY(0) + event.getY(1)) * 0.5f
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (event.pointerCount >= 2) {
                    val cx = (event.getX(0) + event.getX(1)) * 0.5f
                    val cy = (event.getY(0) + event.getY(1)) * 0.5f
                    val d0x = event.getX(0) - event.getX(1)
                    val d0y = event.getY(0) - event.getY(1)
                    val dx = cx - twoFingerLastX
                    val dy = cy - twoFingerLastY
                    if (hypot(dx, dy) > 1.5f && !scaleDetector.isInProgress) {
                        scrollAccumX += dx
                        scrollAccumY += dy
                        if (abs(scrollAccumX) >= 6f || abs(scrollAccumY) >= 6f) {
                            view.sendMouseWheelEvent(-scrollAccumX * 1.4f, -scrollAccumY * 1.4f)
                            scrollAccumX = 0f
                            scrollAccumY = 0f
                        }
                        movedBeyondSlop = true
                    }
                    twoFingerLastX = cx
                    twoFingerLastY = cy
                    if (hypot(d0x, d0y) > 0f && scaleDetector.isInProgress) {
                        movedBeyondSlop = true
                    }
                } else if (activePointerId != MotionEvent.INVALID_POINTER_ID) {
                    val index = event.findPointerIndex(activePointerId)
                    if (index >= 0) {
                        val x = event.getX(index)
                        val y = event.getY(index)
                        if (!movedBeyondSlop && hypot(x - downX, y - downY) > touchSlop) {
                            movedBeyondSlop = true
                        }
                        val dx = x - lastX
                        val dy = y - lastY
                        val speed = hypot(dx, dy)
                        val gain = if (speed > 18f) 1.55f else 1.15f
                        view.sendMouseEvent(dx * gain, dy * gain, 0, false, true)
                        lastX = x
                        lastY = y
                    }
                }
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.pointerCount == 2) {
                    val remaining = if (event.actionIndex == 0) 1 else 0
                    activePointerId = event.getPointerId(remaining)
                    lastX = event.getX(remaining)
                    lastY = event.getY(remaining)
                } else if (event.pointerCount > 2) {
                    val liftedId = event.getPointerId(event.actionIndex)
                    if (liftedId == activePointerId) {
                        val nextIdx = if (event.actionIndex == 0) 1 else 0
                        activePointerId = event.getPointerId(nextIdx)
                        lastX = event.getX(nextIdx)
                        lastY = event.getY(nextIdx)
                    }
                    if (event.pointerCount == 3) {
                        val p0 = if (event.actionIndex == 0) 1 else 0
                        val p1 = if (event.actionIndex <= 1) 2 else 1
                        twoFingerLastX = (event.getX(p0) + event.getX(p1)) * 0.5f
                        twoFingerLastY = (event.getY(p0) + event.getY(p1)) * 0.5f
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                if (isDragHoldingLeft) {
                    view.sendMouseEvent(0f, 0f, 1, false, true)
                    isDragHoldingLeft = false
                } else if (!movedBeyondSlop && event.eventTime - downTime <= tapTimeout) {
                    when (maxPointersSeen) {
                        1 -> {
                            view.sendMouseEvent(0f, 0f, 1, true, true)
                            view.sendMouseEvent(0f, 0f, 1, false, true)
                            lastTapTime = event.eventTime
                        }
                        2 -> {
                            view.sendMouseEvent(0f, 0f, 3, true, true)
                            view.sendMouseEvent(0f, 0f, 3, false, true)
                        }
                        3 -> {
                            view.sendMouseEvent(0f, 0f, 2, true, true)
                            view.sendMouseEvent(0f, 0f, 2, false, true)
                        }
                    }
                }
                activePointerId = MotionEvent.INVALID_POINTER_ID
                isPinching = false
            }
            MotionEvent.ACTION_CANCEL -> {
                if (isDragHoldingLeft) {
                    view.sendMouseEvent(0f, 0f, 1, false, true)
                    isDragHoldingLeft = false
                }
                activePointerId = MotionEvent.INVALID_POINTER_ID
                isPinching = false
            }
        }
        return true
    }

    private fun mapPoint(x: Float, y: Float): FloatArray {
        val pts = floatArrayOf(x, y)
        view.getInputMatrix().mapPoints(pts)
        val size = view.getScreenSize()
        pts[0] = pts[0].coerceIn(0f, (size.x - 1).coerceAtLeast(0).toFloat())
        pts[1] = pts[1].coerceIn(0f, (size.y - 1).coerceAtLeast(0).toFloat())
        return pts
    }

    private fun mapMouseButton(button: Int): Int {
        return when (button) {
            MotionEvent.BUTTON_PRIMARY -> 1
            MotionEvent.BUTTON_TERTIARY -> 2
            MotionEvent.BUTTON_SECONDARY -> 3
            else -> 0
        }
    }
}
