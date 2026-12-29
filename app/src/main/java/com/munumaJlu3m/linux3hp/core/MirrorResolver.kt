package com.munumaJlu3m.linux3hp.core

import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

class MirrorResolver {

    fun resolve(
        spec: DistroSpec,
        arch: DeviceArch,
        preferredLxcBase: String = LXC_STREAMS_BASE,
        autoFastestMirror: Boolean = true
    ): ResolvedArtifact {
        if (spec.isBuiltIn) {
            val assetPath = "rootfs/alpine-${arch.alpineAssetArch}.tgz"
            return ResolvedArtifact(
                url = "asset://$assetPath",
                isBundledAsset = true,
                assetPath = assetPath,
                archiveExtension = "tgz",
                releaseLabel = spec.release,
                expectedSha256 = null
            )
        }

        if (spec.family == DistroFamily.FREEBSD) {
            val rel = spec.lxcRelease
            val freebsdBase = if (autoFastestMirror) {
                MirrorBenchmark.probeFastestForKindBlocking(MirrorKind.FREEBSD).firstOrNull()?.trimEnd('/')
                    ?: FREEBSD_VM_BASE
            } else {
                FREEBSD_VM_BASE
            }
            val url = "$freebsdBase/$rel/${arch.freebsdDirArch}/Latest/" +
                "FreeBSD-$rel-${arch.freebsdArch}-ufs.qcow2.xz"
            return ResolvedArtifact(
                url = url,
                isBundledAsset = false,
                assetPath = null,
                archiveExtension = "qcow2.xz",
                releaseLabel = rel,
                expectedSha256 = null
            )
        }

        val lxcBases = if (autoFastestMirror) {
            (MirrorBenchmark.probeFastestForKindBlocking(MirrorKind.LXC) + MirrorBenchmark.lxcFallbackUrls(preferredLxcBase)).distinct()
        } else {
            MirrorBenchmark.lxcFallbackUrls(preferredLxcBase)
        }
        var lastError: Throwable? = null
        for (base in lxcBases) {
            try {
                val indexJson = fetchText("${base}streams/v1/images.json")
                if (spec.family == DistroFamily.NETBSD) {
                    val lxcDisk = parseLxcStreamsJson(
                        jsonText = indexJson,
                        distroAlias = spec.lxcAlias,
                        releaseAlias = spec.lxcRelease,
                        archLxc = arch.lxcArch,
                        preferredItemKeys = listOf("disk.qcow2"),
                        baseUrl = base
                    )
                    if (lxcDisk != null) return lxcDisk
                    break
                }
                val parsed = parseLxcStreamsJson(
                    jsonText = indexJson,
                    distroAlias = spec.lxcAlias,
                    releaseAlias = spec.lxcRelease,
                    archLxc = arch.lxcArch,
                    preferredItemKeys = listOf("root.tar.xz", "root.tar.gz"),
                    baseUrl = base
                )
                if (parsed != null) return parsed
            } catch (t: Throwable) {
                lastError = t
            }
        }

        if (spec.family == DistroFamily.NETBSD) {
            val netbsdBase = if (autoFastestMirror) {
                MirrorBenchmark.probeFastestForKindBlocking(MirrorKind.NETBSD).firstOrNull()?.trimEnd('/')
                    ?: NETBSD_CDN_BASE
            } else {
                NETBSD_CDN_BASE
            }
            val fallbackUrl = when (arch) {
                DeviceArch.ARM64 ->
                    "$netbsdBase/NetBSD-${spec.lxcRelease}/evbarm-aarch64/binary/gzimg/arm64.img.gz"
                DeviceArch.X86_64 ->
                    "$netbsdBase/NetBSD-${spec.lxcRelease}/images/NetBSD-${spec.lxcRelease}-amd64-live.img.gz"
            }
            return ResolvedArtifact(
                url = fallbackUrl,
                isBundledAsset = false,
                assetPath = null,
                archiveExtension = "img.gz",
                releaseLabel = spec.release,
                expectedSha256 = null
            )
        }

        if (lastError != null) throw lastError
        throw IOException("No image found for ${spec.name} ${spec.release} (${arch.lxcArch})")
    }

    fun downloadUrl(
        urlString: String,
        destFile: File,
        expectedSha256: String?,
        onProgress: (Long, Long) -> Unit,
        isCancelled: () -> Boolean
    ) {
        destFile.parentFile?.mkdirs()
        val tempFile = File(destFile.parentFile, "${destFile.name}.part")
        if (tempFile.exists()) tempFile.delete()

        val conn = openConnectionWithRedirects(urlString)
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IOException("HTTP $code downloading $urlString")
            }
            val total = conn.contentLengthLong
            val digest = MessageDigest.getInstance("SHA-256")
            var downloaded = 0L
            BufferedInputStream(conn.inputStream, 65_536).use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buffer = ByteArray(65_536)
                    while (true) {
                        if (isCancelled()) throw InterruptedException("Cancelled")
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (n == 0) continue
                        output.write(buffer, 0, n)
                        digest.update(buffer, 0, n)
                        downloaded += n
                        onProgress(downloaded, total)
                    }
                }
            }
            if (!expectedSha256.isNullOrBlank()) {
                val actualHex = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actualHex.equals(expectedSha256, ignoreCase = true)) {
                    tempFile.delete()
                    throw IOException("SHA-256 checksum mismatch")
                }
            }
            if (!tempFile.renameTo(destFile)) {
                tempFile.copyTo(destFile, overwrite = true)
                tempFile.delete()
            }
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        } finally {
            conn.disconnect()
        }
    }

    private fun openConnectionWithRedirects(initialUrl: String): HttpURLConnection {
        var currentUrl = initialUrl
        var redirects = 0
        while (redirects < 6) {
            val parsed = URL(currentUrl)
            val proto = parsed.protocol.lowercase()
            if (proto != "http" && proto != "https") {
                throw IOException("Unsupported protocol '$proto' for $currentUrl")
            }
            val conn = (parsed.openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000
                readTimeout = 30_000
                instanceFollowRedirects = false
                setRequestProperty("User-Agent", "3hpLinux/1.4.0")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) {
                    throw IOException("Missing redirect location for $currentUrl")
                }
                currentUrl = URL(parsed, location).toString()
                redirects++
                continue
            }
            return conn
        }
        throw IOException("Too many redirects for $initialUrl")
    }

    private fun fetchText(urlString: String): String {
        val conn = openConnectionWithRedirects(urlString)
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IOException("HTTP $code fetching $urlString")
            }
            return conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        const val LXC_STREAMS_BASE = "https://images.linuxcontainers.org/"
        const val LXC_STREAMS_INDEX = "https://images.linuxcontainers.org/streams/v1/images.json"
        const val FREEBSD_VM_BASE = "https://download.freebsd.org/releases/VM-IMAGES"
        const val NETBSD_CDN_BASE = "https://cdn.netbsd.org/pub/NetBSD"

        fun fastfetchReleaseUrl(arch: DeviceArch): String =
            "https://github.com/fastfetch-cli/fastfetch/releases/latest/download/fastfetch-linux-${arch.fastfetchArch}-polyfilled.tar.gz"

        fun parseLxcStreamsJson(
            jsonText: String,
            distroAlias: String,
            releaseAlias: String,
            archLxc: String,
            preferredItemKeys: List<String> = listOf("root.tar.xz", "root.tar.gz"),
            baseUrl: String = LXC_STREAMS_BASE
        ): ResolvedArtifact? {
            val root = JSONObject(jsonText)
            val products = root.optJSONObject("products") ?: return null
            val prefix = "$distroAlias:$releaseAlias:$archLxc:"
            val matchingKeys = buildList {
                val keys = products.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (key.startsWith(prefix)) add(key)
                }
            }
            val selectedKey = matchingKeys.firstOrNull { it == "${prefix}default" }
                ?: matchingKeys.firstOrNull { it == "${prefix}openrc" }
                ?: matchingKeys.firstOrNull()
                ?: return null

            val product = products.optJSONObject(selectedKey) ?: return null
            val versions = product.optJSONObject("versions") ?: return null
            val versionIds = buildList {
                val keys = versions.keys()
                while (keys.hasNext()) add(keys.next())
            }.sortedDescending()

            for (versionId in versionIds) {
                val versionObj = versions.optJSONObject(versionId) ?: continue
                val items = versionObj.optJSONObject("items") ?: continue
                for (itemKey in preferredItemKeys) {
                    val item = items.optJSONObject(itemKey) ?: continue
                    val path = item.optString("path")
                    if (path.isBlank()) continue
                    val normalizedPath = path.trimStart('/')
                    val sha256 = item.optString("sha256").takeIf { it.isNotBlank() }
                    val ext = when {
                        itemKey.endsWith(".tar.xz") -> "tar.xz"
                        itemKey.endsWith(".tar.gz") -> "tar.gz"
                        itemKey.endsWith(".qcow2") -> "qcow2"
                        else -> itemKey.substringAfterLast('.')
                    }
                    val normalizedBase = baseUrl.trimEnd('/') + "/"
                    return ResolvedArtifact(
                        url = normalizedBase + normalizedPath,
                        isBundledAsset = false,
                        assetPath = null,
                        archiveExtension = ext,
                        releaseLabel = versionId,
                        expectedSha256 = sha256
                    )
                }
            }
            return null
        }
    }
}
