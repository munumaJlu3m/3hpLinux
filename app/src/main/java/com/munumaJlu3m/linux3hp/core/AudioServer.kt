package com.munumaJlu3m.linux3hp.core

import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

class AudioServer(
    private val sampleRate: Int = DEFAULT_SAMPLE_RATE,
    private val channels: Int = DEFAULT_CHANNELS
) {
    private val running = AtomicBoolean(false)
    private var serverSocket: ServerSocket? = null
    private var acceptThread: Thread? = null
    @Volatile
    private var activeClient: Socket? = null

    @Volatile
    var listeningPort: Int = 0
        private set

    @Volatile
    var isStreaming: Boolean = false
        private set

    @Synchronized
    fun start(preferredPort: Int = DEFAULT_PORT): Int {
        if (running.get()) return listeningPort
        val socket = runCatching {
            ServerSocket(preferredPort, 4, InetAddress.getByName("127.0.0.1"))
        }.getOrElse {
            ServerSocket(0, 4, InetAddress.getByName("127.0.0.1"))
        }
        serverSocket = socket
        listeningPort = socket.localPort
        running.set(true)

        acceptThread = Thread {
            while (running.get()) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                handleClient(client)
            }
        }.apply {
            isDaemon = true
            name = "3hp-audio-server"
            start()
        }
        return listeningPort
    }

    private fun handleClient(client: Socket) {
        if (!AudioBridge.isAvailable) {
            runCatching { client.close() }
            return
        }
        var opened = false
        activeClient = client
        try {
            val input = client.getInputStream()
            val frameBytes = channels * 2
            val buffer = ByteArray(4096)
            val first = input.read(buffer, 0, buffer.size)
            if (first <= 0 || !running.get()) return
            opened = AudioBridge.open(sampleRate, channels)
            if (!opened) return
            isStreaming = true
            var remainder = first % frameBytes
            val firstAligned = first - remainder
            if (firstAligned > 0) {
                val res = AudioBridge.writePcm(buffer, firstAligned, channels)
                if (res < 0 && running.get()) {
                    opened = AudioBridge.open(sampleRate, channels)
                }
            }
            if (remainder > 0) {
                System.arraycopy(buffer, firstAligned, buffer, 0, remainder)
            }
            while (running.get()) {
                val n = input.read(buffer, remainder, buffer.size - remainder)
                if (n < 0) break
                if (n == 0) continue
                val total = remainder + n
                val aligned = total - (total % frameBytes)
                if (aligned > 0) {
                    val res = AudioBridge.writePcm(buffer, aligned, channels)
                    if (res < 0 && running.get()) {
                        opened = AudioBridge.open(sampleRate, channels)
                        if (!opened) break
                    }
                }
                remainder = total - aligned
                if (remainder > 0) {
                    System.arraycopy(buffer, aligned, buffer, 0, remainder)
                }
            }
        } catch (_: Throwable) {
        } finally {
            isStreaming = false
            if (activeClient === client) {
                activeClient = null
            }
            if (opened) {
                runCatching { AudioBridge.close() }
            }
            runCatching { client.close() }
        }
    }

    @Synchronized
    fun stop() {
        if (!running.getAndSet(false)) return
        isStreaming = false
        runCatching { activeClient?.close() }
        activeClient = null
        runCatching { serverSocket?.close() }
        serverSocket = null
        listeningPort = 0
        acceptThread?.interrupt()
        acceptThread = null
        if (AudioBridge.isAvailable) {
            runCatching { AudioBridge.close() }
        }
    }

    companion object {
        const val DEFAULT_PORT = 4714
        const val DEFAULT_SAMPLE_RATE = 48000
        const val DEFAULT_CHANNELS = 2
    }
}
