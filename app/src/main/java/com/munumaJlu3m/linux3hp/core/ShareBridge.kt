package com.munumaJlu3m.linux3hp.core

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File

data class PendingSharePayload(
    val text: String?,
    val uris: List<Uri>,
    val mimeType: String?
)

object ShareBridge {

    fun extractPayload(intent: Intent?): PendingSharePayload? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                @Suppress("DEPRECATION")
                val streamUri = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
                val uris = if (streamUri != null) listOf(streamUri) else emptyList()
                if (text.isNullOrBlank() && uris.isEmpty()) null
                else PendingSharePayload(text, uris, intent.type)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                val uris = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                if (text.isNullOrBlank() && uris.isEmpty()) null
                else PendingSharePayload(text, uris, intent.type)
            }
            else -> null
        }
    }

    fun deliverToInstance(
        context: Context,
        runtimeEngine: RuntimeEngine,
        instance: InstalledInstance,
        payload: PendingSharePayload
    ): String {
        val inboxDir = if (instance.family.isBsd) {
            File(runtimeEngine.instanceDir(instance), "inbox")
        } else {
            File(runtimeEngine.rootfsDir(instance), "root/Inbox")
        }
        inboxDir.mkdirs()
        val inboxCanonical = inboxDir.canonicalPath + File.separator

        val savedNames = mutableListOf<String>()
        if (!payload.text.isNullOrBlank()) {
            val file = File(inboxDir, "shared_${System.currentTimeMillis()}.txt")
            file.writeText(payload.text)
            savedNames.add(file.name)
            if (!instance.family.isBsd &&
                (payload.text.startsWith("http://") || payload.text.startsWith("https://"))
            ) {
                val urlFile = File(runtimeEngine.x11TmpDir(), "3hp_inbox_url.txt")
                urlFile.writeText(payload.text.trim())
            }
        }
        for (uri in payload.uris) {
            val rawName = queryFileName(context, uri) ?: "file_${System.currentTimeMillis()}"
            val name = sanitizeFileName(rawName)
            val dest = File(inboxDir, name)
            if (!dest.canonicalPath.startsWith(inboxCanonical)) continue
            runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    dest.outputStream().use { out -> input.copyTo(out) }
                }
                savedNames.add(dest.name)
            }
        }
        return if (instance.family.isBsd) {
            "/vm/inbox (${savedNames.size})"
        } else {
            "/root/Inbox (${savedNames.size})"
        }
    }

    fun pollOutboxShareIntents(context: Context, outboxDir: File, guestRootfs: File) {
        if (!outboxDir.exists()) return
        val rootCanonical = runCatching { guestRootfs.canonicalPath + File.separator }.getOrNull() ?: return
        outboxDir.listFiles()?.filter { it.isFile && it.extension == "json" }?.forEach { reqFile ->
            runCatching {
                val obj = JSONObject(reqFile.readText())
                val type = obj.optString("type", "text")
                val value = obj.optString("value")
                if (value.isNotBlank()) {
                    if (type == "file") {
                        val rel = ArchiveExtractor.normalizeTarPath(value) ?: return@runCatching
                        val candidate = File(guestRootfs, rel)
                        val candCanonical = candidate.canonicalPath
                        if (candCanonical.startsWith(rootCanonical) && candidate.exists() && candidate.isFile) {
                            shareFileExternally(context, candidate)
                        }
                    } else {
                        shareTextExternally(context, value)
                    }
                }
            }
            reqFile.delete()
        }
    }

    fun sanitizeFileName(raw: String): String {
        val base = raw.replace('\\', '/').substringAfterLast('/').trim().trimStart('.')
        val cleaned = base.replace(Regex("[\\u0000-\\u001f]"), "_")
        return if (cleaned.isBlank() || cleaned == "." || cleaned == "..") {
            "file_${System.currentTimeMillis()}"
        } else {
            cleaned
        }
    }

    fun shareFileExternally(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val ext = file.extension.lowercase()
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, file.name).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun shareTextExternally(context: Context, text: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(intent, null).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
    }

    fun queryFileName(context: Context, uri: Uri): String? =
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
}
