package com.munumaJlu3m.linux3hp.core

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.system.Os
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.nio.file.Files

data class StorageBreakdown(
    val containersBytes: Long = 0L,
    val snapshotsBytes: Long = 0L,
    val qemuRuntimeBytes: Long = 0L,
    val cacheBytes: Long = 0L,
    val appCodeBytes: Long = 0L
) {
    val totalBytes: Long
        get() = containersBytes + snapshotsBytes + qemuRuntimeBytes + cacheBytes + appCodeBytes
}

data class StorageVolumeOption(
    val location: StorageLocation,
    val label: String,
    val path: String,
    val freeBytes: Long,
    val isRemovable: Boolean
)

class StorageManager(private val context: Context) {

    fun availableVolumes(): List<StorageVolumeOption> {
        val list = mutableListOf<StorageVolumeOption>()
        val internalDir = context.filesDir
        list.add(
            StorageVolumeOption(
                location = StorageLocation.INTERNAL,
                label = "Phone",
                path = internalDir.absolutePath,
                freeBytes = statFreeBytes(internalDir),
                isRemovable = false
            )
        )

        val seenMounts = mutableSetOf<String>()
        runCatching { internalDir.canonicalPath }.getOrNull()?.let(seenMounts::add)

        val externalDirs = context.getExternalFilesDirs(null).filterNotNull()
        externalDirs.forEach { dir ->
            val path = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            if (path.startsWith("/storage/emulated/") || path.startsWith("/data/")) return@forEach
            val removable = runCatching { Environment.isExternalStorageRemovable(dir) }.getOrDefault(false)
            if (!removable) return@forEach
            if (!seenMounts.add(path)) return@forEach
            val total = statTotalBytes(dir)
            if (total <= 0L) return@forEach
            val label = if (list.count { it.isRemovable } == 0) {
                "microSD"
            } else {
                "microSD ${list.count { it.isRemovable } + 1}"
            }
            list.add(
                StorageVolumeOption(
                    location = StorageLocation.EXTERNAL,
                    label = label,
                    path = dir.absolutePath,
                    freeBytes = statFreeBytes(dir),
                    isRemovable = true
                )
            )
        }
        return list
    }

    fun defaultExternalRoot(): File? {
        val dirs = context.getExternalFilesDirs(null).filterNotNull()
        return dirs.firstOrNull { dir ->
            val path = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            !path.startsWith("/storage/emulated/") &&
                !path.startsWith("/data/") &&
                runCatching { Environment.isExternalStorageRemovable(dir) }.getOrDefault(false)
        }
    }

    fun statTotalBytes(dir: File): Long =
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            StatFs(dir.absolutePath).totalBytes
        }.getOrDefault(0L)

    fun statFreeBytes(dir: File): Long =
        runCatching {
            if (!dir.exists()) dir.mkdirs()
            StatFs(dir.absolutePath).availableBytes
        }.getOrDefault(0L)

    fun resolveTreeUriToPath(uri: Uri): String? {
        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(uri)
            val parts = docId.split(":")
            if (parts.isEmpty()) return null
            val volume = parts[0]
            val rel = if (parts.size > 1) parts[1] else ""
            val base = if (volume.equals("primary", ignoreCase = true)) {
                Environment.getExternalStorageDirectory().absolutePath
            } else {
                val candidate = File("/storage/$volume")
                if (candidate.exists()) candidate.absolutePath else return null
            }
            if (rel.isBlank()) base else "$base/$rel"
        }.getOrNull()
    }

    fun quickFolderPresets(): List<SharedFolder> {
        val base = Environment.getExternalStorageDirectory()
        val candidates = listOf(
            "Downloads" to Environment.DIRECTORY_DOWNLOADS,
            "Documents" to Environment.DIRECTORY_DOCUMENTS,
            "Pictures" to Environment.DIRECTORY_PICTURES,
            "Music" to Environment.DIRECTORY_MUSIC
        )
        return candidates.mapNotNull { (title, dirType) ->
            val f = File(base, dirType)
            if (f.exists()) {
                SharedFolder(
                    id = "preset_${title.lowercase()}",
                    name = title,
                    hostPath = f.absolutePath,
                    guestMountName = title.lowercase()
                )
            } else {
                null
            }
        }
    }

    fun syncSafFolderIntoBridge(uri: Uri, bridgeDir: File) {
        bridgeDir.mkdirs()
        val bridgeCanon = bridgeDir.canonicalPath + File.separator
        val tree = DocumentFile.fromTreeUri(context, uri) ?: return
        tree.listFiles().forEach { child ->
            val rawName = child.name ?: return@forEach
            val name = ShareBridge.sanitizeFileName(rawName)
            val dest = File(bridgeDir, name)
            if (!dest.canonicalPath.startsWith(bridgeCanon)) return@forEach
            if (child.isDirectory) {
                syncDocumentDir(child, dest)
            } else if (child.isFile) {
                context.contentResolver.openInputStream(child.uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                }
            }
        }
    }

    private fun syncDocumentDir(doc: DocumentFile, target: File) {
        target.mkdirs()
        val targetCanon = target.canonicalPath + File.separator
        doc.listFiles().forEach { child ->
            val rawName = child.name ?: return@forEach
            val name = ShareBridge.sanitizeFileName(rawName)
            val dest = File(target, name)
            if (!dest.canonicalPath.startsWith(targetCanon)) return@forEach
            if (child.isDirectory) {
                syncDocumentDir(child, dest)
            } else if (child.isFile) {
                context.contentResolver.openInputStream(child.uri)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                }
            }
        }
    }

    fun copyDirectoryPreservingLinks(
        src: File,
        dst: File,
        skipNames: Set<String> = emptySet(),
        isCancelled: () -> Boolean = { false }
    ) {
        if (!src.exists()) return
        if (isCancelled()) throw InterruptedException("Cancelled")
        dst.mkdirs()
        src.listFiles()?.forEach { child ->
            if (isCancelled()) throw InterruptedException("Cancelled")
            if (child.name in skipNames) return@forEach
            val target = File(dst, child.name)
            val srcPath = child.toPath()
            if (Files.isSymbolicLink(srcPath)) {
                val linkTarget = Files.readSymbolicLink(srcPath).toString()
                if (Files.isSymbolicLink(target.toPath()) || target.exists()) target.deleteRecursively()
                PtyBridge.symlinkPath(linkTarget, target.absolutePath)
            } else if (child.isDirectory) {
                copyDirectoryPreservingLinks(child, target, skipNames, isCancelled)
                val mode = runCatching { Os.lstat(child.absolutePath).st_mode and 0x1FF }.getOrDefault(0)
                if (mode > 0) PtyBridge.chmodPath(target.absolutePath, mode)
            } else if (child.isFile) {
                child.copyTo(target, overwrite = true)
                val mode = runCatching { Os.lstat(child.absolutePath).st_mode and 0x1FF }.getOrDefault(0)
                if (mode > 0) {
                    PtyBridge.chmodPath(target.absolutePath, mode)
                } else if (child.canExecute()) {
                    PtyBridge.chmodPath(target.absolutePath, 0x1ED)
                }
            }
        }
    }

    fun computeAppStorage(
        instances: List<InstalledInstance>,
        runtimeEngine: RuntimeEngine
    ): StorageBreakdown {
        val containersBytes = instances.sumOf { inst ->
            if (inst.isCompressed && inst.compressedBytes > 0L) inst.compressedBytes else dirSize(runtimeEngine.instanceDir(inst))
        }
        val snapshotsBytes = dirSize(File(context.filesDir, "snapshots"))
        val qemuBytes = dirSize(File(context.filesDir, "qemu_runtime"))
        val cacheBytes = dirSize(context.cacheDir) + (context.externalCacheDir?.let(::dirSize) ?: 0L)
        val apkBytes = runCatching {
            val src = context.applicationInfo.sourceDir
            val splitDirs = context.applicationInfo.splitSourceDirs.orEmpty()
            var total = File(src).length()
            splitDirs.forEach { total += File(it).length() }
            val driversBytes = dirSize(File(context.filesDir, "gpu_drivers"))
            total + driversBytes
        }.getOrDefault(0L)
        return StorageBreakdown(
            containersBytes = containersBytes,
            snapshotsBytes = snapshotsBytes,
            qemuRuntimeBytes = qemuBytes,
            cacheBytes = cacheBytes,
            appCodeBytes = apkBytes
        )
    }

    fun clearAppCaches(): Long {
        val before = dirSize(context.cacheDir) + (context.externalCacheDir?.let(::dirSize) ?: 0L)
        runCatching { File(context.cacheDir, "downloads").deleteRecursively() }
        runCatching { File(context.cacheDir, "sftp_upload").deleteRecursively() }
        runCatching { File(context.cacheDir, "sftp_share").deleteRecursively() }
        context.cacheDir.listFiles()?.forEach { f ->
            if (f.name != "xkb") runCatching { f.deleteRecursively() }
        }
        context.externalCacheDir?.listFiles()?.forEach { runCatching { it.deleteRecursively() } }
        val after = dirSize(context.cacheDir) + (context.externalCacheDir?.let(::dirSize) ?: 0L)
        return (before - after).coerceAtLeast(0L)
    }

    fun cleanInstanceCache(instance: InstalledInstance, runtimeEngine: RuntimeEngine): Long {
        val instDir = runtimeEngine.instanceDir(instance)
        val before = dirSize(instDir)
        val rootfs = runtimeEngine.rootfsDir(instance)
        val relTargets = listOf(
            "var/cache/apk",
            "var/cache/apt/archives",
            "var/cache/pacman/pkg",
            "var/cache/dnf",
            "var/cache/yum",
            "var/cache/zypp/packages",
            "var/cache/xbps",
            "root/.cache/thumbnails",
            "tmp"
        )
        runCatching { File(instDir, "proot_tmp").listFiles()?.forEach { it.deleteRecursively() } }
        if (!instance.family.isBsd && rootfs.exists()) {
            relTargets.forEach { rel ->
                val dir = File(rootfs, rel)
                if (dir.exists()) {
                    dir.listFiles()?.forEach { child ->
                        if (rel == "tmp" && (child.name == ".X11-unix" || child.name == ".ICE-unix" || child.name == ".3hp_outbox" || child.name == "runtime-root")) {
                            return@forEach
                        }
                        runCatching { child.deleteRecursively() }
                    }
                }
            }
        }
        val after = dirSize(instDir)
        return (before - after).coerceAtLeast(0L)
    }

    private fun dirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        var sum = 0L
        val stack = ArrayDeque<File>()
        stack.addLast(dir)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            if (Files.isSymbolicLink(current.toPath())) continue
            if (current.isFile) {
                sum += current.length()
            } else if (current.isDirectory) {
                current.listFiles()?.forEach { stack.addLast(it) }
            }
        }
        return sum
    }

    fun moveInstanceDirectory(src: File, dst: File): Boolean {
        val srcCanon = src.canonicalPath
        val dstCanon = dst.canonicalPath
        if (srcCanon == dstCanon) return true
        if (dstCanon.startsWith(srcCanon + File.separator)) return false
        dst.parentFile?.mkdirs()
        dst.deleteRecursively()
        if (src.renameTo(dst)) return true
        return runCatching {
            copyDirectoryPreservingLinks(src, dst, skipNames = setOf("proot_tmp"))
            src.deleteRecursively()
            true
        }.getOrElse {
            dst.deleteRecursively()
            false
        }
    }

    fun sanitizeMountName(raw: String): String {
        val cleaned = raw.lowercase().replace(Regex("[^a-z0-9_-]"), "_").trim('_')
        return cleaned.ifBlank { "shared" }
    }
}
