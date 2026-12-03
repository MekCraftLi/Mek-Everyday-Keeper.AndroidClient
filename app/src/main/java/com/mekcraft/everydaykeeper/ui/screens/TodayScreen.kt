package com.mekcraft.everydaykeeper.ui.screens

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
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

data class TodayUiModel(
    val totalActiveMs: Long = 0L,
    val pickupsCount: Int = 0,
    val appCount: Int = 0,
    val batteryPct: Int? = null,
    val batteryCharging: Boolean = false,
    val hourlyMs: LongArray = LongArray(24),
    val categories: List<TodayCategoryStat> = emptyList(),
    val topApps: List<TodayAppStat> = emptyList(),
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
