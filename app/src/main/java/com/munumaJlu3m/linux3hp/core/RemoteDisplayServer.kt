package com.munumaJlu3m.linux3hp.core

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class RemoteInputEvent(
    val type: String,
    val normX: Float = 0f,
    val normY: Float = 0f,
    val button: Int = 1,
    val wheelUp: Boolean = true,
    val keyCode: Int = 0,
    val key: String = "",
    val text: String = "",
    val down: Boolean = true,
    val ctrl: Boolean = false,
    val alt: Boolean = false,
    val shift: Boolean = false,
    val meta: Boolean = false
)

class RemoteDisplayServer(
    private val bitmapProvider: () -> Bitmap?,
    private val inputHandler: (RemoteInputEvent) -> Unit
) {
    private val running = AtomicBoolean(false)
    private val viewers = AtomicInteger(0)
    private val activeSockets = ConcurrentHashMap.newKeySet<Socket>()
    @Volatile
    private var pool: ExecutorService? = null
    private val encoder = H264StreamEncoder()
    private val encoderLock = Any()
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null

    @Volatile
    var listeningPort: Int = 0
        private set

    @Volatile
    var accessPin: String = ""

    @Volatile
    var sessionTitle: String = "3hpLinux"

    @Volatile
    var streamMode: StreamMode = StreamMode.AUTO_H264

    @Volatile
    var targetFps: Int = 30

    @Volatile
    var targetBitrateBps: Int = 2_500_000

    @Volatile
    var h264Ready: Boolean = false
        private set

    val viewerCount: Int
        get() = viewers.get()

    val isRunning: Boolean
        get() = running.get()

    @Synchronized
    fun start(
        port: Int = 8080,
        pin: String = "",
        title: String = "3hpLinux",
        mode: StreamMode = StreamMode.AUTO_H264,
        fps: Int = 30,
        bitrateBps: Int = 2_500_000
    ): Int {
        accessPin = pin.trim()
        sessionTitle = title
        streamMode = mode
        targetFps = fps.coerceIn(10, 60)
        targetBitrateBps = bitrateBps.coerceIn(400_000, 8_000_000)
        if (running.get()) return listeningPort
        val socket = runCatching {
            ServerSocket(port, 12, InetAddress.getByName("0.0.0.0"))
        }.getOrElse {
            ServerSocket(0, 12, InetAddress.getByName("0.0.0.0"))
        }
        val executor = Executors.newCachedThreadPool()
        pool = executor
        serverSocket = socket
        listeningPort = socket.localPort
        running.set(true)
        acceptThread = Thread {
            while (running.get()) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                activeSockets.add(client)
                runCatching {
                    executor.execute { handleClient(client) }
                }.onFailure {
                    activeSockets.remove(client)
                    runCatching { client.close() }
                }
            }
        }.apply {
            isDaemon = true
            name = "3hp-remote-cast"
            start()
        }
        return listeningPort
    }

    fun applyThermalLimit(fps: Int, bitrateBps: Int) {
        targetFps = fps.coerceIn(10, 60)
        targetBitrateBps = bitrateBps.coerceIn(400_000, 8_000_000)
        synchronized(encoderLock) {
            encoder.updateRate(targetFps, targetBitrateBps)
        }
    }

    @Synchronized
    fun stop() {
        if (!running.getAndSet(false)) return
        h264Ready = false
        runCatching { serverSocket?.close() }
        serverSocket = null
        listeningPort = 0
        viewers.set(0)
        val snapshot = activeSockets.toList()
        activeSockets.clear()
        snapshot.forEach { runCatching { it.close() } }
        acceptThread?.interrupt()
        acceptThread = null
        pool?.shutdownNow()
        pool = null
        synchronized(encoderLock) {
            encoder.release()
        }
    }

    private fun handleClient(client: Socket) {
        try {
            client.tcpNoDelay = true
            client.soTimeout = 10_000
            val input = BufferedInputStream(client.getInputStream())
            val output = BufferedOutputStream(client.getOutputStream())
            val requestLine = readLineAscii(input) ?: return
            val parts = requestLine.split(" ")
            if (parts.size < 2) return
            val method = parts[0].uppercase()
            val fullTarget = parts[1]
            val path = fullTarget.substringBefore('?')
            val query = fullTarget.substringAfter('?', "")
            val params = parseQuery(query)

            val headers = mutableMapOf<String, String>()
            var headerCount = 0
            while (headerCount < 64) {
                val line = readLineAscii(input) ?: break
                if (line.isEmpty()) break
                headerCount++
                val colon = line.indexOf(':')
                if (colon > 0) {
                    headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
            }

            val requiredPin = accessPin
            if (requiredPin.isNotEmpty() && path != "/" && path != "/index.html") {
                val provided = params["pin"] ?: headers["x-3hp-pin"].orEmpty()
                val matches = MessageDigest.isEqual(
                    provided.toByteArray(StandardCharsets.UTF_8),
                    requiredPin.toByteArray(StandardCharsets.UTF_8)
                )
                if (!matches) {
                    writeSimpleResponse(output, 401, "text/plain", "Unauthorized".toByteArray())
                    return
                }
            }

            when {
                method == "GET" && path == "/ws" &&
                    headers["upgrade"]?.equals("websocket", ignoreCase = true) == true -> {
                    val wsKey = headers["sec-websocket-key"] ?: return
                    client.soTimeout = 0
                    handleWebSocketH264(client, wsKey, input, output)
                }
                method == "GET" && path == "/ws-input" &&
                    headers["upgrade"]?.equals("websocket", ignoreCase = true) == true -> {
                    val wsKey = headers["sec-websocket-key"] ?: return
                    client.soTimeout = 0
                    handleWebSocketInputOnly(client, wsKey, input, output)
                }
                method == "GET" && (path == "/" || path == "/index.html") -> {
                    val html = buildViewerHtml(
                        title = sessionTitle,
                        pinRequired = requiredPin.isNotEmpty(),
                        defaultMode = streamMode
                    ).toByteArray(StandardCharsets.UTF_8)
                    writeSimpleResponse(output, 200, "text/html; charset=utf-8", html)
                }
                method == "GET" && path == "/status" -> {
                    val json = JSONObject()
                        .put("title", sessionTitle)
                        .put("viewers", viewers.get())
                        .put("pinRequired", requiredPin.isNotEmpty())
                        .put("mode", streamMode.name)
                        .put("h264Ready", h264Ready)
                        .put("codec", encoder.currentCodecString)
                        .put("fps", targetFps)
                        .put("bitrateBps", targetBitrateBps)
                        .toString()
                        .toByteArray(StandardCharsets.UTF_8)
                    writeSimpleResponse(output, 200, "application/json", json)
                }
                method == "GET" && path == "/frame.jpg" -> {
                    val jpeg = captureJpeg()
                    writeSimpleResponse(output, 200, "image/jpeg", jpeg)
                }
                method == "GET" && path == "/h264" -> {
                    val maxFrames = params["frames"]?.toIntOrNull()?.coerceIn(1, 300) ?: 10
                    streamRawH264(output, maxFrames)
                }
                method == "GET" && path == "/stream" -> {
                    client.soTimeout = 0
                    streamMjpeg(output)
                }
                method == "POST" && path == "/input" -> {
                    val declaredLen = headers["content-length"]?.toIntOrNull() ?: 0
                    if (declaredLen < 0 || declaredLen > 16_384) {
                        writeSimpleResponse(output, 413, "text/plain", "Payload too large".toByteArray())
                        return
                    }
                    val bodyBytes = ByteArray(declaredLen)
                    var read = 0
                    while (read < declaredLen) {
                        val n = input.read(bodyBytes, read, declaredLen - read)
                        if (n <= 0) break
                        read += n
                    }
                    dispatchInputJson(String(bodyBytes, 0, read, StandardCharsets.UTF_8))
                    writeSimpleResponse(output, 200, "application/json", "{\"ok\":true}".toByteArray())
                }
                else -> {
                    writeSimpleResponse(output, 404, "text/plain", "Not found".toByteArray())
                }
            }
        } catch (_: Throwable) {
        } finally {
            activeSockets.remove(client)
            runCatching { client.close() }
        }
    }

    private fun handleWebSocketInputOnly(client: Socket, wsKey: String, input: InputStream, output: OutputStream) {
        val accept = computeWebSocketAccept(wsKey)
        val handshake = (
            "HTTP/1.1 101 Switching Protocols\r\n" +
                "Upgrade: websocket\r\n" +
                "Connection: Upgrade\r\n" +
                "Sec-WebSocket-Accept: $accept\r\n\r\n"
            ).toByteArray(StandardCharsets.US_ASCII)
        output.write(handshake)
        output.flush()
        val writeLock = Any()
        try {
            while (running.get()) {
                val text = readWebSocketTextFrame(input) { pingPayload ->
                    synchronized(writeLock) {
                        writeWebSocketFrame(output, 0xA, pingPayload)
                    }
                } ?: break
                dispatchInputJson(text)
            }
        } catch (_: Throwable) {
        } finally {
            runCatching { client.close() }
        }
    }

    private fun handleWebSocketH264(client: Socket, wsKey: String, input: InputStream, output: OutputStream) {
        val accept = computeWebSocketAccept(wsKey)
        val handshake = (
            "HTTP/1.1 101 Switching Protocols\r\n" +
                "Upgrade: websocket\r\n" +
                "Connection: Upgrade\r\n" +
                "Sec-WebSocket-Accept: $accept\r\n\r\n"
            ).toByteArray(StandardCharsets.US_ASCII)
        output.write(handshake)
        output.flush()

        viewers.incrementAndGet()
        val writeLock = Any()
        val alive = AtomicBoolean(true)

        val reader = Thread {
            try {
                while (running.get() && alive.get()) {
                    val text = readWebSocketTextFrame(input) { pingPayload ->
                        synchronized(writeLock) {
                            writeWebSocketFrame(output, 0xA, pingPayload)
                        }
                    } ?: break
                    dispatchInputJson(text)
                }
            } catch (_: Throwable) {
            } finally {
                alive.set(false)
            }
        }.apply {
            isDaemon = true
            start()
        }

        try {
            var lastCodec = ""
            var sentConfig = false
            var firstFrame = true
            var nullStreak = 0
            while (running.get() && alive.get()) {
                val frameStart = System.currentTimeMillis()
                val unit = encodeNextBitmap(forceKey = firstFrame)
                if (unit == null) {
                    nullStreak++
                    if (nullStreak >= 12) {
                        val errJson = JSONObject().put("type", "fallback").put("reason", "encoder_unavailable").toString()
                        synchronized(writeLock) {
                            writeWebSocketFrame(output, 0x1, errJson.toByteArray(StandardCharsets.UTF_8))
                        }
                        break
                    }
                    Thread.sleep(20L)
                    continue
                }
                nullStreak = 0
                h264Ready = true
                firstFrame = false
                if (!sentConfig || lastCodec != unit.codecString) {
                    lastCodec = unit.codecString
                    sentConfig = true
                    val cfgJson = JSONObject()
                        .put("type", "config")
                        .put("codec", unit.codecString)
                        .put("fps", targetFps)
                        .toString()
                    synchronized(writeLock) {
                        writeWebSocketFrame(output, 0x1, cfgJson.toByteArray(StandardCharsets.UTF_8))
                    }
                }
                val packet = ByteBuffer.allocate(9 + unit.data.size)
                packet.put(if (unit.isKeyFrame) 1.toByte() else 0.toByte())
                packet.putLong(unit.timestampUs)
                packet.put(unit.data)
                synchronized(writeLock) {
                    writeWebSocketFrame(output, 0x2, packet.array())
                }
                val intervalMs = (1000L / targetFps.coerceIn(10, 60)).coerceAtLeast(16L)
                val elapsed = System.currentTimeMillis() - frameStart
                val waitMs = intervalMs - elapsed
                if (waitMs > 1L) Thread.sleep(waitMs)
            }
        } catch (_: Throwable) {
        } finally {
            alive.set(false)
            runCatching { client.close() }
            reader.interrupt()
            runCatching { reader.join(200L) }
            viewers.decrementAndGet()
        }
    }

    private fun streamRawH264(output: OutputStream, maxFrames: Int) {
        val header = (
            "HTTP/1.1 200 OK\r\n" +
                "Content-Type: video/h264\r\n" +
                "Cache-Control: no-store\r\n" +
                "Connection: close\r\n\r\n"
            ).toByteArray(StandardCharsets.US_ASCII)
        output.write(header)
        output.flush()
        var sent = 0
        var attempts = 0
        val maxAttempts = maxFrames + 12
        while (running.get() && sent < maxFrames && attempts < maxAttempts) {
            attempts++
            val unit = encodeNextBitmap(forceKey = sent == 0)
            if (unit == null) {
                Thread.sleep(20L)
                continue
            }
            h264Ready = true
            output.write(unit.data)
            output.flush()
            sent++
            val intervalMs = (1000L / targetFps.coerceIn(10, 60)).coerceAtLeast(16L)
            Thread.sleep(intervalMs)
        }
    }

    private fun encodeNextBitmap(forceKey: Boolean): H264AccessUnit? {
        val bmp = bitmapProvider() ?: TerminalFrameRenderer.blankPlaceholderBitmap(sessionTitle)
        return try {
            synchronized(encoderLock) {
                if (!encoder.configure(bmp.width, bmp.height, targetFps, targetBitrateBps)) {
                    return null
                }
                encoder.encodeBitmap(bmp, forceKeyFrame = forceKey)
            }
        } finally {
            bmp.recycle()
        }
    }

    private fun captureJpeg(): ByteArray {
        val bmp = bitmapProvider() ?: return TerminalFrameRenderer.blankPlaceholder(sessionTitle)
        return try {
            TerminalFrameRenderer.compress(bmp, 68)
        } finally {
            bmp.recycle()
        }
    }

    private fun streamMjpeg(output: OutputStream) {
        viewers.incrementAndGet()
        try {
            val header = (
                "HTTP/1.1 200 OK\r\n" +
                    "Cache-Control: no-store, no-cache, must-revalidate, max-age=0\r\n" +
                    "Pragma: no-cache\r\n" +
                    "Connection: close\r\n" +
                    "Content-Type: multipart/x-mixed-replace; boundary=3hpframe\r\n\r\n"
                ).toByteArray(StandardCharsets.US_ASCII)
            output.write(header)
            output.flush()
            while (running.get()) {
                val frameStart = System.currentTimeMillis()
                val frame = captureJpeg()
                val partHeader = (
                    "--3hpframe\r\n" +
                        "Content-Type: image/jpeg\r\n" +
                        "Content-Length: ${frame.size}\r\n\r\n"
                    ).toByteArray(StandardCharsets.US_ASCII)
                output.write(partHeader)
                output.write(frame)
                output.write("\r\n".toByteArray(StandardCharsets.US_ASCII))
                output.flush()
                val intervalMs = (1000L / targetFps.coerceIn(10, 60)).coerceAtLeast(16L)
                val waitMs = intervalMs - (System.currentTimeMillis() - frameStart)
                if (waitMs > 1L) Thread.sleep(waitMs)
            }
        } catch (_: Throwable) {
        } finally {
            viewers.decrementAndGet()
        }
    }

    private fun dispatchInputJson(body: String) {
        runCatching {
            val json = JSONObject(body)
            inputHandler(
                RemoteInputEvent(
                    type = json.optString("type"),
                    normX = json.optDouble("x", 0.0).toFloat().coerceIn(0f, 1f),
                    normY = json.optDouble("y", 0.0).toFloat().coerceIn(0f, 1f),
                    button = json.optInt("button", 1),
                    wheelUp = json.optBoolean("up", true),
                    keyCode = json.optInt("keyCode", 0),
                    key = json.optString("key"),
                    text = json.optString("text"),
                    down = json.optBoolean("down", true),
                    ctrl = json.optBoolean("ctrl", false),
                    alt = json.optBoolean("alt", false),
                    shift = json.optBoolean("shift", false),
                    meta = json.optBoolean("meta", false)
                )
            )
        }
    }

    private fun writeWebSocketFrame(output: OutputStream, opcode: Int, payload: ByteArray) {
        output.write(0x80 or (opcode and 0x0F))
        val len = payload.size
        when {
            len <= 125 -> output.write(len)
            len <= 65535 -> {
                output.write(126)
                output.write((len ushr 8) and 0xFF)
                output.write(len and 0xFF)
            }
            else -> {
                output.write(127)
                val l = len.toLong()
                for (shift in 56 downTo 0 step 8) {
                    output.write(((l ushr shift) and 0xFFL).toInt())
                }
            }
        }
        output.write(payload)
        output.flush()
    }

    private fun readWebSocketTextFrame(input: InputStream, onPing: (ByteArray) -> Unit): String? {
        while (true) {
            val b0 = input.read()
            if (b0 < 0) return null
            val b1 = input.read()
            if (b1 < 0) return null
            val opcode = b0 and 0x0F
            val masked = (b1 and 0x80) != 0
            var length = (b1 and 0x7F).toLong()
            if (length == 126L) {
                val hi = input.read()
                val lo = input.read()
                if (hi < 0 || lo < 0) return null
                length = ((hi shl 8) or lo).toLong()
            } else if (length == 127L) {
                var acc = 0L
                for (i in 0 until 8) {
                    val v = input.read()
                    if (v < 0) return null
                    acc = (acc shl 8) or v.toLong()
                }
                length = acc
            }
            if (length < 0L || length > 65_536L) return null
            val mask = ByteArray(4)
            if (masked) {
                readFully(input, mask, 4)
            }
            val safeLen = length.toInt()
            val payload = ByteArray(safeLen)
            if (safeLen > 0) readFully(input, payload, safeLen)
            if (masked) {
                for (i in payload.indices) {
                    payload[i] = (payload[i].toInt() xor mask[i and 3].toInt()).toByte()
                }
            }
            if (opcode == 0x8) return null
            if (opcode == 0x9) {
                runCatching { onPing(payload) }
                continue
            }
            if (opcode == 0x1) return String(payload, StandardCharsets.UTF_8)
        }
    }

    private fun readFully(input: InputStream, dest: ByteArray, length: Int) {
        var off = 0
        while (off < length) {
            val n = input.read(dest, off, length - off)
            if (n <= 0) throw IllegalStateException("EOF")
            off += n
        }
    }

    private fun writeSimpleResponse(output: OutputStream, code: Int, contentType: String, body: ByteArray) {
        val reason = when (code) {
            200 -> "OK"
            400 -> "Bad Request"
            401 -> "Unauthorized"
            413 -> "Payload Too Large"
            else -> "Not Found"
        }
        val headers = (
            "HTTP/1.1 $code $reason\r\n" +
                "Content-Type: $contentType\r\n" +
                "Content-Length: ${body.size}\r\n" +
                "Cache-Control: no-store\r\n" +
                "Connection: close\r\n\r\n"
            ).toByteArray(StandardCharsets.US_ASCII)
        output.write(headers)
        output.write(body)
        output.flush()
    }

    private fun readLineAscii(input: InputStream): String? {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) return if (sb.isEmpty()) null else sb.toString()
            if (b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
            if (sb.length > 4096) break
        }
        return sb.toString()
    }

    private fun parseQuery(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        val map = mutableMapOf<String, String>()
        query.split('&').forEach { pair ->
            val idx = pair.indexOf('=')
            if (idx > 0) {
                val k = runCatching { URLDecoder.decode(pair.substring(0, idx), "UTF-8") }.getOrNull() ?: return@forEach
                val v = runCatching { URLDecoder.decode(pair.substring(idx + 1), "UTF-8") }.getOrNull() ?: return@forEach
                map[k] = v
            }
        }
        return map
    }

    companion object {
        private const val WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11"

        fun computeWebSocketAccept(key: String): String {
            val digest = MessageDigest.getInstance("SHA-1")
                .digest((key.trim() + WS_GUID).toByteArray(StandardCharsets.US_ASCII))
            return Base64.getEncoder().encodeToString(digest)
        }

        fun localIpv4Addresses(): List<String> = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .mapNotNull { it.hostAddress }
                .distinct()
        }.getOrDefault(emptyList())

        fun buildViewerHtml(
            title: String,
            pinRequired: Boolean,
            defaultMode: StreamMode = StreamMode.AUTO_H264
        ): String {
            val safeTitle = title
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;")
            val preferH264 = defaultMode == StreamMode.AUTO_H264
            return """
<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>3hpLinux — $safeTitle</title>
<style>
*{box-sizing:border-box;margin:0;padding:0}
body{background:#000;color:#f5f5f5;font-family:ui-monospace,SFMono-Regular,Menlo,monospace;overflow:hidden;height:100vh;width:100vw;display:flex;align-items:center;justify-content:center;touch-action:none}
#cv,#screen{max-width:100vw;max-height:100vh;width:100%;height:100%;object-fit:contain;cursor:crosshair;background:#000;user-select:none;touch-action:none}
#screen{display:none}
.hud{position:fixed;top:10px;left:50%;transform:translateX(-50%);display:flex;gap:5px;align-items:center;background:rgba(16,16,16,.88);border:1px solid #2b2b2b;border-radius:999px;padding:5px 8px;backdrop-filter:blur(8px);z-index:10;white-space:nowrap;max-width:98vw;overflow-x:auto}
.hud.collapsed .ext{display:none}
.hud button{background:#1d1d1d;color:#f5f5f5;border:1px solid #333;border-radius:999px;padding:4px 10px;font-size:12px;cursor:pointer}
.hud button:hover,.hud button.active{background:#fff;color:#000}
.tag{font-size:11px;color:#bbb;padding:0 5px}
#pasteBox{position:fixed;bottom:16px;left:50%;transform:translateX(-50%);display:none;gap:6px;background:rgba(16,16,16,.94);border:1px solid #333;border-radius:16px;padding:8px;z-index:15}
#pasteBox input{background:#111;color:#fff;border:1px solid #333;border-radius:999px;padding:7px 14px;font-size:13px;min-width:240px}
#pasteBox button{background:#fff;color:#000;border:none;border-radius:999px;padding:7px 14px;font-weight:600;cursor:pointer}
#pinGate{position:fixed;inset:0;background:#000;display:${if (pinRequired) "flex" else "none"};flex-direction:column;gap:14px;align-items:center;justify-content:center;z-index:20}
#pinGate input{background:#111;color:#fff;border:1px solid #333;border-radius:999px;padding:10px 18px;font-size:16px;text-align:center}
#pinGate button{background:#fff;color:#000;border:none;border-radius:999px;padding:10px 26px;font-weight:600;cursor:pointer}
</style>
</head>
<body>
<div id="pinGate">
  <div>$safeTitle</div>
  <input id="pinInput" type="password" placeholder="PIN">
  <button onclick="unlock()">Connect</button>
</div>
<div class="hud" id="hudBar">
  <span class="tag ext">$safeTitle</span>
  <span class="tag" id="statsTag">INIT</span>
  <button class="ext" id="modeBtn" onclick="toggleMode()">H.264</button>
  <button class="ext" id="rclickBtn" onclick="toggleRightMode()">LMB</button>
  <button class="ext" onclick="sendKey('Escape')">Esc</button>
  <button class="ext" onclick="sendKey('Tab')">Tab</button>
  <button class="ext" onclick="sendCombo('c',true,false,false)">Ctrl+C</button>
  <button class="ext" onclick="sendCombo('v',true,false,false)">Ctrl+V</button>
  <button class="ext" onclick="sendKey('Tab',false,true,false)">Alt+Tab</button>
  <button class="ext" onclick="sendKey('Super')">Super</button>
  <button class="ext" onclick="togglePaste()">Type</button>
  <button class="ext" onclick="toggleFull()">Full</button>
  <button id="hudToggle" onclick="toggleHud()">−</button>
</div>
<div id="pasteBox">
  <input id="pasteInput" type="text" placeholder="Text to type into session">
  <button onclick="submitPaste()">Send</button>
  <button onclick="togglePaste()" style="background:#222;color:#fff">×</button>
</div>
<canvas id="cv"></canvas>
<img id="screen" draggable="false" alt="$safeTitle">
<script>
let pin='', ws=null, inputWs=null, inputRetryMs=1200, decoder=null, useH264=${preferH264}, rightMode=false, composing=false;
let frames=0, bytes=0, lastStat=performance.now();
const cv=document.getElementById('cv'), ctx=cv.getContext('2d');
const img=document.getElementById('screen');
const statsTag=document.getElementById('statsTag');
const modeBtn=document.getElementById('modeBtn');
const rclickBtn=document.getElementById('rclickBtn');
const pasteBox=document.getElementById('pasteBox');
const pasteInput=document.getElementById('pasteInput');
function qs(){return pin?'?pin='+encodeURIComponent(pin):'';}
function wsProto(){return location.protocol==='https:'?'wss://':'ws://';}
function activeEl(){return cv.style.display!=='none'?cv:img;}
function sendInput(data){
  const payload=JSON.stringify(data);
  if(ws && ws.readyState===1){ws.send(payload);return;}
  if(inputWs && inputWs.readyState===1){inputWs.send(payload);return;}
  fetch('/input'+qs(),{method:'POST',headers:{'Content-Type':'application/json','X-3hp-Pin':pin},body:payload}).catch(()=>{});
}
function ensureInputWs(){
  if(inputWs && (inputWs.readyState===0 || inputWs.readyState===1))return;
  try{
    inputWs=new WebSocket(wsProto()+location.host+'/ws-input'+qs());
    inputWs.onopen=()=>{inputRetryMs=1200;};
    inputWs.onclose=()=>{inputWs=null;if(!ws&&img.style.display==='block'){const d=inputRetryMs;inputRetryMs=Math.min(5000,Math.round(inputRetryMs*1.6));setTimeout(ensureInputWs,d);}};
  }catch(e){}
}
function closeInputWs(){if(inputWs){try{inputWs.close();}catch(e){}inputWs=null;}}
function startMjpeg(){
  if(ws){try{ws.close();}catch(e){}ws=null;}
  if(decoder){try{decoder.close();}catch(e){}decoder=null;}
  cv.style.display='none';img.style.display='block';
  modeBtn.textContent='MJPEG';statsTag.textContent='MJPEG+WS';
  ensureInputWs();
  img.src='/stream'+qs();
}
function startH264(){
  if(!('VideoDecoder' in window) || !window.isSecureContext){startMjpeg();return;}
  closeInputWs();
  if(ws){try{ws.close();}catch(e){}ws=null;}
  if(decoder){try{decoder.close();}catch(e){}decoder=null;}
  img.src='';img.style.display='none';cv.style.display='block';
  modeBtn.textContent='H.264';statsTag.textContent='H.264';
  ws=new WebSocket(wsProto()+location.host+'/ws'+qs());
  ws.binaryType='arraybuffer';
  ws.onmessage=ev=>{
    if(typeof ev.data==='string'){
      const msg=JSON.parse(ev.data);
      if(msg.type==='fallback'){startMjpeg();return;}
      if(msg.type==='config'){
        if(decoder){try{decoder.close();}catch(e){}}
        decoder=new VideoDecoder({
          output:frame=>{
            if(cv.width!==frame.displayWidth||cv.height!==frame.displayHeight){
              cv.width=frame.displayWidth;cv.height=frame.displayHeight;
            }
            ctx.drawImage(frame,0,0);frame.close();
            frames++;
            const now=performance.now();
            if(now-lastStat>=1000){
              const fps=Math.round(frames*1000/(now-lastStat));
              const mbps=((bytes*8)/(now-lastStat)/1000).toFixed(2);
              statsTag.textContent='H.264 '+fps+' FPS '+mbps+' Mbps';
              frames=0;bytes=0;lastStat=now;
            }
          },
          error:()=>startMjpeg()
        });
        decoder.configure({codec:msg.codec||'avc1.42e01f',optimizeForLatency:true});
      }
      return;
    }
    if(!decoder||decoder.state!=='configured')return;
    const u8=new Uint8Array(ev.data);
    if(u8.length<=9)return;
    const key=u8[0]===1;
    const dv=new DataView(ev.data);
    const ts=Number(dv.getBigInt64(1,false));
    const nal=u8.subarray(9);
    bytes+=nal.length;
    try{
      decoder.decode(new EncodedVideoChunk({type:key?'key':'delta',timestamp:ts,data:nal}));
    }catch(e){}
  };
  ws.onerror=()=>startMjpeg();
}
function toggleMode(){useH264=!useH264;if(useH264)startH264();else startMjpeg();}
function toggleRightMode(){rightMode=!rightMode;rclickBtn.textContent=rightMode?'RMB':'LMB';rclickBtn.classList.toggle('active',rightMode);}
function toggleHud(){const b=document.getElementById('hudBar');b.classList.toggle('collapsed');document.getElementById('hudToggle').textContent=b.classList.contains('collapsed')?'+':'−';}
function togglePaste(){const open=pasteBox.style.display!=='flex';pasteBox.style.display=open?'flex':'none';if(open)pasteInput.focus();}
function submitPaste(){if(pasteInput.value){sendInput({type:'text',text:pasteInput.value});pasteInput.value='';}pasteBox.style.display='none';}
pasteInput.addEventListener('keydown',e=>{e.stopPropagation();if(e.key==='Enter'){e.preventDefault();submitPaste();}else if(e.key==='Escape'){pasteBox.style.display='none';}});
function start(){if(useH264)startH264();else startMjpeg();}
function unlock(){pin=document.getElementById('pinInput').value||'';document.getElementById('pinGate').style.display='none';start();}
function norm(e){
  const el=activeEl();
  const r=el.getBoundingClientRect();
  const srcW=(el===cv?cv.width:img.naturalWidth)||r.width||1;
  const srcH=(el===cv?cv.height:img.naturalHeight)||r.height||1;
  const scale=Math.min(r.width/srcW,r.height/srcH);
  const drawW=srcW*scale, drawH=srcH*scale;
  const offX=r.left+(r.width-drawW)/2, offY=r.top+(r.height-drawH)/2;
  return {x:Math.max(0,Math.min(1,(e.clientX-offX)/Math.max(1,drawW))),y:Math.max(0,Math.min(1,(e.clientY-offY)/Math.max(1,drawH)))};
}
function mapBtn(e){
  if(e.button===2)return 3;
  if(e.button===1)return 2;
  return rightMode?3:1;
}
function attachPointer(el){
  let lastMove=0, downBtn=0;
  el.addEventListener('pointerdown',e=>{
    if(pasteBox.style.display==='flex')return;
    e.preventDefault();
    try{el.setPointerCapture(e.pointerId);}catch(err){}
    const p=norm(e);
    downBtn=mapBtn(e);
    sendInput({type:'move',x:p.x,y:p.y});
    sendInput({type:'down',x:p.x,y:p.y,button:downBtn});
  },{passive:false});
  el.addEventListener('pointermove',e=>{
    const n=performance.now();
    if(n-lastMove<10)return;
    lastMove=n;
    const p=norm(e);
    sendInput({type:'move',x:p.x,y:p.y});
  },{passive:true});
  el.addEventListener('pointerup',e=>{
    e.preventDefault();
    const p=norm(e);
    const b=downBtn||mapBtn(e);
    downBtn=0;
    sendInput({type:'move',x:p.x,y:p.y});
    sendInput({type:'up',x:p.x,y:p.y,button:b});
  },{passive:false});
  el.addEventListener('pointercancel',e=>{
    if(downBtn){const p=norm(e);sendInput({type:'up',x:p.x,y:p.y,button:downBtn});downBtn=0;}
  });
  el.addEventListener('contextmenu',e=>e.preventDefault());
  el.addEventListener('wheel',e=>{e.preventDefault();sendInput({type:'wheel',up:e.deltaY<0});},{passive:false});
}
attachPointer(cv);attachPointer(img);
window.addEventListener('paste',e=>{
  if(document.activeElement===pasteInput||document.getElementById('pinGate').style.display!=='none')return;
  const txt=e.clipboardData?e.clipboardData.getData('text'):'';
  if(txt){e.preventDefault();sendInput({type:'text',text:txt});}
});
window.addEventListener('compositionstart',()=>{composing=true;});
window.addEventListener('compositionend',e=>{
  composing=false;
  if(document.activeElement===pasteInput||document.getElementById('pinGate').style.display!=='none')return;
  if(e.data)sendInput({type:'text',text:e.data});
});
window.addEventListener('keydown',e=>{
  if(document.getElementById('pinGate').style.display!=='none')return;
  if(document.activeElement===pasteInput)return;
  if(composing||e.key==='Process'||e.key==='Dead')return;
  if(e.key==='F11')return;
  if(e.key==='Control'||e.key==='Alt'||e.key==='Shift'||e.key==='Meta')return;
  if((e.ctrlKey||e.metaKey)&&e.key.toLowerCase()==='v'&&!e.altKey&&!e.shiftKey){return;}
  e.preventDefault();
  if(e.ctrlKey||e.altKey||e.metaKey){
    if(e.key.length===1){
      sendInput({type:'key',key:'combo_'+e.key.toLowerCase(),down:true,ctrl:e.ctrlKey,alt:e.altKey,shift:e.shiftKey,meta:e.metaKey});
    }else{
      sendInput({type:'key',key:e.key,down:true,ctrl:e.ctrlKey,alt:e.altKey,shift:e.shiftKey,meta:e.metaKey});
      sendInput({type:'key',key:e.key,down:false,ctrl:e.ctrlKey,alt:e.altKey,shift:e.shiftKey,meta:e.metaKey});
    }
    return;
  }
  if(e.key.length===1){sendInput({type:'text',text:e.key});}
  else{sendInput({type:'key',key:e.key,down:true});sendInput({type:'key',key:e.key,down:false});}
});
function sendKey(k,c=false,a=false,s=false){sendInput({type:'key',key:k,down:true,ctrl:c,alt:a,shift:s});sendInput({type:'key',key:k,down:false,ctrl:c,alt:a,shift:s});}
function sendCombo(ch,c=false,a=false,s=false){sendInput({type:'key',key:'combo_'+ch,down:true,ctrl:c,alt:a,shift:s});}
function toggleFull(){if(!document.fullscreenElement)document.documentElement.requestFullscreen().catch(()=>{});else document.exitFullscreen().catch(()=>{});}
${if (pinRequired) "" else "start();"}
</script>
</body>
</html>
            """.trimIndent()
        }
    }
}

object TerminalFrameRenderer {
    fun renderToBitmap(
        buffer: TerminalBuffer,
        width: Int = 960,
        height: Int = 544
    ): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.BLACK)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#ECECEC")
            textSize = 16f
            typeface = Typeface.MONOSPACE
        }
        val lines = buffer.snapshotLines()
        val lineHeight = 21f
        val maxRows = ((height - 28) / lineHeight).toInt().coerceAtLeast(1)
        val visible = if (lines.size > maxRows) lines.takeLast(maxRows) else lines
        var y = 26f
        for (line in visible) {
            val safe = if (line.length > 102) line.take(102) else line
            canvas.drawText(safe, 16f, y, paint)
            y += lineHeight
        }
        return bmp
    }

    fun renderToJpeg(
        buffer: TerminalBuffer,
        width: Int = 960,
        height: Int = 544,
        quality: Int = 78
    ): ByteArray {
        val bmp = renderToBitmap(buffer, width, height)
        return compress(bmp, quality).also { bmp.recycle() }
    }

    fun blankPlaceholderBitmap(title: String): Bitmap {
        val bmp = Bitmap.createBitmap(640, 368, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.BLACK)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 24f
            typeface = Typeface.MONOSPACE
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(title, 320f, 184f, paint)
        return bmp
    }

    fun blankPlaceholder(title: String): ByteArray {
        val bmp = blankPlaceholderBitmap(title)
        return compress(bmp, 70).also { bmp.recycle() }
    }

    fun compress(bitmap: Bitmap, quality: Int = 75): ByteArray {
        val out = ByteArrayOutputStream(32_768)
        bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(40, 92), out)
        return out.toByteArray()
    }
}
