package com.munumaJlu3m.linux3hp.core

import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.util.Properties

data class BrowserFileItem(
    val name: String,
    val fullPath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedMillis: Long
)

class SftpClient {
    private val lock = Any()
    private var session: Session? = null
    private var channel: ChannelSftp? = null

    val isConnected: Boolean
        get() = synchronized(lock) { session?.isConnected == true && channel?.isConnected == true }

    fun connect(config: SftpConfig) = synchronized(lock) {
        disconnect()
        val jsch = JSch()
        var s: Session? = null
        var ch: ChannelSftp? = null
        try {
            s = jsch.getSession(config.username, config.host, config.port).apply {
                setPassword(config.password)
                val props = Properties()
                props["StrictHostKeyChecking"] = "no"
                setConfig(props)
                timeout = 10_000
            }
            s.connect(10_000)
            ch = (s.openChannel("sftp") as ChannelSftp)
            ch.connect(10_000)
            session = s
            channel = ch
        } catch (t: Throwable) {
            runCatching { ch?.disconnect() }
            runCatching { s?.disconnect() }
            session = null
            channel = null
            throw t
        }
    }

    fun list(remotePath: String): List<BrowserFileItem> = synchronized(lock) {
        val ch = channel ?: throw IllegalStateException("SFTP disconnected")
        val normalized = remotePath.ifBlank { "/" }
        val entries = ch.ls(normalized)
        return entries
            .mapNotNull { it as? ChannelSftp.LsEntry }
            .filter { it.filename != "." && it.filename != ".." }
            .map { entry ->
                val full = if (normalized.endsWith("/")) {
                    "$normalized${entry.filename}"
                } else {
                    "$normalized/${entry.filename}"
                }
                BrowserFileItem(
                    name = entry.filename,
                    fullPath = full,
                    isDirectory = entry.attrs.isDir,
                    sizeBytes = entry.attrs.size,
                    modifiedMillis = entry.attrs.mTime.toLong() * 1000L
                )
            }
            .sortedWith(compareByDescending<BrowserFileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
    }

    fun mkdir(remotePath: String) = synchronized(lock) {
        val ch = channel ?: throw IllegalStateException("SFTP disconnected")
        ch.mkdir(remotePath)
    }

    fun delete(remotePath: String, isDirectory: Boolean) = synchronized(lock) {
        val ch = channel ?: throw IllegalStateException("SFTP disconnected")
        if (isDirectory) ch.rmdir(remotePath) else ch.rm(remotePath)
    }

    fun upload(localFile: File, remotePath: String) = synchronized(lock) {
        val ch = channel ?: throw IllegalStateException("SFTP disconnected")
        FileInputStream(localFile).use { input ->
            ch.put(input, remotePath)
        }
    }

    fun download(remotePath: String, localFile: File) = synchronized(lock) {
        val ch = channel ?: throw IllegalStateException("SFTP disconnected")
        localFile.parentFile?.mkdirs()
        FileOutputStream(localFile).use { out ->
            ch.get(remotePath, out)
        }
    }

    fun readText(remotePath: String, maxBytes: Int = 65_536): String = synchronized(lock) {
        val ch = channel ?: throw IllegalStateException("SFTP disconnected")
        return ch.get(remotePath).use { input ->
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (total < maxBytes) {
                val toRead = minOf(buf.size, maxBytes - total)
                val n = input.read(buf, 0, toRead)
                if (n < 0) break
                if (n == 0) continue
                out.write(buf, 0, n)
                total += n
            }
            String(out.toByteArray(), StandardCharsets.UTF_8)
        }
    }

    fun disconnect() = synchronized(lock) {
        runCatching { channel?.disconnect() }
        runCatching { session?.disconnect() }
        channel = null
        session = null
    }
}
