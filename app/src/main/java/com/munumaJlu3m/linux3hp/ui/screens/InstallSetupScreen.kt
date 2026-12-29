package com.munumaJlu3m.linux3hp.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.munumaJlu3m.linux3hp.R
import com.munumaJlu3m.linux3hp.core.AppSettings
import com.munumaJlu3m.linux3hp.core.BsdDisplayMode
import com.munumaJlu3m.linux3hp.core.DesktopEnv
import com.munumaJlu3m.linux3hp.core.DeviceArch
import com.munumaJlu3m.linux3hp.core.DistroCatalog
import com.munumaJlu3m.linux3hp.core.DistroCategory
import com.munumaJlu3m.linux3hp.core.DistroSpec
import com.munumaJlu3m.linux3hp.core.GpuBackend
import com.munumaJlu3m.linux3hp.core.InstallRequest
import com.munumaJlu3m.linux3hp.core.RuntimeBackend
import com.munumaJlu3m.linux3hp.core.ShellOption
import com.munumaJlu3m.linux3hp.core.StarterBrowser
import com.munumaJlu3m.linux3hp.core.StorageLocation
import com.munumaJlu3m.linux3hp.core.StorageVolumeOption
import com.munumaJlu3m.linux3hp.core.TerminalOption
import com.munumaJlu3m.linux3hp.ui.components.DistroGlyph
import com.munumaJlu3m.linux3hp.ui.components.FlowOptionGroup
import com.munumaJlu3m.linux3hp.ui.components.OptionGroup
import com.munumaJlu3m.linux3hp.ui.components.browserRes
import com.munumaJlu3m.linux3hp.ui.components.desktopEnvRes
import com.munumaJlu3m.linux3hp.ui.components.formatByteSize
import com.munumaJlu3m.linux3hp.ui.components.terminalDisplayName
import com.munumaJlu3m.linux3hp.ui.theme.LocalMonoPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstallSetupScreen(
    settings: AppSettings,
    rootAvailable: Boolean,
    freeDeviceBytes: Long,
    storageVolumes: List<StorageVolumeOption>,
    defaultNameProvider: (DistroSpec) -> String,
    onBack: () -> Unit,
    onStartInstall: (InstallRequest) -> Unit
) {
    val palette = LocalMonoPalette.current
    val arch = remember { DeviceArch.detect() }
    val availableDistros = remember(arch) { DistroCatalog.availableForArch(arch) }

    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(DistroCategory.ALL) }
    var selectedSpec by remember { mutableStateOf(availableDistros.first()) }
    var customName by remember { mutableStateOf(defaultNameProvider(availableDistros.first())) }
    var userEditedName by remember { mutableStateOf(false) }

    var quotaGb by remember { mutableIntStateOf(8) }
    var hardQuotaImage by remember { mutableStateOf(false) }
    var selectedVolume by remember { mutableStateOf(storageVolumes.firstOrNull()) }
    var desktopEnv by remember { mutableStateOf(DesktopEnv.XFCE) }
    var browser by remember { mutableStateOf(StarterBrowser.FIREFOX) }
    var shell by remember { mutableStateOf(ShellOption.BASH) }
    var terminal by remember { mutableStateOf(TerminalOption.XFCE4_TERMINAL) }
    var gpuBackend by remember { mutableStateOf(settings.defaultGpu) }
    var runtimeBackend by remember { mutableStateOf(settings.defaultRuntime) }
    var qemuRamMb by remember { mutableIntStateOf(settings.defaultQemuRamMb) }
    var qemuCpuCores by remember { mutableIntStateOf(settings.defaultQemuCpuCores) }
    var bsdDisplayMode by remember { mutableStateOf(BsdDisplayMode.VNC_GUI) }
    var audioEnabled by remember { mutableStateOf(settings.audioEnabled) }
    var slimInstall by remember { mutableStateOf(true) }
    var showAllDistros by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    val filteredDistros = remember(availableDistros, selectedCategory, searchQuery) {
        val q = searchQuery.trim().lowercase()
        availableDistros.filter { spec ->
            val catOk = selectedCategory == DistroCategory.ALL || spec.category == selectedCategory
            val queryOk = q.isEmpty() ||
                spec.name.lowercase().contains(q) ||
                spec.release.lowercase().contains(q) ||
                spec.id.lowercase().contains(q)
            catOk && queryOk
        }
    }

    val activeFreeBytes = selectedVolume?.freeBytes ?: freeDeviceBytes
    val maxQuotaGb = remember(activeFreeBytes) {
        val rawGb = (activeFreeBytes / (1024L * 1024L * 1024L)).toInt()
        (rawGb - 1).coerceIn(2, 256)
    }
    var quotaInputText by remember { mutableStateOf(quotaGb.toString()) }
    LaunchedEffect(maxQuotaGb) {
        if (quotaGb > maxQuotaGb) {
            quotaGb = maxQuotaGb
            quotaInputText = maxQuotaGb.toString()
        }
    }
    val freeSpaceStr = formatByteSize(activeFreeBytes)
    val unlimitedLabel = stringResource(R.string.quota_unlimited)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .statusBarsPadding()
            .imePadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(palette.surface)
                        .border(1.dp, palette.border, CircleShape)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.action_back),
                        tint = palette.textPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    text = stringResource(R.string.setup_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.textPrimary
                )
            }
            Text(
                text = stringResource(R.string.free_space_fmt, freeSpaceStr),
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary
            )
        }
        HorizontalDivider(color = palette.border)

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.setup_step_distro),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textSecondary
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = palette.textTertiary,
                        modifier = Modifier.size(18.dp)
                    )
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = stringResource(R.string.search_distros_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = palette.textTertiary
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(color = palette.textPrimary, fontSize = 14.sp),
                            cursorBrush = SolidColor(palette.textPrimary),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = null,
                            tint = palette.textSecondary,
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { searchQuery = "" }
                        )
                    }
                }

                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(vertical = 2.dp)
                ) {
                    items(DistroCategory.entries) { cat ->
                        val active = cat == selectedCategory
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(100.dp))
                                .background(if (active) palette.accentBg else palette.surfaceElevated)
                                .border(
                                    1.dp,
                                    if (active) palette.accentBg else palette.border,
                                    RoundedCornerShape(100.dp)
                                )
                                .clickable {
                                    selectedCategory = cat
                                    val firstInCat = availableDistros.firstOrNull {
                                        cat == DistroCategory.ALL || it.category == cat
                                    }
                                    if (firstInCat != null && selectedSpec.category != cat && cat != DistroCategory.ALL) {
                                        selectedSpec = firstInCat
                                        if (!userEditedName) {
                                            customName = defaultNameProvider(firstInCat)
                                        }
                                        if (!firstInCat.supportsGraphical) {
                                            desktopEnv = DesktopEnv.CLI
                                        } else if (firstInCat.family.isBsd && desktopEnv == DesktopEnv.CRUOR_WM) {
                                            desktopEnv = DesktopEnv.XFCE
                                        }
                                        if (firstInCat.family.isBsd) {
                                            bsdDisplayMode = if (desktopEnv.isGraphical) BsdDisplayMode.VNC_GUI else BsdDisplayMode.CONSOLE
                                            if (desktopEnv.isGraphical && qemuRamMb < 2048) {
                                                qemuRamMb = 2048
                                            }
                                        }
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 7.dp)
                        ) {
                            Text(
                                text = stringResource(categoryRes(cat)),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) palette.accentFg else palette.textPrimary
                            )
                        }
                    }
                }

                val visibleDistros = if (showAllDistros || searchQuery.isNotBlank() || filteredDistros.size <= 5) {
                    filteredDistros
                } else {
                    val featuredOrder = listOf("alpine", "ubuntu_noble", "debian_trixie", "archlinux", "fedora_44")
                    val top = if (selectedCategory == DistroCategory.ALL) {
                        val picked = featuredOrder.mapNotNull { fid -> filteredDistros.firstOrNull { it.id == fid } }.toMutableList()
                        for (spec in filteredDistros) {
                            if (picked.size >= 5) break
                            if (picked.none { it.id == spec.id }) picked.add(spec)
                        }
                        picked
                    } else {
                        filteredDistros.take(5).toMutableList()
                    }
                    if (filteredDistros.any { it.id == selectedSpec.id } && top.none { it.id == selectedSpec.id }) {
                        top[top.lastIndex] = selectedSpec
                    }
                    top
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    visibleDistros.forEach { spec ->
                        val selected = spec.id == selectedSpec.id
                        val approxMb = if (desktopEnv.isGraphical && spec.supportsGraphical) {
                            spec.approxDesktopMb
                        } else {
                            spec.approxCliMb
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (selected) palette.surfaceElevated else palette.surface)
                                .border(
                                    width = if (selected) 1.5.dp else 1.dp,
                                    color = if (selected) palette.textPrimary else palette.border,
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .clickable {
                                    selectedSpec = spec
                                    if (!userEditedName) {
                                        customName = defaultNameProvider(spec)
                                    }
                                    if (!spec.supportsGraphical) {
                                        desktopEnv = DesktopEnv.CLI
                                    } else if (spec.family.isBsd && desktopEnv == DesktopEnv.CRUOR_WM) {
                                        desktopEnv = DesktopEnv.XFCE
                                    }
                                    if (spec.family.isBsd) {
                                        bsdDisplayMode = if (desktopEnv.isGraphical) BsdDisplayMode.VNC_GUI else BsdDisplayMode.CONSOLE
                                        if (desktopEnv.isGraphical && qemuRamMb < 2048) {
                                            qemuRamMb = 2048
                                        }
                                    }
                                }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            DistroGlyph(distroId = spec.id, family = spec.family, size = 40.dp)
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = spec.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = palette.textPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    when {
                                        spec.isBuiltIn -> BadgePill(stringResource(R.string.tag_builtin))
                                        spec.family.isBsd -> BadgePill(stringResource(R.string.tag_bsd_vm))
                                    }
                                }
                                Text(
                                    text = "${spec.release} · ~$approxMb MB · ${spec.family.name}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = palette.textSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (selected) {
                                Box(
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .background(palette.accentBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = palette.accentFg,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                    if (searchQuery.isBlank() && filteredDistros.size > 5) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(100.dp))
                                .background(palette.surfaceElevated)
                                .border(1.dp, palette.border, RoundedCornerShape(100.dp))
                                .clickable { showAllDistros = !showAllDistros }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (showAllDistros) {
                                    stringResource(R.string.setup_show_less)
                                } else {
                                    stringResource(R.string.setup_show_all_fmt, filteredDistros.size)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.textPrimary
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.setup_step_name),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textSecondary
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                        .padding(horizontal = 16.dp, vertical = 13.dp)
                ) {
                    if (customName.isEmpty()) {
                        Text(
                            text = stringResource(R.string.setup_name_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.textTertiary
                        )
                    }
                    BasicTextField(
                        value = customName,
                        onValueChange = {
                            customName = it
                            userEditedName = it.isNotBlank()
                        },
                        singleLine = true,
                        textStyle = TextStyle(
                            color = palette.textPrimary,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        cursorBrush = SolidColor(palette.textPrimary),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            if (storageVolumes.size > 1 && selectedVolume != null) {
                FlowOptionGroup(
                    title = stringResource(R.string.setup_step_storage),
                    options = storageVolumes.map { vol ->
                        val locLabel = stringResource(
                            if (vol.isRemovable) R.string.storage_external else R.string.storage_internal
                        )
                        vol to "$locLabel (${formatByteSize(vol.freeBytes)})"
                    },
                    selected = selectedVolume!!,
                    onSelect = { selectedVolume = it }
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.surfaceElevated)
                    .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.setup_step_quota),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textSecondary
                    )
                    Text(
                        text = if (quotaGb == 0) unlimitedLabel else "$quotaGb GB · ${stringResource(R.string.free_space_fmt, freeSpaceStr)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = palette.textPrimary
                    )
                }

                Slider(
                    value = if (quotaGb == 0) maxQuotaGb.toFloat() else quotaGb.coerceIn(1, maxQuotaGb).toFloat(),
                    onValueChange = { raw ->
                        val next = raw.toInt().coerceIn(1, maxQuotaGb)
                        quotaGb = next
                        quotaInputText = next.toString()
                    },
                    valueRange = 1f..maxQuotaGb.toFloat(),
                    steps = (maxQuotaGb - 2).coerceAtLeast(0),
                    thumb = {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(if (quotaGb == 0) palette.textTertiary else palette.textPrimary)
                                .border(2.dp, palette.surfaceElevated, CircleShape)
                        )
                    },
                    track = { sliderState ->
                        SliderDefaults.Track(
                            sliderState = sliderState,
                            modifier = Modifier.height(4.dp),
                            thumbTrackGapSize = 0.dp,
                            trackInsideCornerSize = 2.dp,
                            drawStopIndicator = null,
                            colors = SliderDefaults.colors(
                                activeTrackColor = if (quotaGb == 0) palette.border else palette.textPrimary,
                                inactiveTrackColor = palette.border
                            )
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(palette.surface)
                            .border(1.dp, palette.border, CircleShape)
                            .clickable {
                                val next = if (quotaGb == 0) maxQuotaGb else (quotaGb - 1).coerceAtLeast(1)
                                quotaGb = next
                                quotaInputText = next.toString()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = null,
                            tint = palette.textPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .height(36.dp)
                            .clip(RoundedCornerShape(100.dp))
                            .background(palette.surface)
                            .border(1.dp, palette.border, RoundedCornerShape(100.dp))
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)
                    ) {
                        BasicTextField(
                            value = if (quotaGb == 0) "" else quotaInputText,
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }.take(3)
                                quotaInputText = digits
                                val parsed = digits.toIntOrNull()
                                if (parsed != null && parsed >= 1) {
                                    quotaGb = parsed.coerceIn(1, maxQuotaGb)
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            textStyle = TextStyle(
                                color = palette.textPrimary,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                                textAlign = TextAlign.End
                            ),
                            cursorBrush = SolidColor(palette.textPrimary),
                            modifier = Modifier.width(if (quotaGb == 0) 24.dp else 32.dp),
                            decorationBox = { inner ->
                                Box(contentAlignment = Alignment.Center) {
                                    if (quotaGb == 0) {
                                        Text(
                                            text = "∞",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = palette.textTertiary
                                        )
                                    }
                                    inner()
                                }
                            }
                        )
                        if (quotaGb > 0) {
                            Text(
                                text = "GB",
                                style = MaterialTheme.typography.labelMedium,
                                color = palette.textSecondary
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(palette.surface)
                            .border(1.dp, palette.border, CircleShape)
                            .clickable {
                                val next = if (quotaGb == 0) 1 else (quotaGb + 1).coerceAtMost(maxQuotaGb)
                                quotaGb = next
                                quotaInputText = next.toString()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = palette.textPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(100.dp))
                            .background(if (quotaGb == 0) palette.accentBg else palette.surface)
                            .border(
                                1.dp,
                                if (quotaGb == 0) palette.accentBg else palette.border,
                                RoundedCornerShape(100.dp)
                            )
                            .clickable {
                                if (quotaGb == 0) {
                                    val restored = quotaInputText.toIntOrNull()?.coerceIn(1, maxQuotaGb) ?: minOf(8, maxQuotaGb)
                                    quotaGb = restored
                                    quotaInputText = restored.toString()
                                } else {
                                    quotaGb = 0
                                }
                            }
                            .padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = unlimitedLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (quotaGb == 0) palette.accentFg else palette.textPrimary,
                            maxLines = 1
                        )
                    }
                }

                Text(
                    text = stringResource(R.string.quota_range_fmt, maxQuotaGb),
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textTertiary
                )
            }

            if (rootAvailable && !selectedSpec.family.isBsd && quotaGb > 0 && runtimeBackend == RuntimeBackend.CHROOT) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                        .clickable { hardQuotaImage = !hardQuotaImage }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.setup_hard_quota),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textPrimary
                    )
                    Switch(
                        checked = hardQuotaImage,
                        onCheckedChange = { hardQuotaImage = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = palette.accentFg,
                            checkedTrackColor = palette.accentBg,
                            uncheckedThumbColor = palette.textSecondary,
                            uncheckedTrackColor = palette.surface,
                            uncheckedBorderColor = palette.border
                        )
                    )
                }
            }

            if (selectedSpec.supportsGraphical) {
                val desktopOptions = if (selectedSpec.family.isBsd) {
                    DesktopEnv.entries.filterNot { it == DesktopEnv.CRUOR_WM }
                } else {
                    DesktopEnv.entries
                }
                FlowOptionGroup(
                    title = stringResource(R.string.setup_step_desktop),
                    options = desktopOptions.map { it to stringResource(desktopEnvRes(it)) },
                    selected = desktopEnv,
                    onSelect = { nextDe ->
                        desktopEnv = nextDe
                        if (selectedSpec.family.isBsd) {
                            bsdDisplayMode = if (nextDe.isGraphical) BsdDisplayMode.VNC_GUI else BsdDisplayMode.CONSOLE
                            if (nextDe.isGraphical && qemuRamMb < 2048) {
                                qemuRamMb = 2048
                            }
                        }
                        if (!nextDe.isGraphical && !browser.isCli && browser != StarterBrowser.NONE) {
                            browser = StarterBrowser.NONE
                        }
                    }
                )
            }

            val availableBrowsers = if (desktopEnv.isGraphical && selectedSpec.supportsGraphical) {
                StarterBrowser.entries
            } else {
                listOf(StarterBrowser.NONE, StarterBrowser.W3M, StarterBrowser.LINKS, StarterBrowser.LYNX)
            }
            FlowOptionGroup(
                title = stringResource(R.string.setup_step_browser),
                options = availableBrowsers.map { it to stringResource(browserRes(it)) },
                selected = browser,
                onSelect = { browser = it }
            )

            FlowOptionGroup(
                title = stringResource(R.string.setup_step_shell),
                options = ShellOption.entries.map { it to it.id },
                selected = shell,
                onSelect = { shell = it }
            )

            if (desktopEnv.isGraphical && selectedSpec.supportsGraphical) {
                FlowOptionGroup(
                    title = stringResource(R.string.setup_step_terminal),
                    options = TerminalOption.entries.map { it to terminalDisplayName(it) },
                    selected = terminal,
                    onSelect = { terminal = it }
                )
            }

            if (selectedSpec.family.isBsd) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                        .padding(14.dp)
                ) {
                    Text(
                        text = stringResource(R.string.setup_bsd_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = palette.textSecondary
                    )
                }
                OptionGroup(
                    title = stringResource(R.string.setup_step_bsd_display),
                    options = listOf(
                        BsdDisplayMode.VNC_GUI to stringResource(R.string.bsd_display_vnc),
                        BsdDisplayMode.CONSOLE to stringResource(R.string.bsd_display_console)
                    ),
                    selected = bsdDisplayMode,
                    onSelect = { bsdDisplayMode = it }
                )
                FlowOptionGroup(
                    title = stringResource(R.string.setup_step_qemu_ram),
                    options = listOf(512, 1024, 2048, 3072, 4096).map { it to "$it MB" },
                    selected = qemuRamMb,
                    onSelect = { qemuRamMb = it }
                )
                FlowOptionGroup(
                    title = stringResource(R.string.setup_step_qemu_cpu),
                    options = listOf(1, 2, 4, 6).map { it to "$it" },
                    selected = qemuCpuCores,
                    onSelect = { qemuCpuCores = it }
                )
            } else {
                if (desktopEnv.isGraphical && selectedSpec.supportsGraphical) {
                    OptionGroup(
                        title = stringResource(R.string.label_gpu),
                        options = listOf(
                            GpuBackend.LLVMPIPE to stringResource(R.string.gpu_software),
                            GpuBackend.ZINK_TURNIP to stringResource(R.string.gpu_turnip),
                            GpuBackend.VIRGL to stringResource(R.string.gpu_virgl)
                        ),
                        selected = gpuBackend,
                        onSelect = { gpuBackend = it }
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                        .clickable { audioEnabled = !audioEnabled }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.setup_audio_toggle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textPrimary
                    )
                    Switch(
                        checked = audioEnabled,
                        onCheckedChange = { audioEnabled = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = palette.accentFg,
                            checkedTrackColor = palette.accentBg,
                            uncheckedThumbColor = palette.textSecondary,
                            uncheckedTrackColor = palette.surface,
                            uncheckedBorderColor = palette.border
                        )
                    )
                }

                if (rootAvailable) {
                    OptionGroup(
                        title = stringResource(R.string.label_runtime),
                        options = listOf(
                            RuntimeBackend.PROOT to stringResource(R.string.runtime_proot),
                            RuntimeBackend.CHROOT to stringResource(R.string.runtime_chroot)
                        ),
                        selected = runtimeBackend,
                        onSelect = { runtimeBackend = it }
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.border, RoundedCornerShape(16.dp))
                        .clickable { slimInstall = !slimInstall }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.setup_slim_install),
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textPrimary,
                        modifier = Modifier.weight(1f).padding(end = 8.dp)
                    )
                    Switch(
                        checked = slimInstall,
                        onCheckedChange = { slimInstall = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = palette.accentFg,
                            checkedTrackColor = palette.accentBg,
                            uncheckedThumbColor = palette.textSecondary,
                            uncheckedTrackColor = palette.surface,
                            uncheckedBorderColor = palette.border
                        )
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(palette.surfaceElevated)
                    .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = palette.statusRunning,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource(R.string.setup_fastfetch_default),
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.textPrimary
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
        }

        HorizontalDivider(color = palette.border)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(palette.background)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(100.dp))
                    .background(palette.accentBg)
                    .clickable {
                        val loc = selectedVolume?.location ?: StorageLocation.INTERNAL
                        val extPath = if (loc == StorageLocation.EXTERNAL) selectedVolume?.path else null
                        onStartInstall(
                            InstallRequest(
                                spec = selectedSpec,
                                instanceName = customName.ifBlank { defaultNameProvider(selectedSpec) },
                                quotaGb = quotaGb,
                                desktopEnv = if (selectedSpec.supportsGraphical) desktopEnv else DesktopEnv.CLI,
                                browser = browser,
                                shell = shell,
                                terminal = terminal,
                                gpuBackend = gpuBackend,
                                runtimeBackend = if (selectedSpec.family.isBsd) RuntimeBackend.QEMU else runtimeBackend,
                                storageLocation = loc,
                                externalRootPath = extPath,
                                hardQuotaImage = hardQuotaImage,
                                qemuRamMb = qemuRamMb,
                                qemuCpuCores = qemuCpuCores,
                                bsdDisplayMode = bsdDisplayMode,
                                audioEnabled = audioEnabled,
                                slimInstall = slimInstall
                            )
                        )
                    }
                    .padding(vertical = 15.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.setup_start_install),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    color = palette.accentFg
                )
            }
        }
    }
}

@Composable
private fun BadgePill(label: String) {
    val palette = LocalMonoPalette.current
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(100.dp))
            .background(palette.background)
            .border(1.dp, palette.border, RoundedCornerShape(100.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = palette.textSecondary,
            maxLines = 1
        )
    }
}

private fun categoryRes(category: DistroCategory): Int = when (category) {
    DistroCategory.ALL -> R.string.cat_all
    DistroCategory.DAILY -> R.string.cat_daily
    DistroCategory.DEBIAN_BASED -> R.string.cat_debian
    DistroCategory.RPM_BASED -> R.string.cat_rpm
    DistroCategory.ROLLING -> R.string.cat_rolling
    DistroCategory.MINIMAL -> R.string.cat_minimal
    DistroCategory.BSD -> R.string.cat_bsd
}
