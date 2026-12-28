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

    fun copyDirectoryPreservingLinks(src: File, dst: File, skipNames: Set<String> = emptySet()) {
        if (!src.exists()) return
        dst.mkdirs()
        src.listFiles()?.forEach { child ->
            if (child.name in skipNames) return@forEach
            val target = File(dst, child.name)
            val srcPath = child.toPath()
            if (Files.isSymbolicLink(srcPath)) {
                val linkTarget = Files.readSymbolicLink(srcPath).toString()
                if (Files.isSymbolicLink(target.toPath()) || target.exists()) target.deleteRecursively()
                PtyBridge.symlinkPath(linkTarget, target.absolutePath)
            } else if (child.isDirectory) {
                copyDirectoryPreservingLinks(child, target, skipNames)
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
