package com.munumaJlu3m.linux3hp

import android.view.KeyEvent
import com.munumaJlu3m.linux3hp.core.AppLanguage
import com.munumaJlu3m.linux3hp.core.AppSettings
import com.munumaJlu3m.linux3hp.core.ArchiveExtractor
import com.munumaJlu3m.linux3hp.core.AudioServer
import com.munumaJlu3m.linux3hp.core.BsdDisplayMode
import com.munumaJlu3m.linux3hp.core.DesktopEnv
import com.munumaJlu3m.linux3hp.core.DeviceArch
import com.munumaJlu3m.linux3hp.core.DistroCatalog
import com.munumaJlu3m.linux3hp.core.DistroFamily
import com.munumaJlu3m.linux3hp.core.FontProfile
import com.munumaJlu3m.linux3hp.core.GpuDriverManager
import com.munumaJlu3m.linux3hp.core.GpuVendor
import com.munumaJlu3m.linux3hp.core.H264StreamEncoder
import com.munumaJlu3m.linux3hp.core.HardwareKeyBinding
import com.munumaJlu3m.linux3hp.core.HidpiProfile
import com.munumaJlu3m.linux3hp.core.InstallRequest
import com.munumaJlu3m.linux3hp.core.KeyboardLayoutProfile
import com.munumaJlu3m.linux3hp.core.MirrorBenchmark
import com.munumaJlu3m.linux3hp.core.MirrorKind
import com.munumaJlu3m.linux3hp.core.MirrorResolver
import com.munumaJlu3m.linux3hp.core.PackageInstallKind
import com.munumaJlu3m.linux3hp.core.PackageInstallerBridge
import com.munumaJlu3m.linux3hp.core.PhantomKillerHelper
import com.munumaJlu3m.linux3hp.core.PowerProfile
import com.munumaJlu3m.linux3hp.core.PowerThermalManager
import com.munumaJlu3m.linux3hp.core.ProcessPortManager
import com.munumaJlu3m.linux3hp.core.RemoteDisplayServer
import com.munumaJlu3m.linux3hp.core.StreamMode
import com.munumaJlu3m.linux3hp.core.ResourceSample
import com.munumaJlu3m.linux3hp.core.RootfsInstaller
import com.munumaJlu3m.linux3hp.core.RuntimeBackend
import com.munumaJlu3m.linux3hp.core.SftpConfig
import com.munumaJlu3m.linux3hp.core.ShareBridge
import com.munumaJlu3m.linux3hp.core.SharedFolder
import com.munumaJlu3m.linux3hp.core.ShellOption
import com.munumaJlu3m.linux3hp.core.SnapshotEntry
import com.munumaJlu3m.linux3hp.core.StarterBrowser
import com.munumaJlu3m.linux3hp.core.StorageLocation
import com.munumaJlu3m.linux3hp.core.TerminalBuffer
import com.munumaJlu3m.linux3hp.core.TerminalOption
import com.munumaJlu3m.linux3hp.core.GpuBackend
import com.munumaJlu3m.linux3hp.vnc.VncClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DistroAndMirrorTest {

    @Test
    fun catalogHasBuiltInAlpineAndExpandedDistrosIncludingBsd() {
        val all = DistroCatalog.all
        assertTrue(all.size >= 35)
        assertEquals("alpine", all.first().id)
        assertTrue(all.first().isBuiltIn)
        assertTrue(all.any { it.family == DistroFamily.FREEBSD })
        assertTrue(all.any { it.family == DistroFamily.NETBSD })
        assertTrue(all.any { it.id == "ubuntu_noble" })
        assertTrue(all.any { it.id == "archlinux" })
    }

    @Test
    fun filtersArchitectureSpecificDistros() {
        val arm64List = DistroCatalog.availableForArch(DeviceArch.ARM64)
        val x86List = DistroCatalog.availableForArch(DeviceArch.X86_64)
        assertFalse(arm64List.any { it.id == "mint_zena" })
        assertTrue(x86List.any { it.id == "mint_zena" })
        assertTrue(arm64List.any { it.id == "freebsd_15" })
        assertTrue(arm64List.any { it.id == "netbsd_11" })
    }

    @Test
    fun detectsArm64AndX86_64Abis() {
        assertEquals(DeviceArch.ARM64, DeviceArch.detect(arrayOf("arm64-v8a", "armeabi-v7a")))
        assertEquals(DeviceArch.X86_64, DeviceArch.detect(arrayOf("x86_64")))
    }

    @Test
    fun defaultsLanguageToEnglishAndProvidesFiveLanguages() {
        assertEquals(5, AppLanguage.entries.size)
        assertEquals(AppLanguage.EN, AppLanguage.fromCode(null))
        assertEquals(AppLanguage.EN, AppLanguage.fromCode("unknown"))
        assertEquals(AppLanguage.RU, AppLanguage.fromCode("ru"))
    }

    @Test
    fun parsesLxcStreamsForLinuxAndNetBsd() {
        val json = """
            {
              "products": {
                "ubuntu:noble:arm64:default": {
                  "versions": {
                    "20261217_07:42": {
                      "items": {
                        "root.tar.xz": {
                          "path": "images/ubuntu/noble/arm64/default/20261217_07:42/rootfs.tar.xz",
                          "sha256": "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa"
                        }
                      }
                    },
                    "20261218_07:42": {
                      "items": {
                        "root.tar.xz": {
                          "path": "images/ubuntu/noble/arm64/default/20261218_07:42/rootfs.tar.xz",
                          "sha256": "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"
                        }
                      }
                    }
                  }
                },
                "netbsd:11.1:amd64:default": {
                  "versions": {
                    "20261218_01:00": {
                      "items": {
                        "disk.qcow2": {
                          "path": "images/netbsd/11.1/amd64/default/20261218_01:00/disk.qcow2",
                          "sha256": "cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc"
                        }
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()

        val ubuntu = MirrorResolver.parseLxcStreamsJson(json, "ubuntu", "noble", "arm64")
        assertNotNull(ubuntu)
        assertEquals(
            "https://images.linuxcontainers.org/images/ubuntu/noble/arm64/default/20261218_07:42/rootfs.tar.xz",
            ubuntu!!.url
        )
        assertEquals("tar.xz", ubuntu.archiveExtension)

        val netbsd = MirrorResolver.parseLxcStreamsJson(
            jsonText = json,
            distroAlias = "netbsd",
            releaseAlias = "11.1",
            archLxc = "amd64",
            preferredItemKeys = listOf("disk.qcow2")
        )
        assertNotNull(netbsd)
        assertEquals("qcow2", netbsd!!.archiveExtension)
    }

    @Test
    fun resolvesBundledAlpineAndFreeBsdUrlsDirectly() {
        val resolver = MirrorResolver()
        val alpine = resolver.resolve(DistroCatalog.byId("alpine")!!, DeviceArch.ARM64)
        assertTrue(alpine.isBundledAsset)
        assertEquals("rootfs/alpine-aarch64.tgz", alpine.assetPath)

        val freebsdArm = resolver.resolve(DistroCatalog.byId("freebsd_15")!!, DeviceArch.ARM64, autoFastestMirror = false)
        assertEquals(
            "https://download.freebsd.org/releases/VM-IMAGES/15.2-RELEASE/aarch64/Latest/FreeBSD-15.2-RELEASE-arm64-aarch64-ufs.qcow2.xz",
            freebsdArm.url
        )
        assertEquals("qcow2.xz", freebsdArm.archiveExtension)

        assertEquals(
            "https://github.com/fastfetch-cli/fastfetch/releases/latest/download/fastfetch-linux-aarch64-polyfilled.tar.gz",
            MirrorResolver.fastfetchReleaseUrl(DeviceArch.ARM64)
        )
    }

    @Test
    fun terminalBufferHandlesAnsiAndCarriageReturns() {
        val buffer = TerminalBuffer()
        val input = "\u001b[32mhello\u001b[0m\r\nworld\r\nnext\b \b!".toByteArray()
        buffer.append(input, input.size)
        val lines = buffer.snapshotLines().map { it.trimEnd() }
        assertTrue(lines.contains("hello"))
        assertTrue(lines.contains("world"))
        assertTrue(lines.any { it.contains("nex!") })
    }

    @Test
    fun mapsAndroidKeysAndUnicodeToVncKeysyms() {
        assertEquals(0xFF0D, VncClient.androidKeyToKeysym(KeyEvent.KEYCODE_ENTER, 0))
        assertEquals(0xFF09, VncClient.androidKeyToKeysym(KeyEvent.KEYCODE_TAB, 0))
        assertEquals(0xFF1B, VncClient.androidKeyToKeysym(KeyEvent.KEYCODE_ESCAPE, 0))
        assertEquals(0xFF52, VncClient.androidKeyToKeysym(KeyEvent.KEYCODE_DPAD_UP, 0))
        assertEquals(0xFFBE, VncClient.androidKeyToKeysym(KeyEvent.KEYCODE_F1, 0))
        assertEquals(0xFFE3, VncClient.androidKeyToKeysym(KeyEvent.KEYCODE_CTRL_LEFT, 0))
        assertEquals('A'.code, VncClient.unicodeToKeysym('A'.code))
        assertEquals(0xFF0D, VncClient.unicodeToKeysym('\n'.code))
        assertEquals(0x01000410, VncClient.unicodeToKeysym(0x0410))
        assertEquals('z'.code, VncClient.androidKeyToKeysym(KeyEvent.KEYCODE_Z, 'z'.code))
    }

    @Test
    fun audioServerBindsAndStopsOnLoopback() {
        val server = AudioServer()
        val port = server.start(preferredPort = 0)
        assertTrue(port > 0)
        assertEquals(port, server.listeningPort)
        assertFalse(server.isStreaming)
        server.stop()
        assertEquals(0, server.listeningPort)
    }

    @Test
    fun v110ModelsAndDefaultsAreConsistent() {
        val settings = AppSettings()
        assertTrue(settings.audioEnabled)
        assertTrue(settings.autoSuspendOnBackground)
        assertTrue(settings.gamepadMappingEnabled)
        assertTrue(settings.pointerCaptureInDesktopMode)
        assertEquals(AppLanguage.EN, settings.language)
        assertTrue(HardwareKeyBinding.entries.contains(HardwareKeyBinding.TOGGLE_MOUSE_PAD))
        assertTrue(HardwareKeyBinding.entries.contains(HardwareKeyBinding.WORKSPACE_NEXT))
        assertEquals(setOf(BsdDisplayMode.VNC_GUI, BsdDisplayMode.CONSOLE), BsdDisplayMode.entries.toSet())
        assertEquals(setOf(StorageLocation.INTERNAL, StorageLocation.EXTERNAL), StorageLocation.entries.toSet())

        val folder = SharedFolder("f1", "Downloads", "/sdcard/Download", "downloads")
        val snap = SnapshotEntry("s1", "Snap 1", 123L, 4096L, "/tmp/snap.tar.zst")
        val sample = ResourceSample(1000L, 12.5f, 256f, 4096f, 60f)
        val sftp = SftpConfig()
        assertEquals("downloads", folder.guestMountName)
        assertEquals("Snap 1", snap.name)
        assertEquals(12.5f, sample.cpuPercent)
        assertEquals(2222, sftp.port)
    }

    @Test
    fun classifiesGpuVendorsPackagesAndMirrors() {
        assertEquals(GpuVendor.ADRENO, GpuDriverManager.classifyVendor("Qualcomm Adreno (TM) 750"))
        assertEquals(GpuVendor.MALI, GpuDriverManager.classifyVendor("ARM Mali-G715 Immortalis"))
        assertEquals(GpuVendor.XCLIPSE, GpuDriverManager.classifyVendor("Samsung Xclipse 940"))
        assertEquals(GpuVendor.SOFTWARE, GpuDriverManager.classifyVendor("Google SwiftShader"))

        assertEquals(PackageInstallKind.DEB, PackageInstallerBridge.classifyFileName("app_1.0_arm64.deb"))
        assertEquals(PackageInstallKind.APPIMAGE, PackageInstallerBridge.classifyFileName("Obsidian.AppImage"))
        assertEquals(PackageInstallKind.FLATPAK, PackageInstallerBridge.classifyFileName("org.gimp.GIMP.flatpakref"))
        assertEquals(PackageInstallKind.UNKNOWN, PackageInstallerBridge.classifyFileName("readme.txt"))

        val lxcMirrors = MirrorBenchmark.defaultMirrors().filter { it.kind == MirrorKind.LXC }
        assertTrue(lxcMirrors.size >= 3)
        assertTrue(MirrorBenchmark.lxcFallbackUrls("https://mirrors.tuna.tsinghua.edu.cn/lxc-images/").first().contains("tuna"))
        assertTrue(DesktopEnv.entries.contains(DesktopEnv.CRUOR_WM))

        val html = RemoteDisplayServer.buildViewerHtml("Alpine Test", pinRequired = true)
        assertTrue(html.contains("/stream"))
        assertTrue(html.contains("/input"))
        assertTrue(html.contains("pinGate"))
        assertEquals(HidpiProfile.AUTO, AppSettings().hidpiProfile)
        assertEquals(FontProfile.STANDARD, AppSettings().fontProfile)
    }

    @Test
    fun v130H264ThermalPortsAndKeyboardLayoutsWork() {
        assertEquals("avc1.42e01f", H264StreamEncoder.formatAvcCodecString(0x42, 0xE0, 0x1F))
        val wsAccept = RemoteDisplayServer.computeWebSocketAccept("dGhlIHNhbXBsZSBub25jZQ==")
        assertEquals("s3pPLMBiTxaQ9kYGzzhZRbK+xOo=", wsAccept)

        val h264Html = RemoteDisplayServer.buildViewerHtml("Ubuntu", pinRequired = false, defaultMode = StreamMode.AUTO_H264)
        assertTrue(h264Html.contains("VideoDecoder"))
        assertTrue(h264Html.contains("/ws"))
        assertTrue(h264Html.contains("startMjpeg"))

        val yuv = ByteArray(4 * 4 * 3 / 2)
        val pixels = IntArray(16) { 0xFF808080.toInt() }
        H264StreamEncoder.argbToNv12(pixels, yuv, 4, 4)
        assertTrue(yuv[0] > 0)

        val hot = PowerThermalManager.evaluate(
            tempC = 44.5f,
            batteryPct = 60,
            charging = false,
            thermalStatus = 0,
            profile = PowerProfile.PERFORMANCE,
            thresholdC = 42,
            wasThrottled = false
        )
        assertTrue(hot.throttled)
        assertEquals(15, hot.effectiveStreamFps)

        val cool = PowerThermalManager.evaluate(
            tempC = 39.0f,
            batteryPct = 60,
            charging = false,
            thermalStatus = 0,
            profile = PowerProfile.PERFORMANCE,
            thresholdC = 42,
            wasThrottled = true
        )
        assertFalse(cool.throttled)
        assertEquals(60, cool.effectiveStreamFps)

        assertEquals("127.0.0.1", ProcessPortManager.decodeHexIp("0100007F"))
        assertEquals("AAudio PCM", ProcessPortManager.labelForPort(4714))
        assertEquals("Remote Screen", ProcessPortManager.labelForPort(8080))
        assertEquals(KeyboardLayoutProfile.RU, KeyboardLayoutProfile.US.next())
        assertEquals(KeyboardLayoutProfile.US, KeyboardLayoutProfile.ES.next())
        assertTrue(PhantomKillerHelper.DISABLE_COMMAND.contains("max_phantom_processes"))
    }

    @Test
    fun v140BsdSupportsDesktopSelectionAndGeneratesProvisionScripts() {
        val freebsd = DistroCatalog.byId("freebsd_15")!!
        val netbsd = DistroCatalog.byId("netbsd_11")!!
        assertTrue(freebsd.supportsGraphical)
        assertTrue(netbsd.supportsGraphical)

        val fbScript = RootfsInstaller.buildBsdProvisionScript(
            InstallRequest(
                spec = freebsd,
                instanceName = "FreeBSD XFCE",
                quotaGb = 12,
                desktopEnv = DesktopEnv.XFCE,
                browser = StarterBrowser.FIREFOX,
                shell = ShellOption.ZSH,
                terminal = TerminalOption.XFCE4_TERMINAL,
                gpuBackend = GpuBackend.LLVMPIPE,
                runtimeBackend = RuntimeBackend.QEMU
            )
        )
        assertTrue(fbScript.contains("pkg install -y"))
        assertTrue(fbScript.contains("xfce"))
        assertTrue(fbScript.contains("adwaita-icon-theme"))
        assertTrue(fbScript.contains("firefox"))
        assertTrue(fbScript.contains("fastfetch"))
        assertTrue(fbScript.contains("XDG_MENU_PREFIX=xfce-"))

        val nbScript = RootfsInstaller.buildBsdProvisionScript(
            InstallRequest(
                spec = netbsd,
                instanceName = "NetBSD LXQt",
                quotaGb = 7,
                desktopEnv = DesktopEnv.LXQT,
                browser = StarterBrowser.FALKON,
                shell = ShellOption.BASH,
                terminal = TerminalOption.XTERM,
                gpuBackend = GpuBackend.LLVMPIPE,
                runtimeBackend = RuntimeBackend.QEMU
            )
        )
        assertTrue(nbScript.contains("pkgin -y install"))
        assertTrue(nbScript.contains("lxqt"))
        assertTrue(nbScript.contains("falkon"))
        assertTrue(nbScript.contains("fastfetch"))
    }

    @Test
    fun securitySanitizationAndEdgeCasesWork() {
        assertEquals(null, ArchiveExtractor.normalizeTarPath("../../etc/passwd"))
        assertEquals(null, ArchiveExtractor.normalizeTarPath("./../foo"))
        assertEquals(null, ArchiveExtractor.normalizeTarPath("."))
        assertEquals("etc/a..b.conf", ArchiveExtractor.normalizeTarPath("./etc/a..b.conf"))
        assertEquals("usr/bin/sh", ArchiveExtractor.normalizeTarPath("/usr/bin/sh/"))

        assertEquals("passwd", ShareBridge.sanitizeFileName("../../etc/passwd"))
        assertEquals("file.txt", ShareBridge.sanitizeFileName("foo\\bar\\file.txt"))

        val xssHtml = RemoteDisplayServer.buildViewerHtml("Test\" <script>&'x'", pinRequired = false)
        assertFalse(xssHtml.contains("<script>&'x'"))
        assertTrue(xssHtml.contains("&lt;script&gt;&amp;&#39;x&#39;"))
        assertTrue(xssHtml.contains("offX"))

        val utf8Buf = TerminalBuffer()
        val cyrillic = "Привет".toByteArray(Charsets.UTF_8)
        val splitPoint = 3
        utf8Buf.append(cyrillic.copyOfRange(0, splitPoint), splitPoint)
        val tail = cyrillic.copyOfRange(splitPoint, cyrillic.size)
        utf8Buf.append(tail, tail.size)
        assertEquals("Привет", utf8Buf.snapshotLines().last())

        val csiBuf = TerminalBuffer()
        csiBuf.append("abcdef\u001b[3D\u001b[2P".toByteArray(), "abcdef\u001b[3D\u001b[2P".length)
        assertEquals("abcf", csiBuf.snapshotLines().last())

        assertTrue(AppSettings().fullscreenWorkspace)
        assertTrue(AppSettings().autoFastestMirror)
        assertEquals(GpuVendor.SOFTWARE, GpuDriverManager.classifyVendor("ARM SwiftShader Software Renderer"))
        assertEquals(GpuVendor.MALI, GpuDriverManager.classifyVendor("ARM Mali-G78"))
        assertEquals("::1", ProcessPortManager.decodeHexIp("00000000000000000000000001000000"))
    }

    @Test
    fun expandedCatalogBrowsersTerminalsMirrorsAndRemoteControlWork() {
        assertTrue(DistroCatalog.all.size >= 50)
        assertTrue(DistroCatalog.all.any { it.id == "busybox" })
        assertTrue(DistroCatalog.all.any { it.id == "alpine_324" })
        assertTrue(DistroCatalog.all.any { it.id == "freebsd_151" })
        assertTrue(DistroCatalog.all.any { it.id == "alt_sisyphus" })
        assertTrue(StarterBrowser.entries.size >= 12)
        assertTrue(TerminalOption.entries.size >= 14)

        val mirrors = MirrorBenchmark.defaultMirrors()
        assertTrue(mirrors.any { it.kind == MirrorKind.DEBIAN })
        assertTrue(mirrors.any { it.kind == MirrorKind.ARCH })
        assertTrue(mirrors.any { it.kind == MirrorKind.ALPINE })

        val html = RemoteDisplayServer.buildViewerHtml("Alpine", pinRequired = false)
        assertTrue(html.contains("/ws-input"))
        assertTrue(html.contains("pointerdown"))
        assertTrue(html.contains("compositionend"))
        assertTrue(html.contains("if(e.button===2)return 3;"))
        assertTrue(html.contains("if(e.button===1)return 2;"))
    }
}
