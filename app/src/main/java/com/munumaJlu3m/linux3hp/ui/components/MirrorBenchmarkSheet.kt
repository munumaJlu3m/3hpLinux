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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.munumaJlu3m.linux3hp.R
import com.munumaJlu3m.linux3hp.core.MirrorEndpoint
import com.munumaJlu3m.linux3hp.core.MirrorKind
import com.munumaJlu3m.linux3hp.ui.theme.LocalMonoPalette

@Composable
fun MirrorBenchmarkSheet(
    mirrors: List<MirrorEndpoint>,
    selectedLxcMirrorUrl: String,
    isBenchmarking: Boolean,
    onRunBenchmark: () -> Unit,
    onSelectLxcMirror: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalMonoPalette.current
    val maxSpeed = mirrors.filter { it.ok && it.speedKbps > 0 }.maxOfOrNull { it.speedKbps }?.coerceAtLeast(100L) ?: 1000L
    val activeTag = stringResource(R.string.label_active)

    AppSheet(
        onDismiss = onDismiss,
        title = stringResource(R.string.mirrors_title)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.label_mirror_auto_note),
                style = MaterialTheme.typography.bodySmall,
                color = palette.textSecondary
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(999.dp))
                    .background(palette.accentBg)
                    .clickable(enabled = !isBenchmarking) { onRunBenchmark() }
                    .padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                if (isBenchmarking) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = palette.accentFg
                        )
                        Text(
                            text = stringResource(R.string.mirrors_testing),
                            style = MaterialTheme.typography.labelLarge,
                            color = palette.accentFg
                        )
                    }
                } else {
                    Text(
                        text = stringResource(R.string.mirrors_run_test),
                        style = MaterialTheme.typography.labelLarge,
                        color = palette.accentFg
                    )
                }
            }

            mirrors.forEach { mirror ->
                val isLxc = mirror.kind == MirrorKind.LXC
                val isSelected = isLxc && selectedLxcMirrorUrl.trimEnd('/') == mirror.baseUrl.trimEnd('/')
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.surfaceElevated)
                        .border(
                            1.dp,
                            if (isSelected) palette.textPrimary else palette.border,
                            RoundedCornerShape(16.dp)
                        )
                        .clickable(enabled = isLxc) { onSelectLxcMirror(mirror.baseUrl) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mirror.name,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = palette.textPrimary
                            )
                            Text(
                                text = mirror.kind.name + if (isSelected) " · $activeTag" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary
                            )
                        }
                        Text(
                            text = when {
                                !mirror.tested -> "—"
                                mirror.ok && mirror.speedKbps >= 1024L ->
                                    String.format(java.util.Locale.US, "%.1f MB/s · %d ms", mirror.speedKbps / 1024f, mirror.latencyMs)
                                mirror.ok && mirror.speedKbps > 0L ->
                                    "${mirror.speedKbps} KB/s · ${mirror.latencyMs} ms"
                                mirror.ok && mirror.latencyMs > 0 -> "${mirror.latencyMs} ms"
                                else -> "ERR"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (mirror.ok) palette.textPrimary else palette.textSecondary
                        )
                    }
                    if (mirror.ok && mirror.speedKbps > 0) {
                        val ratio = (mirror.speedKbps.toFloat() / maxSpeed.toFloat()).coerceIn(0.05f, 1f)
                        LinearProgressIndicator(
                            progress = { ratio },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = palette.textPrimary,
                            trackColor = palette.border,
                            gapSize = 0.dp,
                            drawStopIndicator = {}
                        )
                    }
                }
            }
        }
    }
}
