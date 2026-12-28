package com.munumaJlu3m.linux3hp.vnc

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.munumaJlu3m.linux3hp.R
import com.munumaJlu3m.linux3hp.core.InputMode
import com.munumaJlu3m.linux3hp.ui.theme.LocalMonoPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun VncSurfaceView(
    port: Int,
    inputMode: InputMode,
    onClientReady: (VncClient?) -> Unit,
    onFpsUpdate: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalMonoPalette.current
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var connected by remember(port) { mutableStateOf(false) }
    var frameTick by remember(port) { mutableIntStateOf(0) }
    var cursorX by remember(port) { mutableFloatStateOf(400f) }
    var cursorY by remember(port) { mutableFloatStateOf(300f) }

    val client = remember(port) {
        VncClient(
            port = port,
            onConnected = { w, h ->
                mainHandler.post {
                    connected = true
                    cursorX = w / 2f
                    cursorY = h / 2f
                }
            },
            onFrameUpdated = {
                mainHandler.post {
                    frameTick++
                }
            },
            onDisconnected = {
                mainHandler.post {
                    connected = false
                }
            }
        )
    }

    LaunchedEffect(connected, client) {
        while (connected && isActive) {
            onFpsUpdate(client.currentFps)
            delay(500L)
        }
        onFpsUpdate(0f)
    }

    DisposableEffect(client) {
        onClientReady(client)
        client.start()
        onDispose {
            client.stop()
            onClientReady(null)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        if (connected) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(client, inputMode) {
                        detectTapGestures(
                            onTap = { offset ->
                                val fw = client.width.coerceAtLeast(1)
                                val fh = client.height.coerceAtLeast(1)
                                if (inputMode == InputMode.DIRECT_TOUCH) {
                                    val scale = min(size.width.toFloat() / fw, size.height.toFloat() / fh)
                                    val dw = fw * scale
                                    val dh = fh * scale
                                    val ox = (size.width - dw) / 2f
                                    val oy = (size.height - dh) / 2f
                                    val tx = ((offset.x - ox) / scale).roundToInt()
                                    val ty = ((offset.y - oy) / scale).roundToInt()
                                    client.sendPointerMove(tx, ty)
                                }
                                client.sendPointerButton(1, true)
                                client.sendPointerButton(1, false)
                            },
                            onLongPress = { offset ->
                                val fw = client.width.coerceAtLeast(1)
                                val fh = client.height.coerceAtLeast(1)
                                if (inputMode == InputMode.DIRECT_TOUCH) {
                                    val scale = min(size.width.toFloat() / fw, size.height.toFloat() / fh)
                                    val dw = fw * scale
                                    val dh = fh * scale
                                    val ox = (size.width - dw) / 2f
                                    val oy = (size.height - dh) / 2f
                                    val tx = ((offset.x - ox) / scale).roundToInt()
                                    val ty = ((offset.y - oy) / scale).roundToInt()
                                    client.sendPointerMove(tx, ty)
                                }
                                client.sendPointerButton(4, true)
                                client.sendPointerButton(4, false)
                            }
                        )
                    }
                    .pointerInput(client, inputMode) {
                        detectDragGestures { change, dragAmount ->
                            change.consume()
                            val fw = client.width.coerceAtLeast(1)
                            val fh = client.height.coerceAtLeast(1)
                            if (inputMode == InputMode.TOUCHPAD) {
                                cursorX = (cursorX + dragAmount.x).coerceIn(0f, fw.toFloat())
                                cursorY = (cursorY + dragAmount.y).coerceIn(0f, fh.toFloat())
                                client.sendPointerMove(cursorX.roundToInt(), cursorY.roundToInt())
                            } else {
                                val scale = min(size.width.toFloat() / fw, size.height.toFloat() / fh)
                                val dw = fw * scale
                                val dh = fh * scale
                                val ox = (size.width - dw) / 2f
                                val oy = (size.height - dh) / 2f
                                val tx = ((change.position.x - ox) / scale).roundToInt()
                                val ty = ((change.position.y - oy) / scale).roundToInt()
                                client.sendPointerMove(tx, ty)
                            }
                        }
                    }
            ) {
                @Suppress("UNUSED_VARIABLE")
                val tick = frameTick
                synchronized(client.bitmapLock) {
                    val bmp = client.framebuffer ?: return@Canvas
                    if (bmp.isRecycled) return@Canvas
                    val scale = min(size.width / bmp.width.toFloat(), size.height / bmp.height.toFloat())
                    val dstW = (bmp.width * scale).roundToInt()
                    val dstH = (bmp.height * scale).roundToInt()
                    val dstX = ((size.width - dstW) / 2f).roundToInt()
                    val dstY = ((size.height - dstH) / 2f).roundToInt()
                    drawImage(
                        image = bmp.asImageBitmap(),
                        dstOffset = IntOffset(dstX, dstY),
                        dstSize = IntSize(dstW, dstH),
                        filterQuality = FilterQuality.Medium
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier.fillMaxSize(),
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
                        text = stringResource(R.string.vnc_connecting),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary
                    )
                }
            }
        }
    }
}
