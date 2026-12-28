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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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

@OptIn(ExperimentalMaterial3Api::class)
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
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val maxLatency = mirrors.filter { it.ok && it.latencyMs > 0 }.maxOfOrNull { it.latencyMs }?.coerceAtLeast(100L) ?: 1000L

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
                .padding(horizontal = 24.dp, vertical = 22.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.mirrors_title),
                style = MaterialTheme.typography.titleLarge,
                color = palette.textPrimary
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
                                text = mirror.kind.name + if (isSelected) " · Active" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = palette.textSecondary
                            )
                        }
                        Text(
                            text = when {
                                !mirror.tested -> "—"
                                mirror.latencyMs > 0 && mirror.ok -> "${mirror.latencyMs} ms"
                                else -> "ERR"
                            },
                            style = MaterialTheme.typography.labelLarge,
                            color = if (mirror.ok) palette.textPrimary else palette.textSecondary
                        )
                    }
                    if (mirror.ok && mirror.latencyMs > 0) {
                        val ratio = (mirror.latencyMs.toFloat() / maxLatency.toFloat()).coerceIn(0.05f, 1f)
                        LinearProgressIndicator(
                            progress = { ratio },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = palette.textPrimary,
                            trackColor = palette.border
                        )
                    }
                }
            }
        }
    }
}
