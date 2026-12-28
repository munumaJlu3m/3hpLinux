package com.munumaJlu3m.linux3hp.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.munumaJlu3m.linux3hp.ui.theme.LocalMonoPalette

@Composable
fun SparklineCard(
    label: String,
    valueText: String,
    values: List<Float>,
    maxValue: Float,
    modifier: Modifier = Modifier
) {
    val palette = LocalMonoPalette.current
    val strokeColor = palette.textPrimary
    val fillColor = palette.textPrimary.copy(alpha = 0.12f)
    val safeMax = maxValue.coerceAtLeast(1f)

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(palette.surfaceElevated)
            .border(1.dp, palette.border, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = palette.textSecondary
            )
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.textPrimary
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
        ) {
            if (values.isEmpty()) return@Canvas
            val w = size.width
            val h = size.height
            val step = if (values.size <= 1) w else w / (values.size - 1).toFloat()
            val linePath = Path()
            val fillPath = Path()

            values.forEachIndexed { idx, raw ->
                val ratio = (raw / safeMax).coerceIn(0f, 1f)
                val x = idx * step
                val y = h - (ratio * (h - 4f)) - 2f
                if (idx == 0) {
                    linePath.moveTo(x, y)
                    fillPath.moveTo(x, h)
                    fillPath.lineTo(x, y)
                } else {
                    linePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
            }
            if (values.size == 1) {
                linePath.lineTo(w, h - 2f)
                fillPath.lineTo(w, h)
            } else {
                fillPath.lineTo((values.size - 1) * step, h)
            }
            fillPath.close()

            drawPath(fillPath, color = fillColor)
            drawPath(
                linePath,
                color = strokeColor,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}
