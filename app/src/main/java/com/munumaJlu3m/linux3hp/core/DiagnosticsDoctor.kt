package com.munumaJlu3m.linux3hp.core

import android.content.Context
import android.os.Build
import java.io.File
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class DiagnosticsDoctor(
    private val context: Context,
    private val runtimeEngine: RuntimeEngine
) {
    private val dateFmt = SimpleDateFormat("HH:mm:ss", Locale.US)
    private val logLock = Any()

    fun logsDir(): File = File(context.filesDir, "logs").apply { mkdirs() }

    fun logFile(instanceId: String): File = File(logsDir(), "$instanceId.log")

    fun appendBootLog(instanceId: String, line: String) {
        synchronized(logLock) {
            runCatching {
                val file = logFile(instanceId)
                if (file.exists() && file.length() > MAX_LOG_BYTES) {
                    val keepBytes = (MAX_LOG_BYTES / 2).toInt()
                    val tail = ByteArray(keepBytes)
                    RandomAccessFile(file, "r").use { raf ->
                        raf.seek(file.length() - keepBytes)
                        raf.readFully(tail)
                    }
                    val text = String(tail, Charsets.UTF_8)
                    val trimmed = text.substringAfter('\n', text)
                    file.writeText(trimmed)
                }
                val stamp = dateFmt.format(Date())
                file.appendText("[$stamp] $line\n")
            }
        }
    }

    fun readBootLog(instanceId: String): String = synchronized(logLock) {
        val file = logFile(instanceId)
        if (!file.exists()) return ""
        return runCatching { file.readText() }.getOrDefault("")
    }

    fun clearBootLog(instanceId: String) {
        synchronized(logLock) {
            runCatching { logFile(instanceId).delete() }
        }
    }

    fun runChecks(instance: InstalledInstance?, audioServerPort: Int): List<DiagnosticCheck> {
        val checks = mutableListOf<DiagnosticCheck>()
        val nativeDir = File(context.applicationInfo.nativeLibraryDir)

        val prootOk = File(nativeDir, "libproot.so").canExecute() &&
            File(nativeDir, "libproot-loader.so").exists()
        checks.add(
            DiagnosticCheck(
                id = "proot",
                title = "PRoot binaries",
                detail = if (prootOk) "libproot.so and loader verified" else "Missing or non-executable PRoot library",
                status = if (prootOk) DiagnosticStatus.OK else DiagnosticStatus.FAIL,
                canAutoFix = false
            )
        )

        val x11LibOk = File(nativeDir, "libXlorie.so").exists()
        val x11Tmp = runtimeEngine.x11TmpDir()
        val x11SockDir = File(x11Tmp, ".X11-unix")
        val staleLock = File(x11Tmp, ".X0-lock").exists()
        checks.add(
            DiagnosticCheck(
                id = "x11",
                title = "X11 / Xlorie",
                detail = when {
                    !x11LibOk -> "libXlorie.so missing"
                    staleLock -> "Stale .X0-lock present"
                    !x11SockDir.exists() -> ".X11-unix missing"
                    else -> "Ready (${x11SockDir.name})"
                },
                status = when {
                    !x11LibOk -> DiagnosticStatus.FAIL
                    staleLock || !x11SockDir.exists() -> DiagnosticStatus.WARN
                    else -> DiagnosticStatus.OK
                },
                canAutoFix = x11LibOk && (staleLock || !x11SockDir.exists())
            )
        )

        val audioLib = File(nativeDir, "libaudiobridge.so").exists()
        val guestPulseOk = instance == null || instance.family.isBsd ||
            File(runtimeEngine.rootfsDir(instance), "etc/pulse/client.conf").exists()
        checks.add(
            DiagnosticCheck(
                id = "audio",
                title = "AAudio / PulseAudio",
                detail = when {
                    !audioLib -> "libaudiobridge.so missing"
                    !guestPulseOk -> "Guest /etc/pulse/client.conf missing"
                    audioServerPort > 0 -> "Listening on 127.0.0.1:$audioServerPort"
                    else -> "Native AAudio bridge ready"
                },
                status = when {
                    !audioLib -> DiagnosticStatus.FAIL
                    !guestPulseOk -> DiagnosticStatus.WARN
                    else -> DiagnosticStatus.OK
                },
                canAutoFix = !guestPulseOk
            )
        )

        val dnsReachable = probeTcp("1.1.1.1", 53, 800) || probeTcp("8.8.8.8", 53, 800)
        val resolvOk = instance == null || instance.family.isBsd ||
            File(runtimeEngine.rootfsDir(instance), "etc/resolv.conf").let { it.exists() && it.length() > 8 }
        checks.add(
            DiagnosticCheck(
                id = "dns",
                title = "DNS & network",
                detail = when {
                    !resolvOk -> "Guest /etc/resolv.conf missing"
                    !dnsReachable -> "Cannot reach 1.1.1.1:53 / 8.8.8.8:53"
                    else -> "DNS reachable and configured"
                },
                status = when {
                    !resolvOk -> DiagnosticStatus.FAIL
                    !dnsReachable -> DiagnosticStatus.WARN
                    else -> DiagnosticStatus.OK
                },
                canAutoFix = !resolvOk
            )
        )

        val shmOk = runtimeEngine.shmDir().exists() && File(x11Tmp, "runtime-root").exists()
        checks.add(
            DiagnosticCheck(
                id = "tmp",
                title = "/tmp & /dev/shm",
                detail = if (shmOk) "Writable permissions ready" else "Missing temp directories",
                status = if (shmOk) DiagnosticStatus.OK else DiagnosticStatus.WARN,
                canAutoFix = !shmOk
            )
        )

        if (instance != null && !instance.family.isBsd) {
            val rootfs = runtimeEngine.rootfsDir(instance)
            val shellOk = File(rootfs, "bin/sh").exists() || File(rootfs, "usr/bin/sh").exists()
            checks.add(
                DiagnosticCheck(
                    id = "rootfs",
                    title = "Container rootfs",
                    detail = if (shellOk) "${instance.displayName} shell intact" else "Missing /bin/sh in rootfs",
                    status = if (shellOk) DiagnosticStatus.OK else DiagnosticStatus.FAIL,
                    canAutoFix = false
                )
            )
        }

        val phantomState = PhantomKillerHelper.isPhantomMonitoringEnabled(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            checks.add(
                DiagnosticCheck(
                    id = "phantom",
                    title = "Phantom Process Killer",
                    detail = when (phantomState) {
                        false -> "Disabled (safe)"
                        true -> "Active — Android may kill background apps"
                        null -> "Unknown (use Shizuku / Wireless ADB)"
                    },
                    status = if (phantomState == false) DiagnosticStatus.OK else DiagnosticStatus.WARN,
                    canAutoFix = false
                )
            )
        }

        return checks
    }

    fun autoFixAll(instance: InstalledInstance?): String {
        val fixed = mutableListOf<String>()
        val x11Tmp = runtimeEngine.x11TmpDir()
        PtyBridge.chmodPath(x11Tmp.absolutePath, 0x3FF)
        PtyBridge.chmodPath(File(x11Tmp, ".X11-unix").apply { mkdirs() }.absolutePath, 0x3FF)
        PtyBridge.chmodPath(File(x11Tmp, "runtime-root").apply { mkdirs() }.absolutePath, 0x1C0)
        PtyBridge.chmodPath(File(x11Tmp, ".3hp_outbox").apply { mkdirs() }.absolutePath, 0x3FF)
        PtyBridge.chmodPath(runtimeEngine.shmDir().absolutePath, 0x3FF)
        fixed.add("/tmp")

        val lock = File(x11Tmp, ".X0-lock")
        if (lock.exists() && lock.delete()) {
            fixed.add("X0-lock")
        }

        runtimeEngine.ensureProcStubs()
        fixed.add("proc_stubs")

        if (instance != null && !instance.family.isBsd) {
            val rootfs = runtimeEngine.rootfsDir(instance)
            val etc = File(rootfs, "etc").apply { mkdirs() }
            File(etc, "resolv.conf").writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n")
            fixed.add("resolv.conf")

            val pulseDir = File(etc, "pulse").apply { mkdirs() }
            File(pulseDir, "client.conf").writeText(
                "autospawn = no\ndefault-server = tcp:127.0.0.1:4713\nenable-shm = false\n"
            )
            fixed.add("pulse")

            File(rootfs, "run/dbus/pid").delete()
            appendBootLog(instance.instanceId, "Doctor auto-fix applied: ${fixed.joinToString(", ")}")
        }
        return "Fixed: ${fixed.joinToString(", ")}"
    }

    private fun probeTcp(host: String, port: Int, timeoutMs: Int): Boolean =
        runCatching {
            Socket().use { s ->
                s.connect(InetSocketAddress(host, port), timeoutMs)
                true
            }
        }.getOrDefault(false)

    companion object {
        private const val MAX_LOG_BYTES = 262_144L
    }
}
