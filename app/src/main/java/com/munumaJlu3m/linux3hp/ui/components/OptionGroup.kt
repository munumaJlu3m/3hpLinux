package com.munumaJlu3m.linux3hp.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.munumaJlu3m.linux3hp.R
import com.munumaJlu3m.linux3hp.core.AppLanguage
import com.munumaJlu3m.linux3hp.core.DesktopEnv
import com.munumaJlu3m.linux3hp.core.GpuBackend
import com.munumaJlu3m.linux3hp.core.RuntimeBackend
import com.munumaJlu3m.linux3hp.core.StarterBrowser
import com.munumaJlu3m.linux3hp.core.TerminalOption
import com.munumaJlu3m.linux3hp.core.toJavaLocale
import com.munumaJlu3m.linux3hp.ui.theme.LocalMonoPalette
import java.text.DateFormat
import java.util.Date
import java.util.Locale

@Composable
fun <T> OptionGroup(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalMonoPalette.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (title.isNotEmpty()) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = palette.textSecondary
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(palette.surfaceElevated)
                .border(1.dp, palette.border, RoundedCornerShape(14.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for ((value, label) in options) {
                val active = value == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) palette.accentBg else palette.surfaceElevated)
                        .clickable { onSelect(value) }
                        .padding(vertical = 10.dp, horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (active) palette.accentFg else palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> FlowOptionGroup(
    title: String,
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    trailingHint: String? = null
) {
    val palette = LocalMonoPalette.current
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = palette.textSecondary
            )
            if (!trailingHint.isNullOrBlank()) {
                Text(
                    text = trailingHint,
                    style = MaterialTheme.typography.labelSmall,
                    color = palette.textTertiary
                )
            }
        }
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for ((value, label) in options) {
                val active = value == selected
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(100.dp))
                        .background(if (active) palette.accentBg else palette.surfaceElevated)
                        .border(
                            width = 1.dp,
                            color = if (active) palette.accentBg else palette.border,
                            shape = RoundedCornerShape(100.dp)
                        )
                        .clickable { onSelect(value) }
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (active) palette.accentFg else palette.textPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

fun desktopEnvRes(env: DesktopEnv): Int = when (env) {
    DesktopEnv.CLI -> R.string.de_cli
    DesktopEnv.XFCE -> R.string.de_xfce
    DesktopEnv.LXQT -> R.string.de_lxqt
    DesktopEnv.MATE -> R.string.de_mate
    DesktopEnv.LXDE -> R.string.de_lxde
    DesktopEnv.OPENBOX -> R.string.de_openbox
    DesktopEnv.I3 -> R.string.de_i3
    DesktopEnv.CRUOR_WM -> R.string.de_cruorwm
}

fun browserRes(browser: StarterBrowser): Int = when (browser) {
    StarterBrowser.NONE -> R.string.browser_none
    StarterBrowser.FIREFOX -> R.string.browser_firefox
    StarterBrowser.CHROMIUM -> R.string.browser_chromium
    StarterBrowser.FALKON -> R.string.browser_falkon
    StarterBrowser.MIDORI -> R.string.browser_midori
    StarterBrowser.EPIPHANY -> R.string.browser_epiphany
    StarterBrowser.QUTEBROWSER -> R.string.browser_qutebrowser
    StarterBrowser.BADWOLF -> R.string.browser_badwolf
    StarterBrowser.DILLO -> R.string.browser_dillo
    StarterBrowser.NETSURF -> R.string.browser_netsurf
    StarterBrowser.W3M -> R.string.browser_w3m
    StarterBrowser.LINKS -> R.string.browser_links
    StarterBrowser.LYNX -> R.string.browser_lynx
}

fun terminalDisplayName(terminal: TerminalOption): String = when (terminal) {
    TerminalOption.XFCE4_TERMINAL -> "xfce4-terminal"
    TerminalOption.ALACRITTY -> "Alacritty"
    TerminalOption.KITTY -> "Kitty"
    TerminalOption.FOOT -> "Foot"
    TerminalOption.WEZTERM -> "WezTerm"
    TerminalOption.KONSOLE -> "Konsole"
    TerminalOption.TILIX -> "Tilix"
    TerminalOption.TERMINATOR -> "Terminator"
    TerminalOption.MATE_TERMINAL -> "MATE Terminal"
    TerminalOption.SAKURA -> "Sakura"
    TerminalOption.RXVT_UNICODE -> "urxvt"
    TerminalOption.ST -> "st"
    TerminalOption.LXTERMINAL -> "LXTerminal"
    TerminalOption.XTERM -> "XTerm"
}

fun runtimeRes(backend: RuntimeBackend): Int = when (backend) {
    RuntimeBackend.PROOT -> R.string.runtime_proot
    RuntimeBackend.CHROOT -> R.string.runtime_chroot
    RuntimeBackend.QEMU -> R.string.runtime_qemu
}

fun gpuRes(backend: GpuBackend): Int = when (backend) {
    GpuBackend.LLVMPIPE -> R.string.gpu_software
    GpuBackend.ZINK_TURNIP -> R.string.gpu_turnip
    GpuBackend.VIRGL -> R.string.gpu_virgl
}

fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = bytes / 1024f
    val mb = kb / 1024f
    return when {
        mb >= 1024f -> String.format(Locale.US, "%.2f GB", mb / 1024f)
        mb >= 1f -> String.format(Locale.US, "%.0f MB", mb)
        kb >= 1f -> String.format(Locale.US, "%.0f KB", kb)
        else -> "$bytes B"
    }
}

fun formatUsageDuration(totalMillis: Long): String {
    val totalSeconds = (totalMillis / 1000L).coerceAtLeast(0L)
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return when {
        hours > 0L -> "${hours}h ${minutes}m"
        minutes > 0L -> "${minutes}m ${seconds}s"
        else -> "${seconds}s"
    }
}

fun formatTimestamp(millis: Long, language: AppLanguage, neverLabel: String): String {
    if (millis <= 0L) return neverLabel
    val fmt = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, language.toJavaLocale())
    return fmt.format(Date(millis))
}
