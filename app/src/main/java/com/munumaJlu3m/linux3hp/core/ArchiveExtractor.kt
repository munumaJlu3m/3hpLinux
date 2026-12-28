package com.munumaJlu3m.linux3hp.core

import android.content.Context
import android.system.Os
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorInputStream
import org.tukaani.xz.XZInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files

class ArchiveExtractor(private val context: Context) {

    @Synchronized
    fun ensureXkbExtracted(): File {
        val xkbDir = File(context.filesDir, "xkb")
        val marker = File(xkbDir, ".ready")
        if (marker.exists()) return xkbDir
        xkbDir.deleteRecursively()
        xkbDir.mkdirs()
        context.assets.open("xkb.tgz").use { stream ->
            extractTarStream(
                rawStream = stream,
                totalBytes = 0L,
                archiveExtension = "tgz",
                targetDir = xkbDir,
                onProgress = {},
                isCancelled = { false }
            )
        }
        marker.writeText("ok")
        return xkbDir
    }

    fun extractFile(
        archiveFile: File,
        archiveExtension: String,
        targetDir: File,
        onProgress: (Float) -> Unit,
        isCancelled: () -> Boolean
    ) {
        val total = archiveFile.length().coerceAtLeast(1L)
        FileInputStream(archiveFile).use { fis ->
            extractTarStream(
                rawStream = fis,
                totalBytes = total,
                archiveExtension = archiveExtension,
                targetDir = targetDir,
                onProgress = onProgress,
                isCancelled = isCancelled
            )
        }
    }

    fun extractTarStream(
        rawStream: InputStream,
        totalBytes: Long,
        archiveExtension: String,
        targetDir: File,
        onProgress: (Float) -> Unit,
        isCancelled: () -> Boolean
    ) {
        if (!targetDir.exists() && !targetDir.mkdirs()) {
            throw IOException("Failed to create directory: ${targetDir.absolutePath}")
        }
        val targetCanonical = targetDir.canonicalPath
        val deferredPermissions = ArrayList<Pair<File, Int>>()
        val deferredHardLinks = ArrayList<Pair<File, File>>()

        val counted = CountingInputStream(BufferedInputStream(rawStream, 65_536)) { bytes ->
            if (isCancelled()) throw InterruptedException("Cancelled")
            if (totalBytes > 0L) {
                onProgress((bytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
            }
        }
        val decompressed: InputStream = when (archiveExtension.lowercase()) {
            "tgz", "tar.gz", "gz" -> GzipCompressorInputStream(counted)
            "txz", "tar.xz", "xz" -> XZInputStream(counted)
            else -> counted
        }

        TarArchiveInputStream(decompressed).use { tarIn ->
            val buffer = ByteArray(65_536)
            var entry: TarArchiveEntry? = tarIn.nextTarEntry
            while (entry != null) {
                if (isCancelled()) throw InterruptedException("Cancelled")
                val relName = normalizeTarPath(entry.name)
                if (relName != null) {
                    val dest = File(targetDir, relName)
                    if (entry.isSymbolicLink) {
                        val parent = dest.parentFile ?: targetDir
                        parent.mkdirs()
                        val parentCanonical = parent.canonicalPath
                        if (parentCanonical == targetCanonical ||
                            parentCanonical.startsWith(targetCanonical + File.separator)
                        ) {
                            deleteExisting(dest)
                            PtyBridge.symlinkPath(entry.linkName, dest.absolutePath)
                        }
                    } else if (dest.canonicalPath == targetCanonical ||
                        dest.canonicalPath.startsWith(targetCanonical + File.separator)
                    ) {
                        when {
                            entry.isDirectory -> {
                                dest.mkdirs()
                                deferredPermissions.add(dest to entry.mode)
                            }
                            entry.isLink -> {
                                val linkRel = normalizeTarPath(entry.linkName)
                                if (linkRel != null) {
                                    deferredHardLinks.add(dest to File(targetDir, linkRel))
                                }
                            }
                            entry.isFile -> {
                                dest.parentFile?.mkdirs()
                                deleteExisting(dest)
                                FileOutputStream(dest).use { out ->
                                    while (true) {
                                        if (isCancelled()) throw InterruptedException("Cancelled")
                                        val n = tarIn.read(buffer)
                                        if (n < 0) break
                                        if (n > 0) out.write(buffer, 0, n)
                                    }
                                }
                                applyMode(dest, entry.mode)
                            }
                        }
                    }
                }
                entry = tarIn.nextTarEntry
            }
        }

        for ((dest, linkTarget) in deferredHardLinks) {
            val targetPath = runCatching { linkTarget.canonicalPath }.getOrNull() ?: continue
            val destParent = runCatching { dest.parentFile?.canonicalPath }.getOrNull() ?: continue
            val targetInside = targetPath.startsWith(targetCanonical + File.separator)
            val destInside = destParent == targetCanonical || destParent.startsWith(targetCanonical + File.separator)
            if (targetInside && destInside && linkTarget.exists()) {
                dest.parentFile?.mkdirs()
                deleteExisting(dest)
                try {
                    Os.link(linkTarget.absolutePath, dest.absolutePath)
                } catch (_: Throwable) {
                    runCatching { linkTarget.copyTo(dest, overwrite = true) }
                }
            }
        }

        for ((dir, mode) in deferredPermissions.asReversed()) {
            applyMode(dir, mode)
        }
        onProgress(1f)
    }

    fun decompressRawImage(
        compressedFile: File,
        archiveExtension: String,
        outputFile: File,
        onProgress: (Float) -> Unit,
        isCancelled: () -> Boolean
    ) {
        outputFile.parentFile?.mkdirs()
        if (archiveExtension.lowercase() == "qcow2") {
            if (compressedFile.canonicalPath != outputFile.canonicalPath) {
                compressedFile.copyTo(outputFile, overwrite = true)
            }
            onProgress(1f)
            return
        }
        val totalBytes = compressedFile.length().coerceAtLeast(1L)
        FileInputStream(compressedFile).use { rawIn ->
            val tracked = CountingInputStream(BufferedInputStream(rawIn, 65_536)) { count ->
                if (isCancelled()) throw InterruptedException("Cancelled")
                onProgress((count.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
            }
            val decompressed: InputStream = when {
                archiveExtension.lowercase().endsWith(".xz") -> XZInputStream(tracked)
                archiveExtension.lowercase().endsWith(".gz") -> GzipCompressorInputStream(tracked)
                else -> tracked
            }
            decompressed.use { input ->
                FileOutputStream(outputFile).use { output ->
                    val buffer = ByteArray(131_072)
                    while (true) {
                        if (isCancelled()) throw InterruptedException("Cancelled")
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (n > 0) output.write(buffer, 0, n)
                    }
                }
            }
        }
        onProgress(1f)
    }

    fun extractBinaryFromTarGz(
        archiveFile: File,
        binaryName: String,
        outputFile: File
    ): Boolean {
        outputFile.parentFile?.mkdirs()
        FileInputStream(archiveFile).use { rawIn ->
            GzipCompressorInputStream(BufferedInputStream(rawIn, 32_768)).use { gz ->
                TarArchiveInputStream(gz).use { tarIn ->
                    val buffer = ByteArray(65_536)
                    var entry = tarIn.nextTarEntry
                    while (entry != null) {
                        if (entry.isFile && File(entry.name).name == binaryName) {
                            FileOutputStream(outputFile).use { out ->
                                while (true) {
                                    val n = tarIn.read(buffer)
                                    if (n < 0) break
                                    if (n > 0) out.write(buffer, 0, n)
                                }
                            }
                            applyMode(outputFile, 0x1ED)
                            return true
                        }
                        entry = tarIn.nextTarEntry
                    }
                }
            }
        }
        return false
    }

    private fun deleteExisting(file: File) {
        if (Files.isSymbolicLink(file.toPath()) || file.exists()) {
            file.deleteRecursively()
        }
    }

    private fun applyMode(file: File, mode: Int) {
        val masked = mode and 0x1FF
        if (masked > 0) {
            PtyBridge.chmodPath(file.absolutePath, masked)
        }
    }

    private class CountingInputStream(
        private val delegate: InputStream,
        private val onUpdate: (Long) -> Unit
    ) : InputStream() {
        private var count = 0L
        private var lastReported = 0L

        override fun read(): Int {
            val b = delegate.read()
            if (b >= 0) advance(1L)
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = delegate.read(b, off, len)
            if (n > 0) advance(n.toLong())
            return n
        }

        private fun advance(delta: Long) {
            count += delta
            if (count - lastReported >= 262_144L) {
                lastReported = count
                onUpdate(count)
            }
        }

        override fun close() {
            delegate.close()
        }
    }

    companion object {
        fun normalizeTarPath(raw: String): String? {
            var s = raw.replace('\\', '/').trimStart('/')
            while (s.startsWith("./")) {
                s = s.substring(2).trimStart('/')
            }
            s = s.trimEnd('/')
            if (s.isEmpty() || s == ".") return null
            val segments = s.split('/')
            if (segments.any { it == ".." || it.isEmpty() }) return null
            return segments.joinToString("/")
        }
    }
}
