package com.munumaJlu3m.linux3hp.core

import android.os.Process
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket

class ProcessPortManager {

    fun listProcesses(): List<ProcessEntry> {
        val selfPid = Process.myPid()
        val procDir = File("/proc")
        val entries = mutableListOf<ProcessEntry>()
        procDir.listFiles()?.forEach { dir ->
            val pid = dir.name.toIntOrNull() ?: return@forEach
            val statText = runCatching { File(dir, "stat").readText() }.getOrNull() ?: return@forEach
            val parsed = parseStat(statText) ?: return@forEach
            val cmdRaw = runCatching {
                File(dir, "cmdline").readBytes().toString(Charsets.UTF_8)
                    .replace('\u0000', ' ')
                    .trim()
            }.getOrDefault("")
            val rssKb = runCatching {
                File(dir, "status").useLines { lines ->
                    lines.firstOrNull { it.startsWith("VmRSS:") }
                        ?.substringAfter("VmRSS:")
                        ?.trim()
                        ?.substringBefore(' ')
                        ?.toLongOrNull() ?: 0L
                }
            }.getOrDefault(0L)
            val isGuest = pid != selfPid && (
                cmdRaw.contains("proot") ||
                    cmdRaw.contains("qemu") ||
                    cmdRaw.contains("/bin/") ||
                    cmdRaw.contains("/usr/") ||
                    parsed.first in GUEST_COMM_NAMES ||
                    parsed.first.contains("pulseaudio") ||
                    parsed.first.contains("xfce")
                )
            entries.add(
                ProcessEntry(
                    pid = pid,
                    name = parsed.first,
                    command = cmdRaw.ifBlank { parsed.first },
                    state = parsed.second,
                    nice = parsed.third,
                    rssMb = rssKb / 1024f,
                    isGuest = isGuest
                )
            )
        }
        return entries.sortedWith(compareByDescending<ProcessEntry> { it.isGuest }.thenByDescending { it.rssMb })
    }

    fun listListeningPorts(): List<OpenPortEntry> {
        val list = mutableListOf<OpenPortEntry>()
        list.addAll(parseProcNetTcp("/proc/net/tcp", "TCP"))
        list.addAll(parseProcNetTcp("/proc/net/tcp6", "TCP6"))
        val knownPorts = listOf(
            22, 80, 2222, 3000, 4200, 4713, 4714, 4715, 4720,
            5000, 5037, 5173, 5432, 5900, 5901, 6379, 8000, 8080, 8888, 9000
        )
        knownPorts.forEach { port ->
            if (list.none { it.port == port } && probeLocalPort(port)) {
                list.add(
                    OpenPortEntry(
                        protocol = "TCP",
                        address = "127.0.0.1",
                        port = port,
                        serviceLabel = labelForPort(port)
                    )
                )
            }
        }
        return list.distinctBy { it.port to it.address }.sortedBy { it.port }
    }

    private fun probeLocalPort(port: Int): Boolean =
        runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress("127.0.0.1", port), 35)
                true
            }
        }.getOrDefault(false)

    fun killProcess(pid: Int, force: Boolean): Boolean {
        if (pid <= 0 || pid == Process.myPid()) return false
        val sig = if (force) 9 else 15
        return runCatching {
            PtyBridge.signalProcessGroup(pid, sig)
            true
        }.getOrDefault(false)
    }

    fun reniceProcess(pid: Int, niceValue: Int): Boolean {
        if (pid <= 0) return false
        return PtyBridge.setProcessNice(pid, niceValue.coerceIn(-20, 19)) == 0
    }

    private fun parseStat(statText: String): Triple<String, String, Int>? {
        val open = statText.indexOf('(')
        val close = statText.lastIndexOf(')')
        if (open < 0 || close <= open) return null
        val comm = statText.substring(open + 1, close)
        val rest = statText.substring(close + 2).trim().split(Regex("\\s+"))
        if (rest.size < 17) return null
        val state = rest[0]
        val nice = rest[16].toIntOrNull() ?: 0
        return Triple(comm, state, nice)
    }

    private fun parseProcNetTcp(path: String, proto: String): List<OpenPortEntry> {
        val file = File(path)
        if (!file.exists() || !file.canRead()) return emptyList()
        return runCatching {
            val lines = file.readLines()
            buildList {
                for (i in 1 until lines.size) {
                    val cols = lines[i].trim().split(Regex("\\s+"))
                    if (cols.size < 4) continue
                    val stateHex = cols[3]
                    if (!stateHex.equals("0A", ignoreCase = true)) continue
                    val localParts = cols[1].split(':')
                    if (localParts.size != 2) continue
                    val port = localParts[1].toIntOrNull(16) ?: continue
                    val addr = decodeHexIp(localParts[0])
                    add(
                        OpenPortEntry(
                            protocol = proto,
                            address = addr,
                            port = port,
                            serviceLabel = labelForPort(port)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    companion object {
        private val GUEST_COMM_NAMES = setOf("sh", "ash", "dash", "bash", "zsh", "fish", "sshd", "dbus-daemon")

        fun decodeHexIp(hex: String): String = when {
            hex.length == 8 -> {
                val b0 = hex.substring(6, 8).toInt(16)
                val b1 = hex.substring(4, 6).toInt(16)
                val b2 = hex.substring(2, 4).toInt(16)
                val b3 = hex.substring(0, 2).toInt(16)
                "$b0.$b1.$b2.$b3"
            }
            hex.equals("00000000000000000000000001000000", ignoreCase = true) -> "::1"
            hex.endsWith("0100007F", ignoreCase = true) -> "127.0.0.1"
            hex.all { it == '0' } -> "0.0.0.0"
            else -> "::"
        }

        fun labelForPort(port: Int): String = when (port) {
            22, 2222 -> "SSH"
            80, 8000 -> "HTTP"
            3000 -> "Dev Server"
            4713 -> "PulseAudio"
            4714 -> "AAudio PCM"
            4715 -> "Pulse Monitor"
            4720 -> "USB Serial"
            5037 -> "ADB"
            5173 -> "Vite"
            5432 -> "PostgreSQL"
            in 5900..5999 -> "VNC"
            6379 -> "Redis"
            8080 -> "Remote Screen"
            8888 -> "Jupyter"
            else -> "Service"
        }
    }
}
