package com.munumaJlu3m.linux3hp.core

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

data class PhantomKillerStatus(
    val android12Plus: Boolean,
    val shizukuInstalled: Boolean,
    val shizukuRunning: Boolean,
    val shizukuAuthorized: Boolean,
    val rootAvailable: Boolean,
    val monitoringEnabled: Boolean?
)

object PhantomKillerHelper {
    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    const val DISABLE_COMMAND =
        "device_config set_sync_disabled_for_tests persistent && " +
            "device_config put activity_manager max_phantom_processes 2147483647 && " +
            "settings put global settings_enable_monitor_phantom_procs false"

    fun inspect(context: Context, rootAvailable: Boolean): PhantomKillerStatus {
        val installed = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            }
            true
        }.getOrDefault(false)

        val running = runCatching { Shizuku.pingBinder() }.getOrDefault(false)
        val authorized = if (running) {
            runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)
        } else {
            false
        }

        return PhantomKillerStatus(
            android12Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
            shizukuInstalled = installed,
            shizukuRunning = running,
            shizukuAuthorized = authorized,
            rootAvailable = rootAvailable,
            monitoringEnabled = isPhantomMonitoringEnabled(context)
        )
    }

    fun isPhantomMonitoringEnabled(context: Context): Boolean? =
        runCatching {
            val value = Settings.Global.getInt(context.contentResolver, "settings_enable_monitor_phantom_procs")
            value != 0
        }.getOrNull()

    fun requestShizukuPermission(requestCode: Int = 3037): Boolean =
        runCatching {
            if (!Shizuku.pingBinder()) return false
            Shizuku.requestPermission(requestCode)
            true
        }.getOrDefault(false)

    fun applyViaShizuku(): Result<String> = runCatching {
        if (!Shizuku.pingBinder()) error("Shizuku service is not running")
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            error("Shizuku permission not granted")
        }
        val method = Shizuku::class.java.getDeclaredMethod(
            "newProcess",
            Array<String>::class.java,
            Array<String>::class.java,
            String::class.java
        ).apply { isAccessible = true }
        val proc = method.invoke(
            null,
            arrayOf("sh", "-c", DISABLE_COMMAND),
            null,
            null
        ) as Process
        val err = drainProcessError(proc)
        if (!proc.waitFor(10, TimeUnit.SECONDS)) {
            proc.destroyForcibly()
            error("Shizuku command timed out")
        }
        val code = proc.exitValue()
        if (code != 0) {
            error(err.ifBlank { "Exit code $code" })
        }
        "Applied via Shizuku"
    }

    fun applyViaRoot(): Result<String> = runCatching {
        val su = RootDetector.findSuBinary() ?: error("Root binary not found")
        val proc = ProcessBuilder(su, "-c", DISABLE_COMMAND).start()
        val err = drainProcessError(proc)
        if (!proc.waitFor(10, TimeUnit.SECONDS)) {
            proc.destroyForcibly()
            error("Root command timed out")
        }
        val code = proc.exitValue()
        if (code != 0) {
            error(err.ifBlank { "Exit code $code" })
        }
        "Applied via Root"
    }

    private fun drainProcessError(proc: Process): String {
        val outThread = Thread {
            runCatching { proc.inputStream.bufferedReader().use { it.readText() } }
        }.apply { isDaemon = true; start() }
        val err = runCatching { proc.errorStream.bufferedReader().use { it.readText().trim() } }.getOrDefault("")
        runCatching { outThread.join(1_000L) }
        return err
    }
}
