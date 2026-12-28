package com.munumaJlu3m.linux3hp.core

import android.app.ActivityManager
import android.content.Context
import java.io.File

class ResourceMonitor(private val context: Context) {

    private var prevProcessTicks = 0L
    private var prevSampleWallMs = 0L
    private var prevRootPid: Int? = null

    fun sample(rootPid: Int?, currentFps: Float): ResourceSample {
        if (rootPid != prevRootPid) {
            prevRootPid = rootPid
            prevProcessTicks = 0L
            prevSampleWallMs = 0L
        }
        val now = System.currentTimeMillis()
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val totalRamMb = memInfo.totalMem / (1024f * 1024f)

        var rssKb = 0L
        var totalTicks = 0L
        if (rootPid != null && rootPid > 0) {
            val pids = collectProcessTreePids(rootPid)
            for (pid in pids) {
                rssKb += readVmRssKb(pid)
                totalTicks += readProcTicks(pid)
            }
        } else {
            val myPid = android.os.Process.myPid()
            rssKb = readVmRssKb(myPid)
            totalTicks = readProcTicks(myPid)
        }

        val cpus = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val cpuPercent = if (prevSampleWallMs > 0L && now > prevSampleWallMs) {
            val dtSec = (now - prevSampleWallMs) / 1000f
            val dTicks = (totalTicks - prevProcessTicks).coerceAtLeast(0L)
            val hz = 100f
            ((dTicks / hz) / (dtSec * cpus) * 100f).coerceIn(0f, 100f)
        } else {
            0f
        }
        prevProcessTicks = totalTicks
        prevSampleWallMs = now

        val ramUsedMb = if (rootPid != null && rootPid > 0) {
            rssKb / 1024f
        } else {
            (memInfo.totalMem - memInfo.availMem) / (1024f * 1024f)
        }

        return ResourceSample(
            timestampMillis = now,
            cpuPercent = cpuPercent,
            ramUsedMb = ramUsedMb,
            ramTotalMb = totalRamMb,
            fps = currentFps.coerceAtLeast(0f)
        )
    }

    fun reset() {
        prevProcessTicks = 0L
        prevSampleWallMs = 0L
        prevRootPid = null
    }

    private fun collectProcessTreePids(rootPid: Int): Set<Int> {
        val proc = File("/proc")
        val childrenMap = HashMap<Int, MutableList<Int>>()
        proc.listFiles()?.forEach { entry ->
            val pid = entry.name.toIntOrNull() ?: return@forEach
            val ppid = readPpid(pid) ?: return@forEach
            childrenMap.getOrPut(ppid) { mutableListOf() }.add(pid)
        }
        val result = LinkedHashSet<Int>()
        val queue = ArrayDeque<Int>()
        queue.addLast(rootPid)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (!result.add(current)) continue
            childrenMap[current]?.forEach { queue.addLast(it) }
        }
        return result
    }

    private fun readPpid(pid: Int): Int? =
        runCatching {
            val stat = File("/proc/$pid/stat").readText()
            val closeIdx = stat.lastIndexOf(')')
            if (closeIdx < 0) return null
            val fields = stat.substring(closeIdx + 2).trim().split(Regex("\\s+"))
            fields.getOrNull(1)?.toIntOrNull()
        }.getOrNull()

    private fun readProcTicks(pid: Int): Long =
        runCatching {
            val stat = File("/proc/$pid/stat").readText()
            val closeIdx = stat.lastIndexOf(')')
            if (closeIdx < 0) return 0L
            val fields = stat.substring(closeIdx + 2).trim().split(Regex("\\s+"))
            val utime = fields.getOrNull(11)?.toLongOrNull() ?: 0L
            val stime = fields.getOrNull(12)?.toLongOrNull() ?: 0L
            utime + stime
        }.getOrDefault(0L)

    private fun readVmRssKb(pid: Int): Long =
        runCatching {
            File("/proc/$pid/status").useLines { lines ->
                val line = lines.firstOrNull { it.startsWith("VmRSS:") } ?: return 0L
                line.substringAfter("VmRSS:").trim().substringBefore(' ').toLongOrNull() ?: 0L
            }
        }.getOrDefault(0L)
}
