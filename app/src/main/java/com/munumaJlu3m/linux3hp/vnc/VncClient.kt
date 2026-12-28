package com.munumaJlu3m.linux3hp.vnc

import android.graphics.Bitmap
import android.view.KeyEvent
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class VncClient(
    private val host: String = "127.0.0.1",
    private val port: Int,
    private val onConnected: (width: Int, height: Int) -> Unit,
    private val onFrameUpdated: () -> Unit,
    private val onDisconnected: (String?) -> Unit
) {
    private val running = AtomicBoolean(false)
    private val sendQueue = LinkedBlockingQueue<ByteArray>()
    private var socket: Socket? = null
    private var workerThread: Thread? = null
    private var writerThread: Thread? = null

    val bitmapLock = Any()

    @Volatile
    var framebuffer: Bitmap? = null
        private set

    @Volatile
    var width: Int = 0
        private set

    @Volatile
    var height: Int = 0
        private set

    @Volatile
    var isConnected: Boolean = false
        private set

    private val frameCounter = AtomicInteger(0)

    @Volatile
    var currentFps: Float = 0f
        private set

    private var lastFpsTimestamp = System.currentTimeMillis()
    private val pointerLock = Any()
    private var buttonMask = 0
    private var cursorX = 0
    private var cursorY = 0

    fun start() {
        if (running.getAndSet(true)) return
        workerThread = Thread {
            connectLoop()
        }.apply {
            isDaemon = true
            name = "3hp-vnc-reader"
            start()
        }
    }

    fun stop() {
        running.set(false)
        isConnected = false
        runCatching { socket?.close() }
        socket = null
        workerThread?.interrupt()
        writerThread?.interrupt()
        sendQueue.clear()
    }

    fun sendPointerMove(x: Int, y: Int) {
        synchronized(pointerLock) {
            cursorX = x.coerceIn(0, (width - 1).coerceAtLeast(0))
            cursorY = y.coerceIn(0, (height - 1).coerceAtLeast(0))
            enqueuePointerLocked()
        }
    }

    fun movePointerRelative(dx: Int, dy: Int) {
        synchronized(pointerLock) {
            cursorX = (cursorX + dx).coerceIn(0, (width - 1).coerceAtLeast(0))
            cursorY = (cursorY + dy).coerceIn(0, (height - 1).coerceAtLeast(0))
            enqueuePointerLocked()
        }
    }

    fun sendPointerButton(buttonBit: Int, down: Boolean) {
        synchronized(pointerLock) {
            buttonMask = if (down) buttonMask or buttonBit else buttonMask and buttonBit.inv()
            enqueuePointerLocked()
        }
    }

    fun sendWheel(up: Boolean) {
        val bit = if (up) 8 else 16
        sendPointerButton(bit, true)
        sendPointerButton(bit, false)
    }

    fun sendKey(keysym: Int, down: Boolean) {
        if (!isConnected) return
        val pkt = ByteArray(8)
        pkt[0] = 4
        pkt[1] = if (down) 1 else 0
        pkt[4] = ((keysym ushr 24) and 0xFF).toByte()
        pkt[5] = ((keysym ushr 16) and 0xFF).toByte()
        pkt[6] = ((keysym ushr 8) and 0xFF).toByte()
        pkt[7] = (keysym and 0xFF).toByte()
        sendQueue.offer(pkt)
    }

    fun sendAndroidKey(keyCode: Int, unicodeChar: Int, down: Boolean) {
        val sym = androidKeyToKeysym(keyCode, unicodeChar)
        if (sym != 0) sendKey(sym, down)
    }

    fun sendText(text: String) {
        for (ch in text) {
            val sym = unicodeToKeysym(ch.code)
            if (sym != 0) {
                sendKey(sym, true)
                sendKey(sym, false)
            }
        }
    }

    private fun enqueuePointerLocked() {
        if (!isConnected) return
        val pkt = ByteArray(6)
        pkt[0] = 5
        pkt[1] = (buttonMask and 0xFF).toByte()
        pkt[2] = ((cursorX ushr 8) and 0xFF).toByte()
        pkt[3] = (cursorX and 0xFF).toByte()
        pkt[4] = ((cursorY ushr 8) and 0xFF).toByte()
        pkt[5] = (cursorY and 0xFF).toByte()
        sendQueue.offer(pkt)
    }

    private fun enqueueFramebufferUpdateRequest(incremental: Boolean) {
        val pkt = ByteArray(10)
        pkt[0] = 3
        pkt[1] = if (incremental) 1 else 0
        pkt[2] = 0
        pkt[3] = 0
        pkt[4] = 0
        pkt[5] = 0
        pkt[6] = ((width ushr 8) and 0xFF).toByte()
        pkt[7] = (width and 0xFF).toByte()
        pkt[8] = ((height ushr 8) and 0xFF).toByte()
        pkt[9] = (height and 0xFF).toByte()
        sendQueue.offer(pkt)
    }

    private fun connectLoop() {
        var lastErr: String? = null
        var attempt = 0
        while (running.get() && attempt < 40) {
            try {
                val s = Socket()
                s.connect(InetSocketAddress(host, port), 1500)
                s.tcpNoDelay = true
                socket = s
                runSession(s)
                break
            } catch (t: Throwable) {
                lastErr = t.message
                runCatching { socket?.close() }
                socket = null
                attempt++
                if (running.get()) {
                    runCatching { Thread.sleep(350L) }
                }
            }
        }
        isConnected = false
        onDisconnected(lastErr)
    }

    private fun runSession(s: Socket) {
        val input = DataInputStream(BufferedInputStream(s.getInputStream(), 65_536))
        val output = DataOutputStream(BufferedOutputStream(s.getOutputStream(), 16_384))

        val versionBytes = ByteArray(12)
        input.readFully(versionBytes)
        output.write("RFB 003.008\n".toByteArray(Charsets.US_ASCII))
        output.flush()

        val secCount = input.readUnsignedByte()
        if (secCount == 0) {
            val len = input.readInt()
            val reason = ByteArray(len.coerceAtMost(1024))
            input.readFully(reason)
            throw IllegalStateException(String(reason))
        }
        val secTypes = ByteArray(secCount)
        input.readFully(secTypes)
        if (secTypes.none { it.toInt() == 1 }) {
            throw IllegalStateException("VNC auth type unsupported")
        }
        output.writeByte(1)
        output.flush()

        val secResult = input.readInt()
        if (secResult != 0) {
            throw IllegalStateException("VNC security handshake failed")
        }

        output.writeByte(1)
        output.flush()

        val fbW = input.readUnsignedShort()
        val fbH = input.readUnsignedShort()
        val pixelFmt = ByteArray(16)
        input.readFully(pixelFmt)
        val nameLen = input.readInt()
        if (nameLen > 0) {
            skipFully(input, nameLen)
        }

        reallocateFramebuffer(fbW, fbH)

        output.write(buildSetPixelFormat())
        output.write(buildSetEncodings())
        output.flush()

        isConnected = true
        onConnected(width, height)

        writerThread = Thread {
            while (running.get() && isConnected) {
                val pkt = runCatching { sendQueue.take() }.getOrNull() ?: break
                runCatching {
                    output.write(pkt)
                    output.flush()
                }.onFailure {
                    running.set(false)
                }
            }
        }.apply {
            isDaemon = true
            name = "3hp-vnc-writer"
            start()
        }

        enqueueFramebufferUpdateRequest(incremental = false)

        var pixelRow = IntArray(width.coerceAtLeast(1))
        var rawBuf = ByteArray((width * 4).coerceAtLeast(4))

        while (running.get()) {
            val msgType = input.readUnsignedByte()
            when (msgType) {
                0 -> {
                    input.readUnsignedByte()
                    val numRects = input.readUnsignedShort()
                    for (i in 0 until numRects) {
                        val rx = input.readUnsignedShort()
                        val ry = input.readUnsignedShort()
                        val rw = input.readUnsignedShort()
                        val rh = input.readUnsignedShort()
                        val encoding = input.readInt()
                        when (encoding) {
                            ENCODING_DESKTOP_SIZE -> {
                                reallocateFramebuffer(rw, rh)
                                pixelRow = IntArray(width.coerceAtLeast(1))
                                rawBuf = ByteArray((width * 4).coerceAtLeast(4))
                                onConnected(width, height)
                            }
                            ENCODING_RAW -> {
                                if (pixelRow.size < rw) pixelRow = IntArray(rw)
                                if (rawBuf.size < rw * 4) rawBuf = ByteArray(rw * 4)
                                synchronized(bitmapLock) {
                                    val bmp = framebuffer
                                    for (row in 0 until rh) {
                                        input.readFully(rawBuf, 0, rw * 4)
                                        val py = ry + row
                                        if (bmp != null && py in 0 until height) {
                                            for (col in 0 until rw) {
                                                val base = col * 4
                                                val b = rawBuf[base].toInt() and 0xFF
                                                val g = rawBuf[base + 1].toInt() and 0xFF
                                                val r = rawBuf[base + 2].toInt() and 0xFF
                                                pixelRow[col] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                                            }
                                            val drawW = rw.coerceAtMost(width - rx)
                                            if (rx >= 0 && drawW > 0) {
                                                bmp.setPixels(pixelRow, 0, rw, rx, py, drawW, 1)
                                            }
                                        }
                                    }
                                }
                            }
                            ENCODING_COPY_RECT -> {
                                val srcX = input.readUnsignedShort()
                                val srcY = input.readUnsignedShort()
                                synchronized(bitmapLock) {
                                    val bmp = framebuffer
                                    if (bmp != null) {
                                        val safeW = rw.coerceAtMost(width - srcX).coerceAtMost(width - rx)
                                        val safeH = rh.coerceAtMost(height - srcY).coerceAtMost(height - ry)
                                        if (srcX >= 0 && srcY >= 0 && rx >= 0 && ry >= 0 && safeW > 0 && safeH > 0) {
                                            val temp = IntArray(safeW * safeH)
                                            bmp.getPixels(temp, 0, safeW, srcX, srcY, safeW, safeH)
                                            bmp.setPixels(temp, 0, safeW, rx, ry, safeW, safeH)
                                        }
                                    }
                                }
                            }
                            else -> throw IllegalStateException("Unsupported VNC encoding: $encoding")
                        }
                    }
                    val count = frameCounter.incrementAndGet()
                    val now = System.currentTimeMillis()
                    if (now - lastFpsTimestamp >= 1000L) {
                        currentFps = count * 1000f / (now - lastFpsTimestamp).coerceAtLeast(1L)
                        frameCounter.set(0)
                        lastFpsTimestamp = now
                    }
                    onFrameUpdated()
                    enqueueFramebufferUpdateRequest(incremental = true)
                }
                1 -> {
                    input.readUnsignedByte()
                    input.readUnsignedShort()
                    val numColors = input.readUnsignedShort()
                    skipFully(input, numColors * 6)
                }
                2 -> Unit
                3 -> {
                    skipFully(input, 3)
                    val len = input.readInt()
                    skipFully(input, len)
                }
            }
        }
    }

    private fun reallocateFramebuffer(newW: Int, newH: Int) {
        val safeW = newW.coerceIn(1, 4096)
        val safeH = newH.coerceIn(1, 4096)
        synchronized(bitmapLock) {
            width = safeW
            height = safeH
            framebuffer = Bitmap.createBitmap(safeW, safeH, Bitmap.Config.ARGB_8888)
        }
    }

    private fun skipFully(input: DataInputStream, bytes: Int) {
        var rem = bytes
        val buf = ByteArray(1024)
        while (rem > 0) {
            val chunk = rem.coerceAtMost(buf.size)
            input.readFully(buf, 0, chunk)
            rem -= chunk
        }
    }

    private fun buildSetPixelFormat(): ByteArray = byteArrayOf(
        0, 0, 0, 0,
        32, 24, 0, 1,
        0, 0xFF.toByte(),
        0, 0xFF.toByte(),
        0, 0xFF.toByte(),
        16, 8, 0,
        0, 0, 0
    )

    private fun buildSetEncodings(): ByteArray {
        val encodings = intArrayOf(ENCODING_COPY_RECT, ENCODING_RAW, ENCODING_DESKTOP_SIZE)
        val out = ByteArray(4 + encodings.size * 4)
        out[0] = 2
        out[2] = ((encodings.size ushr 8) and 0xFF).toByte()
        out[3] = (encodings.size and 0xFF).toByte()
        encodings.forEachIndexed { idx, enc ->
            val off = 4 + idx * 4
            out[off] = ((enc ushr 24) and 0xFF).toByte()
            out[off + 1] = ((enc ushr 16) and 0xFF).toByte()
            out[off + 2] = ((enc ushr 8) and 0xFF).toByte()
            out[off + 3] = (enc and 0xFF).toByte()
        }
        return out
    }

    companion object {
        private const val ENCODING_RAW = 0
        private const val ENCODING_COPY_RECT = 1
        private const val ENCODING_DESKTOP_SIZE = -223

        fun unicodeToKeysym(code: Int): Int = when (code) {
            in 0x20..0x7E -> code
            '\n'.code -> 0xFF0D
            '\t'.code -> 0xFF09
            else -> if (code > 0xFF) 0x01000000 or code else code
        }

        fun androidKeyToKeysym(keyCode: Int, unicodeChar: Int): Int = when (keyCode) {
            KeyEvent.KEYCODE_ENTER -> 0xFF0D
            KeyEvent.KEYCODE_DEL -> 0xFF08
            KeyEvent.KEYCODE_FORWARD_DEL -> 0xFFFF
            KeyEvent.KEYCODE_TAB -> 0xFF09
            KeyEvent.KEYCODE_ESCAPE -> 0xFF1B
            KeyEvent.KEYCODE_DPAD_LEFT -> 0xFF51
            KeyEvent.KEYCODE_DPAD_UP -> 0xFF52
            KeyEvent.KEYCODE_DPAD_RIGHT -> 0xFF53
            KeyEvent.KEYCODE_DPAD_DOWN -> 0xFF54
            KeyEvent.KEYCODE_MOVE_HOME -> 0xFF50
            KeyEvent.KEYCODE_MOVE_END -> 0xFF57
            KeyEvent.KEYCODE_PAGE_UP -> 0xFF55
            KeyEvent.KEYCODE_PAGE_DOWN -> 0xFF56
            KeyEvent.KEYCODE_CTRL_LEFT -> 0xFFE3
            KeyEvent.KEYCODE_CTRL_RIGHT -> 0xFFE4
            KeyEvent.KEYCODE_SHIFT_LEFT -> 0xFFE1
            KeyEvent.KEYCODE_SHIFT_RIGHT -> 0xFFE2
            KeyEvent.KEYCODE_ALT_LEFT -> 0xFFE9
            KeyEvent.KEYCODE_ALT_RIGHT -> 0xFFEA
            KeyEvent.KEYCODE_META_LEFT -> 0xFFEB
            KeyEvent.KEYCODE_F1 -> 0xFFBE
            KeyEvent.KEYCODE_F2 -> 0xFFBF
            KeyEvent.KEYCODE_F3 -> 0xFFC0
            KeyEvent.KEYCODE_F4 -> 0xFFC1
            KeyEvent.KEYCODE_F5 -> 0xFFC2
            KeyEvent.KEYCODE_F6 -> 0xFFC3
            KeyEvent.KEYCODE_F7 -> 0xFFC4
            KeyEvent.KEYCODE_F8 -> 0xFFC5
            KeyEvent.KEYCODE_F9 -> 0xFFC6
            KeyEvent.KEYCODE_F10 -> 0xFFC7
            KeyEvent.KEYCODE_F11 -> 0xFFC8
            KeyEvent.KEYCODE_F12 -> 0xFFC9
            else -> if (unicodeChar != 0) unicodeToKeysym(unicodeChar) else 0
        }
    }
}
