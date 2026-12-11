package com.mekcraft.everydaykeeper.ui.screens

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mekcraft.everydaykeeper.core.category.AppCategory
import com.mekcraft.everydaykeeper.core.model.NetworkDiagnosticResult
import com.mekcraft.everydaykeeper.ui.components.DonutSlice
import com.mekcraft.everydaykeeper.ui.components.HourlyActivityBars
import com.mekcraft.everydaykeeper.ui.components.PaperSurface
import com.mekcraft.everydaykeeper.ui.components.ProportionalBar
import com.mekcraft.everydaykeeper.ui.components.SectionHeading
import com.mekcraft.everydaykeeper.ui.components.StackedCategoryBar
import com.mekcraft.everydaykeeper.ui.theme.KeeperColors
import com.mekcraft.everydaykeeper.worker.DaemonRuntimeStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class TodayAppStat(
    val packageName: String,
    val label: String,
    val category: AppCategory,
    val durationMs: Long,
    val iconDataUrl: String? = null,
)

data class TodayCategoryStat(
    val category: AppCategory,
    val durationMs: Long,
    val sharePct: Float,
)

data class TodayTimelineBlock(
    val startAt: Long,
    val endAt: Long,
    val durationMs: Long,
    val packageName: String,
    val label: String,
    val category: AppCategory,
    val isIdle: Boolean,
    val iconDataUrl: String? = null,
)

data class TodayUiModel(
    val dayStartMs: Long = 0L,
    val nowMs: Long = System.currentTimeMillis(),
    val totalActiveMs: Long = 0L,
    val pickupsCount: Int = 0,
    val appCount: Int = 0,
    val batteryPct: Int? = null,
    val batteryCharging: Boolean = false,
    val hourlyMs: LongArray = LongArray(24),
    val categories: List<TodayCategoryStat> = emptyList(),
    val topApps: List<TodayAppStat> = emptyList(),
    val timelineBlocks: List<TodayTimelineBlock> = emptyList(),
)

@Composable
fun TodayScreen(
    model: TodayUiModel,
    daemonStatus: DaemonRuntimeStatus,
    netDiag: NetworkDiagnosticResult?,
    onRefresh: () -> Unit,
    onJumpNetwork: () -> Unit,
) {
    val dateLabel = remember(model.nowMs) {
        SimpleDateFormat("M月d日 EEEE", Locale.CHINA).format(Date(model.nowMs))
    }
    val tsMode = netDiag?.tailscale?.mode
    val linkLabel = when (tsMode) {
        "direct" -> "直连"
        "relay" -> "中转 ${netDiag.tailscale.relay.uppercase()}"
        else -> "待测链路"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Editorial Header (zero floating pill soup)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "今日",
                    style = MaterialTheme.typography.headlineSmall,
                    color = KeeperColors.TextPrimary,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.clickable(onClick = onJumpNetwork),
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(if (daemonStatus.running) KeeperColors.Primary else KeeperColors.TextMuted),
                    )
                    Text(
                        text = "$dateLabel · ${if (daemonStatus.running) "60s 采集中" else "采集已暂停"} · $linkLabel",
                        style = MaterialTheme.typography.labelMedium,
                        color = KeeperColors.TextSecondary,
                    )
                }
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新", tint = KeeperColors.TextSecondary)
            }
        }

        // Hero Screen Time Sheet (typographic focus + stacked bar)
        PaperSurface {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "亮屏使用时长",
                        style = MaterialTheme.typography.labelMedium,
                        color = KeeperColors.TextMuted,
                    )
                    Text(
                        text = formatDurationCompact(model.totalActiveMs),
                        fontSize = 38.sp,
                        lineHeight = 44.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = (-1.0).sp,
                        color = KeeperColors.TextPrimary,
                        style = MaterialTheme.typography.headlineSmall.copy(fontFeatureSettings = "tnum"),
                    )
                }

                if (model.categories.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        StackedCategoryBar(
                            slices = model.categories.map {
                                DonutSlice(it.category.label, it.durationMs.toFloat(), Color(it.category.colorHex))
                            },
                            height = 8.dp,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            model.categories.take(3).forEach { cat ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(Color(cat.category.colorHex)),
                                    )
                                    Column {
                                        Text(
                                            text = cat.category.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = KeeperColors.TextMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = "${formatDurationCompact(cat.durationMs)} · ${cat.sharePct.toInt()}%",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = KeeperColors.TextPrimary,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.Border)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    EditorialMetricCell("亮屏唤醒", "${model.pickupsCount} 次")
                    EditorialMetricCell("使用应用", "${model.appCount} 个")
                    EditorialMetricCell(
                        label = if (model.batteryCharging) "电量（充电中）" else "当前电量",
                        value = model.batteryPct?.let { "$it%" } ?: "--",
                    )
                }
            }
        }

        // Interactive Timeline Section
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            DailyTimelineSection(
                blocks = model.timelineBlocks,
                dayStartMs = model.dayStartMs,
                nowMs = model.nowMs,
            )
        }

        // 24-Hour Rhythm
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeading(title = "24 小时活跃节律", trailing = "按小时聚合")
            PaperSurface {
                Box(modifier = Modifier.padding(18.dp)) {
                    HourlyActivityBars(hourlyMs = model.hourlyMs, barColor = KeeperColors.Primary)
                }
            }
        }

        // Top Apps Hairline Directory
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeading(
                title = "常用应用",
                trailing = if (model.topApps.isNotEmpty()) "前 ${minOf(model.topApps.size, 10)} 项" else null,
            )
            PaperSurface {
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)) {
                    if (model.topApps.isEmpty()) {
                        Text(
                            text = "今日暂无本地使用记录，请确认已开启「使用情况访问」权限。",
                            style = MaterialTheme.typography.bodySmall,
                            color = KeeperColors.TextMuted,
                            modifier = Modifier.padding(vertical = 8.dp),
                        )
                    } else {
                        val maxDur = model.topApps.first().durationMs.coerceAtLeast(1L)
                        model.topApps.take(10).forEachIndexed { idx, app ->
                            if (idx > 0) HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                            AppStatRow(app = app, fraction = app.durationMs.toFloat() / maxDur.toFloat())
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorialMetricCell(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextMuted)
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = KeeperColors.TextPrimary)
    }
}

@Composable
private fun DailyTimelineSection(
    blocks: List<TodayTimelineBlock>,
    dayStartMs: Long,
    nowMs: Long,
) {
    var zoomFit by remember { mutableStateOf(true) }
    var scrubRatio by remember { mutableStateOf<Float?>(null) }

    val activeBlocks = remember(blocks) { blocks.filter { !it.isIdle && it.endAt > it.startAt } }
    val dayEndMs = if (dayStartMs > 0L) dayStartMs + 86_400_000L else nowMs

    val (viewStart, viewEnd) = remember(activeBlocks, zoomFit, dayStartMs, dayEndMs, nowMs) {
        if (!zoomFit || activeBlocks.isEmpty()) {
            val s = if (dayStartMs > 0L) dayStartMs else nowMs - 86_400_000L
            s to maxOf(s + 60_000L, dayEndMs)
        } else {
            val minT = activeBlocks.minOf { it.startAt }
            val maxT = activeBlocks.maxOf { it.endAt }
            val pad = maxOf(10 * 60_000L, ((maxT - minT) * 0.06).toLong())
            maxOf(dayStartMs, minT - pad) to minOf(dayEndMs, maxT + pad)
        }
    }
    val spanMs = (viewEnd - viewStart).coerceAtLeast(60_000L)

    val selectedTs = scrubRatio?.let { viewStart + (it * spanMs).toLong() }
    val selectedBlock = remember(selectedTs, activeBlocks) {
        if (selectedTs == null) activeBlocks.lastOrNull()
        else activeBlocks.firstOrNull { selectedTs in it.startAt..it.endAt }
            ?: activeBlocks.minByOrNull { kotlin.math.abs(((it.startAt + it.endAt) / 2L) - selectedTs) }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "活动时间轴",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = KeeperColors.TextSecondary,
        )
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(KeeperColors.SurfaceElevated)
                .padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            TimelineToggleChip("聚焦活跃", zoomFit) { zoomFit = true }
            TimelineToggleChip("全天 24h", !zoomFit) { zoomFit = false }
        }
    }

    PaperSurface {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (activeBlocks.isEmpty()) {
                Text(
                    "暂无可视化时间轴片段，请确保已授予使用情况访问权限。",
                    style = MaterialTheme.typography.bodySmall,
                    color = KeeperColors.TextMuted,
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(KeeperColors.Canvas)
                            .padding(horizontal = 10.dp, vertical = 10.dp)
                            .pointerInput(viewStart, spanMs) {
                                detectTapGestures { offset ->
                                    scrubRatio = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                }
                            }
                            .pointerInput(viewStart, spanMs) {
                                detectHorizontalDragGestures { change, _ ->
                                    change.consume()
                                    scrubRatio = (change.position.x / size.width.toFloat()).coerceIn(0f, 1f)
                                }
                            },
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(42.dp),
                        ) {
                            val w = size.width
                            val appLaneTop = 4.dp.toPx()
                            val appLaneH = 20.dp.toPx()
                            val stateLaneTop = 30.dp.toPx()
                            val stateLaneH = 6.dp.toPx()

                            drawRoundRect(
                                color = KeeperColors.SurfaceElevated,
                                topLeft = Offset(0f, appLaneTop),
                                size = Size(w, appLaneH),
                                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                            )
                            drawRoundRect(
                                color = KeeperColors.SurfaceElevated,
                                topLeft = Offset(0f, stateLaneTop),
                                size = Size(w, stateLaneH),
                                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                            )

                            for (blk in activeBlocks) {
                                val cs = maxOf(viewStart, blk.startAt)
                                val ce = minOf(viewEnd, blk.endAt)
                                if (ce <= cs) continue
                                val x = ((cs - viewStart).toFloat() / spanMs.toFloat()) * w
                                val bw = maxOf(2.5.dp.toPx(), ((ce - cs).toFloat() / spanMs.toFloat()) * w)
                                val col = Color(blk.category.colorHex)
                                val isSelected = selectedBlock === blk
                                drawRoundRect(
                                    color = col,
                                    topLeft = Offset(x, appLaneTop + 2.dp.toPx()),
                                    size = Size(bw, appLaneH - 4.dp.toPx()),
                                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                                )
                                if (isSelected) {
                                    drawRoundRect(
                                        color = KeeperColors.TextPrimary,
                                        topLeft = Offset(x, appLaneTop + 1.dp.toPx()),
                                        size = Size(bw, appLaneH - 2.dp.toPx()),
                                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                                        style = Stroke(width = 1.5.dp.toPx()),
                                    )
                                }
                                drawRoundRect(
                                    color = KeeperColors.Primary.copy(alpha = 0.75f),
                                    topLeft = Offset(x, stateLaneTop),
                                    size = Size(bw, stateLaneH),
                                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                                )
                            }

                            scrubRatio?.let { r ->
                                val cx = (r * w).coerceIn(0f, w)
                                drawLine(
                                    color = KeeperColors.Amber,
                                    start = Offset(cx, 0f),
                                    end = Offset(cx, size.height),
                                    strokeWidth = 1.75.dp.toPx(),
                                )
                                drawCircle(
                                    color = KeeperColors.Amber,
                                    radius = 3.5.dp.toPx(),
                                    center = Offset(cx, 2.dp.toPx()),
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        for (i in 0..4) {
                            val t = viewStart + (spanMs * i) / 4L
                            Text(
                                text = formatShortClock(t),
                                style = MaterialTheme.typography.labelSmall,
                                color = KeeperColors.TextMuted,
                            )
                        }
                    }
                }

                // Selected Moment Strip (flat subtle fill, no border)
                selectedBlock?.let { blk ->
                    val bmp = remember(blk.iconDataUrl) { decodeDataUrlIcon(blk.iconDataUrl) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(KeeperColors.Canvas)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (bmp != null) {
                            Image(
                                bitmap = bmp,
                                contentDescription = blk.label,
                                modifier = Modifier.size(26.dp).clip(RoundedCornerShape(6.dp)),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(Color(blk.category.colorHex).copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(blk.label.take(1).uppercase(), color = Color(blk.category.colorHex), fontWeight = FontWeight.Bold)
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = blk.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${formatShortClock(blk.startAt)}–${formatShortClock(blk.endAt)} · ${blk.category.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = KeeperColors.TextMuted,
                            )
                        }
                        Text(
                            text = formatDurationCompact(blk.durationMs),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = KeeperColors.TextPrimary,
                        )
                    }
                }

                val feedItems = remember(activeBlocks) {
                    activeBlocks.filter { it.durationMs >= 20_000L }.asReversed().take(5)
                }
                if (feedItems.isNotEmpty()) {
                    HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                    Column {
                        feedItems.forEachIndexed { idx, blk ->
                            TimelineFeedRow(
                                block = blk,
                                isLast = idx == feedItems.lastIndex,
                                onClick = {
                                    val mid = (blk.startAt + blk.endAt) / 2L
                                    scrubRatio = ((mid - viewStart).toFloat() / spanMs.toFloat()).coerceIn(0f, 1f)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineToggleChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) KeeperColors.Surface else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) KeeperColors.TextPrimary else KeeperColors.TextMuted,
        )
    }
}

@Composable
private fun TimelineFeedRow(
    block: TodayTimelineBlock,
    isLast: Boolean,
    onClick: () -> Unit,
) {
    val dotColor = Color(block.category.colorHex)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .clickable(onClick = onClick)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = formatShortClock(block.startAt),
            style = MaterialTheme.typography.labelSmall,
            color = KeeperColors.TextMuted,
            modifier = Modifier.width(42.dp),
        )
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .width(18.dp)
                .fillMaxHeight(),
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 8.dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .weight(1f)
                        .background(KeeperColors.Border),
                )
            }
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(start = 6.dp, top = 4.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = block.label,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = KeeperColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = block.category.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = KeeperColors.TextMuted,
                )
            }
            Text(
                text = formatDurationCompact(block.durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = KeeperColors.TextSecondary,
            )
        }
    }
}

private fun formatShortClock(ms: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))

@Composable
private fun AppStatRow(app: TodayAppStat, fraction: Float) {
    val bmp: ImageBitmap? = remember(app.iconDataUrl) {
        decodeDataUrlIcon(app.iconDataUrl)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = app.label,
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(7.dp)),
            )
        } else {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(Color(app.category.colorHex).copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = app.label.take(1).uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = Color(app.category.colorHex),
                )
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = app.label,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = formatDurationCompact(app.durationMs),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = KeeperColors.TextPrimary,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ProportionalBar(
                    fraction = fraction,
                    color = Color(app.category.colorHex),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = app.category.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = KeeperColors.TextMuted,
                )
            }
        }
    }
}

private fun decodeDataUrlIcon(dataUrl: String?): ImageBitmap? {
    if (dataUrl.isNullOrBlank()) return null
    val comma = dataUrl.indexOf(',')
    val b64 = if (comma >= 0) dataUrl.substring(comma + 1) else dataUrl
    return runCatching {
        val bytes = Base64.decode(b64, Base64.DEFAULT)
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
    }.getOrNull()
}

fun formatDurationCompact(ms: Long): String {
    val totalMin = (ms / 60_000L).coerceAtLeast(0L)
    val h = totalMin / 60L
    val m = totalMin % 60L
    return when {
        h > 0L -> "${h}h ${m}m"
        totalMin > 0L -> "${m}m"
        ms > 0L -> "${ms / 1000L}s"
        else -> "0m"
    }
}
