package com.mekcraft.everydaykeeper.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mekcraft.everydaykeeper.ui.theme.KeeperColors

data class DonutSlice(
    val label: String,
    val value: Float,
    val color: Color,
)

@Composable
fun CategoryDonutChart(
    slices: List<DonutSlice>,
    centerValue: String,
    centerLabel: String,
    modifier: Modifier = Modifier,
    size: Dp = 152.dp,
    strokeWidth: Dp = 18.dp,
) {
    val total = slices.sumOf { it.value.toDouble() }.toFloat().coerceAtLeast(1f)
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(size)) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            val topLeft = Offset(inset, inset)

            if (slices.isEmpty() || slices.all { it.value <= 0f }) {
                drawArc(
                    color = KeeperColors.Border,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx),
                )
            } else {
                var startAngle = -90f
                val gap = if (slices.size > 1) 3.5f else 0f
                for (slice in slices) {
                    val sweep = (slice.value / total) * 360f
                    if (sweep > 0.5f) {
                        drawArc(
                            color = slice.color,
                            startAngle = startAngle + gap / 2f,
                            sweepAngle = (sweep - gap).coerceAtLeast(1f),
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                        )
                    }
                    startAngle += sweep
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerValue,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = KeeperColors.TextPrimary,
            )
            Text(
                text = centerLabel,
                style = MaterialTheme.typography.labelSmall,
                color = KeeperColors.TextMuted,
            )
        }
    }
}

@Composable
fun HourlyActivityBars(
    hourlyMs: LongArray,
    modifier: Modifier = Modifier,
    barColor: Color = KeeperColors.Emerald,
) {
    val maxMs = (hourlyMs.maxOrNull() ?: 0L).coerceAtLeast(1L)
    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(88.dp)
        ) {
            val count = 24
            val gapPx = 4.dp.toPx()
            val barW = ((size.width - gapPx * (count - 1)) / count).coerceAtLeast(2f)
            val baselineY = size.height
            drawLine(
                color = KeeperColors.Border,
                start = Offset(0f, baselineY - 1f),
                end = Offset(size.width, baselineY - 1f),
                strokeWidth = 1f,
            )
            for (h in 0 until count) {
                val ms = hourlyMs.getOrElse(h) { 0L }
                val ratio = (ms.toFloat() / maxMs.toFloat()).coerceIn(0f, 1f)
                val barH = if (ms > 0) (ratio * (size.height - 6.dp.toPx())).coerceAtLeast(4.dp.toPx()) else 2.dp.toPx()
                val x = h * (barW + gapPx)
                drawRoundRect(
                    color = if (ms > 0) barColor else KeeperColors.Border,
                    topLeft = Offset(x, baselineY - barH),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            listOf("00", "04", "08", "12", "16", "20", "23").forEach { lbl ->
                Text(lbl, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextMuted)
            }
        }
    }
}

@Composable
fun ProportionalBar(
    fraction: Float,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier.fillMaxWidth().height(5.dp)) {
        val r = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(color = KeeperColors.SurfaceElevated, cornerRadius = r)
        val fillW = (size.width * fraction.coerceIn(0.02f, 1f))
        drawRoundRect(color = color, size = Size(fillW, size.height), cornerRadius = r)
    }
}
