package com.munumaJlu3m.linux3hp.core

import android.content.Context
import android.os.StatFs
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class RootfsInstaller(
    private val context: Context,
    private val runtimeEngine: RuntimeEngine,
    private val mirrorResolver: MirrorResolver,
    private val extractor: ArchiveExtractor
) {
    fun availableStorageBytes(): Long =
        runCatching { StatFs(context.filesDir.absolutePath).availableBytes }.getOrDefault(0L)

    fun install(
        instanceId: String,
        request: InstallRequest,
        seccompEnabled: Boolean,
        cancelled: AtomicBoolean,
        onState: (DistroStatus, Float, String) -> Unit,
        onLog: (String) -> Unit,
        preferredLxcBase: String = MirrorResolver.LXC_STREAMS_BASE,
        autoFastestMirror: Boolean = true
    ): InstalledInstance {
        val arch = DeviceArch.detect()
        val spec = request.spec
        val estimatedBytes = if (request.desktopEnv.isGraphical && !spec.family.isBsd) {
            spec.approxDesktopMb.toLong() * 1024L * 1024L
        } else {
            spec.approxCliMb.toLong() * 1024L * 1024L
        }
        val extRoot = if (request.storageLocation == StorageLocation.EXTERNAL) {
            request.externalRootPath
        } else {
            null
        }
        runtimeEngine.registerInstanceRoot(instanceId, extRoot)
        val freeBytes = runCatching {
            val base = extRoot?.let(::File) ?: context.filesDir
            if (!base.exists()) base.mkdirs()
            StatFs(base.absolutePath).availableBytes
        }.getOrDefault(0L)
        if (freeBytes in 1 until estimatedBytes) {
            throw IllegalStateException(
                "Insufficient storage: ${freeBytes / (1024 * 1024)} MB free, needs ~${estimatedBytes / (1024 * 1024)} MB"
            )
        }

        val instDir = runtimeEngine.instanceDir(instanceId, extRoot)
        val rootfs = runtimeEngine.rootfsDir(instanceId, extRoot)
        val stagingDir = File(instDir, "rootfs_staging")
        stagingDir.deleteRecursively()

        return try {
            if (spec.family.isBsd) {
                installBsdVm(instanceId, instDir, request, arch, seccompEnabled, cancelled, onState, onLog, preferredLxcBase, autoFastestMirror)
            } else {
                installLinuxRootfs(instanceId, rootfs, stagingDir, request, arch, seccompEnabled, cancelled, onState, onLog, preferredLxcBase, autoFastestMirror)
            }
        } catch (t: Throwable) {
            stagingDir.deleteRecursively()
            if (cancelled.get()) {
                instDir.deleteRecursively()
            }
            throw t
        }
    }

    private fun installBsdVm(
        instanceId: String,
        instDir: File,
        request: InstallRequest,
        arch: DeviceArch,
        seccompEnabled: Boolean,
        cancelled: AtomicBoolean,
        onState: (DistroStatus, Float, String) -> Unit,
        onLog: (String) -> Unit,
        preferredLxcBase: String,
        autoFastestMirror: Boolean
    ): InstalledInstance {
        val spec = request.spec
        onState(DistroStatus.DOWNLOADING, 0f, "${spec.name} ${spec.release}")
        val artifact = mirrorResolver.resolve(spec, arch, preferredLxcBase, autoFastestMirror)
        val dlFile = File(context.cacheDir, "downloads/$instanceId.${artifact.archiveExtension}")
        mirrorResolver.downloadUrl(
            urlString = artifact.url,
            destFile = dlFile,
            expectedSha256 = artifact.expectedSha256,
            onProgress = { dl, total ->
                val ratio = if (total > 0L) (dl.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                val detail = formatProgressBytes(dl, total)
                onState(DistroStatus.DOWNLOADING, ratio, detail)
            },
            isCancelled = { cancelled.get() }
        )

        val isQcow2 = artifact.archiveExtension.contains("qcow2")
        val diskFile = File(instDir, if (isQcow2) "disk.qcow2" else "disk.img")
        onState(DistroStatus.EXTRACTING, 0f, diskFile.name)
        extractor.decompressRawImage(
            compressedFile = dlFile,
            archiveExtension = artifact.archiveExtension,
            outputFile = diskFile,
            onProgress = { p -> onState(DistroStatus.EXTRACTING, p, "${(p * 100).toInt()}%") },
            isCancelled = { cancelled.get() }
        )
        dlFile.delete()
        if (cancelled.get()) throw InterruptedException("Cancelled")

        onState(DistroStatus.CONFIGURING, 0.1f, "QEMU")
        ensureQemuRuntime(arch, seccompEnabled, cancelled, onState, onLog)
        if (request.quotaGb > 0 && isQcow2) {
            resizeDiskImage(diskFile.name, request.quotaGb, instDir, seccompEnabled, onLog)
        }
        writeBsdBootScript(instDir, diskFile.name, arch)
        writeBsdProvisionScript(instDir, request)

        val now = System.currentTimeMillis()
        val finalSize = calculateDirectorySize(instDir)
        onState(DistroStatus.INSTALLED, 1f, "")
        return InstalledInstance(
            instanceId = instanceId,
            distroId = spec.id,
            displayName = request.instanceName,
            distroName = spec.name,
            release = artifact.releaseLabel.ifBlank { spec.release },
            family = spec.family,
            arch = arch,
            desktopEnv = request.desktopEnv,
            browser = request.browser,
            shell = request.shell,
            terminal = request.terminal,
            gpuBackend = request.gpuBackend,
            runtimeBackend = RuntimeBackend.QEMU,
            quotaGb = request.quotaGb,
            fastfetchInstalled = false,
            createdAtMillis = now,
            lastLaunchedAtMillis = 0L,
            totalUsageMillis = 0L,
            launchCount = 0L,
            diskBytes = finalSize,
            status = DistroStatus.INSTALLED,
            progress = 1f,
            storageLocation = request.storageLocation,
            externalRootPath = if (request.storageLocation == StorageLocation.EXTERNAL) request.externalRootPath else null,
            qemuRamMb = request.qemuRamMb,
            qemuCpuCores = request.qemuCpuCores,
            bsdDisplayMode = request.bsdDisplayMode,
            vncPort = 5900 + ((instanceId.hashCode() and 0x7FFF) % 90),
            audioEnabled = request.audioEnabled
        )
    }

    private fun installLinuxRootfs(
        instanceId: String,
        rootfs: File,
        stagingDir: File,
        request: InstallRequest,
        arch: DeviceArch,
        seccompEnabled: Boolean,
        cancelled: AtomicBoolean,
        onState: (DistroStatus, Float, String) -> Unit,
        onLog: (String) -> Unit,
        preferredLxcBase: String,
        autoFastestMirror: Boolean
    ): InstalledInstance {
        val spec = request.spec
        stagingDir.mkdirs()

        val releaseLabel: String
        if (spec.isBuiltIn) {
            releaseLabel = spec.release
            onState(DistroStatus.EXTRACTING, 0.05f, "${spec.name} ${spec.release}")
            val assetPath = "rootfs/alpine-${arch.alpineAssetArch}.tgz"
            val assetSize = runCatching {
                context.assets.openFd(assetPath).use { it.length }
            }.getOrDefault(4_000_000L)
            context.assets.open(assetPath).use { stream ->
                extractor.extractTarStream(
                    rawStream = stream,
                    totalBytes = assetSize,
                    archiveExtension = "tgz",
                    targetDir = stagingDir,
                    onProgress = { p -> onState(DistroStatus.EXTRACTING, p, "${(p * 100).toInt()}%") },
                    isCancelled = { cancelled.get() }
                )
            }
        } else {
            onState(DistroStatus.DOWNLOADING, 0f, spec.release)
            val artifact = mirrorResolver.resolve(spec, arch, preferredLxcBase, autoFastestMirror)
            releaseLabel = artifact.releaseLabel.ifBlank { spec.release }
            val dlFile = File(context.cacheDir, "downloads/$instanceId.${artifact.archiveExtension}")
            mirrorResolver.downloadUrl(
                urlString = artifact.url,
                destFile = dlFile,
                expectedSha256 = artifact.expectedSha256,
                onProgress = { dl, total ->
                    val ratio = if (total > 0L) (dl.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                    onState(DistroStatus.DOWNLOADING, ratio, formatProgressBytes(dl, total))
                },
                isCancelled = { cancelled.get() }
            )

            onState(DistroStatus.EXTRACTING, 0f, "")
            extractor.extractFile(
                archiveFile = dlFile,
                archiveExtension = artifact.archiveExtension,
                targetDir = stagingDir,
                onProgress = { p -> onState(DistroStatus.EXTRACTING, p, "${(p * 100).toInt()}%") },
                isCancelled = { cancelled.get() }
            )
            dlFile.delete()
        }

        if (cancelled.get()) throw InterruptedException("Cancelled")

        onState(DistroStatus.CONFIGURING, 0.1f, "")
        rootfs.deleteRecursively()
        if (!stagingDir.renameTo(rootfs)) {
            stagingDir.copyRecursively(rootfs, overwrite = true)
            stagingDir.deleteRecursively()
        }

        configureBaseRootfs(spec, arch, rootfs, request, autoFastestMirror)

        val extRoot = if (request.storageLocation == StorageLocation.EXTERNAL) request.externalRootPath else null
        val setupScript = buildPackageSetupScript(request)
        if (setupScript.isNotBlank()) {
            val draft = InstalledInstance(
                instanceId = instanceId,
                distroId = spec.id,
                displayName = request.instanceName,
                distroName = spec.name,
                release = releaseLabel,
                family = spec.family,
                arch = arch,
                desktopEnv = request.desktopEnv,
                browser = request.browser,
                shell = request.shell,
                terminal = request.terminal,
                gpuBackend = request.gpuBackend,
                runtimeBackend = request.runtimeBackend,
                quotaGb = request.quotaGb,
                fastfetchInstalled = true,
                createdAtMillis = 0L,
                lastLaunchedAtMillis = 0L,
                totalUsageMillis = 0L,
                launchCount = 0L,
                storageLocation = request.storageLocation,
                externalRootPath = extRoot
            )
            val launchSpec = runtimeEngine.buildLaunchCommand(
                instance = draft,
                shellCommand = setupScript,
                seccompEnabled = seccompEnabled,
                withDisplay = false
            )
            runSetupProcess(launchSpec, cancelled, onState, onLog)
        }

        val fastfetchPresent = ensureFastfetchFallbackIfMissing(rootfs, arch, cancelled)
        configureUserShellAndProfile(rootfs, request.shell, request.browser, request.terminal, fastfetchPresent)

        var createdExt4 = false
        if (request.hardQuotaImage && request.quotaGb > 0 && request.runtimeBackend == RuntimeBackend.CHROOT) {
            createdExt4 = tryCreateExt4QuotaImage(
                instanceId = instanceId,
                extRoot = extRoot,
                quotaGb = request.quotaGb,
                seccompEnabled = seccompEnabled,
                onLog = onLog
            )
        }

        val now = System.currentTimeMillis()
        val diskBytes = calculateDirectorySize(runtimeEngine.instanceDir(instanceId, extRoot))
        onState(DistroStatus.INSTALLED, 1f, "")
        return InstalledInstance(
            instanceId = instanceId,
            distroId = spec.id,
            displayName = request.instanceName,
            distroName = spec.name,
            release = releaseLabel,
            family = spec.family,
            arch = arch,
            desktopEnv = request.desktopEnv,
            browser = request.browser,
            shell = request.shell,
            terminal = request.terminal,
            gpuBackend = request.gpuBackend,
            runtimeBackend = request.runtimeBackend,
            quotaGb = request.quotaGb,
            fastfetchInstalled = fastfetchPresent,
            createdAtMillis = now,
            lastLaunchedAtMillis = 0L,
            totalUsageMillis = 0L,
            launchCount = 0L,
            diskBytes = diskBytes,
            status = DistroStatus.INSTALLED,
            progress = 1f,
            storageLocation = request.storageLocation,
            externalRootPath = extRoot,
            hardQuotaImage = createdExt4,
            audioEnabled = request.audioEnabled,
            slimInstall = request.slimInstall
        )
    }

    fun tryCreateExt4QuotaImage(
        instanceId: String,
        extRoot: String?,
        quotaGb: Int,
        seccompEnabled: Boolean,
        onLog: (String) -> Unit
    ): Boolean {
        val su = RootDetector.findSuBinary() ?: return false
        val imgFile = runtimeEngine.quotaExt4File(instanceId, extRoot)
        val rootfs = runtimeEngine.rootfsDir(instanceId, extRoot)
        val mbSize = (quotaGb * 1024).coerceAtLeast(512)
        val script = """
            rm -f "${imgFile.absolutePath}"
            truncate -s ${mbSize}M "${imgFile.absolutePath}" 2>/dev/null || dd if=/dev/zero of="${imgFile.absolutePath}" bs=1M count=0 seek=${mbSize}
            if command -v mke2fs >/dev/null 2>&1; then
                mke2fs -t ext4 -F "${imgFile.absolutePath}"
            elif command -v mkfs.ext4 >/dev/null 2>&1; then
                mkfs.ext4 -F "${imgFile.absolutePath}"
            else
                exit 2
            fi
            TMP_MNT="${imgFile.parentFile?.absolutePath}/mnt_quota"
            mkdir -p "${'$'}TMP_MNT"
            trap 'umount "${'$'}TMP_MNT" 2>/dev/null || true; rmdir "${'$'}TMP_MNT" 2>/dev/null || true' EXIT
            mount -o loop "${imgFile.absolutePath}" "${'$'}TMP_MNT"
            cp -a "${rootfs.absolutePath}/." "${'$'}TMP_MNT/"
        """.trimIndent()
        return runCatching {
            val proc = ProcessBuilder(su, "-c", script).redirectErrorStream(true).start()
            readLinesSafe(proc.inputStream, onLine = onLog)
            if (!proc.waitFor(180, TimeUnit.SECONDS)) {
                proc.destroyForcibly()
                imgFile.delete()
                return@runCatching false
            }
            val code = proc.exitValue()
            if (code == 0 && imgFile.exists()) {
                true
            } else {
                imgFile.delete()
                false
            }
        }.getOrDefault(false)
    }

    fun uninstall(instanceId: String, externalRootPath: String? = null) {
        runtimeEngine.instanceDir(instanceId, externalRootPath).deleteRecursively()
        runtimeEngine.registerInstanceRoot(instanceId, null)
    }

    fun calculateDirectorySize(dir: File): Long {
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

    private fun ensureQemuRuntime(
        arch: DeviceArch,
        seccompEnabled: Boolean,
        cancelled: AtomicBoolean,
        onState: (DistroStatus, Float, String) -> Unit,
        onLog: (String) -> Unit
    ) {
        val qemuRootfs = runtimeEngine.qemuRuntimeRootfsDir()
        val qemuBinName = if (arch == DeviceArch.ARM64) "qemu-system-aarch64" else "qemu-system-x86_64"
        if (File(qemuRootfs, "usr/bin/$qemuBinName").exists()) return

        qemuRootfs.deleteRecursively()
        qemuRootfs.mkdirs()
        val assetPath = "rootfs/alpine-${arch.alpineAssetArch}.tgz"
        try {
            context.assets.open(assetPath).use { stream ->
                extractor.extractTarStream(
                    rawStream = stream,
                    totalBytes = 0L,
                    archiveExtension = "tgz",
                    targetDir = qemuRootfs,
                    onProgress = {},
                    isCancelled = { cancelled.get() }
                )
            }
            configureDnsAndHosts(qemuRootfs)
            val extraFw = if (arch == DeviceArch.ARM64) "aavmf ovmf" else "seabios"
            val installCmd = "apk update && apk add --no-cache $qemuBinName qemu-img && (apk add --no-cache $extraFw || true)"
            val spec = runtimeEngine.buildQemuCommand(installCmd, seccompEnabled, null)
            runSetupProcess(spec, cancelled, onState, onLog)
        } catch (t: Throwable) {
            qemuRootfs.deleteRecursively()
            throw t
        }
    }

    private fun resizeDiskImage(
        diskFileName: String,
        quotaGb: Int,
        instDir: File,
        seccompEnabled: Boolean,
        onLog: (String) -> Unit
    ) {
        val cmd = "qemu-img resize /vm/$diskFileName ${quotaGb}G || true"
        val spec = runtimeEngine.buildQemuCommand(cmd, seccompEnabled, instDir)
        runCatching {
            val pb = buildProcessBuilder(spec)
            val proc = pb.start()
            readLinesSafe(proc.inputStream, onLine = onLog)
            if (!proc.waitFor(30, TimeUnit.SECONDS)) {
                proc.destroyForcibly()
            }
        }
    }

    private fun writeBsdBootScript(instDir: File, diskFileName: String, arch: DeviceArch) {
        val script = if (arch == DeviceArch.ARM64) {
            """
            #!/bin/sh
            RAM="${'$'}{QEMU_RAM_MB:-1024}"
            SMP="${'$'}{QEMU_SMP:-2}"
            MODE="${'$'}{QEMU_DISPLAY_MODE:-VNC_GUI}"
            VNC_DISP="${'$'}{QEMU_VNC_DISPLAY:-0}"
            SSH_PORT="${'$'}{QEMU_SSH_PORT:-2222}"
            EFI_BIOS=""
            for p in /usr/share/qemu/edk2-aarch64-code.fd /usr/share/aavmf/QEMU_EFI.fd /usr/share/AAVMF/AAVMF_CODE.fd /usr/share/ovmf/QEMU_EFI.fd; do
                if [ -f "${'$'}p" ]; then
                    EFI_BIOS="${'$'}p"
                    break
                fi
            done
            BIOS_OPT=""
            if [ -n "${'$'}EFI_BIOS" ]; then
                BIOS_OPT="-bios ${'$'}EFI_BIOS"
            fi
            DISP_OPT="-nographic"
            if [ "${'$'}MODE" = "VNC_GUI" ]; then
                DISP_OPT="-vnc 127.0.0.1:${'$'}VNC_DISP -device virtio-gpu-pci -device qemu-xhci -device usb-kbd -device usb-tablet -serial mon:stdio"
            fi
            exec qemu-system-aarch64 -M virt -cpu cortex-a57 -smp "${'$'}SMP" -m "${'$'}RAM" ${'$'}BIOS_OPT ${'$'}DISP_OPT \
                -drive if=none,file=/vm/$diskFileName,id=hd0 \
                -device virtio-blk-pci,drive=hd0 \
                -netdev user,id=net0,tftp=/vm,hostfwd=tcp:127.0.0.1:${'$'}SSH_PORT-:22 \
                -device virtio-net-pci,netdev=net0
            """.trimIndent()
        } else {
            """
            #!/bin/sh
            RAM="${'$'}{QEMU_RAM_MB:-1024}"
            SMP="${'$'}{QEMU_SMP:-2}"
            MODE="${'$'}{QEMU_DISPLAY_MODE:-VNC_GUI}"
            VNC_DISP="${'$'}{QEMU_VNC_DISPLAY:-0}"
            SSH_PORT="${'$'}{QEMU_SSH_PORT:-2222}"
            DISP_OPT="-nographic"
            if [ "${'$'}MODE" = "VNC_GUI" ]; then
                DISP_OPT="-vnc 127.0.0.1:${'$'}VNC_DISP -vga std -device qemu-xhci -device usb-tablet -serial mon:stdio"
            fi
            exec qemu-system-x86_64 -M pc -cpu qemu64 -smp "${'$'}SMP" -m "${'$'}RAM" ${'$'}DISP_OPT \
                -drive file=/vm/$diskFileName,if=virtio \
                -netdev user,id=net0,tftp=/vm,hostfwd=tcp:127.0.0.1:${'$'}SSH_PORT-:22 \
                -device virtio-net-pci,netdev=net0
            """.trimIndent()
        }
        val bootFile = File(instDir, "boot-vm.sh")
        bootFile.writeText(script + "\n")
        PtyBridge.chmodPath(bootFile.absolutePath, 0x1ED)
    }

    private fun writeBsdProvisionScript(instDir: File, request: InstallRequest) {
        val script = buildBsdProvisionScript(request)
        val outFile = File(instDir, "provision-bsd.sh")
        outFile.writeText(script + "\n")
        PtyBridge.chmodPath(outFile.absolutePath, 0x1ED)
    }

    private fun configureDnsAndHosts(rootfs: File) {
        File(rootfs, "root").mkdirs()
        File(rootfs, "tmp").apply {
            mkdirs()
            PtyBridge.chmodPath(absolutePath, 0x3FF)
        }
        File(rootfs, "etc").mkdirs()
        val resolv = File(rootfs, "etc/resolv.conf")
        if (Files.isSymbolicLink(resolv.toPath()) || resolv.exists()) resolv.delete()
        resolv.writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n")
        val hosts = File(rootfs, "etc/hosts")
        if (!hosts.exists()) hosts.writeText("127.0.0.1 localhost\n::1 localhost\n")
    }

    private fun configureBaseRootfs(
        spec: DistroSpec,
        arch: DeviceArch,
        rootfs: File,
        request: InstallRequest,
        autoFastestMirror: Boolean = true
    ) {
        configureDnsAndHosts(rootfs)
        File(rootfs, "run/dbus").mkdirs()
        File(rootfs, "usr/local/bin").mkdirs()

        val bwrap = File(rootfs, "usr/local/bin/bwrap")
        bwrap.writeText(
            """
            #!/bin/sh
            while [ "${'$'}#" -gt 0 ]; do
                case "${'$'}1" in
                    --ro-bind|--ro-bind-try|--bind|--bind-try|--dev-bind|--dev-bind-try|--symlink|--bind-data|--ro-bind-data|--chmod|--setenv|--perms|--size)
                        shift 3 2>/dev/null || shift
                        ;;
                    --chdir|--unsetenv|--dir|--tmpfs|--proc|--dev|--file|--seccomp|--add-seccomp-fd|--info-fd|--json-status-fd|--sync-fd|--lock-file|--uid|--gid|--hostname|--remount-ro|--mqueue|--userns|--userns2|--pidns|--cap-add|--cap-drop|--argv0|--block-fd|--userns-block-fd)
                        shift 2 2>/dev/null || shift
                        ;;
                    --)
                        shift
                        break
                        ;;
                    -*)
                        shift
                        ;;
                    *)
                        break
                        ;;
                esac
            done
            exec "${'$'}@"
            """.trimIndent() + "\n"
        )
        PtyBridge.chmodPath(bwrap.absolutePath, 0x1ED)

        if (spec.family == DistroFamily.APK && autoFastestMirror && spec.id != "busybox") {
            val fastestAlpine = runCatching {
                MirrorBenchmark.probeFastestForKindBlocking(MirrorKind.ALPINE).firstOrNull()
            }.getOrNull()
            val reposFile = File(rootfs, "etc/apk/repositories")
            if (!fastestAlpine.isNullOrBlank() && reposFile.exists()) {
                val base = fastestAlpine.trimEnd('/')
                val branch = if (spec.lxcRelease == "edge") "edge" else "v${spec.lxcRelease}"
                val lines = listOf("$base/$branch/main", "$base/$branch/community")
                reposFile.writeText(lines.joinToString("\n") + "\n")
            }
        }

        if (spec.family == DistroFamily.DEB) {
            val aptConf = File(rootfs, "etc/apt/apt.conf.d").apply { mkdirs() }
            File(aptConf, "99-3hplinux").writeText(
                "APT::Sandbox::User \"root\";\n" +
                    "Acquire::Retries \"3\";\n"
            )
            if (autoFastestMirror && spec.lxcAlias == "debian") {
                val fastestDeb = runCatching {
                    MirrorBenchmark.probeFastestForKindBlocking(MirrorKind.DEBIAN).firstOrNull()
                }.getOrNull()
                val sources = File(rootfs, "etc/apt/sources.list")
                if (!fastestDeb.isNullOrBlank() && sources.exists()) {
                    val clean = fastestDeb.trimEnd('/')
                    val existing = sources.readText()
                    val replaced = existing.replace("http://deb.debian.org/debian", clean)
                        .replace("https://deb.debian.org/debian", clean)
                    if (replaced != existing) sources.writeText(replaced)
                }
            }
            val sbin = File(rootfs, "usr/sbin").apply { mkdirs() }
            val policy = File(sbin, "policy-rc.d")
            policy.writeText("#!/bin/sh\nexit 101\n")
            PtyBridge.chmodPath(policy.absolutePath, 0x1ED)
        }

        if (spec.family == DistroFamily.ARCH) {
            val pacmanConf = File(rootfs, "etc/pacman.conf")
            if (pacmanConf.exists()) {
                var text = pacmanConf.readText()
                text = text.replace(Regex("""(?m)^CheckSpace$"""), "#CheckSpace")
                if (!text.contains("DisableSandbox")) {
                    text = text.replaceFirst("[options]", "[options]\nDisableSandbox")
                }
                pacmanConf.writeText(text)
            }
            val mirrorListDir = File(rootfs, "etc/pacman.d").apply { mkdirs() }
            val mirrorFile = File(mirrorListDir, "mirrorlist")
            if (arch == DeviceArch.X86_64) {
                val fastestArch = if (autoFastestMirror) {
                    runCatching {
                        MirrorBenchmark.probeFastestForKindBlocking(MirrorKind.ARCH).firstOrNull()
                    }.getOrNull()
                } else {
                    null
                }
                val base = (fastestArch ?: "https://geo.mirror.pkgbuild.com/").trimEnd('/')
                mirrorFile.writeText("Server = $base/\$repo/os/\$arch\nServer = https://geo.mirror.pkgbuild.com/\$repo/os/\$arch\n")
            } else {
                mirrorFile.writeText("Server = http://mirror.archlinuxarm.org/\$arch/\$repo\n")
            }
        }

        if (spec.family == DistroFamily.DNF) {
            val dnfDir = File(rootfs, "etc/dnf").apply { mkdirs() }
            val dnfConf = File(dnfDir, "dnf.conf")
            val existing = if (dnfConf.exists()) dnfConf.readText() else "[main]\n"
            if (!existing.contains("tsflags=nodocs")) {
                dnfConf.writeText(existing + "\ntsflags=nodocs\n")
            }
        }

        writeHelperScripts(rootfs, request)
        if (request.desktopEnv == DesktopEnv.XFCE && !spec.family.isBsd) {
            writeXfceConfig(rootfs, request)
        }
    }

    private fun writeXfceConfig(rootfs: File, request: InstallRequest) {
        val gtk3Dir = File(rootfs, "root/.config/gtk-3.0").apply { mkdirs() }
        File(gtk3Dir, "settings.ini").writeText(
            """
            [Settings]
            gtk-theme-name=Adwaita
            gtk-icon-theme-name=Adwaita
            gtk-fallback-icon-theme=hicolor
            gtk-font-name=DejaVu Sans 10
            gtk-cursor-theme-name=Adwaita
            gtk-cursor-theme-size=24
            gtk-application-prefer-dark-theme=1
            """.trimIndent() + "\n"
        )

        val xfceDir = File(rootfs, "root/.config/xfce4").apply { mkdirs() }
        val browserHelper = if (request.browser != StarterBrowser.NONE) "3hp-browser" else ""
        File(xfceDir, "helpers.rc").writeText(
            buildString {
                appendLine("TerminalEmulator=3hp-terminal")
                appendLine("FileManager=thunar")
                if (browserHelper.isNotBlank()) {
                    appendLine("WebBrowser=$browserHelper")
                }
            }
        )

        val localApps = File(rootfs, "root/.local/share/applications").apply { mkdirs() }
        val termDesktop = """
            [Desktop Entry]
            Version=1.0
            Type=Application
            Name=Terminal
            Comment=Terminal Emulator
            Exec=/usr/local/bin/3hp-terminal
            Icon=utilities-terminal
            Terminal=false
            Categories=System;TerminalEmulator;
        """.trimIndent() + "\n"
        File(localApps, "3hp-terminal.desktop").writeText(termDesktop)

        val filesDesktop = """
            [Desktop Entry]
            Version=1.0
            Type=Application
            Name=Files
            Comment=File Manager
            Exec=/usr/bin/thunar
            Icon=system-file-manager
            Terminal=false
            Categories=System;FileManager;
        """.trimIndent() + "\n"

        val browserDesktop = """
            [Desktop Entry]
            Version=1.0
            Type=Application
            Name=Browser
            Comment=Web Browser
            Exec=/usr/local/bin/3hp-browser
            Icon=org.xfce.webbrowser
            Terminal=false
            Categories=Network;WebBrowser;
        """.trimIndent() + "\n"
        if (request.browser != StarterBrowser.NONE) {
            File(localApps, "3hp-browser.desktop").writeText(browserDesktop)
        }

        val appfinderDesktop = """
            [Desktop Entry]
            Version=1.0
            Type=Application
            Name=Applications
            Comment=Find and launch applications
            Exec=/usr/bin/xfce4-appfinder --disable-server
            Icon=system-search
            Terminal=false
            Categories=Utility;
        """.trimIndent() + "\n"

        val panelDir = File(xfceDir, "panel")
        File(panelDir, "launcher-13").apply { mkdirs() }.let {
            File(it, "terminal.desktop").writeText(termDesktop)
        }
        File(panelDir, "launcher-14").apply { mkdirs() }.let {
            File(it, "files.desktop").writeText(filesDesktop)
        }
        val includeBrowser = request.browser != StarterBrowser.NONE
        if (includeBrowser) {
            File(panelDir, "launcher-15").apply { mkdirs() }.let {
                File(it, "browser.desktop").writeText(browserDesktop)
            }
        }
        File(panelDir, "launcher-16").apply { mkdirs() }.let {
            File(it, "appfinder.desktop").writeText(appfinderDesktop)
        }

        val dockIds = buildString {
            appendLine("        <value type=\"int\" value=\"11\"/>")
            appendLine("        <value type=\"int\" value=\"12\"/>")
            appendLine("        <value type=\"int\" value=\"13\"/>")
            appendLine("        <value type=\"int\" value=\"14\"/>")
            if (includeBrowser) {
                appendLine("        <value type=\"int\" value=\"15\"/>")
            }
            appendLine("        <value type=\"int\" value=\"16\"/>")
            appendLine("        <value type=\"int\" value=\"17\"/>")
            append("        <value type=\"int\" value=\"18\"/>")
        }
        val browserPluginXml = if (includeBrowser) {
            """
                <property name="plugin-15" type="string" value="launcher">
                  <property name="items" type="array">
                    <value type="string" value="browser.desktop"/>
                  </property>
                </property>
            """.trimIndent()
        } else {
            ""
        }

        val xfconfDir = File(xfceDir, "xfconf/xfce-perchannel-xml").apply { mkdirs() }
        File(xfconfDir, "xfce4-panel.xml").writeText(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <channel name="xfce4-panel" version="1.0">
              <property name="configver" type="int" value="2"/>
              <property name="panels" type="array">
                <value type="int" value="1"/>
                <value type="int" value="2"/>
                <property name="dark-mode" type="bool" value="true"/>
                <property name="panel-1" type="empty">
                  <property name="position" type="string" value="p=6;x=0;y=0"/>
                  <property name="length" type="uint" value="100"/>
                  <property name="position-locked" type="bool" value="true"/>
                  <property name="icon-size" type="uint" value="16"/>
                  <property name="size" type="uint" value="30"/>
                  <property name="plugin-ids" type="array">
                    <value type="int" value="1"/>
                    <value type="int" value="2"/>
                    <value type="int" value="3"/>
                    <value type="int" value="4"/>
                    <value type="int" value="5"/>
                    <value type="int" value="8"/>
                    <value type="int" value="9"/>
                    <value type="int" value="10"/>
                  </property>
                </property>
                <property name="panel-2" type="empty">
                  <property name="autohide-behavior" type="uint" value="0"/>
                  <property name="position" type="string" value="p=10;x=0;y=0"/>
                  <property name="length" type="uint" value="1"/>
                  <property name="position-locked" type="bool" value="true"/>
                  <property name="icon-size" type="uint" value="28"/>
                  <property name="size" type="uint" value="44"/>
                  <property name="plugin-ids" type="array">
            $dockIds
                  </property>
                </property>
              </property>
              <property name="plugins" type="empty">
                <property name="plugin-1" type="string" value="applicationsmenu">
                  <property name="button-title" type="string" value="Apps"/>
                  <property name="button-icon" type="string" value="org.xfce.panel.applicationsmenu"/>
                  <property name="show-button-title" type="bool" value="true"/>
                </property>
                <property name="plugin-2" type="string" value="tasklist">
                  <property name="grouping" type="uint" value="1"/>
                </property>
                <property name="plugin-3" type="string" value="separator">
                  <property name="expand" type="bool" value="true"/>
                  <property name="style" type="uint" value="0"/>
                </property>
                <property name="plugin-4" type="string" value="pager">
                  <property name="rows" type="uint" value="1"/>
                </property>
                <property name="plugin-5" type="string" value="separator">
                  <property name="style" type="uint" value="0"/>
                </property>
                <property name="plugin-8" type="string" value="clock"/>
                <property name="plugin-9" type="string" value="separator">
                  <property name="style" type="uint" value="0"/>
                </property>
                <property name="plugin-10" type="string" value="actions"/>
                <property name="plugin-11" type="string" value="showdesktop"/>
                <property name="plugin-12" type="string" value="separator"/>
                <property name="plugin-13" type="string" value="launcher">
                  <property name="items" type="array">
                    <value type="string" value="terminal.desktop"/>
                  </property>
                </property>
                <property name="plugin-14" type="string" value="launcher">
                  <property name="items" type="array">
                    <value type="string" value="files.desktop"/>
                  </property>
                </property>
                $browserPluginXml
                <property name="plugin-16" type="string" value="launcher">
                  <property name="items" type="array">
                    <value type="string" value="appfinder.desktop"/>
                  </property>
                </property>
                <property name="plugin-17" type="string" value="separator"/>
                <property name="plugin-18" type="string" value="directorymenu"/>
              </property>
            </channel>
            """.trimIndent() + "\n"
        )

        File(xfconfDir, "xsettings.xml").writeText(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <channel name="xsettings" version="1.0">
              <property name="Net" type="empty">
                <property name="ThemeName" type="string" value="Adwaita"/>
                <property name="IconThemeName" type="string" value="Adwaita"/>
                <property name="DoubleClickTime" type="int" value="400"/>
                <property name="EnableEventSounds" type="bool" value="false"/>
                <property name="EnableInputFeedbackSounds" type="bool" value="false"/>
              </property>
              <property name="Gtk" type="empty">
                <property name="FontName" type="string" value="DejaVu Sans 10"/>
                <property name="CursorThemeName" type="string" value="Adwaita"/>
                <property name="CursorThemeSize" type="int" value="24"/>
              </property>
            </channel>
            """.trimIndent() + "\n"
        )

        File(xfconfDir, "xfwm4.xml").writeText(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <channel name="xfwm4" version="1.0">
              <property name="general" type="empty">
                <property name="use_compositing" type="bool" value="false"/>
                <property name="workspace_count" type="int" value="4"/>
                <property name="theme" type="string" value="Default"/>
                <property name="title_font" type="string" value="DejaVu Sans Bold 9"/>
              </property>
            </channel>
            """.trimIndent() + "\n"
        )

        File(xfconfDir, "xfce4-appfinder.xml").writeText(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <channel name="xfce4-appfinder" version="1.0">
              <property name="enable-service" type="bool" value="false"/>
              <property name="single-window" type="bool" value="true"/>
              <property name="always-center" type="bool" value="true"/>
              <property name="icon-size" type="uint" value="2"/>
            </channel>
            """.trimIndent() + "\n"
        )

        File(xfconfDir, "xfce4-desktop.xml").writeText(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <channel name="xfce4-desktop" version="1.0">
              <property name="backdrop" type="empty">
                <property name="screen0" type="empty">
                  <property name="monitor0" type="empty">
                    <property name="workspace0" type="empty">
                      <property name="color-style" type="int" value="0"/>
                      <property name="image-style" type="int" value="0"/>
                      <property name="rgba1" type="array">
                        <value type="double" value="0.066"/>
                        <value type="double" value="0.066"/>
                        <value type="double" value="0.075"/>
                        <value type="double" value="1"/>
                      </property>
                    </property>
                  </property>
                </property>
              </property>
            </channel>
            """.trimIndent() + "\n"
        )
    }

    private fun writeHelperScripts(rootfs: File, request: InstallRequest) {
        val termWrapper = File(rootfs, "usr/local/bin/3hp-terminal")
        termWrapper.writeText(
            """
            #!/bin/sh
            for t in ${request.terminal.executable} xfce4-terminal alacritty kitty foot wezterm konsole tilix terminator mate-terminal sakura urxvt st lxterminal xterm; do
                if command -v "${'$'}t" >/dev/null 2>&1; then
                    exec "${'$'}t" "${'$'}@"
                fi
            done
            exec /bin/sh -l
            """.trimIndent() + "\n"
        )
        PtyBridge.chmodPath(termWrapper.absolutePath, 0x1ED)

        val browserCmd = when (request.browser) {
            StarterBrowser.FIREFOX -> "firefox firefox-esr falkon epiphany chromium chromium-browser"
            StarterBrowser.CHROMIUM -> "chromium chromium-browser google-chrome firefox firefox-esr falkon"
            StarterBrowser.MIDORI -> "midori falkon epiphany firefox firefox-esr chromium chromium-browser"
            StarterBrowser.FALKON -> "falkon epiphany firefox firefox-esr chromium chromium-browser"
            StarterBrowser.EPIPHANY -> "epiphany falkon midori firefox firefox-esr chromium"
            StarterBrowser.QUTEBROWSER -> "qutebrowser falkon firefox firefox-esr chromium"
            StarterBrowser.BADWOLF -> "badwolf epiphany midori falkon firefox"
            StarterBrowser.DILLO -> "dillo netsurf-gtk netsurf falkon firefox"
            StarterBrowser.NETSURF -> "netsurf-gtk netsurf dillo falkon firefox"
            StarterBrowser.W3M -> "w3m"
            StarterBrowser.LINKS -> "links"
            StarterBrowser.LYNX -> "lynx"
            StarterBrowser.NONE -> ""
        }
        if (browserCmd.isNotBlank()) {
            val browserWrapper = File(rootfs, "usr/local/bin/3hp-browser")
            val body = if (request.browser.isCli) {
                val cliBin = request.browser.id
                """
                #!/bin/sh
                if command -v $cliBin >/dev/null 2>&1; then
                    exec /usr/local/bin/3hp-terminal -e $cliBin "${'$'}@"
                fi
                exec /usr/local/bin/3hp-terminal
                """.trimIndent() + "\n"
            } else {
                """
                #!/bin/sh
                for b in $browserCmd; do
                    if command -v "${'$'}b" >/dev/null 2>&1; then
                        exec "${'$'}b" "${'$'}@"
                    fi
                done
                exec /usr/local/bin/3hp-terminal
                """.trimIndent() + "\n"
            }
            browserWrapper.writeText(body)
            PtyBridge.chmodPath(browserWrapper.absolutePath, 0x1ED)
        }

        val xfceSessionCmd =
            "if command -v dbus-update-activation-environment >/dev/null 2>&1; then " +
                "dbus-update-activation-environment DISPLAY XDG_CURRENT_DESKTOP XDG_MENU_PREFIX XDG_CONFIG_HOME XDG_DATA_HOME XDG_CONFIG_DIRS XDG_DATA_DIRS XDG_SESSION_TYPE >/dev/null 2>&1 || true; " +
                "fi; " +
                "for xd in /usr/lib/xfce4/xfconf/xfconfd /usr/libexec/xfconfd /usr/lib/xfconfd; do " +
                "if [ -x \"${'$'}xd\" ]; then \"${'$'}xd\" >/dev/null 2>&1 & break; fi; done; " +
                "sleep 0.3; " +
                "xfsettingsd --daemon --sm-client-disable >/dev/null 2>&1 & " +
                "xfwm4 --compositor=off --sm-client-disable >/dev/null 2>&1 & " +
                "sleep 1.2; " +
                "xfce4-panel --sm-client-disable >/dev/null 2>&1 & " +
                "exec xfdesktop --sm-client-disable"

        val deLauncher = when (request.desktopEnv) {
            DesktopEnv.XFCE ->
                "if command -v dbus-run-session >/dev/null 2>&1; then " +
                    "dbus-run-session -- sh -c '$xfceSessionCmd'; " +
                    "elif command -v dbus-launch >/dev/null 2>&1; then " +
                    "dbus-launch --exit-with-session sh -c '$xfceSessionCmd'; " +
                    "else sh -c '$xfceSessionCmd'; fi"
            DesktopEnv.LXQT -> "dbus-run-session -- startlxqt || dbus-launch --exit-with-session startlxqt || exec startlxqt"
            DesktopEnv.MATE -> "dbus-run-session -- mate-session || dbus-launch --exit-with-session mate-session || exec mate-session"
            DesktopEnv.LXDE -> "dbus-run-session -- startlxde || dbus-launch --exit-with-session startlxde || exec startlxde"
            DesktopEnv.OPENBOX -> "exec openbox-session"
            DesktopEnv.I3 -> "exec i3"
            DesktopEnv.CRUOR_WM -> "exec /usr/local/bin/3hp-cruorwm-launch.sh"
            DesktopEnv.CLI -> "exec ${request.shell.binaryPath} -l"
        }

        val hidpiScript = File(rootfs, "usr/local/bin/3hp-hidpi.sh")
        hidpiScript.writeText(
            """
            #!/bin/sh
            DPI="${'$'}{THREEP_DPI:-96}"
            printf 'Xft.dpi: %s\nXcursor.size: %s\n' "${'$'}DPI" "${'$'}{XCURSOR_SIZE:-24}" > /root/.Xresources
            if command -v xrdb >/dev/null 2>&1 && [ -n "${'$'}DISPLAY" ]; then
                xrdb -merge /root/.Xresources 2>/dev/null || true
            fi
            """.trimIndent() + "\n"
        )
        PtyBridge.chmodPath(hidpiScript.absolutePath, 0x1ED)

        val usbSerialScript = File(rootfs, "usr/local/bin/3hp-usb-serial")
        usbSerialScript.writeText(
            """
            #!/bin/sh
            PORT="${'$'}{1:-${'$'}{THREEP_USB_SERIAL_PORT:-4720}}"
            DEV="${'$'}{2:-/dev/ttyUSB0}"
            if ! command -v socat >/dev/null 2>&1; then
                echo "Install socat to bind USB serial bridge to ${'$'}DEV"
                exit 1
            fi
            echo "Bridging 127.0.0.1:${'$'}PORT -> ${'$'}DEV"
            exec socat pty,link="${'$'}DEV",raw,echo=0 tcp:127.0.0.1:"${'$'}PORT"
            """.trimIndent() + "\n"
        )
        PtyBridge.chmodPath(usbSerialScript.absolutePath, 0x1ED)

        val cruorScript = File(rootfs, "usr/local/bin/3hp-cruorwm-launch.sh")
        cruorScript.writeText(
            """
            #!/bin/sh
            export XDG_CURRENT_DESKTOP=cruorwm
            export XDG_SESSION_TYPE=wayland
            export WLR_BACKENDS="${'$'}{WLR_BACKENDS:-x11}"
            export WLR_RENDERER="${'$'}{WLR_RENDERER:-pixman}"
            export WLR_LIBINPUT_NO_DEVICES=1
            export WLR_NO_HARDWARE_CURSORS=1
            export XDG_RUNTIME_DIR="${'$'}{XDG_RUNTIME_DIR:-/tmp/runtime-root}"
            export LANG="${'$'}{LANG:-C.UTF-8}"
            mkdir -p "${'$'}XDG_RUNTIME_DIR" /root/.config/cruor-wm
            chmod 700 "${'$'}XDG_RUNTIME_DIR"
            if [ ! -f /root/.config/cruor-wm/cruorwm.conf ] && [ -f /usr/share/cruor-wm/cruorwm.conf ]; then
                cp -f /usr/share/cruor-wm/cruorwm.conf /root/.config/cruor-wm/cruorwm.conf
            fi
            if [ -n "${'$'}THREEP_XKB_LAYOUT" ] && [ -f /root/.config/cruor-wm/cruorwm.conf ]; then
                sed -i "s/^kb_layout = .*/kb_layout = ${'$'}THREEP_XKB_LAYOUT/" /root/.config/cruor-wm/cruorwm.conf 2>/dev/null || true
            fi
            if command -v cruor-wm-session >/dev/null 2>&1; then
                exec cruor-wm-session
            fi
            if command -v cruorwm >/dev/null 2>&1; then
                if command -v dbus-run-session >/dev/null 2>&1; then
                    if command -v cruorbar >/dev/null 2>&1; then
                        exec dbus-run-session -- cruorwm -s cruorbar
                    fi
                    exec dbus-run-session -- cruorwm
                fi
                if command -v cruorbar >/dev/null 2>&1; then
                    exec cruorwm -s cruorbar
                fi
                exec cruorwm
            fi
            echo "cruor-wm v0.6.6 binary not found."
            echo "Build deps: wlroots0.20-dev, libdrm-dev, libinput-dev, dbus-dev, cairo-dev, pango-dev, pixman-dev, wayland-protocols, meson, samurai"
            echo "Clone: git clone --branch v0.6.6 https://github.com/munumajlu3m/cruor-wm.git"
            exec /usr/local/bin/3hp-terminal
            """.trimIndent() + "\n"
        )
        PtyBridge.chmodPath(cruorScript.absolutePath, 0x1ED)

        val shareScript = File(rootfs, "usr/local/bin/3hp-share")
        shareScript.writeText(
            """
            #!/bin/sh
            TARGET="${'$'}1"
            [ -z "${'$'}TARGET" ] && exit 1
            mkdir -p /tmp/.3hp_outbox
            ID="share_${'$'}(date +%s)_${'$'}${'$'}"
            if [ -f "${'$'}TARGET" ]; then
                ABS="${'$'}(readlink -f "${'$'}TARGET" 2>/dev/null || echo "${'$'}TARGET")"
                ESC="${'$'}(printf '%s' "${'$'}ABS" | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g' | tr '\n\r\t' '   ')"
                printf '{"type":"file","value":"%s"}\n' "${'$'}ESC" > "/tmp/.3hp_outbox/${'$'}ID.json"
            else
                ESC="${'$'}(printf '%s' "${'$'}TARGET" | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g' | tr '\n\r\t' '   ')"
                printf '{"type":"text","value":"%s"}\n' "${'$'}ESC" > "/tmp/.3hp_outbox/${'$'}ID.json"
            fi
            """.trimIndent() + "\n"
        )
        PtyBridge.chmodPath(shareScript.absolutePath, 0x1ED)

        val audioInit = File(rootfs, "usr/local/bin/3hp-audio-init.sh")
        audioInit.writeText(
            """
            #!/bin/sh
            if [ -n "${'$'}THREEP_AUDIO_PORT" ] && command -v pulseaudio >/dev/null 2>&1; then
                mkdir -p /root/.config/pulse
                if ! pgrep -x pulseaudio >/dev/null 2>&1; then
                    pulseaudio --start --exit-idle-time=-1 --load="module-native-protocol-tcp auth-ip-acl=127.0.0.1 auth-anonymous=1 port=4713" --load="module-simple-protocol-tcp source=auto_null.monitor rate=48000 channels=2 format=s16le listen=127.0.0.1 port=4715" 2>/dev/null || true
                    sleep 0.3
                    if command -v nc >/dev/null 2>&1; then
                        (
                            i=0
                            while [ "${'$'}i" -lt 20 ]; do
                                if nc -z 127.0.0.1 4715 >/dev/null 2>&1; then
                                    break
                                fi
                                sleep 0.25
                                i=$((i + 1))
                            done
                            nc 127.0.0.1 4715 | nc 127.0.0.1 "${'$'}THREEP_AUDIO_PORT"
                        ) >/dev/null 2>&1 &
                    fi
                fi
            fi
            """.trimIndent() + "\n"
        )
        PtyBridge.chmodPath(audioInit.absolutePath, 0x1ED)

        val pulseConfDir = File(rootfs, "etc/pulse").apply { mkdirs() }
        File(pulseConfDir, "client.conf").writeText(
            "autospawn = no\n" +
                "default-server = tcp:127.0.0.1:4713\n" +
                "enable-shm = false\n"
        )

        if (request.spec.family == DistroFamily.APK) {
            val shimDir = File(rootfs, "usr/local/share").apply { mkdirs() }
            File(shimDir, "3hp-faccessat.c").writeText(
                """
                #define _GNU_SOURCE
                #include <errno.h>
                #include <fcntl.h>
                #include <sys/stat.h>
                #include <sys/syscall.h>
                #include <unistd.h>

                int faccessat(int dirfd, const char *pathname, int mode, int flags) {
                    if (flags == 0) {
                        return (int)syscall(SYS_faccessat, dirfd, pathname, mode, 0);
                    }
                    struct stat st;
                    int sflags = (flags & AT_SYMLINK_NOFOLLOW) ? AT_SYMLINK_NOFOLLOW : 0;
                    if (fstatat(dirfd, pathname, &st, sflags) != 0) {
                        return -1;
                    }
                    if (mode == F_OK) {
                        return 0;
                    }
                    if (geteuid() == 0) {
                        if ((mode & X_OK) && S_ISREG(st.st_mode) && !(st.st_mode & 0111)) {
                            errno = EACCES;
                            return -1;
                        }
                        return 0;
                    }
                    return (int)syscall(SYS_faccessat, dirfd, pathname, mode, 0);
                }
                """.trimIndent() + "\n"
            )
        }

        val xdgDeExports = when (request.desktopEnv) {
            DesktopEnv.XFCE -> "export XDG_CURRENT_DESKTOP=XFCE\nexport XDG_MENU_PREFIX=xfce-\nexport DESKTOP_SESSION=xfce\nexport XDG_SESSION_TYPE=x11"
            DesktopEnv.CRUOR_WM -> "export XDG_CURRENT_DESKTOP=cruorwm\nexport XDG_SESSION_TYPE=wayland"
            DesktopEnv.LXQT -> "export XDG_CURRENT_DESKTOP=LXQt\nexport XDG_SESSION_TYPE=x11"
            DesktopEnv.MATE -> "export XDG_CURRENT_DESKTOP=MATE\nexport XDG_SESSION_TYPE=x11"
            DesktopEnv.LXDE -> "export XDG_CURRENT_DESKTOP=LXDE\nexport XDG_SESSION_TYPE=x11"
            DesktopEnv.OPENBOX -> "export XDG_CURRENT_DESKTOP=Openbox\nexport XDG_SESSION_TYPE=x11"
            DesktopEnv.I3 -> "export XDG_CURRENT_DESKTOP=i3\nexport XDG_SESSION_TYPE=x11"
            DesktopEnv.CLI -> ""
        }

        val xsession = File(rootfs, "etc/3hplinux-xsession.sh")
        xsession.writeText(
            """
            #!/bin/sh
            export DISPLAY=:0
            export XDG_RUNTIME_DIR=/tmp/runtime-root
            export XDG_CONFIG_HOME=/root/.config
            export XDG_DATA_HOME=/root/.local/share
            export XDG_CONFIG_DIRS=/etc/xdg
            export XDG_DATA_DIRS=/usr/local/share:/usr/share
            export NO_AT_BRIDGE=1
            export GTK_A11Y=none
            export GVFS_DISABLE_FUSE=1
            if [ -f /usr/local/lib/lib3hp_faccessat.so ]; then
                export LD_PRELOAD="/usr/local/lib/lib3hp_faccessat.so${'$'}{LD_PRELOAD:+:${'$'}LD_PRELOAD}"
            fi
            if [ -n "${'$'}THREEP_GUEST_LD_LIBRARY_PATH" ]; then
                export LD_LIBRARY_PATH="${'$'}THREEP_GUEST_LD_LIBRARY_PATH${'$'}{LD_LIBRARY_PATH:+:${'$'}LD_LIBRARY_PATH}"
            fi
            $xdgDeExports
            mkdir -p "${'$'}XDG_RUNTIME_DIR" /tmp/.ICE-unix /tmp/.X11-unix /tmp/.3hp_outbox /mnt/shared
            chmod 700 "${'$'}XDG_RUNTIME_DIR"
            chmod 1777 /tmp/.ICE-unix /tmp/.X11-unix /tmp/.3hp_outbox 2>/dev/null || true
            if [ ! -f /usr/share/applications/mimeinfo.cache ] && command -v update-desktop-database >/dev/null 2>&1; then
                update-desktop-database /usr/share/applications >/dev/null 2>&1 || true
            fi
            wait_tries=0
            while [ ! -S /tmp/.X11-unix/X0 ] && [ "${'$'}wait_tries" -lt 80 ]; do
                sleep 0.1
                wait_tries=$((wait_tries + 1))
            done
            if [ -x /usr/bin/dbus-daemon ]; then
                rm -f /run/dbus/pid /run/dbus/system_bus_socket 2>/dev/null || true
                mkdir -p /run/dbus
                /usr/bin/dbus-daemon --system --fork 2>/dev/null || true
            fi
            if [ -n "${'$'}THREEP_XKB_LAYOUT" ] && command -v setxkbmap >/dev/null 2>&1; then
                setxkbmap "${'$'}THREEP_XKB_LAYOUT" 2>/dev/null || true
            fi
            /usr/local/bin/3hp-hidpi.sh >/dev/null 2>&1 || true
            /usr/local/bin/3hp-audio-init.sh >/dev/null 2>&1 &
            $deLauncher
            exec /usr/local/bin/3hp-terminal
            """.trimIndent() + "\n"
        )
        PtyBridge.chmodPath(xsession.absolutePath, 0x1ED)
    }

    private fun buildPackageSetupScript(request: InstallRequest): String {
        if (request.spec.id == "busybox") return ""
        val family = request.spec.family
        val needDe = request.desktopEnv.isGraphical && request.spec.supportsGraphical
        val shellPkg = when (request.shell) {
            ShellOption.SH -> ""
            ShellOption.BASH -> "bash"
            ShellOption.ZSH -> "zsh"
            ShellOption.FISH -> "fish"
        }
        val termPkg = if (needDe) {
            when (request.terminal) {
                TerminalOption.RXVT_UNICODE -> "rxvt-unicode"
                else -> request.terminal.executable
            }
        } else {
            ""
        }
        val browserCandidates = when (request.browser) {
            StarterBrowser.NONE -> emptyList()
            StarterBrowser.FIREFOX -> listOf("firefox", "firefox-esr")
            StarterBrowser.CHROMIUM -> listOf("chromium", "chromium-browser")
            StarterBrowser.MIDORI -> listOf("midori", "falkon")
            StarterBrowser.FALKON -> listOf("falkon")
            StarterBrowser.EPIPHANY -> listOf("epiphany")
            StarterBrowser.QUTEBROWSER -> listOf("qutebrowser")
            StarterBrowser.BADWOLF -> listOf("badwolf", "epiphany")
            StarterBrowser.DILLO -> listOf("dillo")
            StarterBrowser.NETSURF -> listOf("netsurf", "netsurf-gtk")
            StarterBrowser.W3M -> listOf("w3m")
            StarterBrowser.LINKS -> listOf("links", "links2")
            StarterBrowser.LYNX -> listOf("lynx")
        }
        val slimCleanup = if (request.slimInstall) {
            " && (rm -rf /usr/share/doc/* /usr/share/man/* /usr/share/info/* /var/cache/apk/* /var/cache/apt/archives/*.deb /var/cache/pacman/pkg/* /var/cache/dnf/* /tmp/* 2>/dev/null || true)"
        } else {
            ""
        }

        val cacheRefresh =
            " && (update-desktop-database /usr/share/applications 2>/dev/null || true)" +
                " && (update-mime-database /usr/share/mime 2>/dev/null || true)" +
                " && (gtk-update-icon-cache -f -t /usr/share/icons/hicolor 2>/dev/null || true)" +
                " && (gtk-update-icon-cache -f -t /usr/share/icons/Adwaita 2>/dev/null || true)"

        val sb = StringBuilder()
        when (family) {
            DistroFamily.APK -> {
                val pkgs = mutableListOf("fastfetch")
                if (shellPkg.isNotBlank()) pkgs += shellPkg
                if (needDe) {
                    pkgs += listOf(
                        "dbus",
                        "dbus-x11",
                        "font-dejavu",
                        "adwaita-icon-theme",
                        "hicolor-icon-theme",
                        "desktop-file-utils",
                        "shared-mime-info",
                        "xdg-utils",
                        "librsvg",
                        "gdk-pixbuf",
                        "setxkbmap",
                        "xrdb",
                        "mesa-dri-gallium"
                    )
                    when (request.desktopEnv) {
                        DesktopEnv.XFCE -> pkgs += listOf(
                            "xfce4",
                            "xfce4-panel",
                            "xfce4-settings",
                            "xfce4-appfinder",
                            "xfce4-terminal",
                            "xfwm4",
                            "xfdesktop",
                            "xfconf",
                            "garcon",
                            "exo",
                            "thunar",
                            "mousepad",
                            "adwaita-xfce-icon-theme",
                            "gvfs"
                        )
                        DesktopEnv.LXQT -> pkgs += listOf("lxqt-desktop", "pcmanfm-qt")
                        DesktopEnv.MATE -> pkgs += listOf("mate-desktop", "mate-panel", "marco", "caja")
                        DesktopEnv.LXDE -> pkgs += listOf("lxde-common", "openbox", "pcmanfm", "lxpanel")
                        DesktopEnv.OPENBOX -> pkgs += listOf("openbox", "obconf")
                        DesktopEnv.I3 -> pkgs += listOf("i3wm", "i3status", "dmenu")
                        DesktopEnv.CRUOR_WM -> pkgs += listOf(
                            "wayland",
                            "wayland-dev",
                            "wayland-protocols",
                            "libdrm-dev",
                            "dbus-dev",
                            "cairo",
                            "cairo-dev",
                            "pango",
                            "pango-dev",
                            "libxkbcommon-dev",
                            "pixman",
                            "pixman-dev",
                            "git",
                            "meson",
                            "samurai",
                            "gcc",
                            "musl-dev",
                            "pkgconf",
                            "foot",
                            "fuzzel",
                            "socat",
                            "mako"
                        )
                        DesktopEnv.CLI -> Unit
                    }
                }
                sb.append("apk update && apk add --no-cache ").append(pkgs.distinct().joinToString(" "))
                if (needDe && termPkg.isNotBlank() && termPkg != "xfce4-terminal") {
                    sb.append(" && (apk add --no-cache ").append(termPkg).append(" || apk add --no-cache xfce4-terminal || true)")
                } else if (needDe && termPkg == "xfce4-terminal" && request.desktopEnv != DesktopEnv.XFCE) {
                    sb.append(" && (apk add --no-cache xfce4-terminal || true)")
                }
                if (needDe && request.desktopEnv == DesktopEnv.CRUOR_WM) {
                    sb.append(" && (apk add --no-cache wlroots0.20 wlroots0.20-dev libinput-dev || apk add --no-cache wlroots wlroots-dev || true)")
                    sb.append(" && (if ! command -v cruorwm >/dev/null 2>&1; then rm -rf /tmp/cruor-src && git clone --depth 1 --branch v0.6.6 https://github.com/munumajlu3m/cruor-wm.git /tmp/cruor-src && cd /tmp/cruor-src && meson setup build --prefix=/usr && ninja -C build && ninja -C build install && cd /root && rm -rf /tmp/cruor-src; fi || true)")
                }
                if (needDe && request.gpuBackend == GpuBackend.ZINK_TURNIP) {
                    sb.append(" && (apk add --no-cache mesa-vulkan-freedreno || apk add --no-cache mesa-vulkan-swrast || true)")
                }
                if (needDe && request.audioEnabled) {
                    sb.append(" && (apk add --no-cache pulseaudio pulseaudio-utils || true)")
                }
                if (request.browser == StarterBrowser.MIDORI) {
                    sb.append(" && (apk add --no-cache midori || apk add --no-cache falkon || apk add --no-cache firefox || true)")
                } else {
                    for (b in browserCandidates) {
                        sb.append(" && (apk add --no-cache ").append(b).append(" || true)")
                    }
                }
                if (needDe) {
                    sb.append(
                        " && (mkdir -p /usr/local/lib && [ -f /usr/local/share/3hp-faccessat.c ] && " +
                            "(if apk add --no-cache --virtual .3hp-shim tcc musl-dev && " +
                            "tcc -shared -fPIC /usr/local/share/3hp-faccessat.c -o /usr/local/lib/lib3hp_faccessat.so; " +
                            "then true; else apk del .3hp-shim 2>/dev/null || true; " +
                            "apk add --no-cache --virtual .3hp-shim gcc musl-dev && " +
                            "gcc -shared -fPIC -O2 /usr/local/share/3hp-faccessat.c -o /usr/local/lib/lib3hp_faccessat.so; fi) && " +
                            "chmod 755 /usr/local/lib/lib3hp_faccessat.so && apk del .3hp-shim || " +
                            "(apk del .3hp-shim 2>/dev/null || true; echo 'WARNING: lib3hp_faccessat.so build failed'))"
                    )
                    sb.append(cacheRefresh)
                }
            }

            DistroFamily.DEB -> {
                val pkgs = mutableListOf<String>()
                if (shellPkg.isNotBlank()) pkgs += shellPkg
                if (needDe) {
                    pkgs += listOf(
                        "dbus-x11",
                        "fonts-dejavu-core",
                        "adwaita-icon-theme",
                        "desktop-file-utils",
                        "shared-mime-info",
                        "xdg-utils",
                        "libgl1-mesa-dri"
                    )
                    when (request.desktopEnv) {
                        DesktopEnv.XFCE -> pkgs += listOf("xfce4", "xfce4-appfinder", "xfce4-terminal", "thunar", "mousepad")
                        DesktopEnv.LXQT -> pkgs += listOf("lxqt", "pcmanfm-qt")
                        DesktopEnv.MATE -> pkgs += listOf("mate-desktop-environment-core", "caja")
                        DesktopEnv.LXDE -> pkgs += listOf("lxde-core")
                        DesktopEnv.OPENBOX -> pkgs += listOf("openbox", "obconf")
                        DesktopEnv.I3 -> pkgs += listOf("i3", "suckless-tools")
                        DesktopEnv.CRUOR_WM -> pkgs += listOf("libwayland-dev", "wayland-protocols", "libdrm-dev", "libinput-dev", "libdbus-1-dev", "libcairo2-dev", "libpango1.0-dev", "libxkbcommon-dev", "libpixman-1-dev", "git", "meson", "ninja-build", "build-essential", "pkg-config", "foot", "fuzzel", "socat", "mako-notifier")
                        DesktopEnv.CLI -> Unit
                    }
                    if (termPkg.isNotBlank() && termPkg != "xfce4-terminal") pkgs += termPkg
                }
                sb.append("export DEBIAN_FRONTEND=noninteractive && apt-get update")
                if (pkgs.isNotEmpty()) {
                    sb.append(" && apt-get install -y --no-install-recommends ").append(pkgs.distinct().joinToString(" "))
                }
                if (needDe && request.gpuBackend == GpuBackend.ZINK_TURNIP) {
                    sb.append(" && (apt-get install -y --no-install-recommends mesa-vulkan-drivers || true)")
                }
                sb.append(" && (apt-get install -y --no-install-recommends fastfetch || true)")
                for (b in browserCandidates) {
                    sb.append(" && (apt-get install -y --no-install-recommends ").append(b).append(" || true)")
                }
                if (needDe) {
                    sb.append(cacheRefresh)
                }
                sb.append(" && apt-get clean")
            }

            DistroFamily.ARCH -> {
                val pkgs = mutableListOf("fastfetch")
                if (shellPkg.isNotBlank()) pkgs += shellPkg
                if (needDe) {
                    pkgs += listOf("dbus", "ttf-dejavu", "adwaita-icon-theme", "desktop-file-utils", "shared-mime-info", "xdg-utils", "mesa")
                    when (request.desktopEnv) {
                        DesktopEnv.XFCE -> pkgs += listOf("xfce4", "xfce4-terminal", "thunar", "mousepad")
                        DesktopEnv.LXQT -> pkgs += listOf("lxqt", "oxygen-icons")
                        DesktopEnv.MATE -> pkgs += listOf("mate", "caja")
                        DesktopEnv.LXDE -> pkgs += listOf("lxde")
                        DesktopEnv.OPENBOX -> pkgs += listOf("openbox", "obconf")
                        DesktopEnv.I3 -> pkgs += listOf("i3-wm", "i3status", "dmenu")
                        DesktopEnv.CRUOR_WM -> pkgs += listOf("wayland", "wayland-protocols", "wlroots", "libdrm", "libinput", "cairo", "pango", "libxkbcommon", "pixman", "git", "meson", "ninja", "gcc", "pkgconf", "foot", "fuzzel", "socat", "mako")
                        DesktopEnv.CLI -> Unit
                    }
                    if (termPkg.isNotBlank() && termPkg != "xfce4-terminal") pkgs += termPkg
                }
                sb.append("pacman-key --init && (pacman-key --populate archlinux || pacman-key --populate archlinuxarm || true) && pacman -Syu --noconfirm ")
                sb.append(pkgs.distinct().joinToString(" "))
                for (b in browserCandidates) {
                    sb.append(" && (pacman -S --noconfirm ").append(b).append(" || true)")
                }
                if (needDe) {
                    sb.append(cacheRefresh)
                }
            }

            DistroFamily.DNF -> {
                val pkgs = mutableListOf<String>()
                if (shellPkg.isNotBlank()) pkgs += shellPkg
                if (needDe) {
                    pkgs += listOf("dbus-x11", "dejavu-sans-fonts", "adwaita-icon-theme", "desktop-file-utils", "shared-mime-info", "xdg-utils", "mesa-dri-drivers")
                    when (request.desktopEnv) {
                        DesktopEnv.XFCE -> pkgs += listOf("xfce4-session", "xfwm4", "xfce4-panel", "xfdesktop", "xfce4-settings", "xfce4-appfinder", "xfce4-terminal", "thunar", "mousepad")
                        DesktopEnv.LXQT -> pkgs += listOf("lxqt-session", "pcmanfm-qt")
                        DesktopEnv.MATE -> pkgs += listOf("mate-session-manager", "mate-panel", "marco", "caja")
                        DesktopEnv.LXDE -> pkgs += listOf("lxde-common", "openbox", "lxpanel")
                        DesktopEnv.OPENBOX -> pkgs += listOf("openbox")
                        DesktopEnv.I3 -> pkgs += listOf("i3", "dmenu")
                        DesktopEnv.CRUOR_WM -> pkgs += listOf("wayland-devel", "wayland-protocols-devel", "wlroots-devel", "libdrm-devel", "libinput-devel", "dbus-devel", "cairo-devel", "pango-devel", "libxkbcommon-devel", "pixman-devel", "git", "meson", "ninja-build", "gcc", "pkgconf-pkg-config", "foot", "fuzzel", "socat", "mako")
                        DesktopEnv.CLI -> Unit
                    }
                    if (termPkg.isNotBlank() && termPkg != "xfce4-terminal") pkgs += termPkg
                }
                val mgr = "if command -v dnf >/dev/null 2>&1; then MGR=dnf; else MGR=yum; fi"
                sb.append(mgr)
                if (pkgs.isNotEmpty()) {
                    sb.append(" && \$MGR install -y ").append(pkgs.distinct().joinToString(" "))
                }
                sb.append(" && (\$MGR install -y fastfetch || true)")
                for (b in browserCandidates) {
                    sb.append(" && (\$MGR install -y ").append(b).append(" || true)")
                }
                if (needDe) {
                    sb.append(cacheRefresh)
                }
                sb.append(" && \$MGR clean all || true")
            }

            DistroFamily.ZYPPER -> {
                val pkgs = mutableListOf<String>()
                if (shellPkg.isNotBlank()) pkgs += shellPkg
                if (needDe) {
                    pkgs += listOf("dbus-1-x11", "dejavu-fonts", "adwaita-icon-theme", "desktop-file-utils", "shared-mime-info", "xdg-utils", "Mesa-libGL1")
                    when (request.desktopEnv) {
                        DesktopEnv.XFCE -> pkgs += listOf("xfce4-session", "xfwm4", "xfce4-panel", "xfdesktop", "xfce4-settings", "xfce4-appfinder", "xfce4-terminal", "thunar", "mousepad")
                        DesktopEnv.LXQT -> pkgs += listOf("lxqt-session", "pcmanfm-qt")
                        DesktopEnv.MATE -> pkgs += listOf("mate-session-manager", "mate-panel", "marco", "caja")
                        DesktopEnv.LXDE -> pkgs += listOf("lxde-common", "openbox")
                        DesktopEnv.OPENBOX -> pkgs += listOf("openbox")
                        DesktopEnv.I3 -> pkgs += listOf("i3", "dmenu")
                        DesktopEnv.CRUOR_WM -> pkgs += listOf("wayland-devel", "wayland-protocols-devel", "wlroots-devel", "libdrm-devel", "libinput-devel", "dbus-1-devel", "cairo-devel", "pango-devel", "libxkbcommon-devel", "pixman-devel", "git", "meson", "ninja", "gcc", "pkgconf-pkg-config", "foot", "fuzzel", "socat", "mako")
                        DesktopEnv.CLI -> Unit
                    }
                    if (termPkg.isNotBlank() && termPkg != "xfce4-terminal") pkgs += termPkg
                }
                sb.append("zypper --non-interactive refresh")
                if (pkgs.isNotEmpty()) {
                    sb.append(" && zypper --non-interactive install --no-recommends ").append(pkgs.distinct().joinToString(" "))
                }
                sb.append(" && (zypper --non-interactive install fastfetch || true)")
                for (b in browserCandidates) {
                    sb.append(" && (zypper --non-interactive install ").append(b).append(" || true)")
                }
                if (needDe) {
                    sb.append(cacheRefresh)
                }
            }

            DistroFamily.XBPS -> {
                val pkgs = mutableListOf("fastfetch")
                if (shellPkg.isNotBlank()) pkgs += shellPkg
                if (needDe) {
                    pkgs += listOf("dbus", "dejavu-fonts-ttf", "adwaita-icon-theme", "desktop-file-utils", "shared-mime-info", "xdg-utils", "mesa-dri")
                    when (request.desktopEnv) {
                        DesktopEnv.XFCE -> pkgs += listOf("xfce4", "xfce4-terminal", "thunar", "mousepad")
                        DesktopEnv.LXQT -> pkgs += listOf("lxqt")
                        DesktopEnv.MATE -> pkgs += listOf("mate")
                        DesktopEnv.LXDE -> pkgs += listOf("lxde")
                        DesktopEnv.OPENBOX -> pkgs += listOf("openbox")
                        DesktopEnv.I3 -> pkgs += listOf("i3", "dmenu")
                        DesktopEnv.CRUOR_WM -> pkgs += listOf("wayland-devel", "wayland-protocols", "wlroots-devel", "libdrm-devel", "libinput-devel", "dbus-devel", "cairo-devel", "pango-devel", "libxkbcommon-devel", "pixman-devel", "git", "meson", "ninja", "gcc", "pkg-config", "foot", "fuzzel", "socat", "mako")
                        DesktopEnv.CLI -> Unit
                    }
                    if (termPkg.isNotBlank() && termPkg != "xfce4-terminal") pkgs += termPkg
                }
                sb.append("(xbps-install -Suy xbps || true) && xbps-install -Sy ").append(pkgs.distinct().joinToString(" "))
                for (b in browserCandidates) {
                    sb.append(" && (xbps-install -Sy ").append(b).append(" || true)")
                }
                if (needDe) {
                    sb.append(cacheRefresh)
                }
            }

            DistroFamily.ALT_APT -> {
                val pkgs = mutableListOf<String>()
                if (shellPkg.isNotBlank()) pkgs += shellPkg
                if (needDe) {
                    pkgs += listOf("xfce4-minimal", "dbus-tools-gui", "fonts-ttf-dejavu")
                    if (termPkg.isNotBlank()) pkgs += termPkg
                }
                sb.append("apt-get update")
                if (pkgs.isNotEmpty()) {
                    sb.append(" && apt-get install -y ").append(pkgs.distinct().joinToString(" "))
                }
                sb.append(" && (apt-get install -y fastfetch || true)")
            }

            DistroFamily.OPKG -> {
                val pkgs = mutableListOf<String>()
                if (shellPkg.isNotBlank()) pkgs += shellPkg
                if (pkgs.isNotEmpty()) {
                    sb.append("opkg update && opkg install ").append(pkgs.joinToString(" ")).append(" || true")
                }
            }

            DistroFamily.GENTOO, DistroFamily.SLACKWARE, DistroFamily.PLAMO,
            DistroFamily.FREEBSD, DistroFamily.NETBSD -> Unit
        }
        if (sb.isNotEmpty()) sb.append(slimCleanup)
        return sb.toString()
    }

    private fun ensureFastfetchFallbackIfMissing(
        rootfs: File,
        arch: DeviceArch,
        cancelled: AtomicBoolean
    ): Boolean {
        val candidates = listOf(
            File(rootfs, "usr/bin/fastfetch"),
            File(rootfs, "usr/local/bin/fastfetch"),
            File(rootfs, "bin/fastfetch")
        )
        if (candidates.any { it.exists() && it.length() > 0L }) return true

        val url = MirrorResolver.fastfetchReleaseUrl(arch)
        val tmpTar = File(context.cacheDir, "downloads/fastfetch-${arch.fastfetchArch}.tar.gz")
        return runCatching {
            if (!tmpTar.exists() || tmpTar.length() == 0L) {
                mirrorResolver.downloadUrl(
                    urlString = url,
                    destFile = tmpTar,
                    expectedSha256 = null,
                    onProgress = { _, _ -> },
                    isCancelled = { cancelled.get() }
                )
            }
            val dest = File(rootfs, "usr/local/bin/fastfetch")
            extractor.extractBinaryFromTarGz(tmpTar, "fastfetch", dest)
        }.getOrDefault(false)
    }

    private fun configureUserShellAndProfile(
        rootfs: File,
        shell: ShellOption,
        browser: StarterBrowser,
        terminal: TerminalOption,
        fastfetchReady: Boolean
    ) {
        val resolvedShell = when {
            shell == ShellOption.FISH && File(rootfs, "usr/bin/fish").exists() -> "/usr/bin/fish"
            shell == ShellOption.ZSH && File(rootfs, "usr/bin/zsh").exists() -> "/usr/bin/zsh"
            shell == ShellOption.ZSH && File(rootfs, "bin/zsh").exists() -> "/bin/zsh"
            File(rootfs, "bin/bash").exists() && shell == ShellOption.BASH -> "/bin/bash"
            File(rootfs, "usr/bin/bash").exists() && shell == ShellOption.BASH -> "/usr/bin/bash"
            else -> "/bin/sh"
        }

        val passwd = File(rootfs, "etc/passwd")
        if (passwd.exists()) {
            val updated = passwd.readLines().joinToString("\n") { line ->
                if (line.startsWith("root:")) {
                    val lastColon = line.lastIndexOf(':')
                    if (lastColon > 0) line.substring(0, lastColon + 1) + resolvedShell else line
                } else {
                    line
                }
            }
            passwd.writeText(updated + "\n")
        }

        val fastfetchBlock = if (fastfetchReady) {
            """
            if [ -z "${'$'}THREEP_FETCH_SHOWN" ] && command -v fastfetch >/dev/null 2>&1; then
                export THREEP_FETCH_SHOWN=1
                fastfetch
            fi
            """.trimIndent()
        } else {
            ""
        }

        val profileD = File(rootfs, "etc/profile.d").apply { mkdirs() }
        File(profileD, "3hplinux.sh").writeText(
            """
            export PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin
            export HOME=/root
            export LANG=C.UTF-8
            export SHELL=$resolvedShell
            export BROWSER=${browser.id}
            export TERMINAL=${terminal.executable}
            case "${'$'}-" in
                *i*)
                    $fastfetchBlock
                    ;;
            esac
            """.trimIndent() + "\n"
        )

        val rootDir = File(rootfs, "root").apply { mkdirs() }
        val profileFile = File(rootDir, ".profile")
        val existingProfile = if (profileFile.exists()) profileFile.readText() else ""
        if (!existingProfile.contains("3hplinux.sh")) {
            profileFile.writeText(existingProfile + "\n[ -f /etc/profile.d/3hplinux.sh ] && . /etc/profile.d/3hplinux.sh\n")
        }

        if (fastfetchReady) {
            val bashrc = File(rootDir, ".bashrc")
            val bText = if (bashrc.exists()) bashrc.readText() else ""
            if (!bText.contains("3hplinux.sh")) {
                bashrc.writeText(bText + "\n[ -f /etc/profile.d/3hplinux.sh ] && . /etc/profile.d/3hplinux.sh\n")
            }
            val zshrc = File(rootDir, ".zshrc")
            val zText = if (zshrc.exists()) zshrc.readText() else ""
            if (!zText.contains("3hplinux.sh")) {
                zshrc.writeText(zText + "\nexport THREEP_FETCH_SHOWN=\"\"\n. /etc/profile.d/3hplinux.sh\n")
            }
            val fishConfDir = File(rootDir, ".config/fish").apply { mkdirs() }
            val fishConf = File(fishConfDir, "config.fish")
            val fText = if (fishConf.exists()) fishConf.readText() else ""
            if (!fText.contains("fastfetch")) {
                fishConf.writeText(fText + "\nif status is-interactive; and type -q fastfetch\n    fastfetch\nend\n")
            }
        }
    }

    private fun runSetupProcess(
        launchSpec: LaunchSpec,
        cancelled: AtomicBoolean,
        onState: (DistroStatus, Float, String) -> Unit,
        onLog: (String) -> Unit
    ) {
        val pb = buildProcessBuilder(launchSpec)
        val proc = pb.start()
        var step = 0
        readLinesSafe(proc.inputStream, isCancelled = { cancelled.get() }) { line ->
            if (cancelled.get()) {
                proc.destroyForcibly()
                return@readLinesSafe
            }
            onLog(line)
            step = (step + 1).coerceAtMost(80)
            val progress = 0.2f + (step / 80f) * 0.75f
            onState(DistroStatus.CONFIGURING, progress, line.take(42))
        }
        if (cancelled.get()) {
            proc.destroyForcibly()
            throw InterruptedException("Cancelled")
        }
        val code = proc.waitFor()
        if (cancelled.get()) throw InterruptedException("Cancelled")
        if (code != 0) {
            throw RuntimeException("Setup failed (exit $code)")
        }
    }

    private fun buildProcessBuilder(launchSpec: LaunchSpec): ProcessBuilder =
        ProcessBuilder(*launchSpec.args).apply {
            directory(File(launchSpec.workingDir))
            redirectErrorStream(true)
            environment().clear()
            for (entry in launchSpec.env) {
                val eq = entry.indexOf('=')
                if (eq > 0) {
                    environment()[entry.substring(0, eq)] = entry.substring(eq + 1)
                }
            }
        }

    private fun formatProgressBytes(downloaded: Long, total: Long): String {
        val mb = downloaded / (1024f * 1024f)
        return if (total > 0L) {
            val totalMb = total / (1024f * 1024f)
            String.format("%.1f / %.1f MB", mb, totalMb)
        } else {
            String.format("%.1f MB", mb)
        }
    }

    private fun readLinesSafe(
        stream: InputStream,
        isCancelled: () -> Boolean = { false },
        onLine: (String) -> Unit
    ) {
        stream.bufferedReader().use { reader ->
            while (!isCancelled()) {
                val line = reader.readLine() ?: break
                if (line.isNotBlank()) onLine(line)
            }
        }
    }

    companion object {
        fun buildBsdProvisionScript(request: InstallRequest): String {
            val isFreeBsd = request.spec.family == DistroFamily.FREEBSD
            val pkgs = mutableListOf("fastfetch")
            when (request.shell) {
                ShellOption.BASH -> pkgs += "bash"
                ShellOption.ZSH -> pkgs += "zsh"
                ShellOption.FISH -> pkgs += "fish"
                ShellOption.SH -> Unit
            }
            if (request.desktopEnv.isGraphical) {
                if (isFreeBsd) {
                    pkgs += listOf("xorg", "dbus", "adwaita-icon-theme", "dejavu", "desktop-file-utils")
                    when (request.desktopEnv) {
                        DesktopEnv.XFCE -> pkgs += listOf("xfce", "xfce4-terminal", "thunar", "mousepad")
                        DesktopEnv.LXQT -> pkgs += listOf("lxqt")
                        DesktopEnv.MATE -> pkgs += listOf("mate")
                        DesktopEnv.LXDE -> pkgs += listOf("lxde-meta")
                        DesktopEnv.OPENBOX -> pkgs += listOf("openbox")
                        DesktopEnv.I3 -> pkgs += listOf("i3", "dmenu")
                        DesktopEnv.CRUOR_WM, DesktopEnv.CLI -> pkgs += listOf("xfce", "xfce4-terminal")
                    }
                } else {
                    pkgs += listOf("modular-xorg", "dbus", "adwaita-icon-theme", "dejavu-ttf")
                    when (request.desktopEnv) {
                        DesktopEnv.XFCE -> pkgs += listOf("xfce4", "xfce4-terminal", "thunar")
                        DesktopEnv.LXQT -> pkgs += listOf("lxqt")
                        DesktopEnv.MATE -> pkgs += listOf("mate")
                        DesktopEnv.LXDE -> pkgs += listOf("lxde")
                        DesktopEnv.OPENBOX -> pkgs += listOf("openbox")
                        DesktopEnv.I3 -> pkgs += listOf("i3", "dmenu")
                        DesktopEnv.CRUOR_WM, DesktopEnv.CLI -> pkgs += listOf("xfce4", "xfce4-terminal")
                    }
                }
                if (request.terminal != TerminalOption.XFCE4_TERMINAL) {
                    pkgs += request.terminal.executable
                }
            }
            when (request.browser) {
                StarterBrowser.FIREFOX -> pkgs += "firefox"
                StarterBrowser.CHROMIUM -> pkgs += "chromium"
                StarterBrowser.MIDORI -> pkgs += "falkon"
                StarterBrowser.FALKON -> pkgs += "falkon"
                StarterBrowser.EPIPHANY -> pkgs += "epiphany"
                StarterBrowser.QUTEBROWSER -> pkgs += "qutebrowser"
                StarterBrowser.BADWOLF -> pkgs += "badwolf"
                StarterBrowser.DILLO -> pkgs += "dillo"
                StarterBrowser.NETSURF -> pkgs += "netsurf"
                StarterBrowser.W3M -> pkgs += "w3m"
                StarterBrowser.LINKS -> pkgs += "links"
                StarterBrowser.LYNX -> pkgs += "lynx"
                StarterBrowser.NONE -> Unit
            }
            val startCmd = when (request.desktopEnv) {
                DesktopEnv.XFCE, DesktopEnv.CRUOR_WM -> "exec dbus-run-session startxfce4"
                DesktopEnv.LXQT -> "exec dbus-run-session startlxqt"
                DesktopEnv.MATE -> "exec dbus-run-session mate-session"
                DesktopEnv.LXDE -> "exec dbus-run-session startlxde"
                DesktopEnv.OPENBOX -> "exec openbox-session"
                DesktopEnv.I3 -> "exec i3"
                DesktopEnv.CLI -> ""
            }
            val shellPath = when (request.shell) {
                ShellOption.BASH -> if (isFreeBsd) "/usr/local/bin/bash" else "/usr/pkg/bin/bash"
                ShellOption.ZSH -> if (isFreeBsd) "/usr/local/bin/zsh" else "/usr/pkg/bin/zsh"
                ShellOption.FISH -> if (isFreeBsd) "/usr/local/bin/fish" else "/usr/pkg/bin/fish"
                ShellOption.SH -> "/bin/sh"
            }
            val installLine = if (isFreeBsd) {
                "ASSUME_ALWAYS_YES=yes pkg bootstrap -f && pkg update && pkg install -y ${pkgs.distinct().joinToString(" ")}"
            } else {
                "pkgin -y update && pkgin -y install ${pkgs.distinct().joinToString(" ")}"
            }
            val dbusSetup = if (isFreeBsd && request.desktopEnv.isGraphical) {
                "sysrc dbus_enable=YES >/dev/null 2>&1 || true\nservice dbus start >/dev/null 2>&1 || true"
            } else {
                ""
            }
            val xinitBlock = if (startCmd.isNotBlank()) {
                """
                cat << 'XINIT_EOF' > /root/.xinitrc
                export XDG_CONFIG_DIRS=/usr/local/etc/xdg:/etc/xdg
                export XDG_DATA_DIRS=/usr/local/share:/usr/pkg/share:/usr/share
                export XDG_MENU_PREFIX=xfce-
                $startCmd
                XINIT_EOF
                chmod +x /root/.xinitrc
                """.trimIndent()
            } else {
                ""
            }
            return """
                #!/bin/sh
                set -e
                $installLine
                $dbusSetup
                if [ -x "$shellPath" ]; then
                    chsh -s "$shellPath" root 2>/dev/null || true
                fi
                $xinitBlock
                grep -q fastfetch /root/.profile 2>/dev/null || printf '\ncommand -v fastfetch >/dev/null 2>&1 && fastfetch\n' >> /root/.profile
                ${if (startCmd.isNotBlank()) "startx" else "command -v fastfetch >/dev/null 2>&1 && fastfetch"}
            """.trimIndent()
        }
    }
}
