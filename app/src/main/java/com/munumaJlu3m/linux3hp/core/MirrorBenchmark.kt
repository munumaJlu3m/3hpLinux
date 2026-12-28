package com.munumaJlu3m.linux3hp.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

object MirrorBenchmark {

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
            name = "kernel.org Alpine Mirror",
            baseUrl = "https://mirrors.edge.kernel.org/alpine/",
            probeUrl = "https://mirrors.edge.kernel.org/alpine/",
            kind = MirrorKind.ALPINE
        ),
        MirrorEndpoint(
            id = "alpine_yandex",
            name = "Yandex Alpine Mirror",
            baseUrl = "https://mirror.yandex.ru/mirrors/alpine/",
            probeUrl = "https://mirror.yandex.ru/mirrors/alpine/",
            kind = MirrorKind.ALPINE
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
            mirrors.map { endpoint ->
                async { probeSingle(endpoint) }
            }.awaitAll().sortedWith(
                compareBy<MirrorEndpoint>({ !it.ok }, { if (it.latencyMs < 0) Long.MAX_VALUE else it.latencyMs })
            )
        }

    fun probeSingle(endpoint: MirrorEndpoint, timeoutMs: Int = 5_000): MirrorEndpoint {
        val start = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(endpoint.probeUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "HEAD"
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "3hpLinux/1.4.0")
            }
            var code = conn.responseCode
            if (code == 405 || code == 403) {
                conn.disconnect()
                conn = (URL(endpoint.probeUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = timeoutMs
                    readTimeout = timeoutMs
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "3hpLinux/1.4.0")
                }
                code = conn.responseCode
            }
            val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(1L)
            endpoint.copy(latencyMs = elapsed, ok = code in 200..399, tested = true)
        } catch (_: Throwable) {
            endpoint.copy(latencyMs = -1L, ok = false, tested = true)
        } finally {
            conn?.disconnect()
        }
    }

    fun lxcFallbackUrls(preferredBase: String?): List<String> {
        val ordered = mutableListOf<String>()
        if (!preferredBase.isNullOrBlank()) {
            ordered.add(preferredBase.trimEnd('/') + "/")
        }
        defaultMirrors().filter { it.kind == MirrorKind.LXC }.forEach {
            val normalized = it.baseUrl.trimEnd('/') + "/"
            if (normalized !in ordered) ordered.add(normalized)
        }
        return ordered
    }
}
