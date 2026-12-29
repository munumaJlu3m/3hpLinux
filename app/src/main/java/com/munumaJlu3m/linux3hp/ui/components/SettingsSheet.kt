package com.munumaJlu3m.linux3hp.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.munumaJlu3m.linux3hp.R
import com.munumaJlu3m.linux3hp.core.AppLanguage
import com.munumaJlu3m.linux3hp.core.AppSettings
import com.munumaJlu3m.linux3hp.core.FontProfile
import com.munumaJlu3m.linux3hp.core.GpuBackend
import com.munumaJlu3m.linux3hp.core.HardwareKeyBinding
import com.munumaJlu3m.linux3hp.core.HidpiProfile
import com.munumaJlu3m.linux3hp.core.InputMode
import com.munumaJlu3m.linux3hp.core.KeyboardLayoutProfile
import com.munumaJlu3m.linux3hp.core.PowerProfile
import com.munumaJlu3m.linux3hp.core.RuntimeBackend
import com.munumaJlu3m.linux3hp.core.StorageBreakdown
import com.munumaJlu3m.linux3hp.core.ThemeMode
import com.munumaJlu3m.linux3hp.core.ThermalSnapshot
import com.munumaJlu3m.linux3hp.ui.theme.LocalMonoPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun SettingsSheet(
    settings: AppSettings,
    rootAvailable: Boolean,
    thermalSnapshot: ThermalSnapshot,
    computeStorage: () -> StorageBreakdown,
    onClearCache: ((Long) -> Unit) -> Unit,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onOpenGpuDrivers: () -> Unit,
    onOpenMirrors: () -> Unit,
    onOpenUsbDevices: () -> Unit,
    onOpenTaskManager: () -> Unit,
    onOpenDoctor: () -> Unit,
    onOpenPhantomKiller: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalMonoPalette.current
    var storageTick by remember { mutableIntStateOf(0) }
    var storage by remember { mutableStateOf(StorageBreakdown()) }
    var cacheNote by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(storageTick) {
        storage = withContext(Dispatchers.IO) { computeStorage() }
    }

    val offLabel = stringResource(R.string.label_off)
    val bindingOptions = listOf(
        HardwareKeyBinding.NONE to offLabel,
        HardwareKeyBinding.CTRL_C to "Ctrl+C",
        HardwareKeyBinding.TAB to "Tab",
        HardwareKeyBinding.ESC to "Esc",
        HardwareKeyBinding.CTRL_D to "Ctrl+D",
        HardwareKeyBinding.ALT_TAB to "Alt+Tab",
        HardwareKeyBinding.WORKSPACE_PREV to "WS-",
        HardwareKeyBinding.WORKSPACE_NEXT to "WS+",
        HardwareKeyBinding.SCROLL_UP to "Scr↑",
        HardwareKeyBinding.SCROLL_DOWN to "Scr↓"
    )

    val rootBadge = stringResource(if (rootAvailable) R.string.root_detected else R.string.root_unavailable)

    AppSheet(
        onDismiss = onDismiss,
        title = stringResource(R.string.settings_title),
        headerTrailing = {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(100.dp))
                    .background(palette.surfaceElevated)
                    .border(1.dp, palette.border, RoundedCornerShape(100.dp))
                    .padding(horizontal = 11.dp, vertical = 5.dp)
            ) {
                Text(
                    text = rootBadge,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (rootAvailable) palette.statusRunning else palette.textSecondary
                )
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(palette.surfaceElevated)
                    .border(1.dp, palette.border, RoundedCornerShape(18.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.settings_storage_usage),
                        style = MaterialTheme.typography.labelMedium,
                        color = palette.textSecondary
                    )
                    Text(
                        text = formatByteSize(storage.totalBytes),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = palette.textPrimary
                    )
                }
                val totalSafe = storage.totalBytes.coerceAtLeast(1L).toFloat()
                LinearProgressIndicator(
                    progress = { (storage.containersBytes / totalSafe).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(RoundedCornerShape(100.dp)),
                    color = palette.textPrimary,
                    trackColor = palette.border,
                    gapSize = 0.dp,
                    drawStopIndicator = {}
                )
                StorageStatRow(stringResource(R.string.settings_storage_containers), formatByteSize(storage.containersBytes))
                StorageStatRow(stringResource(R.string.settings_storage_snapshots), formatByteSize(storage.snapshotsBytes))
                if (storage.qemuRuntimeBytes > 0L) {
                    StorageStatRow(stringResource(R.string.settings_storage_qemu), formatByteSize(storage.qemuRuntimeBytes))
                }
                StorageStatRow(stringResource(R.string.settings_storage_cache), formatByteSize(storage.cacheBytes))
                StorageStatRow(stringResource(R.string.settings_storage_app), formatByteSize(storage.appCodeBytes))
                val clearedTemplate = stringResource(R.string.settings_cache_cleared)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = cacheNote.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = palette.textSecondary,
                        modifier = Modifier.weight(1f)
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(100.dp))
                            .background(palette.surface)
                            .border(1.dp, palette.border, RoundedCornerShape(100.dp))
                            .clickable {
                                onClearCache { freed ->
                                    cacheNote = String.format(clearedTemplate, formatByteSize(freed))
                                    storageTick++
                                }
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.settings_clear_cache),
                            style = MaterialTheme.typography.labelSmall,
                            color = palette.textPrimary
                        )
                    }
                }
            }

            FlowOptionGroup(
                title = stringResource(R.string.settings_language),
                options = AppLanguage.entries.map { it to it.nativeName },
                selected = settings.language,
                onSelect = { lang -> onUpdate { it.copy(language = lang) } }
            )

            OptionGroup(
                title = stringResource(R.string.settings_theme),
                options = listOf(
                    ThemeMode.DARK to stringResource(R.string.theme_dark),
                    ThemeMode.LIGHT to stringResource(R.string.theme_light),
                    ThemeMode.SYSTEM to stringResource(R.string.theme_system)
                ),
                selected = settings.themeMode,
                onSelect = { mode -> onUpdate { it.copy(themeMode = mode) } }
            )

            OptionGroup(
                title = stringResource(R.string.label_gpu),
                options = listOf(
                    GpuBackend.LLVMPIPE to stringResource(R.string.gpu_software),
                    GpuBackend.ZINK_TURNIP to stringResource(R.string.gpu_turnip),
                    GpuBackend.VIRGL to stringResource(R.string.gpu_virgl)
                ),
                selected = settings.defaultGpu,
                onSelect = { gpu -> onUpdate { it.copy(defaultGpu = gpu) } }
            )

            OptionGroup(
                title = stringResource(R.string.settings_scale),
                options = listOf(75 to "75%", 100 to "100%", 125 to "125%"),
                selected = settings.displayScalePercent,
                onSelect = { scale -> onUpdate { it.copy(displayScalePercent = scale) } }
            )

            OptionGroup(
                title = stringResource(R.string.settings_input),
                options = listOf(
                    InputMode.TOUCHPAD to stringResource(R.string.input_touchpad),
                    InputMode.DIRECT_TOUCH to stringResource(R.string.input_touch)
                ),
                selected = settings.defaultInputMode,
                onSelect = { mode -> onUpdate { it.copy(defaultInputMode = mode) } }
            )

            FlowOptionGroup(
                title = stringResource(R.string.settings_vol_up),
                options = bindingOptions,
                selected = settings.volumeUpBinding,
                onSelect = { b -> onUpdate { it.copy(volumeUpBinding = b) } }
            )

            FlowOptionGroup(
                title = stringResource(R.string.settings_vol_down),
                options = bindingOptions,
                selected = settings.volumeDownBinding,
                onSelect = { b -> onUpdate { it.copy(volumeDownBinding = b) } }
            )

            if (rootAvailable) {
                OptionGroup(
                    title = stringResource(R.string.label_runtime),
                    options = listOf(
                        RuntimeBackend.PROOT to stringResource(R.string.runtime_proot),
                        RuntimeBackend.CHROOT to stringResource(R.string.runtime_chroot)
                    ),
                    selected = settings.defaultRuntime,
                    onSelect = { rt -> onUpdate { it.copy(defaultRuntime = rt) } }
                )
            }

            SettingsSwitchRow(
                label = stringResource(R.string.settings_audio),
                checked = settings.audioEnabled,
                onCheckedChange = { enabled -> onUpdate { it.copy(audioEnabled = enabled) } }
            )

            SettingsSwitchRow(
                label = stringResource(R.string.settings_auto_suspend),
                checked = settings.autoSuspendOnBackground,
                onCheckedChange = { enabled -> onUpdate { it.copy(autoSuspendOnBackground = enabled) } }
            )

            SettingsSwitchRow(
                label = stringResource(R.string.settings_gamepad),
                checked = settings.gamepadMappingEnabled,
                onCheckedChange = { enabled -> onUpdate { it.copy(gamepadMappingEnabled = enabled) } }
            )

            SettingsSwitchRow(
                label = stringResource(R.string.settings_pointer_capture),
                checked = settings.pointerCaptureInDesktopMode,
                onCheckedChange = { enabled -> onUpdate { it.copy(pointerCaptureInDesktopMode = enabled) } }
            )

            SettingsSwitchRow(
                label = stringResource(R.string.settings_seccomp),
                checked = settings.seccompEnabled,
                onCheckedChange = { enabled -> onUpdate { it.copy(seccompEnabled = enabled) } }
            )

            SettingsSwitchRow(
                label = stringResource(R.string.settings_fullscreen_workspace),
                checked = settings.fullscreenWorkspace,
                onCheckedChange = { enabled -> onUpdate { it.copy(fullscreenWorkspace = enabled) } }
            )

            SettingsSwitchRow(
                label = stringResource(R.string.settings_auto_fastest_mirror),
                checked = settings.autoFastestMirror,
                onCheckedChange = { enabled -> onUpdate { it.copy(autoFastestMirror = enabled) } }
            )

            SettingsSwitchRow(
                label = stringResource(R.string.settings_clipboard),
                checked = settings.clipboardSync,
                onCheckedChange = { enabled -> onUpdate { it.copy(clipboardSync = enabled) } }
            )

            FlowOptionGroup(
                title = stringResource(R.string.settings_hidpi_profile),
                options = listOf(
                    HidpiProfile.AUTO to stringResource(R.string.label_auto),
                    HidpiProfile.PHONE to stringResource(R.string.label_phone),
                    HidpiProfile.TABLET to stringResource(R.string.label_tablet),
                    HidpiProfile.EXTERNAL_MONITOR to stringResource(R.string.label_monitor),
                    HidpiProfile.CUSTOM to "${settings.displayScalePercent}%"
                ),
                selected = settings.hidpiProfile,
                onSelect = { profile -> onUpdate { it.copy(hidpiProfile = profile) } }
            )

            FlowOptionGroup(
                title = stringResource(R.string.settings_font_profile),
                options = listOf(
                    FontProfile.COMPACT to stringResource(R.string.label_compact),
                    FontProfile.STANDARD to stringResource(R.string.label_standard),
                    FontProfile.COMFORTABLE to stringResource(R.string.label_comfort),
                    FontProfile.HIDPI_EXTERNAL to "HiDPI"
                ),
                selected = settings.fontProfile,
                onSelect = { font -> onUpdate { it.copy(fontProfile = font) } }
            )

            SettingsActionRow(
                label = stringResource(R.string.gpu_manager_title),
                value = settings.selectedGpuDriverId.removePrefix("builtin_").removePrefix("custom_").take(14),
                onClick = onOpenGpuDrivers
            )
            SettingsActionRow(
                label = stringResource(R.string.mirrors_title),
                value = stringResource(R.string.label_benchmark),
                onClick = onOpenMirrors
            )
            SettingsActionRow(
                label = stringResource(R.string.usb_title),
                value = "OTG / ADB",
                onClick = onOpenUsbDevices
            )

            FlowOptionGroup(
                title = stringResource(R.string.settings_kb_layout),
                options = KeyboardLayoutProfile.entries.map { it to it.shortLabel },
                selected = settings.keyboardLayout,
                onSelect = { kb -> onUpdate { it.copy(keyboardLayout = kb) } }
            )

            OptionGroup(
                title = stringResource(R.string.settings_power_profile),
                options = listOf(
                    PowerProfile.PERFORMANCE to stringResource(R.string.label_perf),
                    PowerProfile.BALANCED to stringResource(R.string.label_balanced),
                    PowerProfile.BATTERY_SAVER to stringResource(R.string.label_saver)
                ),
                selected = settings.powerProfile,
                onSelect = { p -> onUpdate { it.copy(powerProfile = p) } }
            )

            FlowOptionGroup(
                title = stringResource(R.string.settings_thermal_limit),
                options = listOf(38, 40, 42, 45, 48).map { it to "${it}°C" },
                selected = settings.thermalThresholdC,
                onSelect = { t -> onUpdate { it.copy(thermalThresholdC = t) } },
                trailingHint = if (thermalSnapshot.batteryTempC > 0f) {
                    "${String.format(Locale.US, "%.1f", thermalSnapshot.batteryTempC)}°C"
                } else {
                    null
                }
            )

            SettingsActionRow(
                label = stringResource(R.string.task_manager_title),
                value = "PID / Port",
                onClick = onOpenTaskManager
            )
            SettingsActionRow(
                label = stringResource(R.string.doctor_title),
                value = stringResource(R.string.label_check_fix),
                onClick = onOpenDoctor
            )
            SettingsActionRow(
                label = stringResource(R.string.phantom_title),
                value = "Shizuku",
                onClick = onOpenPhantomKiller
            )

            Text(
                text = stringResource(R.string.settings_developer),
                style = MaterialTheme.typography.labelSmall,
                color = palette.textTertiary,
                modifier = Modifier.padding(top = 4.dp, bottom = 8.dp)
            )
        }
    }
}

@Composable
private fun StorageStatRow(label: String, value: String) {
    val palette = LocalMonoPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = palette.textSecondary)
        Text(text = value, style = MaterialTheme.typography.bodySmall, color = palette.textPrimary)
    }
}

@Composable
private fun SettingsActionRow(
    label: String,
    value: String,
    onClick: () -> Unit
) {
    val palette = LocalMonoPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfaceElevated)
            .border(1.dp, palette.border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textPrimary
        )
        Text(
            text = "$value →",
            style = MaterialTheme.typography.labelMedium,
            color = palette.textSecondary
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalMonoPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfaceElevated)
            .border(1.dp, palette.border, RoundedCornerShape(16.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = palette.textPrimary,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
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
