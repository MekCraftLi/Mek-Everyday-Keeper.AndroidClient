package com.mekcraft.everydaykeeper.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

/**
 * Clean horizontal stacked bar (editorial alternative to cramped mini-donuts).
 */
@Composable
fun StackedCategoryBar(
    slices: List<DonutSlice>,
    modifier: Modifier = Modifier,
    height: Dp = 8.dp,
) {
    val total = slices.sumOf { it.value.toDouble() }.toFloat().coerceAtLeast(1f)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(height / 2)),
    ) {
        if (slices.isEmpty() || slices.all { it.value <= 0f }) {
            drawRect(color = KeeperColors.SurfaceElevated)
            return@Canvas
        }
        val gapPx = 2.dp.toPx()
        var x = 0f
        val valid = slices.filter { it.value > 0f }
        val totalGaps = gapPx * (valid.size - 1).coerceAtLeast(0)
        val usableW = (size.width - totalGaps).coerceAtLeast(1f)
        valid.forEachIndexed { idx, slice ->
            val segW = if (idx == valid.lastIndex) {
                (size.width - x).coerceAtLeast(0f)
            } else {
                ((slice.value / total) * usableW).coerceAtLeast(3.dp.toPx())
            }
            drawRect(
                color = slice.color,
                topLeft = Offset(x, 0f),
                size = Size(segW, size.height),
            )
            x += segW + gapPx
        }
    }
}

@Composable
fun CategoryDonutChart(
    slices: List<DonutSlice>,
    centerValue: String,
    centerLabel: String,
    modifier: Modifier = Modifier,
    size: Dp = 144.dp,
    strokeWidth: Dp = 14.dp,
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
                    color = KeeperColors.SurfaceElevated,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx),
                )
            } else {
                var startAngle = -90f
                val gap = if (slices.size > 1) 3f else 0f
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
                            style = Stroke(width = strokePx, cap = StrokeCap.Butt),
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
                fontWeight = FontWeight.SemiBold,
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
    barColor: Color = KeeperColors.Primary,
) {
    val maxMs = (hourlyMs.maxOrNull() ?: 0L).coerceAtLeast(1L)
    Column(modifier = modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(80.dp),
        ) {
            val count = 24
            val gapPx = 4.dp.toPx()
            val barW = ((size.width - gapPx * (count - 1)) / count).coerceAtLeast(2f)
            val baselineY = size.height
            drawLine(
                color = KeeperColors.Border,
                start = Offset(0f, baselineY - 0.5.dp.toPx()),
                end = Offset(size.width, baselineY - 0.5.dp.toPx()),
                strokeWidth = 1.dp.toPx(),
            )
            for (h in 0 until count) {
                val ms = hourlyMs.getOrElse(h) { 0L }
                val ratio = (ms.toFloat() / maxMs.toFloat()).coerceIn(0f, 1f)
                val barH = if (ms > 0) (ratio * (size.height - 6.dp.toPx())).coerceAtLeast(3.dp.toPx()) else 2.dp.toPx()
                val x = h * (barW + gapPx)
                drawRoundRect(
                    color = if (ms > 0) barColor else KeeperColors.SurfaceElevated,
                    topLeft = Offset(x, baselineY - barH),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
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
    Canvas(modifier = modifier.fillMaxWidth().height(4.dp)) {
        val r = CornerRadius(size.height / 2f, size.height / 2f)
        drawRoundRect(color = KeeperColors.SurfaceElevated, cornerRadius = r)
        val fillW = (size.width * fraction.coerceIn(0.02f, 1f))
        drawRoundRect(color = color, size = Size(fillW, size.height), cornerRadius = r)
    }
}

/**
 * Reusable quiet section label placed outside a flat paper sheet (Dieter Rams / iOS style).
 */
@Composable
fun SectionHeading(
    title: String,
    trailing: String? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = KeeperColors.TextSecondary,
        )
        if (!trailing.isNullOrBlank()) {
            Text(
                text = trailing,
                style = MaterialTheme.typography.labelSmall,
                color = KeeperColors.TextMuted,
            )
        }
    }
}

/**
 * Quiet flat paper surface without nested card borders or heavy shadows.
 */
@Composable
fun PaperSurface(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(KeeperColors.Surface),
    ) {
        content()
    }
}
