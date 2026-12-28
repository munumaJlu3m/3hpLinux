package com.munumaJlu3m.linux3hp.core

import android.content.Context
import android.os.Environment
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class RuntimeEngine(private val context: Context) {

    private val instanceRoots = ConcurrentHashMap<String, String>()

    fun registerInstanceRoot(instanceId: String, externalRootPath: String?) {
        if (externalRootPath.isNullOrBlank()) {
            instanceRoots.remove(instanceId)
        } else {
            instanceRoots[instanceId] = externalRootPath
        }
    }

    fun instancesDir(baseRoot: File = context.filesDir): File =
        File(baseRoot, "instances").apply { mkdirs() }

    fun instanceDir(instanceId: String, externalRootPath: String? = null): File {
        val chosenBase = externalRootPath?.takeIf { it.isNotBlank() }?.let(::File)
            ?: instanceRoots[instanceId]?.let(::File)
            ?: context.filesDir
        return File(instancesDir(chosenBase), instanceId).apply { mkdirs() }
    }

    fun instanceDir(instance: InstalledInstance): File =
        instanceDir(
            instance.instanceId,
            if (instance.storageLocation == StorageLocation.EXTERNAL) instance.externalRootPath else null
        )

    fun rootfsDir(instanceId: String, externalRootPath: String? = null): File =
        File(instanceDir(instanceId, externalRootPath), "rootfs")

    fun rootfsDir(instance: InstalledInstance): File =
        rootfsDir(
            instance.instanceId,
            if (instance.storageLocation == StorageLocation.EXTERNAL) instance.externalRootPath else null
        )

    fun quotaExt4File(instanceId: String, externalRootPath: String? = null): File =
        File(instanceDir(instanceId, externalRootPath), "rootfs.ext4")

    fun prootTmpDir(instanceId: String, externalRootPath: String? = null): File =
        File(instanceDir(instanceId, externalRootPath), "proot_tmp").apply { mkdirs() }

    fun prootL2sDir(instanceId: String, externalRootPath: String? = null): File =
        File(instanceDir(instanceId, externalRootPath), "l2s").apply { mkdirs() }

    fun bsdDiskFile(instanceId: String, externalRootPath: String? = null): File {
        val dir = instanceDir(instanceId, externalRootPath)
        val qcow2 = File(dir, "disk.qcow2")
        if (qcow2.exists()) return qcow2
        val img = File(dir, "disk.img")
        if (img.exists()) return img
        return qcow2
    }

    fun qemuRuntimeRootfsDir(): File =
        File(context.filesDir, "qemu_runtime/rootfs")

    fun qemuRuntimeTmpDir(): File =
        File(context.filesDir, "qemu_runtime/proot_tmp").apply { mkdirs() }

    fun qemuRuntimeL2sDir(): File =
        File(context.filesDir, "qemu_runtime/l2s").apply { mkdirs() }

    fun outboxDir(): File = File(x11TmpDir(), ".3hp_outbox").apply {
        mkdirs()
        PtyBridge.chmodPath(absolutePath, 0x3FF)
    }

    fun x11TmpDir(): File = File(context.filesDir, "x11tmp").apply {
        mkdirs()
        File(this, ".X11-unix").apply {
            mkdirs()
            PtyBridge.chmodPath(absolutePath, 0x3FF)
        }
        File(this, "runtime-root").apply {
            mkdirs()
            PtyBridge.chmodPath(absolutePath, 0x1C0)
        }
        File(this, ".3hp_outbox").apply {
            mkdirs()
            PtyBridge.chmodPath(absolutePath, 0x3FF)
        }
        PtyBridge.chmodPath(absolutePath, 0x3FF)
    }

    fun shmDir(): File = File(context.filesDir, "shm").apply {
        mkdirs()
        PtyBridge.chmodPath(absolutePath, 0x3FF)
    }

    fun ensureProcStubs(): File {
        val dir = File(context.filesDir, "proc_stubs").apply { mkdirs() }
        val cpus = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val statText = buildString {
            append("cpu  1000 0 500 50000 0 0 0 0 0 0\n")
            for (i in 0 until cpus) {
                append("cpu$i 250 0 125 12500 0 0 0 0 0 0\n")
            }
            append("intr 0\nctxt 10000\nbtime 1700000000\nprocesses 100\nprocs_running 1\nprocs_blocked 0\n")
        }
        File(dir, "stat").writeText(statText)
        File(dir, "loadavg").writeText("0.12 0.08 0.05 1/128 100\n")
        File(dir, "uptime").writeText("3600.00 3500.00\n")
        File(dir, "version").writeText("Linux version 6.1.0-3hpLinux (gcc 13.2.0) #1 SMP PREEMPT\n")
        File(dir, "vmstat").writeText("nr_free_pages 262144\nnr_active_anon 65536\n")
        File(dir, "cap_last_cap").writeText("40\n")
        return dir
    }

    fun buildLaunchCommand(
        instance: InstalledInstance,
        shellCommand: String,
        seccompEnabled: Boolean,
        withDisplay: Boolean,
        audioPort: Int = 0,
        globalSharedFolders: List<SharedFolder> = emptyList(),
        sshPort: Int = 2222,
        extraEnv: List<String> = emptyList()
    ): LaunchSpec {
        val extRoot = if (instance.storageLocation == StorageLocation.EXTERNAL) {
            instance.externalRootPath
        } else {
            null
        }
        registerInstanceRoot(instance.instanceId, extRoot)

        if (instance.family.isBsd) {
            val vmDir = instanceDir(instance.instanceId, extRoot)
            val vncDisplay = (instance.vncPort - 5900).coerceAtLeast(0)
            val envExtra = listOf(
                "QEMU_RAM_MB=${instance.qemuRamMb.coerceIn(512, 8192)}",
                "QEMU_SMP=${instance.qemuCpuCores.coerceIn(1, 8)}",
                "QEMU_DISPLAY_MODE=${instance.bsdDisplayMode.name}",
                "QEMU_VNC_DISPLAY=$vncDisplay",
                "QEMU_SSH_PORT=$sshPort"
            )
            return buildQemuCommand(
                shellCommand = shellCommand,
                seccompEnabled = seccompEnabled,
                vmDir = vmDir,
                extraEnv = envExtra
            )
        }

        val rootfs = rootfsDir(instance.instanceId, extRoot)
        val x11Tmp = x11TmpDir()
        val devShm = shmDir()
        val mergedFolders = (globalSharedFolders + instance.sharedFolders).distinctBy { it.guestMountName }
        val sharedBindings = buildSharedBindings(instance, extRoot, mergedFolders)

        val guestEnv = buildGuestEnv(
            instance = instance,
            withDisplay = withDisplay,
            audioPort = audioPort,
            extraEnv = extraEnv
        )

        if (instance.runtimeBackend == RuntimeBackend.CHROOT) {
            val su = RootDetector.findSuBinary()
            if (su != null) {
                val sdcard = Environment.getExternalStorageDirectory().absolutePath
                val ext4Img = quotaExt4File(instance.instanceId, extRoot)
                val chrootScript = buildChrootShellScript(
                    rootfs = rootfs.absolutePath,
                    ext4Path = if (instance.hardQuotaImage && ext4Img.exists()) ext4Img.absolutePath else null,
                    x11Tmp = x11Tmp.absolutePath,
                    devShm = devShm.absolutePath,
                    sdcard = sdcard,
                    sharedBindings = sharedBindings,
                    guestEnv = guestEnv,
                    shellCommand = shellCommand
                )
                return LaunchSpec(
                    executable = su,
                    args = arrayOf(su, "-c", chrootScript),
                    env = arrayOf("PATH=/system/bin:/system/xbin", "TERM=xterm-256color"),
                    workingDir = rootfs.absolutePath
                )
            }
        }

        return buildProotCommand(
            rootfs = rootfs,
            prootTmp = prootTmpDir(instance.instanceId, extRoot),
            prootL2s = prootL2sDir(instance.instanceId, extRoot),
            shellCommand = shellCommand,
            gpuBackend = instance.gpuBackend,
            seccompEnabled = seccompEnabled,
            withDisplay = withDisplay,
            guestEnv = guestEnv,
            extraBindings = sharedBindings
        )
    }

    private fun buildSharedBindings(
        instance: InstalledInstance,
        extRoot: String?,
        folders: List<SharedFolder>
    ): List<String> {
        val result = mutableListOf<String>()
        val bridgeBase = File(instanceDir(instance.instanceId, extRoot), "shared_bridge")
        folders.forEach { folder ->
            val guest = "/mnt/shared/${folder.guestMountName}"
            val hostFile = if (folder.hostPath.isNotBlank()) File(folder.hostPath) else null
            if (hostFile != null && hostFile.exists() && hostFile.canRead()) {
                result.add("${hostFile.absolutePath}:$guest")
            } else {
                val bridge = File(bridgeBase, folder.guestMountName).apply { mkdirs() }
                result.add("${bridge.absolutePath}:$guest")
            }
        }
        return result
    }

    fun buildQemuCommand(
        shellCommand: String,
        seccompEnabled: Boolean,
        vmDir: File? = null,
        extraEnv: List<String> = emptyList()
    ): LaunchSpec {
        val guestEnv = mutableListOf(
            "HOME=/root",
            "USER=root",
            "LOGNAME=root",
            "TERM=xterm-256color",
            "COLORTERM=truecolor",
            "LANG=C.UTF-8",
            "LC_ALL=C.UTF-8",
            "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
        )
        guestEnv.addAll(extraEnv)
        val bindings = if (vmDir != null) {
            listOf("${vmDir.absolutePath}:/vm")
        } else {
            emptyList()
        }
        return buildProotCommand(
            rootfs = qemuRuntimeRootfsDir(),
            prootTmp = qemuRuntimeTmpDir(),
            prootL2s = qemuRuntimeL2sDir(),
            shellCommand = shellCommand,
            gpuBackend = GpuBackend.LLVMPIPE,
            seccompEnabled = seccompEnabled,
            withDisplay = false,
            guestEnv = guestEnv,
            extraBindings = bindings
        )
    }

    fun buildProotCommand(
        rootfs: File,
        prootTmp: File,
        prootL2s: File,
        shellCommand: String,
        gpuBackend: GpuBackend,
        seccompEnabled: Boolean,
        withDisplay: Boolean,
        guestEnv: List<String>,
        extraBindings: List<String>
    ): LaunchSpec {
        val x11Tmp = x11TmpDir()
        val devShm = shmDir()
        val nativeDir = context.applicationInfo.nativeLibraryDir
        val prootBin = File(nativeDir, "libproot.so").absolutePath
        val loaderBin = File(nativeDir, "libproot-loader.so").absolutePath
        val loader32Bin = File(nativeDir, "libproot-loader32.so").absolutePath
        val stubs = ensureProcStubs()

        val args = mutableListOf(
            prootBin,
            "-r", rootfs.absolutePath,
            "-0",
            "--link2symlink",
            "--sysvipc",
            "-L",
            "--kill-on-exit",
            "-k", "6.1.0-3hpLinux",
            "-w", "/root",
            "-b", "/dev",
            "-b", "/proc",
            "-b", "/sys",
            "-b", "/dev/urandom:/dev/random",
            "-b", "/proc/self/fd:/dev/fd",
            "-b", "/proc/self/fd/0:/dev/stdin",
            "-b", "/proc/self/fd/1:/dev/stdout",
            "-b", "/proc/self/fd/2:/dev/stderr",
            "-b", "${File(stubs, "stat").absolutePath}:/proc/stat",
            "-b", "${File(stubs, "loadavg").absolutePath}:/proc/loadavg",
            "-b", "${File(stubs, "uptime").absolutePath}:/proc/uptime",
            "-b", "${File(stubs, "version").absolutePath}:/proc/version",
            "-b", "${File(stubs, "vmstat").absolutePath}:/proc/vmstat",
            "-b", "${File(stubs, "cap_last_cap").absolutePath}:/proc/sys/kernel/cap_last_cap",
            "-b", "${x11Tmp.absolutePath}:/tmp",
            "-b", "${devShm.absolutePath}:/dev/shm"
        )

        if (gpuBackend == GpuBackend.ZINK_TURNIP) {
            val kgsl = File("/dev/kgsl-3d0")
            if (kgsl.exists()) {
                args.add("-b")
                args.add(kgsl.absolutePath)
            }
            val dri = File("/dev/dri")
            if (dri.exists()) {
                args.add("-b")
                args.add(dri.absolutePath)
            }
        }

        val sdcard = Environment.getExternalStorageDirectory()
        if (sdcard.exists() && sdcard.canRead()) {
            args.add("-b")
            args.add("${sdcard.absolutePath}:/mnt/sdcard")
        }

        for (binding in extraBindings) {
            args.add("-b")
            args.add(binding)
        }

        args.add("/bin/sh")
        args.add("-c")
        args.add(shellCommand)

        val envList = mutableListOf(
            "PROOT_TMP_DIR=${prootTmp.absolutePath}",
            "PROOT_L2S_DIR=${prootL2s.absolutePath}",
            "PROOT_LOADER=$loaderBin",
            "PROOT_LOADER_32=$loader32Bin"
        )
        if (!seccompEnabled) {
            envList.add("PROOT_NO_SECCOMP=1")
        }
        envList.addAll(guestEnv)

        return LaunchSpec(
            executable = prootBin,
            args = args.toTypedArray(),
            env = envList.toTypedArray(),
            workingDir = rootfs.absolutePath
        )
    }

    private fun buildGuestEnv(
        instance: InstalledInstance,
        withDisplay: Boolean,
        audioPort: Int,
        extraEnv: List<String>
    ): List<String> {
        val list = mutableListOf(
            "HOME=/root",
            "USER=root",
            "LOGNAME=root",
            "TERM=xterm-256color",
            "COLORTERM=truecolor",
            "LANG=C.UTF-8",
            "LC_ALL=C.UTF-8",
            "SHELL=${instance.shell.binaryPath}",
            "BROWSER=${instance.browser.id}",
            "TERMINAL=${instance.terminal.executable}",
            "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
            "XDG_RUNTIME_DIR=/tmp/runtime-root",
            "XDG_CONFIG_HOME=/root/.config",
            "XDG_DATA_HOME=/root/.local/share",
            "XDG_CONFIG_DIRS=/etc/xdg",
            "XDG_DATA_DIRS=/usr/local/share:/usr/share"
        )
        if (audioPort > 0) {
            list.add("THREEP_AUDIO_PORT=$audioPort")
            list.add("PULSE_SERVER=tcp:127.0.0.1:4713")
        }
        if (withDisplay) {
            list.add("DISPLAY=:0")
            list.add("GDK_BACKEND=x11")
            list.add("QT_QPA_PLATFORM=xcb")
            list.add("SDL_VIDEODRIVER=x11")
            list.add("NO_AT_BRIDGE=1")
            list.add("GTK_A11Y=none")
            list.add("GVFS_DISABLE_FUSE=1")
            list.add(if (instance.desktopEnv == DesktopEnv.CRUOR_WM) "XDG_SESSION_TYPE=wayland" else "XDG_SESSION_TYPE=x11")
            when (instance.desktopEnv) {
                DesktopEnv.XFCE -> {
                    list.add("XDG_CURRENT_DESKTOP=XFCE")
                    list.add("XDG_MENU_PREFIX=xfce-")
                    list.add("DESKTOP_SESSION=xfce")
                }
                DesktopEnv.CRUOR_WM -> list.add("XDG_CURRENT_DESKTOP=cruorwm")
                DesktopEnv.LXQT -> list.add("XDG_CURRENT_DESKTOP=LXQt")
                DesktopEnv.MATE -> list.add("XDG_CURRENT_DESKTOP=MATE")
                DesktopEnv.LXDE -> list.add("XDG_CURRENT_DESKTOP=LXDE")
                DesktopEnv.OPENBOX -> list.add("XDG_CURRENT_DESKTOP=Openbox")
                DesktopEnv.I3 -> list.add("XDG_CURRENT_DESKTOP=i3")
                DesktopEnv.CLI -> Unit
            }
        }
        when (instance.gpuBackend) {
            GpuBackend.LLVMPIPE -> {
                list.add("LIBGL_ALWAYS_SOFTWARE=1")
                list.add("GALLIUM_DRIVER=llvmpipe")
            }
            GpuBackend.ZINK_TURNIP -> {
                list.add("GALLIUM_DRIVER=zink")
                list.add("MESA_LOADER_DRIVER_OVERRIDE=zink")
                list.add("TU_DEBUG=noconform")
                list.add("ZINK_DESCRIPTORS=lazy")
                list.add("MESA_GL_VERSION_OVERRIDE=4.6")
                list.add("VK_ICD_FILENAMES=/usr/share/vulkan/icd.d/freedreno_icd.aarch64.json:/usr/share/vulkan/icd.d/freedreno_icd.x86_64.json")
            }
            GpuBackend.VIRGL -> {
                list.add("GALLIUM_DRIVER=virpipe")
                list.add("MESA_GL_VERSION_OVERRIDE=4.3COMPAT")
                list.add("VTEST_SOCKET_NAME=/tmp/.virgl_test")
            }
        }
        list.addAll(extraEnv)
        return list
    }

    fun startVirglServerIfNeeded(gpuBackend: GpuBackend): Process? {
        if (gpuBackend != GpuBackend.VIRGL) return null
        val nativeDir = context.applicationInfo.nativeLibraryDir
        val serverBin = File(nativeDir, "libvirgl_server.so")
        if (!serverBin.exists()) return null

        val virglLibDir = File(context.filesDir, "virgl_lib").apply { mkdirs() }
        val sysLibDir = if (File("/system/lib64/libEGL.so").exists()) "/system/lib64" else "/system/lib"
        PtyBridge.symlinkPath("$sysLibDir/libEGL.so", File(virglLibDir, "libEGL.so.1").absolutePath)
        PtyBridge.symlinkPath("$sysLibDir/libGLESv2.so", File(virglLibDir, "libGLESv2.so.2").absolutePath)
        PtyBridge.symlinkPath("$sysLibDir/libGLESv1_CM.so", File(virglLibDir, "libGLESv1_CM.so.1").absolutePath)

        val socketFile = File(x11TmpDir(), ".virgl_test")
        if (socketFile.exists()) socketFile.delete()

        val pb = ProcessBuilder(
            serverBin.absolutePath,
            "--use-gles",
            "--no-loop-or-fork",
            "--multi-clients",
            "--socket-path",
            socketFile.absolutePath
        )
        pb.environment()["LD_LIBRARY_PATH"] = "$nativeDir:${virglLibDir.absolutePath}"
        pb.environment()["VTEST_USE_GLES"] = "1"
        pb.redirectErrorStream(true)
        pb.redirectOutput(File("/dev/null"))
        return runCatching { pb.start() }.getOrNull()
    }

    fun unmountChroot(instanceId: String, externalRootPath: String? = null) {
        val su = RootDetector.findSuBinary() ?: return
        val r = rootfsDir(instanceId, externalRootPath).absolutePath.replace("\"", "\\\"")
        val script = """
            for d in "$r"/mnt/shared/*; do [ -d "${'$'}d" ] && umount -lf "${'$'}d" 2>/dev/null || true; done
            umount -lf "$r/mnt/sdcard" 2>/dev/null || true
            umount -lf "$r/tmp" 2>/dev/null || true
            umount -lf "$r/dev/shm" 2>/dev/null || true
            umount -lf "$r/dev/pts" 2>/dev/null || true
            umount -lf "$r/dev" 2>/dev/null || true
            umount -lf "$r/sys" 2>/dev/null || true
            umount -lf "$r/proc" 2>/dev/null || true
            mountpoint -q "$r" && umount -lf "$r" 2>/dev/null || true
        """.trimIndent()
        runCatching {
            val proc = ProcessBuilder(su, "-c", script).redirectErrorStream(true).start()
            if (!proc.waitFor(8, TimeUnit.SECONDS)) {
                proc.destroyForcibly()
            }
        }
    }

    private fun shQuote(value: String): String =
        "'" + value.replace("'", "'\"'\"'") + "'"

    private fun buildChrootShellScript(
        rootfs: String,
        ext4Path: String?,
        x11Tmp: String,
        devShm: String,
        sdcard: String,
        sharedBindings: List<String>,
        guestEnv: List<String>,
        shellCommand: String
    ): String {
        val envStr = guestEnv.joinToString(" ") { shQuote(it) }
        val escapedCmd = shQuote(shellCommand)
        val qRootfs = shQuote(rootfs)
        val qX11Tmp = shQuote(x11Tmp)
        val qDevShm = shQuote(devShm)
        val qSdcard = shQuote(sdcard)
        val loopMount = if (!ext4Path.isNullOrBlank()) {
            val qExt4 = shQuote(ext4Path)
            """
            mkdir -p $qRootfs
            mountpoint -q $qRootfs || mount -o loop $qExt4 $qRootfs
            """.trimIndent()
        } else {
            ""
        }
        val extraMounts = sharedBindings.joinToString("\n") { pair ->
            val sep = pair.indexOf(':')
            if (sep > 0) {
                val src = shQuote(pair.substring(0, sep))
                val dst = shQuote("$rootfs${pair.substring(sep + 1)}")
                """mkdir -p $dst; mountpoint -q $dst || mount --bind $src $dst"""
            } else {
                ""
            }
        }
        return """
            $loopMount
            mkdir -p "$rootfs/proc" "$rootfs/sys" "$rootfs/dev/pts" "$rootfs/dev/shm" "$rootfs/tmp" "$rootfs/mnt/sdcard"
            mountpoint -q "$rootfs/proc" || mount -t proc proc "$rootfs/proc"
            mountpoint -q "$rootfs/sys" || mount -t sysfs sysfs "$rootfs/sys"
            mountpoint -q "$rootfs/dev" || mount --bind /dev "$rootfs/dev"
            mountpoint -q "$rootfs/dev/pts" || mount --bind /dev/pts "$rootfs/dev/pts"
            mountpoint -q "$rootfs/dev/shm" || mount --bind $qDevShm "$rootfs/dev/shm"
            mountpoint -q "$rootfs/tmp" || mount --bind $qX11Tmp "$rootfs/tmp"
            if [ -d $qSdcard ]; then mountpoint -q "$rootfs/mnt/sdcard" || mount --bind $qSdcard "$rootfs/mnt/sdcard"; fi
            $extraMounts
            env -i $envStr chroot $qRootfs /bin/sh -c $escapedCmd
        """.trimIndent()
    }
}

data class LaunchSpec(
    val executable: String,
    val args: Array<String>,
    val env: Array<String>,
    val workingDir: String
)
