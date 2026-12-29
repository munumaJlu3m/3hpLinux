package com.munumaJlu3m.linux3hp.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.munumaJlu3m.linux3hp.core.DistroFamily
import com.munumaJlu3m.linux3hp.ui.theme.LocalMonoPalette
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun DistroGlyph(
    distroId: String,
    family: DistroFamily,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp
) {
    val palette = LocalMonoPalette.current
    val ink = palette.textPrimary
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.surfaceElevated)
            .border(1.dp, palette.border, RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size * 0.54f)) {
            val w = this.size.width
            val h = this.size.height
            val strokeWidth = w * 0.095f
            val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
            when {
                distroId.startsWith("alpine") -> {
                    val path = Path().apply {
                        moveTo(w * 0.12f, h * 0.78f)
                        lineTo(w * 0.42f, h * 0.24f)
                        lineTo(w * 0.62f, h * 0.60f)
                        lineTo(w * 0.74f, h * 0.42f)
                        lineTo(w * 0.90f, h * 0.78f)
                    }
                    drawPath(path, color = ink, style = stroke)
                }
                distroId.startsWith("ubuntu") -> {
                    val cx = w * 0.5f
                    val cy = h * 0.5f
                    val r = w * 0.30f
                    drawCircle(color = ink, radius = r, center = Offset(cx, cy), style = stroke)
                    val angles = listOf(-90.0, 30.0, 150.0)
                    for (deg in angles) {
                        val rad = deg * PI / 180.0
                        val nx = cx + (r * 1.18f * cos(rad)).toFloat()
                        val ny = cy + (r * 1.18f * sin(rad)).toFloat()
                        drawCircle(color = palette.surfaceElevated, radius = w * 0.13f, center = Offset(nx, ny))
                        drawCircle(color = ink, radius = w * 0.08f, center = Offset(nx, ny))
                    }
                }
                distroId.startsWith("debian") || distroId.startsWith("devuan") -> {
                    val path = Path().apply {
                        moveTo(w * 0.54f, h * 0.52f)
                        cubicTo(w * 0.66f, h * 0.48f, w * 0.64f, h * 0.32f, w * 0.48f, h * 0.32f)
                        cubicTo(w * 0.26f, h * 0.32f, w * 0.22f, h * 0.60f, w * 0.40f, h * 0.74f)
                        cubicTo(w * 0.62f, h * 0.88f, w * 0.88f, h * 0.68f, w * 0.82f, h * 0.38f)
                        cubicTo(w * 0.76f, h * 0.16f, w * 0.46f, h * 0.12f, w * 0.30f, h * 0.22f)
                    }
                    drawPath(path, color = ink, style = stroke)
                }
                distroId == "kali" -> {
                    val path = Path().apply {
                        moveTo(w * 0.16f, h * 0.28f)
                        lineTo(w * 0.82f, h * 0.28f)
                        lineTo(w * 0.48f, h * 0.54f)
                        lineTo(w * 0.86f, h * 0.76f)
                        lineTo(w * 0.26f, h * 0.76f)
                    }
                    drawPath(path, color = ink, style = stroke)
                    drawArc(
                        color = ink,
                        startAngle = 210f,
                        sweepAngle = 140f,
                        useCenter = false,
                        topLeft = Offset(w * 0.12f, h * 0.44f),
                        size = Size(w * 0.34f, h * 0.34f),
                        style = stroke
                    )
                }
                distroId == "archlinux" || distroId == "cachyos" -> {
                    val path = Path().apply {
                        moveTo(w * 0.50f, h * 0.12f)
                        lineTo(w * 0.86f, h * 0.86f)
                        lineTo(w * 0.64f, h * 0.76f)
                        lineTo(w * 0.50f, h * 0.54f)
                        lineTo(w * 0.36f, h * 0.76f)
                        lineTo(w * 0.14f, h * 0.86f)
                        close()
                    }
                    drawPath(path, color = ink, style = stroke)
                }
                distroId.startsWith("fedora") -> {
                    drawCircle(color = ink, radius = w * 0.36f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                    val path = Path().apply {
                        moveTo(w * 0.42f, h * 0.70f)
                        lineTo(w * 0.42f, h * 0.40f)
                        lineTo(w * 0.62f, h * 0.40f)
                        moveTo(w * 0.34f, h * 0.54f)
                        lineTo(w * 0.58f, h * 0.54f)
                    }
                    drawPath(path, color = ink, style = stroke)
                }
                distroId.startsWith("freebsd") -> {
                    drawCircle(color = ink, radius = w * 0.31f, center = Offset(w * 0.5f, h * 0.56f), style = stroke)
                    val horns = Path().apply {
                        moveTo(w * 0.30f, h * 0.34f)
                        lineTo(w * 0.16f, h * 0.16f)
                        moveTo(w * 0.70f, h * 0.34f)
                        lineTo(w * 0.84f, h * 0.16f)
                    }
                    drawPath(horns, color = ink, style = stroke)
                }
                distroId.startsWith("netbsd") -> {
                    val flag = Path().apply {
                        moveTo(w * 0.24f, h * 0.84f)
                        lineTo(w * 0.24f, h * 0.18f)
                        lineTo(w * 0.84f, h * 0.34f)
                        lineTo(w * 0.24f, h * 0.54f)
                    }
                    drawPath(flag, color = ink, style = stroke)
                }
                family == DistroFamily.DNF || family == DistroFamily.ALT_APT -> {
                    val shield = Path().apply {
                        moveTo(w * 0.50f, h * 0.14f)
                        lineTo(w * 0.84f, h * 0.28f)
                        lineTo(w * 0.76f, h * 0.70f)
                        lineTo(w * 0.50f, h * 0.88f)
                        lineTo(w * 0.24f, h * 0.70f)
                        lineTo(w * 0.16f, h * 0.28f)
                        close()
                    }
                    drawPath(shield, color = ink, style = stroke)
                }
                family == DistroFamily.ZYPPER -> {
                    drawCircle(color = ink, radius = w * 0.34f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                    drawCircle(color = ink, radius = w * 0.12f, center = Offset(w * 0.5f, h * 0.5f))
                }
                distroId.startsWith("mint") -> {
                    drawCircle(color = ink, radius = w * 0.36f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                    val leaf = Path().apply {
                        moveTo(w * 0.34f, h * 0.62f)
                        lineTo(w * 0.34f, h * 0.38f)
                        lineTo(w * 0.50f, h * 0.54f)
                        lineTo(w * 0.66f, h * 0.38f)
                        lineTo(w * 0.66f, h * 0.62f)
                    }
                    drawPath(leaf, color = ink, style = stroke)
                }
                distroId.startsWith("void") -> {
                    drawCircle(color = ink, radius = w * 0.36f, center = Offset(w * 0.5f, h * 0.5f), style = stroke)
                    drawLine(
                        color = ink,
                        start = Offset(w * 0.24f, h * 0.76f),
                        end = Offset(w * 0.76f, h * 0.24f),
                        strokeWidth = strokeWidth,
                        cap = StrokeCap.Round
                    )
                }
                distroId.startsWith("gentoo") -> {
                    val g = Path().apply {
                        moveTo(w * 0.20f, h * 0.50f)
                        lineTo(w * 0.50f, h * 0.18f)
                        lineTo(w * 0.84f, h * 0.50f)
                        lineTo(w * 0.44f, h * 0.82f)
                        close()
                    }
                    drawPath(g, color = ink, style = stroke)
                    drawCircle(color = ink, radius = w * 0.08f, center = Offset(w * 0.52f, h * 0.46f))
                }
                distroId.startsWith("busybox") || distroId.startsWith("openwrt") -> {
                    val box = Path().apply {
                        moveTo(w * 0.22f, h * 0.24f)
                        lineTo(w * 0.78f, h * 0.24f)
                        lineTo(w * 0.78f, h * 0.76f)
                        lineTo(w * 0.22f, h * 0.76f)
                        close()
                    }
                    drawPath(box, color = ink, style = stroke)
                    drawLine(ink, Offset(w * 0.36f, h * 0.44f), Offset(w * 0.52f, h * 0.54f), strokeWidth, StrokeCap.Round)
                    drawLine(ink, Offset(w * 0.36f, h * 0.64f), Offset(w * 0.52f, h * 0.54f), strokeWidth, StrokeCap.Round)
                }
                else -> {
                    val diamond = Path().apply {
                        moveTo(w * 0.50f, h * 0.14f)
                        lineTo(w * 0.86f, h * 0.50f)
                        lineTo(w * 0.50f, h * 0.86f)
                        lineTo(w * 0.14f, h * 0.50f)
                        close()
                    }
                    drawPath(diamond, color = ink, style = stroke)
                }
            }
        }
    }
}

@Composable
fun InfoGlyphButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp
) {
    val palette = LocalMonoPalette.current
    val ink = palette.textPrimary
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(palette.surfaceElevated)
            .border(1.dp, palette.border, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size * 0.50f)) {
            val w = this.size.width
            val h = this.size.height
            val stroke = Stroke(width = w * 0.11f, cap = StrokeCap.Round)
            drawCircle(
                color = ink,
                radius = w * 0.44f,
                center = Offset(w * 0.5f, h * 0.5f),
                style = stroke
            )
            drawCircle(
                color = ink,
                radius = w * 0.08f,
                center = Offset(w * 0.5f, h * 0.31f)
            )
            drawLine(
                color = ink,
                start = Offset(w * 0.5f, h * 0.46f),
                end = Offset(w * 0.5f, h * 0.72f),
                strokeWidth = w * 0.12f,
                cap = StrokeCap.Round
            )
        }
    }
}
