package com.mekcraft.everydaykeeper.ui.screens

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.TouchApp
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mekcraft.everydaykeeper.core.category.AppCategory
import com.mekcraft.everydaykeeper.core.model.NetworkDiagnosticResult
import com.mekcraft.everydaykeeper.ui.components.CategoryDonutChart
import com.mekcraft.everydaykeeper.ui.components.DonutSlice
import com.mekcraft.everydaykeeper.ui.components.HourlyActivityBars
import com.mekcraft.everydaykeeper.ui.components.ProportionalBar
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
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Compact Editorial Header + Live Status Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column {
                Text(
                    text = "今日洞察",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = KeeperColors.TextPrimary,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    StatusMicroBadge(
                        text = if (daemonStatus.running) "60s 采集中" else "采集已停",
                        color = if (daemonStatus.running) KeeperColors.Emerald else KeeperColors.TextMuted,
                    )
                    val tsMode = netDiag?.tailscale?.mode
                    StatusMicroBadge(
                        text = when (tsMode) {
                            "direct" -> "Tailscale 直连"
                            "relay" -> "DERP ${netDiag.tailscale.relay.uppercase()}"
                            else -> "待测链路"
                        },
                        color = when (tsMode) {
                            "direct" -> KeeperColors.Emerald
                            "relay" -> KeeperColors.Amber
                            else -> KeeperColors.TextMuted
                        },
                        icon = if (tsMode == "direct") Icons.Rounded.Bolt else Icons.Rounded.CloudQueue,
                    )
                }
            }
            IconButton(onClick = onRefresh) {
                Icon(Icons.Rounded.Refresh, contentDescription = "刷新", tint = KeeperColors.TextSecondary)
            }
        }

        // Hero Editorial Screen Time + Donut Split
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(KeeperColors.Surface)
                .border(1.dp, KeeperColors.Border, RoundedCornerShape(16.dp))
                .padding(18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "今日亮屏使用",
                            style = MaterialTheme.typography.labelMedium,
                            color = KeeperColors.TextMuted,
                        )
                        Text(
                            text = formatDurationCompact(model.totalActiveMs),
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            color = KeeperColors.TextPrimary,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            MiniStat(
                                icon = Icons.Rounded.TouchApp,
                                label = "唤醒",
                                value = "${model.pickupsCount} 次",
                            )
                            MiniStat(
                                icon = Icons.Rounded.Smartphone,
                                label = "应用",
                                value = "${model.appCount} 个",
                            )
                            MiniStat(
                                icon = if (model.batteryCharging) Icons.Rounded.BatteryChargingFull else Icons.Rounded.BatteryStd,
                                label = "电量",
                                value = model.batteryPct?.let { "$it%" } ?: "--",
                            )
                        }
                    }

                    Spacer(Modifier.width(12.dp))

                    CategoryDonutChart(
                        slices = model.categories.map {
                            DonutSlice(it.category.label, it.durationMs.toFloat(), Color(it.category.colorHex))
                        },
                        centerValue = if (model.categories.isNotEmpty()) "${model.categories.first().sharePct.toInt()}%" else "--",
                        centerLabel = model.categories.firstOrNull()?.category?.label ?: "暂无数据",
                        size = 118.dp,
                        strokeWidth = 14.dp,
                    )
                }

                if (model.categories.isNotEmpty()) {
                    HorizontalDivider(color = KeeperColors.Border)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        model.categories.take(3).forEach { cat ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color(cat.category.colorHex)),
                                )
                                Column {
                                    Text(
                                        text = cat.category.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = KeeperColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = formatDurationCompact(cat.durationMs),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = KeeperColors.TextPrimary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Interactive Visual Timeline (Multi-Track Scrubbing + Vertical Feed)
        DailyTimelineCard(
            blocks = model.timelineBlocks,
            dayStartMs = model.dayStartMs,
            nowMs = model.nowMs,
        )

        // 24-Hour Rhythm Bar Panel
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(KeeperColors.Surface)
                .border(1.dp, KeeperColors.Border, RoundedCornerShape(16.dp))
                .padding(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp), tint = KeeperColors.Emerald)
                    Text("24 小时活跃节律", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                HourlyActivityBars(hourlyMs = model.hourlyMs, barColor = KeeperColors.Emerald)
            }
        }

        // Clean Hairline Top Apps Directory
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(KeeperColors.Surface)
                .border(1.dp, KeeperColors.Border, RoundedCornerShape(16.dp))
                .padding(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("今日常用应用", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (model.topApps.isEmpty()) {
                    Text(
                        "今日暂无本地记录，请确保已授予使用情况访问权限并同步。",
                        style = MaterialTheme.typography.bodySmall,
                        color = KeeperColors.TextMuted,
                    )
                } else {
                    val maxDur = model.topApps.first().durationMs.coerceAtLeast(1L)
                    model.topApps.take(10).forEachIndexed { idx, app ->
                        if (idx > 0) HorizontalDivider(color = KeeperColors.Border.copy(alpha = 0.6f))
                        AppStatRow(app = app, fraction = app.durationMs.toFloat() / maxDur.toFloat())
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyTimelineCard(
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

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(KeeperColors.Surface)
            .border(1.dp, KeeperColors.Border, RoundedCornerShape(16.dp))
            .padding(16.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Rounded.Timeline, contentDescription = null, modifier = Modifier.size(17.dp), tint = KeeperColors.Indigo)
                    Text("今日活动时间轴", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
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

            if (activeBlocks.isEmpty()) {
                Text(
                    "暂无可视化时间轴片段，请确保已授予 UsageStats 权限。",
                    style = MaterialTheme.typography.bodySmall,
                    color = KeeperColors.TextMuted,
                )
            } else {
                // Interactive Horizontal Scrubbing Multi-Track Canvas
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(KeeperColors.Canvas)
                            .border(1.dp, KeeperColors.Border, RoundedCornerShape(10.dp))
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
                                .height(46.dp),
                        ) {
                            val w = size.width
                            val appLaneTop = 4.dp.toPx()
                            val appLaneH = 22.dp.toPx()
                            val stateLaneTop = 32.dp.toPx()
                            val stateLaneH = 7.dp.toPx()

                            // Base lane backgrounds
                            drawRoundRect(
                                color = KeeperColors.SurfaceElevated,
                                topLeft = Offset(0f, appLaneTop),
                                size = Size(w, appLaneH),
                                cornerRadius = CornerRadius(5.dp.toPx(), 5.dp.toPx()),
                            )
                            drawRoundRect(
                                color = KeeperColors.Border.copy(alpha = 0.6f),
                                topLeft = Offset(0f, stateLaneTop),
                                size = Size(w, stateLaneH),
                                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                            )

                            // Activity segments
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
                                        color = Color.White,
                                        topLeft = Offset(x, appLaneTop + 1.dp.toPx()),
                                        size = Size(bw, appLaneH - 2.dp.toPx()),
                                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5.dp.toPx()),
                                    )
                                }
                                drawRoundRect(
                                    color = KeeperColors.Emerald,
                                    topLeft = Offset(x, stateLaneTop),
                                    size = Size(bw, stateLaneH),
                                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                                )
                            }

                            // Scrub cursor
                            scrubRatio?.let { r ->
                                val cx = (r * w).coerceIn(0f, w)
                                drawLine(
                                    color = KeeperColors.Amber,
                                    start = Offset(cx, 0f),
                                    end = Offset(cx, size.height),
                                    strokeWidth = 2.dp.toPx(),
                                )
                                drawCircle(
                                    color = KeeperColors.Amber,
                                    radius = 4.dp.toPx(),
                                    center = Offset(cx, 2.dp.toPx()),
                                )
                            }
                        }
                    }

                    // Time Ruler Labels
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

                // Selected / Latest Moment Inspector Strip
                selectedBlock?.let { blk ->
                    val bmp = remember(blk.iconDataUrl) { decodeDataUrlIcon(blk.iconDataUrl) }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(KeeperColors.SurfaceElevated)
                            .padding(horizontal = 12.dp, vertical = 9.dp),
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
                                    .background(Color(blk.category.colorHex).copy(alpha = 0.2f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(blk.label.take(1).uppercase(), color = Color(blk.category.colorHex), fontWeight = FontWeight.Bold)
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = blk.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${formatShortClock(blk.startAt)}–${formatShortClock(blk.endAt)} · ${blk.category.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = KeeperColors.TextSecondary,
                            )
                        }
                        Text(
                            text = formatDurationCompact(blk.durationMs),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = Color(blk.category.colorHex),
                        )
                    }
                }

                // Refined Vertical Recent Activity Feed (Latest 6 substantial segments >= 20s)
                val feedItems = remember(activeBlocks) {
                    activeBlocks.filter { it.durationMs >= 20_000L }.asReversed().take(6)
                }
                if (feedItems.isNotEmpty()) {
                    HorizontalDivider(color = KeeperColors.Border)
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
            .background(if (selected) KeeperColors.Indigo else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) Color.White else KeeperColors.TextSecondary,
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
                .width(20.dp)
                .fillMaxHeight(),
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 8.dp)
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(1.5.dp)
                        .weight(1f)
                        .background(KeeperColors.Border),
                )
            }
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .padding(start = 6.dp, top = 4.dp, bottom = 8.dp),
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
                fontWeight = FontWeight.Medium,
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
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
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
                    .background(Color(app.category.colorHex).copy(alpha = 0.2f)),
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

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                    style = MaterialTheme.typography.bodySmall,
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

@Composable
private fun MiniStat(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(12.dp), tint = KeeperColors.TextMuted)
            Text(label, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextMuted)
        }
        Text(value, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = KeeperColors.TextPrimary)
    }
}

@Composable
private fun StatusMicroBadge(
    text: String,
    color: Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(color.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(11.dp), tint = color)
        } else {
            Box(modifier = Modifier.size(6.dp).clip(CircleShape).background(color))
        }
        Text(text, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.Medium)
    }
}

private fun decodeDataUrlIcon(dataUrl: String?): ImageBitmap? {
    if (dataUrl.isNullOrBlank()) return null
    val idx = dataUrl.indexOf("base64,")
    if (idx < 0) return null
    return runCatching {
        val raw = Base64.decode(dataUrl.substring(idx + 7), Base64.DEFAULT)
        BitmapFactory.decodeByteArray(raw, 0, raw.size)?.asImageBitmap()
    }.getOrNull()
}

fun formatDurationCompact(ms: Long): String {
    if (ms <= 0L) return "0m"
    val totalSec = ms / 1000L
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return when {
        h > 0 -> "${h}h ${m}m"
        m > 0 -> "${m}m"
        else -> "${s}s"
    }
}
