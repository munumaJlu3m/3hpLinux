package com.munumaJlu3m.linux3hp.ui.components

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.munumaJlu3m.linux3hp.R
import com.munumaJlu3m.linux3hp.core.BrowserFileItem
import com.munumaJlu3m.linux3hp.core.InstalledInstance
import com.munumaJlu3m.linux3hp.core.SftpClient
import com.munumaJlu3m.linux3hp.core.SftpConfig
import com.munumaJlu3m.linux3hp.core.ShareBridge
import com.munumaJlu3m.linux3hp.ui.theme.LocalMonoPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class FileTab {
    LOCAL,
    SFTP
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileManagerSheet(
    instance: InstalledInstance,
    guestBaseDir: File,
    defaultSftpPort: Int,
    onDismiss: () -> Unit
) {
    val palette = LocalMonoPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var tab by remember { mutableStateOf(if (instance.family.isBsd) FileTab.SFTP else FileTab.LOCAL) }
    var currentRelPath by remember { mutableStateOf(if (instance.family.isBsd) "/" else "/root") }
    var items by remember { mutableStateOf<List<BrowserFileItem>>(emptyList()) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var previewTitle by remember { mutableStateOf<String?>(null) }
    var previewText by remember { mutableStateOf<String?>(null) }
    var showNewFolder by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }
    var reloadTick by remember { mutableIntStateOf(0) }

    var sftpHost by remember { mutableStateOf("127.0.0.1") }
    var sftpPort by remember { mutableStateOf(defaultSftpPort.toString()) }
    var sftpUser by remember { mutableStateOf("root") }
    var sftpPass by remember { mutableStateOf("") }
    var sftpConnected by remember { mutableStateOf(false) }
    val sftpClient = remember { SftpClient() }

    DisposableEffect(Unit) {
        onDispose {
            scope.launch(Dispatchers.IO) { sftpClient.disconnect() }
        }
    }

    val importFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            val rawName = ShareBridge.queryFileName(context, uri) ?: "imported_${System.currentTimeMillis()}"
            val fileName = ShareBridge.sanitizeFileName(rawName)
            runCatching {
                if (tab == FileTab.LOCAL) {
                    val dir = resolveLocalDir(guestBaseDir, currentRelPath)
                    dir.mkdirs()
                    val dest = File(dir, fileName)
                    if (!dest.canonicalPath.startsWith(guestBaseDir.canonicalPath + File.separator)) {
                        throw SecurityException("Invalid path")
                    }
                    context.contentResolver.openInputStream(uri)?.use { input ->
                        dest.outputStream().use { out -> input.copyTo(out) }
                    }
                } else if (sftpConnected) {
                    val tempDir = File(context.cacheDir, "sftp_upload").apply { mkdirs() }
                    val temp = File(tempDir, fileName)
                    try {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            temp.outputStream().use { out -> input.copyTo(out) }
                        }
                        val remoteTarget = joinRemote(currentRelPath, fileName)
                        sftpClient.upload(temp, remoteTarget)
                    } finally {
                        temp.delete()
                    }
                }
                withContext(Dispatchers.Main) {
                    statusText = fileName
                    reloadTick++
                }
            }.onFailure { err ->
                withContext(Dispatchers.Main) { statusText = err.message }
            }
        }
    }

    LaunchedEffect(tab, currentRelPath, reloadTick, sftpConnected) {
        if (tab == FileTab.LOCAL) {
            val loaded = withContext(Dispatchers.IO) {
                val dir = resolveLocalDir(guestBaseDir, currentRelPath)
                if (!dir.exists()) return@withContext emptyList()
                dir.listFiles()
                    .orEmpty()
                    .map { f ->
                        val rel = f.absolutePath.removePrefix(guestBaseDir.absolutePath).ifBlank { "/" }
                        BrowserFileItem(
                            name = f.name,
                            fullPath = if (rel.startsWith("/")) rel else "/$rel",
                            isDirectory = f.isDirectory,
                            sizeBytes = if (f.isFile) f.length() else 0L,
                            modifiedMillis = f.lastModified()
                        )
                    }
                    .sortedWith(compareByDescending<BrowserFileItem> { it.isDirectory }.thenBy { it.name.lowercase() })
            }
            items = loaded
        } else if (sftpConnected) {
            withContext(Dispatchers.IO) {
                runCatching { sftpClient.list(currentRelPath) }
                    .onSuccess { list ->
                        withContext(Dispatchers.Main) {
                            items = list
                            statusText = null
                        }
                    }
                    .onFailure { err ->
                        withContext(Dispatchers.Main) { statusText = err.message }
                    }
            }
        } else {
            items = emptyList()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.statusBarsPadding(),
        containerColor = palette.surface,
        contentColor = palette.textPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.files_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.textPrimary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconMiniButton(
                        icon = Icons.Rounded.CreateNewFolder,
                        onClick = { showNewFolder = !showNewFolder }
                    )
                    IconMiniButton(
                        icon = Icons.Rounded.UploadFile,
                        onClick = { importFileLauncher.launch(arrayOf("*/*")) }
                    )
                }
            }

            OptionGroup(
                title = "",
                options = listOf(
                    FileTab.LOCAL to stringResource(R.string.files_tab_local),
                    FileTab.SFTP to "SFTP"
                ),
                selected = tab,
                onSelect = { next ->
                    tab = next
                    currentRelPath = if (next == FileTab.LOCAL && !instance.family.isBsd) "/root" else "/"
                    previewTitle = null
                    previewText = null
                }
            )

            if (tab == FileTab.SFTP && !sftpConnected) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompactField(sftpHost, { sftpHost = it }, "Host", Modifier.weight(2f))
                        CompactField(sftpPort, { sftpPort = it }, "Port", Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CompactField(sftpUser, { sftpUser = it }, "User", Modifier.weight(1f))
                        CompactField(sftpPass, { sftpPass = it }, "Password", Modifier.weight(1f))
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(100.dp))
                            .background(palette.accentBg)
                            .clickable {
                                scope.launch(Dispatchers.IO) {
                                    runCatching {
                                        sftpClient.connect(
                                            SftpConfig(
                                                host = sftpHost.trim(),
                                                port = sftpPort.toIntOrNull() ?: 22,
                                                username = sftpUser.trim(),
                                                password = sftpPass
                                            )
                                        )
                                    }.onSuccess {
                                        withContext(Dispatchers.Main) {
                                            sftpConnected = true
                                            currentRelPath = "/"
                                            statusText = null
                                        }
                                    }.onFailure { err ->
                                        withContext(Dispatchers.Main) { statusText = err.message }
                                    }
                                }
                            }
                            .padding(vertical = 11.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.files_sftp_connect),
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.accentFg
                        )
                    }
                }
            }

            if (showNewFolder) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CompactField(newFolderName, { newFolderName = it }, stringResource(R.string.files_new_folder), Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(palette.accentBg)
                            .clickable {
                                val name = newFolderName.trim()
                                if (name.isNotEmpty()) {
                                    scope.launch(Dispatchers.IO) {
                                        runCatching {
                                            if (tab == FileTab.LOCAL) {
                                                val safeName = ShareBridge.sanitizeFileName(name)
                                                val dir = resolveLocalDir(guestBaseDir, currentRelPath)
                                                val target = File(dir, safeName)
                                                if (target.canonicalPath.startsWith(guestBaseDir.canonicalPath + File.separator)) {
                                                    target.mkdirs()
                                                }
                                            } else if (sftpConnected) {
                                                sftpClient.mkdir(joinRemote(currentRelPath, ShareBridge.sanitizeFileName(name)))
                                            }
                                        }
                                        withContext(Dispatchers.Main) {
                                            newFolderName = ""
                                            showNewFolder = false
                                            reloadTick++
                                        }
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Add, null, tint = palette.accentFg, modifier = Modifier.size(18.dp))
                    }
                }
            }

            if (previewTitle != null && previewText != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 280.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = previewTitle!!,
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = stringResource(R.string.action_back),
                            style = MaterialTheme.typography.labelMedium,
                            color = palette.textSecondary,
                            modifier = Modifier.clickable {
                                previewTitle = null
                                previewText = null
                            }
                        )
                    }
                    Text(
                        text = previewText!!,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = palette.textPrimary,
                        modifier = Modifier.verticalScroll(rememberScrollState())
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (currentRelPath != "/") {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = null,
                        tint = palette.textPrimary,
                        modifier = Modifier
                            .size(20.dp)
                            .clickable {
                                val trimmed = currentRelPath.trimEnd('/')
                                val idx = trimmed.lastIndexOf('/')
                                currentRelPath = if (idx <= 0) "/" else trimmed.substring(0, idx)
                            }
                    )
                }
                Text(
                    text = currentRelPath,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!statusText.isNullOrBlank()) {
                Text(
                    text = statusText!!,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textSecondary
                )
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 180.dp, max = 340.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(palette.surfaceElevated)
                    .border(1.dp, palette.border, RoundedCornerShape(16.dp))
            ) {
                items(items, key = { it.fullPath }) { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (item.isDirectory) {
                                    currentRelPath = item.fullPath
                                } else {
                                    scope.launch(Dispatchers.IO) {
                                        val content = runCatching {
                                            if (tab == FileTab.LOCAL) {
                                                val file = resolveLocalDir(guestBaseDir, item.fullPath)
                                                if (file.length() > 131_072L) {
                                                    file.inputStream().use { ins ->
                                                        val b = ByteArray(65_536)
                                                        val n = ins.read(b)
                                                        if (n > 0) String(b, 0, n) else ""
                                                    }
                                                } else {
                                                    file.readText()
                                                }
                                            } else {
                                                sftpClient.readText(item.fullPath)
                                            }
                                        }.getOrDefault("")
                                        withContext(Dispatchers.Main) {
                                            previewTitle = item.name
                                            previewText = content
                                        }
                                    }
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (item.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                            contentDescription = null,
                            tint = palette.textPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = palette.textPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (!item.isDirectory) {
                                Text(
                                    text = formatByteSize(item.sizeBytes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = palette.textTertiary
                                )
                            }
                        }
                        if (!item.isDirectory) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = null,
                                tint = palette.textSecondary,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable {
                                        scope.launch(Dispatchers.IO) {
                                            runCatching {
                                                val target = if (tab == FileTab.LOCAL) {
                                                    resolveLocalDir(guestBaseDir, item.fullPath)
                                                } else {
                                                    val cacheDir = File(context.cacheDir, "sftp_share").apply { mkdirs() }
                                                    val cacheFile = File(cacheDir, ShareBridge.sanitizeFileName(item.name))
                                                    sftpClient.download(item.fullPath, cacheFile)
                                                    cacheFile
                                                }
                                                withContext(Dispatchers.Main) {
                                                    ShareBridge.shareFileExternally(context, target)
                                                }
                                            }
                                        }
                                    }
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = null,
                            tint = palette.textSecondary,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable {
                                    scope.launch(Dispatchers.IO) {
                                        runCatching {
                                            if (tab == FileTab.LOCAL) {
                                                resolveLocalDir(guestBaseDir, item.fullPath).deleteRecursively()
                                            } else {
                                                sftpClient.delete(item.fullPath, item.isDirectory)
                                            }
                                        }
                                        withContext(Dispatchers.Main) { reloadTick++ }
                                    }
                                }
                        )
                    }
                    HorizontalDivider(color = palette.border)
                }
            }
        }
    }
}

@Composable
private fun IconMiniButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit
) {
    val palette = LocalMonoPalette.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(palette.surfaceElevated)
            .border(1.dp, palette.border, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = palette.textPrimary, modifier = Modifier.size(17.dp))
    }
}

@Composable
private fun CompactField(
    value: String,
    onChange: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier
) {
    val palette = LocalMonoPalette.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(palette.surfaceElevated)
            .border(1.dp, palette.border, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (value.isEmpty()) {
            Text(hint, style = MaterialTheme.typography.bodySmall, color = palette.textTertiary)
        }
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = TextStyle(color = palette.textPrimary, fontSize = 13.sp),
            cursorBrush = SolidColor(palette.textPrimary),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun resolveLocalDir(base: File, relPath: String): File {
    val clean = relPath.trimStart('/')
    if (clean.isEmpty()) return base
    val baseCanon = base.canonicalPath
    val candidate = File(base, clean)
    val candCanon = runCatching { candidate.canonicalPath }.getOrDefault("")
    return if (candCanon == baseCanon || candCanon.startsWith(baseCanon + File.separator)) candidate else base
}

private fun joinRemote(base: String, name: String): String =
    if (base.endsWith("/")) "$base$name" else "$base/$name"
