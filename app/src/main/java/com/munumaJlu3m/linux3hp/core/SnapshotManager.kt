package com.munumaJlu3m.linux3hp.core

import android.content.Context
import android.system.Os
import com.github.luben.zstd.ZstdInputStream
import com.github.luben.zstd.ZstdOutputStream
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicLong

class SnapshotManager(
    private val context: Context,
    private val settingsStore: SettingsStore,
    private val runtimeEngine: RuntimeEngine
) {
    fun snapshotsRoot(): File = File(context.filesDir, "snapshots").apply { mkdirs() }

    fun instanceSnapshotsDir(instanceId: String): File =
        File(snapshotsRoot(), instanceId).apply { mkdirs() }

    fun createSnapshot(
        instance: InstalledInstance,
        label: String,
        onProgress: (Float) -> Unit
    ): SnapshotEntry {
        val snapId = "snap_${System.currentTimeMillis()}"
        val cleanLabel = label.trim().ifBlank { "Snapshot" }
        val outFile = File(instanceSnapshotsDir(instance.instanceId), "$snapId.tar.zst")
        val srcDir = runtimeEngine.instanceDir(instance)
        try {
            FileOutputStream(outFile).use { fos ->
                exportInstanceToStream(
                    instance = instance,
                    srcDir = srcDir,
                    outputStream = fos,
                    compressionLevel = 3,
                    onProgress = onProgress
                )
            }
        } catch (t: Throwable) {
            outFile.delete()
            throw t
        }
        return SnapshotEntry(
            id = snapId,
            name = cleanLabel,
            createdAtMillis = System.currentTimeMillis(),
            sizeBytes = outFile.length(),
            archivePath = outFile.absolutePath
        )
    }

    fun restoreSnapshot(
        instance: InstalledInstance,
        snapshot: SnapshotEntry,
        onProgress: (Float) -> Unit
    ) {
        val archiveFile = File(snapshot.archivePath)
        if (!archiveFile.exists()) {
            throw IllegalStateException("Snapshot archive missing")
        }
        val targetDir = runtimeEngine.instanceDir(instance)
        val staging = File(targetDir.parentFile, "${instance.instanceId}_restore_tmp")
        val backup = File(targetDir.parentFile, "${instance.instanceId}_restore_bak")
        staging.deleteRecursively()
        backup.deleteRecursively()
        staging.mkdirs()

        try {
            FileInputStream(archiveFile).use { fis ->
                importArchiveStream(
                    inputStream = fis,
                    totalBytes = archiveFile.length().coerceAtLeast(1L),
                    targetDir = staging,
                    onProgress = onProgress
                )
            }
            File(staging, METADATA_ENTRY).delete()
            val hadTarget = targetDir.exists()
            if (hadTarget && !targetDir.renameTo(backup)) {
                throw IllegalStateException("Failed to swap existing container directory")
            }
            if (!staging.renameTo(targetDir)) {
                runCatching {
                    staging.copyRecursively(targetDir, overwrite = true)
                    staging.deleteRecursively()
                }.onFailure { err ->
                    targetDir.deleteRecursively()
                    if (hadTarget) backup.renameTo(targetDir)
                    throw err
                }
            }
            backup.deleteRecursively()
        } catch (t: Throwable) {
            staging.deleteRecursively()
            if (!targetDir.exists() && backup.exists()) {
                backup.renameTo(targetDir)
            }
            throw t
        }
    }

    fun exportToUriStream(
        instance: InstalledInstance,
        outputStream: OutputStream,
        onProgress: (Float) -> Unit
    ) {
        val srcDir = runtimeEngine.instanceDir(instance)
        exportInstanceToStream(
            instance = instance,
            srcDir = srcDir,
            outputStream = outputStream,
            compressionLevel = 3,
            onProgress = onProgress
        )
    }

    fun importFromStream(
        inputStream: InputStream,
        newInstanceId: String,
        targetDir: File,
        onProgress: (Float) -> Unit
    ): InstalledInstance {
        val staging = File(targetDir.parentFile, "${newInstanceId}_import_tmp")
        staging.deleteRecursively()
        staging.mkdirs()

        try {
            importArchiveStream(
                inputStream = inputStream,
                totalBytes = 0L,
                targetDir = staging,
                onProgress = onProgress
            )
            val metaFile = File(staging, METADATA_ENTRY)
            val parsedMeta = if (metaFile.exists()) {
                runCatching {
                    val obj = JSONObject(metaFile.readText())
                    settingsStore.deserializeInstance(obj)
                }.getOrNull()
            } else {
                null
            }
            metaFile.delete()
            targetDir.deleteRecursively()
            if (!staging.renameTo(targetDir)) {
                staging.copyRecursively(targetDir, overwrite = true)
                staging.deleteRecursively()
            }
            val now = System.currentTimeMillis()
            val base = parsedMeta ?: InstalledInstance(
                instanceId = newInstanceId,
                distroId = "alpine",
                displayName = "Imported System",
                distroName = "Linux",
                release = "",
                family = DistroFamily.APK,
                arch = DeviceArch.detect(),
                desktopEnv = DesktopEnv.CLI,
                browser = StarterBrowser.NONE,
                shell = ShellOption.SH,
                terminal = TerminalOption.XTERM,
                gpuBackend = GpuBackend.LLVMPIPE,
                runtimeBackend = RuntimeBackend.PROOT,
                quotaGb = 8,
                fastfetchInstalled = false,
                createdAtMillis = now,
                lastLaunchedAtMillis = 0L,
                totalUsageMillis = 0L,
                launchCount = 0L
            )
            return base.copy(
                instanceId = newInstanceId,
                displayName = "${base.displayName} (Imported)",
                createdAtMillis = now,
                status = DistroStatus.INSTALLED,
                progress = 1f,
                snapshots = emptyList(),
                storageLocation = StorageLocation.INTERNAL,
                externalRootPath = null,
                isSuspended = false,
                quotaExceeded = false
            )
        } catch (t: Throwable) {
            staging.deleteRecursively()
            throw t
        }
    }

    fun deleteSnapshot(snapshot: SnapshotEntry) {
        File(snapshot.archivePath).delete()
    }

    fun deleteAllSnapshots(instanceId: String) {
        File(snapshotsRoot(), instanceId).deleteRecursively()
    }

    fun compressedArchiveFile(instance: InstalledInstance): File =
        File(runtimeEngine.instanceDir(instance), COMPRESSED_ARCHIVE_NAME)

    fun compressInstance(
        instance: InstalledInstance,
        isCancelled: () -> Boolean,
        onProgress: (Float) -> Unit
    ): Long {
        val instDir = runtimeEngine.instanceDir(instance)
        val archiveFile = File(instDir, COMPRESSED_ARCHIVE_NAME)
        val tempArchive = File(instDir, "$COMPRESSED_ARCHIVE_NAME.part")
        tempArchive.delete()
        try {
            FileOutputStream(tempArchive).use { fos ->
                exportInstanceToStream(
                    instance = instance,
                    srcDir = instDir,
                    outputStream = fos,
                    compressionLevel = 6,
                    onProgress = onProgress,
                    skipNames = setOf("proot_tmp", COMPRESSED_ARCHIVE_NAME, "$COMPRESSED_ARCHIVE_NAME.part"),
                    isCancelled = isCancelled
                )
            }
            if (isCancelled()) throw InterruptedException("Cancelled")
            if (!tempArchive.exists() || tempArchive.length() <= 64L) {
                throw IllegalStateException("Compressed archive is empty")
            }
            if (isCancelled()) throw InterruptedException("Cancelled")
            if (archiveFile.exists()) archiveFile.delete()
            if (!tempArchive.renameTo(archiveFile)) {
                tempArchive.copyTo(archiveFile, overwrite = true)
                tempArchive.delete()
            }
            instDir.listFiles()?.forEach { child ->
                if (child.name != COMPRESSED_ARCHIVE_NAME) {
                    child.deleteRecursively()
                }
            }
            return archiveFile.length()
        } catch (t: Throwable) {
            tempArchive.delete()
            throw t
        }
    }

    fun decompressInstance(
        instance: InstalledInstance,
        isCancelled: () -> Boolean,
        onProgress: (Float) -> Unit
    ) {
        val instDir = runtimeEngine.instanceDir(instance)
        val archiveFile = File(instDir, COMPRESSED_ARCHIVE_NAME)
        if (!archiveFile.exists()) {
            throw IllegalStateException("Compressed archive missing")
        }
        val staging = File(instDir.parentFile, "${instance.instanceId}_decomp_tmp")
        staging.deleteRecursively()
        staging.mkdirs()
        try {
            FileInputStream(archiveFile).use { fis ->
                importArchiveStream(
                    inputStream = fis,
                    totalBytes = archiveFile.length().coerceAtLeast(1L),
                    targetDir = staging,
                    onProgress = onProgress,
                    isCancelled = isCancelled
                )
            }
            File(staging, METADATA_ENTRY).delete()
            staging.listFiles()?.forEach { child ->
                val dest = File(instDir, child.name)
                if (dest.exists() || Files.isSymbolicLink(dest.toPath())) {
                    dest.deleteRecursively()
                }
                if (!child.renameTo(dest)) {
                    child.copyRecursively(dest, overwrite = true)
                    child.deleteRecursively()
                }
            }
            staging.deleteRecursively()
            archiveFile.delete()
        } catch (t: Throwable) {
            staging.deleteRecursively()
            throw t
        }
    }

    private fun exportInstanceToStream(
        instance: InstalledInstance,
        srcDir: File,
        outputStream: OutputStream,
        compressionLevel: Int,
        onProgress: (Float) -> Unit,
        skipNames: Set<String> = setOf("proot_tmp"),
        isCancelled: () -> Boolean = { false }
    ) {
        val entries = mutableListOf<File>()
        var totalSize = 0L
        val stack = ArrayDeque<File>()
        stack.addLast(srcDir)
        while (stack.isNotEmpty()) {
            if (isCancelled()) throw InterruptedException("Cancelled")
            val f = stack.removeLast()
            if (f != srcDir) {
                entries.add(f)
                if (!Files.isSymbolicLink(f.toPath()) && f.isFile) {
                    totalSize += f.length()
                }
            }
            if (!Files.isSymbolicLink(f.toPath()) && f.isDirectory) {
                f.listFiles()?.forEach { child ->
                    if (child.name !in skipNames) {
                        stack.addLast(child)
                    }
                }
            }
        }
        val safeTotal = totalSize.coerceAtLeast(1L)
        var writtenBytes = 0L
        val rootPath = srcDir.canonicalPath

        BufferedOutputStream(outputStream, 65_536).use { buffered ->
            ZstdOutputStream(buffered, compressionLevel).use { zstd ->
                TarArchiveOutputStream(zstd).use { tarOut ->
                    tarOut.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                    tarOut.setBigNumberMode(TarArchiveOutputStream.BIGNUMBER_POSIX)

                    val metaBytes = settingsStore.serializeInstance(instance).toString().toByteArray()
                    val metaEntry = TarArchiveEntry(METADATA_ENTRY).apply {
                        size = metaBytes.size.toLong()
                        mode = 0x1A4
                    }
                    tarOut.putArchiveEntry(metaEntry)
                    tarOut.write(metaBytes)
                    tarOut.closeArchiveEntry()

                    val buffer = ByteArray(65_536)
                    for (file in entries) {
                        if (isCancelled()) throw InterruptedException("Cancelled")
                        val rel = file.absolutePath.removePrefix(srcDir.absolutePath).trimStart('/')
                        if (rel.isEmpty() || rel.split('/').any { it == ".." }) continue
                        val path = file.toPath()
                        when {
                            Files.isSymbolicLink(path) -> {
                                val target = runCatching { Files.readSymbolicLink(path).toString() }.getOrNull() ?: continue
                                val entry = TarArchiveEntry(rel, TarArchiveEntry.LF_SYMLINK).apply {
                                    linkName = target
                                }
                                tarOut.putArchiveEntry(entry)
                                tarOut.closeArchiveEntry()
                            }
                            file.isDirectory -> {
                                val mode = readPosixMode(file.absolutePath, 0x1ED)
                                val entry = TarArchiveEntry("$rel/").apply { this.mode = mode }
                                tarOut.putArchiveEntry(entry)
                                tarOut.closeArchiveEntry()
                            }
                            file.isFile -> {
                                if (!file.canonicalPath.startsWith(rootPath + File.separator)) continue
                                val mode = readPosixMode(file.absolutePath, 0x1A4)
                                val entry = TarArchiveEntry(rel).apply {
                                    size = file.length()
                                    this.mode = mode
                                }
                                tarOut.putArchiveEntry(entry)
                                FileInputStream(file).use { input ->
                                    while (true) {
                                        val n = input.read(buffer)
                                        if (n <= 0) break
                                        tarOut.write(buffer, 0, n)
                                        writtenBytes += n
                                    }
                                }
                                tarOut.closeArchiveEntry()
                                onProgress((writtenBytes.toFloat() / safeTotal.toFloat()).coerceIn(0f, 0.99f))
                            }
                        }
                    }
                    tarOut.finish()
                }
            }
        }
        onProgress(1f)
    }

    private fun importArchiveStream(
        inputStream: InputStream,
        totalBytes: Long,
        targetDir: File,
        onProgress: (Float) -> Unit,
        isCancelled: () -> Boolean = { false }
    ) {
        val targetCanonical = targetDir.canonicalPath
        val deferredDirs = ArrayList<Pair<File, Int>>()
        val deferredHardLinks = ArrayList<Pair<File, File>>()
        val readCounter = AtomicLong(0L)

        val counted = object : InputStream() {
            override fun read(): Int {
                val b = inputStream.read()
                if (b >= 0) tick(1)
                return b
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                val n = inputStream.read(b, off, len)
                if (n > 0) tick(n.toLong())
                return n
            }

            private fun tick(delta: Long) {
                val v = readCounter.addAndGet(delta)
                if (totalBytes > 0L && (v and 0x3FFFFL) == 0L) {
                    onProgress((v.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f))
                }
            }

            override fun close() {
                inputStream.close()
            }
        }

        BufferedInputStream(counted, 65_536).use { buffered ->
            ZstdInputStream(buffered).use { zstd ->
                TarArchiveInputStream(zstd).use { tarIn ->
                    val buffer = ByteArray(65_536)
                    var entry = tarIn.nextTarEntry
                    while (entry != null) {
                        if (isCancelled()) throw InterruptedException("Cancelled")
                        val rel = ArchiveExtractor.normalizeTarPath(entry.name)
                        if (rel != null) {
                            val dest = File(targetDir, rel)
                            if (entry.isSymbolicLink) {
                                val parent = dest.parentFile ?: targetDir
                                parent.mkdirs()
                                val parentCanonical = parent.canonicalPath
                                if (parentCanonical == targetCanonical ||
                                    parentCanonical.startsWith(targetCanonical + File.separator)
                                ) {
                                    if (Files.isSymbolicLink(dest.toPath()) || dest.exists()) dest.deleteRecursively()
                                    PtyBridge.symlinkPath(entry.linkName, dest.absolutePath)
                                }
                            } else if (dest.canonicalPath == targetCanonical ||
                                dest.canonicalPath.startsWith(targetCanonical + File.separator)
                            ) {
                                when {
                                    entry.isDirectory -> {
                                        dest.mkdirs()
                                        deferredDirs.add(dest to entry.mode)
                                    }
                                    entry.isLink -> {
                                        val linkRel = ArchiveExtractor.normalizeTarPath(entry.linkName)
                                        if (linkRel != null) {
                                            deferredHardLinks.add(dest to File(targetDir, linkRel))
                                        }
                                    }
                                    entry.isFile -> {
                                        dest.parentFile?.mkdirs()
                                        if (Files.isSymbolicLink(dest.toPath()) || dest.exists()) dest.deleteRecursively()
                                        FileOutputStream(dest).use { out ->
                                            while (true) {
                                                val n = tarIn.read(buffer)
                                                if (n < 0) break
                                                if (n > 0) out.write(buffer, 0, n)
                                            }
                                        }
                                        val mode = entry.mode and 0x1FF
                                        if (mode > 0) PtyBridge.chmodPath(dest.absolutePath, mode)
                                    }
                                }
                            }
                        }
                        entry = tarIn.nextTarEntry
                    }
                }
            }
        }
        for ((dest, linkTarget) in deferredHardLinks) {
            val targetPath = runCatching { linkTarget.canonicalPath }.getOrNull() ?: continue
            val destParent = runCatching { dest.parentFile?.canonicalPath }.getOrNull() ?: continue
            val targetInside = targetPath.startsWith(targetCanonical + File.separator)
            val destInside = destParent == targetCanonical || destParent.startsWith(targetCanonical + File.separator)
            if (targetInside && destInside && linkTarget.exists()) {
                dest.parentFile?.mkdirs()
                if (Files.isSymbolicLink(dest.toPath()) || dest.exists()) dest.deleteRecursively()
                try {
                    Os.link(linkTarget.absolutePath, dest.absolutePath)
                } catch (_: Throwable) {
                    runCatching { linkTarget.copyTo(dest, overwrite = true) }
                }
            }
        }
        deferredDirs.asReversed().forEach { (dir, mode) ->
            val masked = mode and 0x1FF
            if (masked > 0) PtyBridge.chmodPath(dir.absolutePath, masked)
        }
        onProgress(1f)
    }

    private fun readPosixMode(path: String, fallback: Int): Int =
        runCatching { Os.lstat(path).st_mode and 0x1FF }.getOrDefault(fallback)

    companion object {
        const val METADATA_ENTRY = ".3hplinux_meta.json"
        const val COMPRESSED_ARCHIVE_NAME = "compressed.tar.zst"
    }
}
