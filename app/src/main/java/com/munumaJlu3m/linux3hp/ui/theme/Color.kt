package com.munumaJlu3m.linux3hp.ui.theme

import androidx.compose.ui.graphics.Color

data class MonoPalette(
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val accentBg: Color,
    val accentFg: Color,
    val statusRunning: Color,
    val statusError: Color,
    val overlayScrim: Color
)

val DarkMonoPalette = MonoPalette(
    isDark = true,
    background = Color(0xFF000000),
    surface = Color(0xFF0B0B0D),
    surfaceElevated = Color(0xFF151519),
    border = Color(0xFF232328),
    textPrimary = Color(0xFFFFFFFF),
    textSecondary = Color(0xFF8E8E93),
    textTertiary = Color(0xFF525259),
    accentBg = Color(0xFFFFFFFF),
    accentFg = Color(0xFF000000),
    statusRunning = Color(0xFF30D158),
    statusError = Color(0xFFFF453A),
    overlayScrim = Color(0xCC000000)
)

val LightMonoPalette = MonoPalette(
    isDark = false,
    background = Color(0xFFFFFFFF),
    surface = Color(0xFFF5F5F7),
    surfaceElevated = Color(0xFFEAEAEF),
    border = Color(0xFFE0E0E6),
    textPrimary = Color(0xFF000000),
    textSecondary = Color(0xFF68686E),
    textTertiary = Color(0xFFA0A0A8),
    accentBg = Color(0xFF000000),
    accentFg = Color(0xFFFFFFFF),
    statusRunning = Color(0xFF248A3D),
    statusError = Color(0xFFD70015),
    overlayScrim = Color(0xCCFFFFFF)
)
