package com.munumaJlu3m.linux3hp.core

import java.io.File
import java.util.concurrent.TimeUnit

object RootDetector {
    private val suPaths = listOf(
        "/system/bin/su",
        "/system/xbin/su",
        "/sbin/su",
        "/su/bin/su",
        "/data/adb/magisk/su",
        "/data/adb/ksu/bin/su",
        "/data/adb/ap/bin/su"
    )

    fun findSuBinary(): String? {
        for (path in suPaths) {
            val f = File(path)
            if (f.exists() && f.canExecute()) return path
        }
        return runCatching {
            val p = ProcessBuilder("which", "su").redirectErrorStream(true).start()
            val outBuf = StringBuilder()
            val reader = Thread {
                runCatching { outBuf.append(p.inputStream.bufferedReader().use { it.readText() }) }
            }.apply { isDaemon = true; start() }
            if (!p.waitFor(3, TimeUnit.SECONDS)) {
                p.destroyForcibly()
                return@runCatching null
            }
            reader.join(500L)
            val out = outBuf.toString().trim()
            if (p.exitValue() == 0 && out.isNotBlank()) out else null
        }.getOrNull()
    }

    fun isRootAvailable(): Boolean {
        val su = findSuBinary() ?: return false
        return runCatching {
            val p = ProcessBuilder(su, "-c", "id -u").redirectErrorStream(true).start()
            val outBuf = StringBuilder()
            val reader = Thread {
                runCatching { outBuf.append(p.inputStream.bufferedReader().use { it.readText() }) }
            }.apply { isDaemon = true; start() }
            if (!p.waitFor(5, TimeUnit.SECONDS)) {
                p.destroyForcibly()
                return@runCatching false
            }
            reader.join(500L)
            p.exitValue() == 0 && outBuf.toString().trim() == "0"
        }.getOrDefault(false)
    }
}
