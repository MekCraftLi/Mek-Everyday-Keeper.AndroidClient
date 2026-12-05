package com.mekcraft.everydaykeeper.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Wifi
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
import com.mekcraft.everydaykeeper.data.local.LocalAssetEntity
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

@Composable
fun CaptureScreen(
    daemonStatus: DaemonRuntimeStatus,
    timedScreenshotEnabled: Boolean,
    wifiOnlyMedia: Boolean,
    shizukuRunning: Boolean,
    shizukuGranted: Boolean,
    queueCounts: QueueCounts,
    pendingAssets: List<LocalAssetEntity>,
    syncSummaryText: String,
    syncing: Boolean,
    onToggleDaemon: (Boolean) -> Unit,
    onToggleTimedScreenshot: (Boolean) -> Unit,
    onToggleWifiOnly: (Boolean) -> Unit,
    onRequestShizuku: () -> Unit,
    onSyncNow: () -> Unit,
    onDeletePendingAsset: (LocalAssetEntity) -> Unit,
) {
    val context = LocalContext.current
    var showGallery by remember { mutableStateOf(false) }
    var previewIndex by remember { mutableStateOf<Int?>(null) }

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

        // Compact Visual Outbox Dock (icon pills + tap to open 3-col gallery)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(KeeperColors.Surface)
                .border(1.dp, KeeperColors.Border, RoundedCornerShape(14.dp))
                .clickable(enabled = pendingAssets.isNotEmpty()) { showGallery = true }
                .padding(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("本地缓冲队列", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = if (pendingAssets.isNotEmpty()) "查看 ${pendingAssets.size} 张" else "已同步",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (pendingAssets.isNotEmpty()) KeeperColors.Indigo else KeeperColors.Emerald,
                            fontWeight = FontWeight.Medium,
                        )
                        if (pendingAssets.isNotEmpty()) {
                            Icon(
                                Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = KeeperColors.Indigo,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    QueuePill(Modifier.weight(1f), Icons.Rounded.History, "${queueCounts.events}", "事件", KeeperColors.Indigo)
                    QueuePill(Modifier.weight(1f), Icons.Rounded.Speed, "${queueCounts.metrics}", "指标", KeeperColors.Cyan)
                    QueuePill(Modifier.weight(1f), Icons.Rounded.Apps, "${queueCounts.entities}", "图标", KeeperColors.Amber)
                    QueuePill(Modifier.weight(1f), Icons.Rounded.PhotoLibrary, "${queueCounts.assets}", "媒体", KeeperColors.Emerald)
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
private fun QueuePill(
    modifier: Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    count: String,
    label: String,
    accent: Color,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(KeeperColors.Canvas)
            .border(1.dp, KeeperColors.Border, RoundedCornerShape(10.dp))
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
        Text(count, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = KeeperColors.TextPrimary)
        Text(label, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextMuted)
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
                    fontWeight = FontWeight.Bold,
                    color = KeeperColors.TextPrimary,
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(onClick = onSyncNow, enabled = !syncing && assets.isNotEmpty()) {
                        Icon(
                            Icons.Rounded.CloudUpload,
                            contentDescription = "立即上传",
                            tint = if (syncing) KeeperColors.TextMuted else KeeperColors.Emerald,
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
            .border(1.dp, KeeperColors.Border, RoundedCornerShape(10.dp))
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
                Text(
                    text = "文件不存在",
                    color = Color.White,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${index + 1}/$total · $timeStr",
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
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
                Text(
                    text = "${asset.width ?: "?"}×${asset.height ?: "?"} · ${asset.sizeBytes / 1024} KB",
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
        if (u.scheme == "file" && u.path != null) {
            File(u.path!!).inputStream()
        } else {
            context.contentResolver.openInputStream(u)
        }
    }.getOrNull()
}

private fun decodeSampledBitmap(context: Context, rawUri: String, maxDim: Int): Bitmap? {
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openUriInputStream(context, rawUri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
        while (maxSide > 0 && (maxSide / sample) > maxDim) {
            sample *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        openUriInputStream(context, rawUri)?.use { BitmapFactory.decodeStream(it, null, opts) }
    }.getOrNull()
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
