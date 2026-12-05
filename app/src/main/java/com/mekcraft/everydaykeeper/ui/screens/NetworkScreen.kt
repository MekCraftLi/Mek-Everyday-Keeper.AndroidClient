package com.mekcraft.everydaykeeper.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mekcraft.everydaykeeper.core.model.NetworkDiagnosticResult
import com.mekcraft.everydaykeeper.data.remote.RouteProbeStatus
import com.mekcraft.everydaykeeper.data.remote.RouteState
import com.mekcraft.everydaykeeper.data.remote.RouteType
import com.mekcraft.everydaykeeper.ui.theme.KeeperColors
import java.util.Locale

@Composable
fun NetworkScreen(
    deviceName: String,
    serverStatusText: String,
    routeState: RouteState,
    netDiag: NetworkDiagnosticResult?,
    netDiagStatus: String,
    probing: Boolean,
    onProbeRoutes: () -> Unit,
    onSelectRoute: (String?) -> Unit,
    onRunSpeedTest: () -> Unit,
    onRunPingOnly: () -> Unit,
) {
    val activeRoute = routeState.activeRoute
    val mode = netDiag?.tailscale?.mode
    val accentColor = when {
        activeRoute?.type == RouteType.LAN_GATEWAY -> KeeperColors.Cyan
        activeRoute?.type == RouteType.WIREGUARD_RELAY || activeRoute?.type == RouteType.WIREGUARD_SAKURAFRP -> KeeperColors.Indigo
        mode == "direct" -> KeeperColors.Emerald
        mode == "relay" -> KeeperColors.Amber
        activeRoute != null -> KeeperColors.Emerald
        else -> KeeperColors.TextMuted
    }
    val modeTitle = when {
        activeRoute != null -> "${activeRoute.name} (${if (routeState.pinnedRouteId != null) "手动锁定" else "自动优选"})"
        mode == "direct" -> "Tailscale 直连 (Direct P2P)"
        mode == "relay" -> "Tailscale 中转 (DERP ${netDiag?.tailscale?.relay?.uppercase().orEmpty()})"
        else -> "等待网络链路探测"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "网络与 Tailscale 链路",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = KeeperColors.TextPrimary,
        )

        // Visual Topology Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(KeeperColors.Surface)
                .border(1.dp, accentColor.copy(alpha = 0.4f), RoundedCornerShape(16.dp))
                .padding(18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    NodeBubble(Icons.Rounded.Smartphone, deviceName, KeeperColors.Indigo)
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                    ) {
                        Icon(
                            imageVector = if (mode == "direct") Icons.Rounded.Bolt else Icons.Rounded.CloudQueue,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(22.dp),
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(accentColor.copy(alpha = 0.5f)),
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = when (mode) {
                                "direct" -> "P2P 直连"
                                "relay" -> "DERP ${netDiag?.tailscale?.relay?.uppercase().orEmpty()}"
                                else -> "未探测"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = accentColor,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    NodeBubble(Icons.Rounded.Dns, "Keeper 服务", KeeperColors.Emerald)
                }

                HorizontalDivider(color = KeeperColors.Border)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.weight(1f)) {
                        Text(
                            text = modeTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = accentColor,
                        )
                        Text(
                            text = activeRoute?.baseUrl ?: netDiagStatus,
                            style = MaterialTheme.typography.labelSmall,
                            color = KeeperColors.TextMuted,
                        )
                    }
                    if (routeState.pinnedRouteId != null) {
                        OutlinedButton(onClick = { onSelectRoute(null) }) {
                            Text("恢复自动", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        // 4-Route Status Matrix
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(KeeperColors.Surface)
                .border(1.dp, KeeperColors.Border, RoundedCornerShape(16.dp))
                .padding(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "多链路自动探测",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = KeeperColors.TextPrimary,
                    )
                    IconButton(
                        onClick = onProbeRoutes,
                        enabled = !routeState.probing,
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Refresh,
                            contentDescription = "重新探测",
                            tint = if (routeState.probing) KeeperColors.TextMuted else KeeperColors.Indigo,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (routeState.statuses.isEmpty()) {
                    Text(
                        text = if (routeState.probing) "并发探测 4 条链路中…" else "点击右上角探测可用链路",
                        style = MaterialTheme.typography.bodySmall,
                        color = KeeperColors.TextMuted,
                    )
                } else {
                    routeState.statuses.forEach { st ->
                        RouteStatusRow(
                            status = st,
                            isActive = routeState.activeRoute?.id == st.candidate.id,
                            isPinned = routeState.pinnedRouteId == st.candidate.id,
                            onClick = {
                                if (routeState.pinnedRouteId == st.candidate.id) {
                                    onSelectRoute(null)
                                } else {
                                    onSelectRoute(st.candidate.id)
                                }
                            },
                        )
                    }
                }
            }
        }

        // Latency & Throughput Readouts
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MetricTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Speed,
                accent = KeeperColors.Indigo,
                label = "平均延时 RTT",
                primary = netDiag?.let { String.format(Locale.US, "%.1f ms", it.avgRttMs) } ?: "--",
                secondary = netDiag?.let { String.format(Locale.US, "最小 %.1f · 首包 %.1f ms", it.minRttMs, it.firstRttMs) } ?: "点击测速获取",
            )
            MetricTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.ArrowDownward,
                accent = KeeperColors.Emerald,
                label = "下行速率",
                primary = netDiag?.downloadBps?.let { formatSpeedPrimary(it) } ?: "--",
                secondary = netDiag?.downloadBps?.let { formatSpeedMbps(it) } ?: "256 KB 样本",
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            MetricTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.ArrowUpward,
                accent = KeeperColors.Amber,
                label = "上行速率",
                primary = netDiag?.uploadBps?.let { formatSpeedPrimary(it) } ?: "--",
                secondary = netDiag?.uploadBps?.let { formatSpeedMbps(it) } ?: "256 KB 样本",
            )
            MetricTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.NetworkCheck,
                accent = KeeperColors.Cyan,
                label = "服务端状态",
                primary = if (serverStatusText.startsWith("在线")) "在线" else "待检测",
                secondary = serverStatusText,
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = onRunSpeedTest,
                enabled = !probing,
                modifier = Modifier.weight(1.3f),
            ) {
                Icon(Icons.Rounded.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (probing) "测速中…" else "全量测速与链路探测")
            }
            OutlinedButton(
                onClick = onRunPingOnly,
                enabled = !probing,
                modifier = Modifier.weight(1f),
            ) {
                Text("仅测延时")
            }
        }
    }
}

@Composable
private fun RouteStatusRow(
    status: RouteProbeStatus,
    isActive: Boolean,
    isPinned: Boolean,
    onClick: () -> Unit,
) {
    val dotColor = when {
        status.reachable && status.mode == "relay" -> KeeperColors.Amber
        status.reachable -> KeeperColors.Emerald
        else -> KeeperColors.TextMuted.copy(alpha = 0.45f)
    }
    val routeIcon = when (status.candidate.type) {
        RouteType.LAN_GATEWAY -> Icons.Rounded.Home
        RouteType.TAILSCALE -> Icons.Rounded.Bolt
        RouteType.WIREGUARD_RELAY -> Icons.Rounded.Hub
        RouteType.WIREGUARD_SAKURAFRP -> Icons.Rounded.Public
        RouteType.CUSTOM -> Icons.Rounded.Dns
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isActive) KeeperColors.Emerald.copy(alpha = 0.08f) else KeeperColors.Canvas)
            .border(
                width = 1.dp,
                color = if (isActive) KeeperColors.Emerald.copy(alpha = 0.55f) else KeeperColors.Border,
                shape = RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Icon(
            imageVector = routeIcon,
            contentDescription = null,
            tint = if (isActive) KeeperColors.Emerald else KeeperColors.TextSecondary,
            modifier = Modifier.size(18.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = status.candidate.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                    color = KeeperColors.TextPrimary,
                )
                if (isPinned) {
                    Icon(Icons.Rounded.Lock, contentDescription = "已锁定", tint = KeeperColors.Amber, modifier = Modifier.size(13.dp))
                }
            }
            Text(
                text = status.candidate.subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = KeeperColors.TextMuted,
            )
        }
        Text(
            text = when {
                status.reachable && status.rttMs != null -> "${status.rttMs} ms"
                status.reachable -> "在线"
                else -> status.error.ifBlank { "离线" }
            },
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = if (status.reachable) dotColor else KeeperColors.TextMuted,
        )
    }
}

@Composable
private fun NodeBubble(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: Color,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(tint.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextSecondary)
    }
}

@Composable
private fun MetricTile(
    modifier: Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    accent: Color,
    label: String,
    primary: String,
    secondary: String,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(KeeperColors.Surface)
            .border(1.dp, KeeperColors.Border, RoundedCornerShape(14.dp))
            .padding(14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
                Text(label, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextMuted)
            }
            Text(primary, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = KeeperColors.TextPrimary)
            Text(secondary, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextSecondary, maxLines = 2)
        }
    }
}

private fun formatSpeedPrimary(bps: Double): String {
    return if (bps >= 1024.0 * 1024.0) {
        String.format(Locale.US, "%.2f MB/s", bps / (1024.0 * 1024.0))
    } else {
        String.format(Locale.US, "%.1f KB/s", bps / 1024.0)
    }
}

private fun formatSpeedMbps(bps: Double): String =
    String.format(Locale.US, "%.2f Mbps", bps * 8.0 / 1_000_000.0)
