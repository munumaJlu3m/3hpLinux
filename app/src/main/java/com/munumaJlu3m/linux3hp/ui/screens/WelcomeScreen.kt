package com.munumaJlu3m.linux3hp.ui.screens

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.munumaJlu3m.linux3hp.R
import com.munumaJlu3m.linux3hp.ui.theme.LocalMonoPalette
import kotlinx.coroutines.launch

@Composable
fun WelcomeScreen(onFinish: () -> Unit) {
    val palette = LocalMonoPalette.current
    val pagerState = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()

    val titles = listOf(
        stringResource(R.string.welcome_title_1),
        stringResource(R.string.welcome_title_2),
        stringResource(R.string.welcome_title_3)
    )
    val bodies = listOf(
        stringResource(R.string.welcome_body_1),
        stringResource(R.string.welcome_body_2),
        stringResource(R.string.welcome_body_3)
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.background)
            .systemBarsPadding()
            .padding(horizontal = 28.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(36.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (pagerState.currentPage < 2) {
                Text(
                    text = stringResource(R.string.action_skip),
                    style = MaterialTheme.typography.labelMedium,
                    color = palette.textSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(100.dp))
                        .clickable { onFinish() }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { page ->
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                WelcomeGraphic(page = page)
                Spacer(modifier = Modifier.height(44.dp))
                Text(
                    text = titles[page],
                    style = MaterialTheme.typography.headlineLarge,
                    color = palette.textPrimary,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = bodies[page],
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 296.dp)
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            repeat(3) { index ->
                val active = pagerState.currentPage == index
                val width by animateDpAsState(if (active) 24.dp else 6.dp, label = "dot")
                Box(
                    modifier = Modifier
                        .height(6.dp)
                        .width(width)
                        .clip(RoundedCornerShape(100.dp))
                        .background(if (active) palette.textPrimary else palette.border)
                )
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .clip(RoundedCornerShape(100.dp))
                .background(palette.accentBg)
                .clickable {
                    if (pagerState.currentPage < 2) {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    } else {
                        onFinish()
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = stringResource(
                    if (pagerState.currentPage < 2) R.string.action_next else R.string.action_start
                ),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = palette.accentFg
            )
        }
    }
}

@Composable
private fun WelcomeGraphic(page: Int) {
    val palette = LocalMonoPalette.current
    Box(
        modifier = Modifier
            .size(184.dp)
            .clip(RoundedCornerShape(44.dp))
            .background(palette.surface)
            .border(1.dp, palette.border, RoundedCornerShape(44.dp)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(116.dp)) {
            val w = size.width
            val h = size.height
            val strokeThin = Stroke(width = w * 0.03f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            val strokeBold = Stroke(width = w * 0.055f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            when (page) {
                0 -> {
                    drawRoundRect(
                        color = palette.border,
                        topLeft = Offset(w * 0.08f, h * 0.08f),
                        size = Size(w * 0.84f, h * 0.84f),
                        cornerRadius = CornerRadius(w * 0.22f, w * 0.22f),
                        style = strokeThin
                    )
                    drawRoundRect(
                        color = palette.textPrimary,
                        topLeft = Offset(w * 0.22f, h * 0.22f),
                        size = Size(w * 0.56f, h * 0.56f),
                        cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                        style = strokeBold
                    )
                    val prompt = Path().apply {
                        moveTo(w * 0.38f, h * 0.42f)
                        lineTo(w * 0.48f, h * 0.50f)
                        lineTo(w * 0.38f, h * 0.58f)
                        moveTo(w * 0.54f, h * 0.58f)
                        lineTo(w * 0.64f, h * 0.58f)
                    }
                    drawPath(prompt, color = palette.textPrimary, style = strokeBold)
                }
                1 -> {
                    drawRoundRect(
                        color = palette.textPrimary,
                        topLeft = Offset(w * 0.06f, h * 0.16f),
                        size = Size(w * 0.88f, h * 0.62f),
                        cornerRadius = CornerRadius(w * 0.14f, w * 0.14f),
                        style = strokeBold
                    )
                    drawLine(
                        color = palette.border,
                        start = Offset(w * 0.18f, h * 0.34f),
                        end = Offset(w * 0.82f, h * 0.34f),
                        strokeWidth = w * 0.03f
                    )
                    val cursor = Path().apply {
                        moveTo(w * 0.46f, h * 0.44f)
                        lineTo(w * 0.46f, h * 0.68f)
                        lineTo(w * 0.54f, h * 0.61f)
                        lineTo(w * 0.64f, h * 0.64f)
                        close()
                    }
                    drawPath(cursor, color = palette.textPrimary)
                    drawLine(
                        color = palette.textSecondary,
                        start = Offset(w * 0.34f, h * 0.88f),
                        end = Offset(w * 0.66f, h * 0.88f),
                        strokeWidth = w * 0.045f,
                        cap = StrokeCap.Round
                    )
                }
                else -> {
                    drawCircle(
                        color = palette.border,
                        radius = w * 0.44f,
                        center = Offset(w * 0.5f, h * 0.5f),
                        style = strokeThin
                    )
                    val peaks = Path().apply {
                        moveTo(w * 0.22f, h * 0.68f)
                        lineTo(w * 0.44f, h * 0.30f)
                        lineTo(w * 0.58f, h * 0.56f)
                        lineTo(w * 0.68f, h * 0.42f)
                        lineTo(w * 0.80f, h * 0.68f)
                    }
                    drawPath(peaks, color = palette.textPrimary, style = strokeBold)
                }
            }
        }
    }
}
