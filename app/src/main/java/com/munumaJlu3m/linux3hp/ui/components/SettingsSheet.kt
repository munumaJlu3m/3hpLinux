package com.munumaJlu3m.linux3hp.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.munumaJlu3m.linux3hp.R
import com.munumaJlu3m.linux3hp.core.AppLanguage
import com.munumaJlu3m.linux3hp.core.AppSettings
import com.munumaJlu3m.linux3hp.core.FontProfile
import com.munumaJlu3m.linux3hp.core.GpuBackend
import com.munumaJlu3m.linux3hp.core.HardwareKeyBinding
import com.munumaJlu3m.linux3hp.core.HidpiProfile
import com.munumaJlu3m.linux3hp.core.KeyboardLayoutProfile
import com.munumaJlu3m.linux3hp.core.PowerProfile
import com.munumaJlu3m.linux3hp.core.ThermalSnapshot
import com.munumaJlu3m.linux3hp.core.InputMode
import com.munumaJlu3m.linux3hp.core.RuntimeBackend
import com.munumaJlu3m.linux3hp.core.ThemeMode
import com.munumaJlu3m.linux3hp.ui.theme.LocalMonoPalette

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    settings: AppSettings,
    rootAvailable: Boolean,
    thermalSnapshot: ThermalSnapshot,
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
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val bindingOptions = listOf(
        HardwareKeyBinding.NONE to "Off",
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = palette.textPrimary
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(100.dp))
                        .background(palette.surfaceElevated)
                        .border(1.dp, palette.border, RoundedCornerShape(100.dp))
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = stringResource(
                            if (rootAvailable) R.string.root_detected else R.string.root_unavailable
                        ),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (rootAvailable) palette.statusRunning else palette.textSecondary
                    )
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
                label = stringResource(R.string.settings_clipboard),
                checked = settings.clipboardSync,
                onCheckedChange = { enabled -> onUpdate { it.copy(clipboardSync = enabled) } }
            )

            FlowOptionGroup(
                title = stringResource(R.string.settings_hidpi_profile),
                options = listOf(
                    HidpiProfile.AUTO to "Auto",
                    HidpiProfile.PHONE to "Phone",
                    HidpiProfile.TABLET to "Tablet",
                    HidpiProfile.EXTERNAL_MONITOR to "Monitor",
                    HidpiProfile.CUSTOM to "${settings.displayScalePercent}%"
                ),
                selected = settings.hidpiProfile,
                onSelect = { profile -> onUpdate { it.copy(hidpiProfile = profile) } }
            )

            FlowOptionGroup(
                title = stringResource(R.string.settings_font_profile),
                options = listOf(
                    FontProfile.COMPACT to "Compact",
                    FontProfile.STANDARD to "Standard",
                    FontProfile.COMFORTABLE to "Comfort",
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
                value = "Benchmark",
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
                    PowerProfile.PERFORMANCE to "Perf",
                    PowerProfile.BALANCED to "Balanced",
                    PowerProfile.BATTERY_SAVER to "Saver"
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
                    "${"%.1f".format(thermalSnapshot.batteryTempC)}°C"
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
                value = "Check / Fix",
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
                modifier = Modifier.padding(top = 4.dp)
            )
        }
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
            color = palette.textPrimary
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
