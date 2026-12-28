package com.munumaJlu3m.linux3hp.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

object PackageInstallerBridge {

    fun classifyFileName(fileName: String): PackageInstallKind {
        val lower = fileName.lowercase()
        return when {
            lower.endsWith(".deb") -> PackageInstallKind.DEB
            lower.endsWith(".appimage") -> PackageInstallKind.APPIMAGE
            lower.endsWith(".flatpak") || lower.endsWith(".flatpakref") -> PackageInstallKind.FLATPAK
            else -> PackageInstallKind.UNKNOWN
        }
    }

    fun extractPendingPackage(context: Context, intent: Intent?): PendingPackageInstall? {
        if (intent == null) return null
        val uri: Uri? = when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            else -> null
        }
        if (uri == null) return null
        return inspectUri(context, uri).takeIf { it.kind != PackageInstallKind.UNKNOWN }
    }

    fun inspectUri(context: Context, uri: Uri): PendingPackageInstall {
        var name = "package"
        var size = 0L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0)?.takeIf { it.isNotBlank() }?.let { name = it }
                    size = cursor.getLong(1).coerceAtLeast(0L)
                }
            }
        }
        if (name == "package") {
            name = uri.lastPathSegment?.substringAfterLast('/') ?: "package"
        }
        return PendingPackageInstall(
            uriString = uri.toString(),
            fileName = name,
            kind = classifyFileName(name),
            sizeBytes = size
        )
    }

    fun stagePackage(context: Context, pending: PendingPackageInstall, guestRootfs: File): String {
        val rawBase = pending.fileName.replace('\\', '/').substringAfterLast('/')
        val sanitized = rawBase.replace(Regex("[^a-zA-Z0-9._-]"), "_").trimStart('.')
        val safeName = if (sanitized.isBlank() || sanitized == "." || sanitized == "..") {
            "pkg_${System.currentTimeMillis()}"
        } else {
            sanitized
        }
        val pkgDir = File(guestRootfs, "tmp/3hp_pkg").apply { mkdirs() }
        val target = File(pkgDir, safeName)
        if (!target.canonicalPath.startsWith(pkgDir.canonicalPath + File.separator)) {
            throw SecurityException("Invalid package filename")
        }
        context.contentResolver.openInputStream(Uri.parse(pending.uriString))?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: throw IllegalStateException("Cannot read package URI")
        if (pending.kind == PackageInstallKind.APPIMAGE) {
            PtyBridge.chmodPath(target.absolutePath, 0x1ED)
        }
        return "/tmp/3hp_pkg/$safeName"
    }

    fun buildInstallCommand(guestPath: String, kind: PackageInstallKind, family: DistroFamily): String =
        when (kind) {
            PackageInstallKind.DEB -> if (family == DistroFamily.DEB) {
                "dpkg -i '$guestPath' || apt-get install -f -y"
            } else {
                "echo 'Note: .deb targets Debian/Ubuntu containers' && ls -lh '$guestPath'"
            }
            PackageInstallKind.APPIMAGE ->
                "chmod +x '$guestPath' && '$guestPath' --appimage-extract-and-run"
            PackageInstallKind.FLATPAK ->
                "if command -v flatpak >/dev/null 2>&1; then flatpak install -y --user '$guestPath'; else echo 'flatpak is not installed in this container'; fi"
            PackageInstallKind.UNKNOWN ->
                "ls -lh '$guestPath'"
        }

    fun isCompatible(kind: PackageInstallKind, instance: InstalledInstance): Boolean =
        when (kind) {
            PackageInstallKind.DEB -> instance.family == DistroFamily.DEB
            PackageInstallKind.APPIMAGE -> !instance.family.isBsd
            PackageInstallKind.FLATPAK -> !instance.family.isBsd
            PackageInstallKind.UNKNOWN -> false
        }
}
