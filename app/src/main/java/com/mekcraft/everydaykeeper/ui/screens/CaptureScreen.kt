package com.mekcraft.everydaykeeper.ui.screens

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
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mekcraft.everydaykeeper.ui.theme.KeeperColors
import com.mekcraft.everydaykeeper.worker.DaemonRuntimeStatus
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class QueueCounts(
    val events: Int = 0,
    val metrics: Int = 0,
    val entities: Int = 0,
    val assets: Int = 0,
)

@Composable
fun CaptureScreen(
    daemonStatus: DaemonRuntimeStatus,
    timedScreenshotEnabled: Boolean,
    wifiOnlyMedia: Boolean,
    shizukuRunning: Boolean,
    shizukuGranted: Boolean,
    queueCounts: QueueCounts,
    syncSummaryText: String,
    syncing: Boolean,
    onToggleDaemon: (Boolean) -> Unit,
    onToggleTimedScreenshot: (Boolean) -> Unit,
    onToggleWifiOnly: (Boolean) -> Unit,
    onRequestShizuku: () -> Unit,
    onSyncNow: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "定时采样与守护",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = KeeperColors.TextPrimary,
        )

        // Hero Daemon Console
        val activeColor = if (daemonStatus.running) KeeperColors.Emerald else KeeperColors.TextMuted
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(KeeperColors.Surface)
                .border(1.dp, if (daemonStatus.running) KeeperColors.Emerald.copy(alpha = 0.35f) else KeeperColors.Border, RoundedCornerShape(16.dp))
                .padding(18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(activeColor.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Rounded.CameraAlt, contentDescription = null, tint = activeColor, modifier = Modifier.size(20.dp))
                        }
                        Column {
                            Text(
                                text = if (daemonStatus.running) "常驻采样运行中" else "常驻采样已停止",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "每 60 秒执行活动采集、遥测与 Shizuku 截屏",
                                style = MaterialTheme.typography.labelSmall,
                                color = KeeperColors.TextMuted,
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    DaemonMetricCell("运行轮次", "${daemonStatus.tickCount}")
                    DaemonMetricCell("定时截屏", "${daemonStatus.capturedCount} 张")
                    val tStr = if (daemonStatus.lastTickAtMs > 0) {
                        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(daemonStatus.lastTickAtMs))
                    } else "--:--"
                    DaemonMetricCell("上次采样", tStr)
                }

                HorizontalDivider(color = KeeperColors.Border)

                Text(
                    text = "最近截屏：${daemonStatus.lastCaptureDetail}",
                    style = MaterialTheme.typography.bodySmall,
                    color = KeeperColors.TextSecondary,
                )
                if (daemonStatus.lastError.isNotBlank()) {
                    Text(
                        text = "异常：${daemonStatus.lastError}",
                        style = MaterialTheme.typography.bodySmall,
                        color = KeeperColors.Rose,
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onToggleDaemon(!daemonStatus.running) },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (daemonStatus.running) KeeperColors.SurfaceElevated else KeeperColors.Indigo,
                            contentColor = KeeperColors.TextPrimary,
                        ),
                    ) {
                        Icon(
                            imageVector = if (daemonStatus.running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (daemonStatus.running) "停止守护服务" else "启动 60s 采样")
                    }
                    OutlinedButton(
                        onClick = onSyncNow,
                        enabled = !syncing,
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (syncing) "采集中…" else "立即采集同步")
                    }
                }
            }
        }

        // Shizuku Readiness Banner
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(KeeperColors.Surface)
                .border(1.dp, KeeperColors.Border, RoundedCornerShape(14.dp))
                .padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    val ok = shizukuRunning && shizukuGranted
                    Icon(
                        imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = if (ok) KeeperColors.Emerald else KeeperColors.Amber,
                        modifier = Modifier.size(22.dp),
                    )
                    Column {
                        Text(
                            text = when {
                                ok -> "Shizuku 静默截屏已就绪"
                                shizukuRunning -> "等待授予 Shizuku 权限"
                                else -> "Shizuku 服务未启动"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = "息屏、锁屏与黑名单应用自动跳过，dHash 静止帧去重",
                            style = MaterialTheme.typography.labelSmall,
                            color = KeeperColors.TextMuted,
                        )
                    }
                }
                if (shizukuRunning && !shizukuGranted) {
                    Button(onClick = onRequestShizuku) {
                        Text("去授权")
                    }
                }
            }
        }

        // Capture Switches
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(KeeperColors.Surface)
                .border(1.dp, KeeperColors.Border, RoundedCornerShape(14.dp))
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Column {
                ToggleRow(
                    icon = Icons.Rounded.Security,
                    title = "每分钟静默截屏采样",
                    subtitle = "通过 Shizuku 定时抓取亮屏画面并转 WebP 上传",
                    checked = timedScreenshotEnabled,
                    onCheckedChange = onToggleTimedScreenshot,
                )
                HorizontalDivider(color = KeeperColors.Border)
                ToggleRow(
                    icon = Icons.Rounded.Wifi,
                    title = "仅 Wi-Fi 上传截屏与媒体",
                    subtitle = "蜂窝网络下暂存本地队列，连入 Wi-Fi 自动补传",
                    checked = wifiOnlyMedia,
                    onCheckedChange = onToggleWifiOnly,
                )
            }
        }

        // Local Queue & Last Sync Result
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(KeeperColors.Surface)
                .border(1.dp, KeeperColors.Border, RoundedCornerShape(14.dp))
                .padding(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("本地 Outbox 缓冲队列", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    DaemonMetricCell("待传事件", "${queueCounts.events}")
                    DaemonMetricCell("待传指标", "${queueCounts.metrics}")
                    DaemonMetricCell("待传实体", "${queueCounts.entities}")
                    DaemonMetricCell("待传媒体", "${queueCounts.assets}")
                }
                if (syncSummaryText.isNotBlank()) {
                    HorizontalDivider(color = KeeperColors.Border)
                    Text(syncSummaryText, style = MaterialTheme.typography.bodySmall, color = KeeperColors.TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun DaemonMetricCell(label: String, value: String) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextMuted)
        Spacer(Modifier.height(2.dp))
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = KeeperColors.TextPrimary)
    }
}

@Composable
private fun ToggleRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = KeeperColors.TextSecondary, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextMuted)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
