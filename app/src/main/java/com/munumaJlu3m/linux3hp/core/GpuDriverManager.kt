package com.munumaJlu3m.linux3hp.core

import android.content.Context
import android.net.Uri
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

class GpuDriverManager(private val context: Context) {

    fun driversRootDir(): File = File(context.filesDir, "gpu_drivers").apply { mkdirs() }

    fun builtInProfiles(): List<GpuDriverProfile> = listOf(
        GpuDriverProfile(
            id = "builtin_llvmpipe",
            name = "Mesa llvmpipe (CPU)",
            backend = GpuBackend.LLVMPIPE,
            version = "Built-in",
            vendor = GpuVendor.SOFTWARE,
            isBuiltIn = true
        ),
        GpuDriverProfile(
            id = "builtin_turnip",
            name = "Mesa Turnip + Zink",
            backend = GpuBackend.ZINK_TURNIP,
            version = "System ICD",
            vendor = GpuVendor.ADRENO,
            icdPath = "/usr/share/vulkan/icd.d/freedreno_icd.aarch64.json:/usr/share/vulkan/icd.d/freedreno_icd.x86_64.json",
            isBuiltIn = true
        ),
        GpuDriverProfile(
            id = "builtin_virgl",
            name = "VirGL (OpenGL ES)",
            backend = GpuBackend.VIRGL,
            version = "Built-in",
            vendor = GpuVendor.UNKNOWN,
            isBuiltIn = true
        ),
        GpuDriverProfile(
            id = "builtin_panfrost",
            name = "Mesa Panfrost / Zink",
            backend = GpuBackend.VIRGL,
            version = "Mali Profile",
            vendor = GpuVendor.MALI,
            isBuiltIn = true
        )
    )

    fun allProfiles(custom: List<GpuDriverProfile>): List<GpuDriverProfile> =
        builtInProfiles() + custom.filter { it.libDir == null || File(it.libDir).exists() }

    fun recommendedProfileId(info: DetectedGpuInfo): String = when (info.vendor) {
        GpuVendor.ADRENO -> if (info.hasKgsl || info.hasDriNode) "builtin_turnip" else "builtin_virgl"
        GpuVendor.MALI, GpuVendor.XCLIPSE, GpuVendor.POWERVR -> "builtin_virgl"
        GpuVendor.INTEL -> if (info.hasDriNode) "builtin_turnip" else "builtin_virgl"
        GpuVendor.SOFTWARE, GpuVendor.UNKNOWN -> "builtin_llvmpipe"
    }

    fun detectGpu(): DetectedGpuInfo {
        var glVendor = "Unknown"
        var glRenderer = "Unknown"
        var glVersion = ""
        runCatching {
            val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
            if (display != EGL14.EGL_NO_DISPLAY) {
                val version = IntArray(2)
                if (EGL14.eglInitialize(display, version, 0, version, 1)) {
                    val attribs = intArrayOf(
                        EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                        EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                        EGL14.EGL_RED_SIZE, 8,
                        EGL14.EGL_GREEN_SIZE, 8,
                        EGL14.EGL_BLUE_SIZE, 8,
                        EGL14.EGL_NONE
                    )
                    val configs = arrayOfNulls<EGLConfig>(1)
                    val numConfigs = IntArray(1)
                    EGL14.eglChooseConfig(display, attribs, 0, configs, 0, 1, numConfigs, 0)
                    val config = configs[0]
                    if (config != null) {
                        val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
                        val eglCtx = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
                        val pbufAttribs = intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE)
                        val eglSurf = EGL14.eglCreatePbufferSurface(display, config, pbufAttribs, 0)
                        if (eglCtx != EGL14.EGL_NO_CONTEXT && eglSurf != EGL14.EGL_NO_SURFACE) {
                            EGL14.eglMakeCurrent(display, eglSurf, eglSurf, eglCtx)
                            glVendor = GLES20.glGetString(GLES20.GL_VENDOR) ?: "Unknown"
                            glRenderer = GLES20.glGetString(GLES20.GL_RENDERER) ?: "Unknown"
                            glVersion = GLES20.glGetString(GLES20.GL_VERSION) ?: ""
                            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
                        }
                        if (eglSurf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(display, eglSurf)
                        if (eglCtx != EGL14.EGL_NO_CONTEXT) EGL14.eglDestroyContext(display, eglCtx)
                    }
                    EGL14.eglTerminate(display)
                }
            }
        }
        val combined = "$glVendor $glRenderer".lowercase()
        val vendor = classifyVendor(combined)
        return DetectedGpuInfo(
            vendor = vendor,
            glVendor = glVendor,
            glRenderer = glRenderer,
            glVersion = glVersion,
            hasKgsl = File("/dev/kgsl-3d0").exists(),
            hasMaliNode = File("/dev/mali0").exists(),
            hasDriNode = File("/dev/dri").exists()
        )
    }

    fun importDriverZip(uri: Uri, labelHint: String = "Turnip Custom"): GpuDriverProfile {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Cannot open driver archive")
        val id = "custom_${System.currentTimeMillis()}"
        val destDir = File(driversRootDir(), id).apply { mkdirs() }
        try {
            stream.use { input ->
                extractDriverZip(BufferedInputStream(input), destDir)
            }
        } catch (t: Throwable) {
            destDir.deleteRecursively()
            throw t
        }
        val icdFile = destDir.walkTopDown().firstOrNull { it.isFile && it.extension.equals("json", ignoreCase = true) }
        val soFile = destDir.walkTopDown().firstOrNull { it.isFile && it.extension.equals("so", ignoreCase = true) }
        val libDir = soFile?.parentFile?.absolutePath ?: destDir.absolutePath
        return GpuDriverProfile(
            id = id,
            name = labelHint.ifBlank { soFile?.nameWithoutExtension ?: "Custom Mesa Driver" },
            backend = GpuBackend.ZINK_TURNIP,
            version = "Custom",
            vendor = if (soFile?.name?.contains("freedreno", ignoreCase = true) == true) GpuVendor.ADRENO else GpuVendor.UNKNOWN,
            icdPath = icdFile?.absolutePath,
            libDir = libDir,
            isBuiltIn = false
        )
    }

    fun downloadDriverZip(urlString: String, labelHint: String): GpuDriverProfile {
        val id = "custom_${System.currentTimeMillis()}"
        val destDir = File(driversRootDir(), id).apply { mkdirs() }
        val tmpZip = File(context.cacheDir, "$id.zip")
        var conn: HttpURLConnection? = null
        try {
            var currentUrl = urlString
            var redirects = 0
            while (redirects < 6) {
                val parsed = URL(currentUrl)
                val proto = parsed.protocol.lowercase()
                if (proto != "http" && proto != "https") {
                    throw IllegalArgumentException("Unsupported URL protocol: $proto")
                }
                val nextConn = (parsed.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15_000
                    readTimeout = 60_000
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", "3hpLinux/1.4.0")
                }
                val code = nextConn.responseCode
                if (code in 300..399) {
                    val location = nextConn.getHeaderField("Location")
                    nextConn.disconnect()
                    if (location.isNullOrBlank()) throw IllegalStateException("Missing redirect location")
                    currentUrl = URL(parsed, location).toString()
                    redirects++
                    continue
                }
                conn = nextConn
                if (code !in 200..299) throw IllegalStateException("HTTP $code")
                break
            }
            val activeConn = conn ?: throw IllegalStateException("Too many redirects")
            BufferedInputStream(activeConn.inputStream).use { input ->
                FileOutputStream(tmpZip).use { output -> input.copyTo(output) }
            }
            tmpZip.inputStream().use { input -> extractDriverZip(BufferedInputStream(input), destDir) }
        } catch (t: Throwable) {
            destDir.deleteRecursively()
            throw t
        } finally {
            conn?.disconnect()
            tmpZip.delete()
        }
        val icdFile = destDir.walkTopDown().firstOrNull { it.isFile && it.extension.equals("json", ignoreCase = true) }
        val soFile = destDir.walkTopDown().firstOrNull { it.isFile && it.extension.equals("so", ignoreCase = true) }
        val libDir = soFile?.parentFile?.absolutePath ?: destDir.absolutePath
        return GpuDriverProfile(
            id = id,
            name = labelHint.ifBlank { urlString.substringAfterLast('/').substringBeforeLast('.') },
            backend = GpuBackend.ZINK_TURNIP,
            version = "Downloaded",
            vendor = GpuVendor.ADRENO,
            icdPath = icdFile?.absolutePath,
            libDir = libDir,
            isBuiltIn = false
        )
    }

    fun removeCustomDriver(profile: GpuDriverProfile) {
        if (profile.isBuiltIn) return
        if (profile.id.isBlank() || profile.id.contains('/') || profile.id.contains('\\') || profile.id.contains("..")) return
        val root = driversRootDir()
        val dir = File(root, profile.id)
        if (dir.canonicalPath.startsWith(root.canonicalPath + File.separator) && dir.exists()) {
            dir.deleteRecursively()
        }
    }

    fun buildEnvOverrides(profile: GpuDriverProfile?): List<String> {
        if (profile == null) return emptyList()
        val list = mutableListOf<String>()
        if (!profile.icdPath.isNullOrBlank()) {
            list.add("VK_ICD_FILENAMES=${profile.icdPath}")
        }
        if (!profile.libDir.isNullOrBlank() && !profile.isBuiltIn) {
            list.add("THREEP_DRIVER_DIR=${profile.libDir}")
            list.add("LIBGL_DRIVERS_PATH=${profile.libDir}")
            list.add("THREEP_GUEST_LD_LIBRARY_PATH=${profile.libDir}:/usr/lib:/lib")
        }
        return list
    }

    private fun extractDriverZip(input: BufferedInputStream, destDir: File) {
        val canonicalBase = destDir.canonicalPath + File.separator
        ZipInputStream(input).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val out = File(destDir, entry.name)
                if (out.canonicalPath.startsWith(canonicalBase)) {
                    if (entry.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        FileOutputStream(out).use { output -> zis.copyTo(output) }
                        if (out.extension.equals("so", ignoreCase = true)) {
                            PtyBridge.chmodPath(out.absolutePath, 0x1ED)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
    }

    companion object {
        fun classifyVendor(text: String): GpuVendor {
            val lower = text.lowercase()
            return when {
                lower.contains("swiftshader") || lower.contains("llvmpipe") || lower.contains("software") -> GpuVendor.SOFTWARE
                lower.contains("adreno") || lower.contains("qualcomm") || lower.contains("turnip") -> GpuVendor.ADRENO
                lower.contains("mali") || lower.contains("immortalis") || Regex("\\barm\\b").containsMatchIn(lower) -> GpuVendor.MALI
                lower.contains("xclipse") || lower.contains("samsung") -> GpuVendor.XCLIPSE
                lower.contains("powervr") || lower.contains("imagination") -> GpuVendor.POWERVR
                lower.contains("intel") -> GpuVendor.INTEL
                else -> GpuVendor.UNKNOWN
            }
        }
    }
}
