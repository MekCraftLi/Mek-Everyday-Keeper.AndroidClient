package com.mekcraft.everydaykeeper.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mekcraft.everydaykeeper.core.model.NetworkDiagnosticResult
import com.mekcraft.everydaykeeper.data.local.LocalAssetEntity
import com.mekcraft.everydaykeeper.data.remote.RouteProbeStatus
import com.mekcraft.everydaykeeper.data.remote.RouteState
import com.mekcraft.everydaykeeper.ui.components.PaperSurface
import com.mekcraft.everydaykeeper.ui.components.SectionHeading
import com.mekcraft.everydaykeeper.ui.theme.KeeperColors
import com.mekcraft.everydaykeeper.worker.DaemonRuntimeStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class QueueCounts(
    val events: Int = 0,
    val metrics: Int = 0,
    val entities: Int = 0,
    val assets: Int = 0,
)

/**
 * Unified Guard & Connectivity screen (consolidates 60s daemon, outbox, and 4-route network probe).
 */
@Composable
fun CaptureScreen(
    daemonStatus: DaemonRuntimeStatus,
    timedScreenshotEnabled: Boolean,
    albumSyncEnabled: Boolean,
    wifiOnlyMedia: Boolean,
    shizukuRunning: Boolean,
    shizukuGranted: Boolean,
    queueCounts: QueueCounts,
    pendingAssets: List<LocalAssetEntity>,
    syncSummaryText: String,
    syncing: Boolean,
    serverStatusText: String,
    routeState: RouteState,
    netDiag: NetworkDiagnosticResult?,
    netDiagStatus: String,
    probingNet: Boolean,
    onToggleDaemon: (Boolean) -> Unit,
    onToggleTimedScreenshot: (Boolean) -> Unit,
    onToggleAlbumSync: (Boolean) -> Unit,
    onToggleWifiOnly: (Boolean) -> Unit,
    onRequestShizuku: () -> Unit,
    onSyncNow: () -> Unit,
    onDeletePendingAsset: (LocalAssetEntity) -> Unit,
    onProbeRoutes: () -> Unit,
    onSelectRoute: (String?) -> Unit,
    onRunSpeedTest: () -> Unit,
    onRunPingOnly: () -> Unit,
) {
    val context = LocalContext.current
    var showGallery by remember { mutableStateOf(false) }
    var previewIndex by remember { mutableStateOf<Int?>(null) }

    val activeRoute = routeState.activeRoute
    val lastTickStr = if (daemonStatus.lastTickAtMs > 0) {
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(daemonStatus.lastTickAtMs))
    } else "--:--"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Editorial Header
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "守护与同步",
                style = MaterialTheme.typography.headlineSmall,
                color = KeeperColors.TextPrimary,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (daemonStatus.running) KeeperColors.Primary else KeeperColors.TextMuted),
                )
                Text(
                    text = "${if (daemonStatus.running) "60s 守护运行中" else "守护已停止"} · ${activeRoute?.name ?: "等待探测链路"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = KeeperColors.TextSecondary,
                )
            }
        }

        // 1. Daemon Control Sheet
        PaperSurface {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    GuardStatCell("运行轮次", "${daemonStatus.tickCount}")
                    GuardStatCell("定时截屏", "${daemonStatus.capturedCount} 张")
                    GuardStatCell("上次采样", lastTickStr)
                }

                HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)

                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = "最近截屏：${daemonStatus.lastCaptureDetail}",
                        style = MaterialTheme.typography.bodySmall,
                        color = KeeperColors.TextSecondary,
                    )
                    if (syncSummaryText.isNotBlank()) {
                        Text(
                            text = syncSummaryText,
                            style = MaterialTheme.typography.labelSmall,
                            color = KeeperColors.TextMuted,
                        )
                    }
                    if (daemonStatus.lastError.isNotBlank()) {
                        Text(
                            text = "异常：${daemonStatus.lastError}",
                            style = MaterialTheme.typography.bodySmall,
                            color = KeeperColors.Rose,
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = { onToggleDaemon(!daemonStatus.running) },
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (daemonStatus.running) KeeperColors.SurfaceElevated else KeeperColors.Primary,
                            contentColor = if (daemonStatus.running) KeeperColors.TextPrimary else Color.White,
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = if (daemonStatus.running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (daemonStatus.running) "停止守护" else "启动 60s 采样")
                    }
                    OutlinedButton(
                        onClick = onSyncNow,
                        enabled = !syncing,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (syncing) "同步中…" else "立即同步")
                    }
                }
            }
        }

        // 2. Local Outbox Queue (flat 4-column readout, tap to inspect gallery)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeading(
                title = "待同步缓冲队列",
                trailing = if (pendingAssets.isNotEmpty()) "点此查看 ${pendingAssets.size} 张待传图" else "已全部同步",
            )
            PaperSurface(
                modifier = Modifier.clickable(enabled = pendingAssets.isNotEmpty()) { showGallery = true },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    GuardStatCell("事件", "${queueCounts.events}")
                    GuardStatCell("指标", "${queueCounts.metrics}")
                    GuardStatCell("实体/报告", "${queueCounts.entities}")
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        GuardStatCell(
                            label = "媒体",
                            value = "${queueCounts.assets}",
                            valueColor = if (pendingAssets.isNotEmpty()) KeeperColors.Primary else KeeperColors.TextPrimary,
                        )
                        if (pendingAssets.isNotEmpty()) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = KeeperColors.Primary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // 3. Multi-Route Failover & Speed Diagnostics (folded cleanly from old Network tab)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "服务端链路与测速",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = KeeperColors.TextSecondary,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (routeState.pinnedRouteId != null) {
                        Text(
                            text = "恢复自动",
                            style = MaterialTheme.typography.labelSmall,
                            color = KeeperColors.Primary,
                            modifier = Modifier.clickable { onSelectRoute(null) },
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "重新探测",
                        tint = if (routeState.probing) KeeperColors.TextMuted else KeeperColors.Primary,
                        modifier = Modifier
                            .size(18.dp)
                            .clickable(enabled = !routeState.probing, onClick = onProbeRoutes),
                    )
                }
            }

            PaperSurface {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = activeRoute?.let {
                                "${it.name} · ${if (routeState.pinnedRouteId != null) "手动锁定" else "自动优选"}"
                            } ?: "等待多链路探测",
                            style = MaterialTheme.typography.titleSmall,
                            color = if (activeRoute != null) KeeperColors.Primary else KeeperColors.TextPrimary,
                        )
                        Text(
                            text = serverStatusText.ifBlank { netDiagStatus },
                            style = MaterialTheme.typography.labelSmall,
                            color = KeeperColors.TextMuted,
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        GuardStatCell(
                            "平均延时",
                            netDiag?.let { String.format(Locale.US, "%.1f ms", it.avgRttMs) } ?: "--",
                        )
                        GuardStatCell(
                            "下行速率",
                            netDiag?.downloadBps?.let { formatSpeedCompact(it) } ?: "--",
                        )
                        GuardStatCell(
                            "上行速率",
                            netDiag?.uploadBps?.let { formatSpeedCompact(it) } ?: "--",
                        )
                    }

                    if (routeState.statuses.isNotEmpty()) {
                        HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                        Column {
                            routeState.statuses.forEachIndexed { idx, st ->
                                if (idx > 0) HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                                FlatRouteRow(
                                    status = st,
                                    isActive = routeState.activeRoute?.id == st.candidate.id,
                                    isPinned = routeState.pinnedRouteId == st.candidate.id,
                                    onClick = {
                                        if (routeState.pinnedRouteId == st.candidate.id) onSelectRoute(null)
                                        else onSelectRoute(st.candidate.id)
                                    },
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = onRunSpeedTest,
                            enabled = !probingNet,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1.2f),
                        ) {
                            Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (probingNet) "测速中…" else "全量测速")
                        }
                        OutlinedButton(
                            onClick = onRunPingOnly,
                            enabled = !probingNet,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("仅测延时")
                        }
                    }
                }
            }
        }

        // 4. Capture Switches & Shizuku Readiness
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeading(
                title = "采集策略",
                trailing = when {
                    shizukuRunning && shizukuGranted -> "Shizuku 已就绪"
                    shizukuRunning -> "Shizuku 待授权"
                    else -> "Shizuku 未启动"
                },
            )
            PaperSurface {
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
                    if (shizukuRunning && !shizukuGranted) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("授予 Shizuku 静默截屏权限", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text("服务已运行，点击一键授权", style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextMuted)
                            }
                            Button(onClick = onRequestShizuku, shape = RoundedCornerShape(10.dp)) {
                                Text("授权")
                            }
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                    }
                    QuietToggleRow(
                        title = "每分钟静默截屏采样",
                        subtitle = "息屏/锁屏/隐私黑名单自动跳过，dHash 去重",
                        checked = timedScreenshotEnabled,
                        onCheckedChange = onToggleTimedScreenshot,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                    QuietToggleRow(
                        title = "自动同步手机相册",
                        subtitle = "相册照片自动归类为「照片」，与「截屏」分开管理",
                        checked = albumSyncEnabled,
                        onCheckedChange = onToggleAlbumSync,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                    QuietToggleRow(
                        title = "仅 Wi-Fi 上传截屏与媒体",
                        subtitle = "蜂窝网络下暂存本地，连入 Wi-Fi 自动补传",
                        checked = wifiOnlyMedia,
                        onCheckedChange = onToggleWifiOnly,
                    )
                }
            }
        }
    }

    if (showGallery) {
        PendingMediaGalleryDialog(
            context = context,
            assets = pendingAssets,
            syncing = syncing,
            onSyncNow = onSyncNow,
            onOpenIndex = { idx -> previewIndex = idx },
            onDismiss = { showGallery = false },
        )
    }

    previewIndex?.let { idx ->
        val safeIdx = idx.coerceIn(0, (pendingAssets.size - 1).coerceAtLeast(0))
        val asset = pendingAssets.getOrNull(safeIdx)
        if (asset != null) {
            PendingAssetPreviewDialog(
                context = context,
                asset = asset,
                index = safeIdx,
                total = pendingAssets.size,
                onPrev = if (safeIdx > 0) ({ previewIndex = safeIdx - 1 }) else null,
                onNext = if (safeIdx < pendingAssets.lastIndex) ({ previewIndex = safeIdx + 1 }) else null,
                onDelete = {
                    onDeletePendingAsset(asset)
                    if (pendingAssets.size <= 1) {
                        previewIndex = null
                    } else if (safeIdx >= pendingAssets.lastIndex) {
                        previewIndex = (safeIdx - 1).coerceAtLeast(0)
                    }
                },
                onDismiss = { previewIndex = null },
            )
        } else {
            previewIndex = null
        }
    }
}

@Composable
private fun GuardStatCell(
    label: String,
    value: String,
    valueColor: Color = KeeperColors.TextPrimary,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextMuted)
        Text(value, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = valueColor)
    }
}

@Composable
private fun FlatRouteRow(
    status: RouteProbeStatus,
    isActive: Boolean,
    isPinned: Boolean,
    onClick: () -> Unit,
) {
    val dotColor = when {
        status.reachable && status.mode == "relay" -> KeeperColors.Amber
        status.reachable -> KeeperColors.Primary
        else -> KeeperColors.Border
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = status.candidate.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isActive) KeeperColors.Primary else KeeperColors.TextPrimary,
                )
                if (isPinned) {
                    Icon(Icons.Rounded.Lock, contentDescription = "已锁定", tint = KeeperColors.Amber, modifier = Modifier.size(13.dp))
                }
            }
            Text(status.candidate.subtitle, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextMuted)
        }
        Text(
            text = when {
                status.reachable && status.rttMs != null -> "${status.rttMs} ms"
                status.reachable -> "在线"
                else -> status.error.ifBlank { "离线" }
            },
            style = MaterialTheme.typography.labelMedium,
            color = if (status.reachable) dotColor else KeeperColors.TextMuted,
        )
    }
}

@Composable
private fun QuietToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextMuted)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

private fun formatSpeedCompact(bps: Double): String {
    return if (bps >= 1024.0 * 1024.0) {
        String.format(Locale.US, "%.1f MB/s", bps / (1024.0 * 1024.0))
    } else {
        String.format(Locale.US, "%.0f KB/s", bps / 1024.0)
    }
}

@Composable
private fun PendingMediaGalleryDialog(
    context: Context,
    assets: List<LocalAssetEntity>,
    syncing: Boolean,
    onSyncNow: () -> Unit,
    onOpenIndex: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(KeeperColors.Canvas)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "待上传媒体 (${assets.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = KeeperColors.TextPrimary,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = onSyncNow, enabled = !syncing && assets.isNotEmpty()) {
                        Icon(
                            Icons.Rounded.CloudUpload,
                            contentDescription = "立即上传",
                            tint = if (syncing) KeeperColors.TextMuted else KeeperColors.Primary,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = KeeperColors.TextPrimary)
                    }
                }
            }
            if (assets.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("队列已清空", color = KeeperColors.TextMuted)
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    itemsIndexed(assets, key = { _, a -> a.id }) { idx, asset ->
                        PendingAssetGridTile(
                            context = context,
                            asset = asset,
                            onClick = { onOpenIndex(idx) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingAssetGridTile(
    context: Context,
    asset: LocalAssetEntity,
    onClick: () -> Unit,
) {
    val bmp by produceState<ImageBitmap?>(initialValue = null, asset.id, asset.contentUri) {
        value = withContext(Dispatchers.IO) {
            decodeSampledBitmap(context, asset.contentUri, 320)?.asImageBitmap()
        }
    }
    val timeStr = remember(asset.capturedAt) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(asset.capturedAt))
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.66f)
            .clip(RoundedCornerShape(10.dp))
            .background(KeeperColors.Surface)
            .clickable(onClick = onClick),
    ) {
        if (bmp != null) {
            Image(
                bitmap = bmp!!,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Image, contentDescription = null, tint = KeeperColors.TextMuted)
            }
        }
        val kindLabel = if (asset.kind == "photo") "照片" else "截屏"
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(5.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(if (asset.kind == "photo") KeeperColors.Primary.copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.65f))
                .padding(horizontal = 5.dp, vertical = 2.dp),
        ) {
            Text(kindLabel, style = MaterialTheme.typography.labelSmall, color = Color.White)
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(5.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.Black.copy(alpha = 0.65f))
                .padding(horizontal = 5.dp, vertical = 2.dp),
        ) {
            Text(timeStr, style = MaterialTheme.typography.labelSmall, color = Color.White)
        }
    }
}

@Composable
private fun PendingAssetPreviewDialog(
    context: Context,
    asset: LocalAssetEntity,
    index: Int,
    total: Int,
    onPrev: (() -> Unit)?,
    onNext: (() -> Unit)?,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val bmp by produceState<ImageBitmap?>(initialValue = null, asset.id, asset.contentUri) {
        value = withContext(Dispatchers.IO) {
            decodeSampledBitmap(context, asset.contentUri, 1600)?.asImageBitmap()
        }
    }
    val timeStr = remember(asset.capturedAt) {
        SimpleDateFormat("MM-dd HH:mm:ss", Locale.getDefault()).format(Date(asset.capturedAt))
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .padding(16.dp),
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp!!,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 52.dp),
                )
            } else {
                Text("文件不存在", color = Color.White, modifier = Modifier.align(Alignment.Center))
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("${index + 1}/$total · $timeStr", color = Color.White, style = MaterialTheme.typography.titleSmall)
                Row {
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = KeeperColors.Rose)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = Color.White)
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = { onPrev?.invoke() }, enabled = onPrev != null) {
                    Icon(
                        Icons.Rounded.ChevronLeft,
                        contentDescription = "上一张",
                        tint = if (onPrev != null) Color.White else Color.White.copy(alpha = 0.25f),
                    )
                }
                val kindLabel = if (asset.kind == "photo") "照片" else "截屏"
                Text(
                    text = "$kindLabel · ${asset.width ?: "?"}×${asset.height ?: "?"} · ${asset.sizeBytes / 1024} KB",
                    color = Color.White.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.labelMedium,
                )
                IconButton(onClick = { onNext?.invoke() }, enabled = onNext != null) {
                    Icon(
                        Icons.Rounded.ChevronRight,
                        contentDescription = "下一张",
                        tint = if (onNext != null) Color.White else Color.White.copy(alpha = 0.25f),
                    )
                }
            }
        }
    }
}

private fun openUriInputStream(context: Context, rawUri: String): InputStream? {
    return runCatching {
        val u = Uri.parse(rawUri)
        if (u.scheme == "file" && u.path != null) File(u.path!!).inputStream()
        else context.contentResolver.openInputStream(u)
    }.getOrNull()
}

private fun decodeSampledBitmap(context: Context, rawUri: String, maxDim: Int): Bitmap? {
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openUriInputStream(context, rawUri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        while (maxSide > 0 && (maxSide / sample) > maxDim) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        openUriInputStream(context, rawUri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }.getOrNull()
}
