package com.munumaJlu3m.linux3hp.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

object MirrorBenchmark {

    @Volatile
    private var lastResults: List<MirrorEndpoint> = emptyList()
    @Volatile
    private var lastBenchmarkAtMs: Long = 0L

    fun defaultMirrors(): List<MirrorEndpoint> = listOf(
        MirrorEndpoint(
            id = "lxc_official",
            name = "LinuxContainers (EU/Global)",
            baseUrl = "https://images.linuxcontainers.org/",
            probeUrl = "https://images.linuxcontainers.org/streams/v1/images.json",
            kind = MirrorKind.LXC
        ),
        MirrorEndpoint(
            id = "lxc_tuna",
            name = "TUNA Tsinghua (Asia)",
            baseUrl = "https://mirrors.tuna.tsinghua.edu.cn/lxc-images/",
            probeUrl = "https://mirrors.tuna.tsinghua.edu.cn/lxc-images/streams/v1/images.json",
            kind = MirrorKind.LXC
        ),
        MirrorEndpoint(
            id = "lxc_bfsu",
            name = "BFSU Mirror (Asia)",
            baseUrl = "https://mirrors.bfsu.edu.cn/lxc-images/",
            probeUrl = "https://mirrors.bfsu.edu.cn/lxc-images/streams/v1/images.json",
            kind = MirrorKind.LXC
        ),
        MirrorEndpoint(
            id = "alpine_cdn",
            name = "Alpine Global CDN",
            baseUrl = "https://dl-cdn.alpinelinux.org/alpine/",
            probeUrl = "https://dl-cdn.alpinelinux.org/alpine/",
            kind = MirrorKind.ALPINE
        ),
        MirrorEndpoint(
            id = "alpine_kernel",
            name = "kernel.org Alpine",
            baseUrl = "https://mirrors.edge.kernel.org/alpine/",
            probeUrl = "https://mirrors.edge.kernel.org/alpine/",
            kind = MirrorKind.ALPINE
        ),
        MirrorEndpoint(
            id = "alpine_yandex",
            name = "Yandex Alpine",
            baseUrl = "https://mirror.yandex.ru/mirrors/alpine/",
            probeUrl = "https://mirror.yandex.ru/mirrors/alpine/",
            kind = MirrorKind.ALPINE
        ),
        MirrorEndpoint(
            id = "alpine_tuna",
            name = "TUNA Alpine",
            baseUrl = "https://mirrors.tuna.tsinghua.edu.cn/alpine/",
            probeUrl = "https://mirrors.tuna.tsinghua.edu.cn/alpine/",
            kind = MirrorKind.ALPINE
        ),
        MirrorEndpoint(
            id = "alpine_nju",
            name = "NJU Alpine",
            baseUrl = "https://mirrors.nju.edu.cn/alpine/",
            probeUrl = "https://mirrors.nju.edu.cn/alpine/",
            kind = MirrorKind.ALPINE
        ),
        MirrorEndpoint(
            id = "debian_deb",
            name = "Debian Global CDN",
            baseUrl = "https://deb.debian.org/debian/",
            probeUrl = "https://deb.debian.org/debian/",
            kind = MirrorKind.DEBIAN
        ),
        MirrorEndpoint(
            id = "debian_yandex",
            name = "Yandex Debian",
            baseUrl = "https://mirror.yandex.ru/debian/",
            probeUrl = "https://mirror.yandex.ru/debian/",
            kind = MirrorKind.DEBIAN
        ),
        MirrorEndpoint(
            id = "debian_tuna",
            name = "TUNA Debian",
            baseUrl = "https://mirrors.tuna.tsinghua.edu.cn/debian/",
            probeUrl = "https://mirrors.tuna.tsinghua.edu.cn/debian/",
            kind = MirrorKind.DEBIAN
        ),
        MirrorEndpoint(
            id = "arch_geo",
            name = "Arch Geo Mirror",
            baseUrl = "https://geo.mirror.pkgbuild.com/",
            probeUrl = "https://geo.mirror.pkgbuild.com/",
            kind = MirrorKind.ARCH
        ),
        MirrorEndpoint(
            id = "arch_rackspace",
            name = "Rackspace Arch",
            baseUrl = "https://mirror.rackspace.com/archlinux/",
            probeUrl = "https://mirror.rackspace.com/archlinux/",
            kind = MirrorKind.ARCH
        ),
        MirrorEndpoint(
            id = "arch_yandex",
            name = "Yandex Arch",
            baseUrl = "https://mirror.yandex.ru/archlinux/",
            probeUrl = "https://mirror.yandex.ru/archlinux/",
            kind = MirrorKind.ARCH
        ),
        MirrorEndpoint(
            id = "arch_tuna",
            name = "TUNA Arch",
            baseUrl = "https://mirrors.tuna.tsinghua.edu.cn/archlinux/",
            probeUrl = "https://mirrors.tuna.tsinghua.edu.cn/archlinux/",
            kind = MirrorKind.ARCH
        ),
        MirrorEndpoint(
            id = "freebsd_official",
            name = "FreeBSD Official",
            baseUrl = "https://download.freebsd.org/releases/VM-IMAGES/",
            probeUrl = "https://download.freebsd.org/releases/VM-IMAGES/",
            kind = MirrorKind.FREEBSD
        ),
        MirrorEndpoint(
            id = "freebsd_ftp",
            name = "FreeBSD FTP Mirror",
            baseUrl = "https://ftp.freebsd.org/pub/FreeBSD/releases/VM-IMAGES/",
            probeUrl = "https://ftp.freebsd.org/pub/FreeBSD/releases/VM-IMAGES/",
            kind = MirrorKind.FREEBSD
        ),
        MirrorEndpoint(
            id = "freebsd_yandex",
            name = "Yandex FreeBSD",
            baseUrl = "https://mirror.yandex.ru/freebsd/releases/VM-IMAGES/",
            probeUrl = "https://mirror.yandex.ru/freebsd/releases/VM-IMAGES/",
            kind = MirrorKind.FREEBSD
        ),
        MirrorEndpoint(
            id = "netbsd_cdn",
            name = "NetBSD CDN",
            baseUrl = "https://cdn.netbsd.org/pub/NetBSD/",
            probeUrl = "https://cdn.netbsd.org/pub/NetBSD/",
            kind = MirrorKind.NETBSD
        ),
        MirrorEndpoint(
            id = "netbsd_ftp",
            name = "NetBSD FTP Mirror",
            baseUrl = "https://ftp.netbsd.org/pub/NetBSD/",
            probeUrl = "https://ftp.netbsd.org/pub/NetBSD/",
            kind = MirrorKind.NETBSD
        )
    )

    suspend fun benchmarkAll(mirrors: List<MirrorEndpoint> = defaultMirrors()): List<MirrorEndpoint> =
        withContext(Dispatchers.IO) {
            val measured = mirrors.map { endpoint ->
                async { probeSingle(endpoint) }
            }.awaitAll().sortedWith(
                compareByDescending<MirrorEndpoint> { it.ok }
                    .thenByDescending { if (it.speedKbps > 0L) it.speedKbps else 0L }
                    .thenBy { if (it.latencyMs < 0L) Long.MAX_VALUE else it.latencyMs }
            )
            lastResults = measured
            lastBenchmarkAtMs = System.currentTimeMillis()
            measured
        }

    fun fastestForKind(kind: MirrorKind, maxAgeMs: Long = 15 * 60_000L): MirrorEndpoint? {
        val fresh = (System.currentTimeMillis() - lastBenchmarkAtMs) <= maxAgeMs
        if (!fresh) return null
        return lastResults.firstOrNull { it.kind == kind && it.ok }
    }

    fun probeFastestForKindBlocking(kind: MirrorKind, maxAgeMs: Long = 15 * 60_000L): List<String> {
        val cached = if ((System.currentTimeMillis() - lastBenchmarkAtMs) <= maxAgeMs) {
            lastResults.filter { it.kind == kind && it.ok }
        } else {
            emptyList()
        }
        if (cached.isNotEmpty()) {
            return cached.map { it.baseUrl.trimEnd('/') + "/" }
        }
        val candidates = defaultMirrors().filter { it.kind == kind }
        val pool = java.util.concurrent.Executors.newFixedThreadPool(candidates.size.coerceIn(1, 6))
        return try {
            val futures = candidates.map { ep ->
                pool.submit<MirrorEndpoint> { probeSingle(ep, timeoutMs = 3_500) }
            }
            val measured = futures.mapNotNull { f -> runCatching { f.get() }.getOrNull() }
                .sortedWith(
                    compareByDescending<MirrorEndpoint> { it.ok }
                        .thenByDescending { if (it.speedKbps > 0L) it.speedKbps else 0L }
                        .thenBy { if (it.latencyMs < 0L) Long.MAX_VALUE else it.latencyMs }
                )
            val okUrls = measured.filter { it.ok }.map { it.baseUrl.trimEnd('/') + "/" }
            val merged = (lastResults.filterNot { it.kind == kind } + measured)
            lastResults = merged
            lastBenchmarkAtMs = System.currentTimeMillis()
            if (okUrls.isNotEmpty()) okUrls else candidates.map { it.baseUrl.trimEnd('/') + "/" }
        } finally {
            pool.shutdownNow()
        }
    }

    fun probeSingle(endpoint: MirrorEndpoint, timeoutMs: Int = 5_000): MirrorEndpoint {
        val start = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpoint.probeUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "3hpLinux/1.4.0")
                setRequestProperty("Range", "bytes=0-131071")
            }
            val code = conn.responseCode
            val ttfbMs = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            var bytesRead = 0L
            val dlStart = System.currentTimeMillis()
            if (code in 200..299) {
                val buf = ByteArray(16_384)
                val maxBytes = 131_072L
                conn.inputStream.use { input ->
                    while (bytesRead < maxBytes && (System.currentTimeMillis() - dlStart) < 2_500L) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        bytesRead += n
                    }
                }
            }
            val dlElapsedMs = (System.currentTimeMillis() - dlStart).coerceAtLeast(1L)
            val speedKbps = if (bytesRead > 0L) {
                ((bytesRead * 1000L) / (1024L * dlElapsedMs)).coerceAtLeast(1L)
            } else {
                -1L
            }
            endpoint.copy(
                latencyMs = ttfbMs,
                speedKbps = speedKbps,
                ok = code in 200..399,
                tested = true
            )
        } catch (_: Throwable) {
            endpoint.copy(latencyMs = -1L, speedKbps = -1L, ok = false, tested = true)
        } finally {
            conn?.disconnect()
        }
    }

    fun lxcFallbackUrls(preferredBase: String?): List<String> {
        val ordered = mutableListOf<String>()
        lastResults.filter { it.kind == MirrorKind.LXC && it.ok }.forEach {
            val normalized = it.baseUrl.trimEnd('/') + "/"
            if (normalized !in ordered) ordered.add(normalized)
        }
        if (!preferredBase.isNullOrBlank()) {
            val normalized = preferredBase.trimEnd('/') + "/"
            if (normalized !in ordered) ordered.add(normalized)
        }
        defaultMirrors().filter { it.kind == MirrorKind.LXC }.forEach {
            val normalized = it.baseUrl.trimEnd('/') + "/"
            if (normalized !in ordered) ordered.add(normalized)
        }
        return ordered
    }
}
