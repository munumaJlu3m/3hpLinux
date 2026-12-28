package com.munumaJlu3m.linux3hp.core

import android.content.res.Configuration
import java.util.Locale
import kotlin.math.roundToInt

object HidpiScaler {

    fun compute(
        configuration: Configuration,
        hidpiProfile: HidpiProfile,
        fontProfile: FontProfile,
        customScalePercent: Int,
        isExternalMonitor: Boolean = false
    ): HidpiSpec {
        val minWidthDp = minOf(configuration.screenWidthDp, configuration.screenHeightDp)
        val densityDpi = configuration.densityDpi.coerceAtLeast(120)

        val resolvedProfile = if (hidpiProfile == HidpiProfile.AUTO) {
            when {
                isExternalMonitor -> HidpiProfile.EXTERNAL_MONITOR
                minWidthDp >= 600 -> HidpiProfile.TABLET
                else -> HidpiProfile.PHONE
            }
        } else {
            hidpiProfile
        }

        val baseScale = when (resolvedProfile) {
            HidpiProfile.PHONE -> if (densityDpi >= 420) 1.5f else 1.25f
            HidpiProfile.TABLET -> if (densityDpi >= 320) 1.25f else 1.0f
            HidpiProfile.EXTERNAL_MONITOR -> 1.0f
            HidpiProfile.CUSTOM -> (customScalePercent.coerceIn(60, 200) / 100f)
            HidpiProfile.AUTO -> 1.0f
        }

        val scale = (baseScale * fontProfile.uiScale).coerceIn(0.75f, 2.5f)
        val dpi = (96f * scale).roundToInt().coerceIn(72, 288)
        val gdkScale = scale.roundToInt().coerceIn(1, 2)
        val gdkDpiScale = (scale / gdkScale).coerceIn(0.5f, 2.0f)
        val cursor = (24f * scale).roundToInt().coerceIn(16, 64)
        val fontSp = (fontProfile.terminalSp * (if (isExternalMonitor) 1.1f else 1.0f)).coerceIn(9f, 24f)

        val label = when (resolvedProfile) {
            HidpiProfile.PHONE -> "Phone ${dpi} DPI"
            HidpiProfile.TABLET -> "Tablet ${dpi} DPI"
            HidpiProfile.EXTERNAL_MONITOR -> "Monitor ${dpi} DPI"
            HidpiProfile.CUSTOM -> "Custom ${(scale * 100).roundToInt()}%"
            HidpiProfile.AUTO -> "Auto ${dpi} DPI"
        }

        return HidpiSpec(
            dpi = dpi,
            scaleFactor = scale,
            gdkScale = gdkScale,
            gdkDpiScale = gdkDpiScale,
            qtScale = scale,
            cursorSize = cursor,
            terminalFontSp = fontSp,
            profileLabel = label
        )
    }

    fun guestEnv(spec: HidpiSpec): List<String> = listOf(
        "THREEP_DPI=${spec.dpi}",
        "CRUOR_SCALE=${String.format(Locale.US, "%.2f", spec.scaleFactor)}",
        "WLR_SCALE=${String.format(Locale.US, "%.2f", spec.scaleFactor)}",
        "GDK_SCALE=${spec.gdkScale}",
        "GDK_DPI_SCALE=${String.format(Locale.US, "%.2f", spec.gdkDpiScale)}",
        "QT_SCALE_FACTOR=${String.format(Locale.US, "%.2f", spec.qtScale)}",
        "QT_AUTO_SCREEN_SCALE_FACTOR=0",
        "XCURSOR_SIZE=${spec.cursorSize}",
        "ELM_SCALE=${String.format(Locale.US, "%.2f", spec.scaleFactor)}"
    )
}
