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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.mekcraft.everydaykeeper.ui.theme.KeeperColors

@Composable
fun SettingsScreen(
    baseUrl: String,
    authToken: String,
    deviceId: String,
    deviceName: String,
    connectionStatus: String,
    usageGranted: Boolean,
    shizukuRunning: Boolean,
    shizukuGranted: Boolean,
    mediaGranted: Boolean,
    notifGranted: Boolean,
    batteryIgnored: Boolean,
    bleGranted: Boolean,
    onBaseUrlChange: (String) -> Unit,
    onAuthTokenChange: (String) -> Unit,
    onDeviceIdChange: (String) -> Unit,
    onDeviceNameChange: (String) -> Unit,
    onSaveAndTest: () -> Unit,
    onGrantUsage: () -> Unit,
    onGrantShizuku: () -> Unit,
    onGrantMedia: () -> Unit,
    onGrantNotif: () -> Unit,
    onGrantBattery: () -> Unit,
    onGrantBle: () -> Unit,
) {
    var showToken by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "配置与权限",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = KeeperColors.TextPrimary,
        )

        // Permissions Checklist
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(KeeperColors.Surface)
                .border(1.dp, KeeperColors.Border, RoundedCornerShape(16.dp))
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Column {
                Text(
                    text = "系统权限就绪清单",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
                PermissionRow(
                    icon = Icons.Rounded.QueryStats,
                    title = "使用情况访问 (UsageStats)",
                    subtitle = if (usageGranted) "已授权 · 精准采集应用切换与时长" else "未授权 · 无法统计手机应用使用",
                    granted = usageGranted,
                    actionText = "去开启",
                    onAction = onGrantUsage,
                )
                HorizontalDivider(color = KeeperColors.Border)
                PermissionRow(
                    icon = Icons.Rounded.CameraAlt,
                    title = "Shizuku 静默截屏权限",
                    subtitle = when {
                        shizukuRunning && shizukuGranted -> "已授权 · 支持每 60s 静默截屏"
                        shizukuRunning -> "服务运行中 · 等待点击授权"
                        else -> "Shizuku 未启动 · 请先打开 Shizuku App"
                    },
                    granted = shizukuRunning && shizukuGranted,
                    actionText = "授权",
                    actionEnabled = shizukuRunning,
                    onAction = onGrantShizuku,
                )
                HorizontalDivider(color = KeeperColors.Border)
                PermissionRow(
                    icon = Icons.Rounded.PhotoLibrary,
                    title = "媒体库读取权限",
                    subtitle = if (mediaGranted) "已授权 · 自动同步系统截屏目录" else "未授权 · 仅影响手动截屏相册同步",
                    granted = mediaGranted,
                    actionText = "授权",
                    onAction = onGrantMedia,
                )
                HorizontalDivider(color = KeeperColors.Border)
                PermissionRow(
                    icon = Icons.Rounded.Notifications,
                    title = "前台守护通知权限",
                    subtitle = if (notifGranted) "已授权 · 保障每分钟定时采集驻留" else "建议开启以避免后台被系统挂起",
                    granted = notifGranted,
                    actionText = "授权",
                    onAction = onGrantNotif,
                )
                HorizontalDivider(color = KeeperColors.Border)
                PermissionRow(
                    icon = Icons.Rounded.BatterySaver,
                    title = "电池优化白名单",
                    subtitle = if (batteryIgnored) "已豁免 · ColorOS 后台稳定运行" else "未豁免 · 建议加入电池白名单",
                    granted = batteryIgnored,
                    actionText = "设置",
                    onAction = onGrantBattery,
                )
                HorizontalDivider(color = KeeperColors.Border)
                PermissionRow(
                    icon = Icons.Rounded.Bluetooth,
                    title = "蓝牙门锁探测权限 (BLE)",
                    subtitle = if (bleGranted) "已授权 · 支持扫描门锁广播与只读 GATT 探测" else "未授权 · 仅影响「门锁」通信分析功能",
                    granted = bleGranted,
                    actionText = "授权",
                    onAction = onGrantBle,
                )
            }
        }

        // Server Connection Configuration
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(KeeperColors.Surface)
                .border(1.dp, KeeperColors.Border, RoundedCornerShape(16.dp))
                .padding(16.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("服务端与设备标识", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = onBaseUrlChange,
                    label = { Text("服务端地址 (Tailscale)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = authToken,
                    onValueChange = onAuthTokenChange,
                    label = { Text("Bearer Token") },
                    singleLine = true,
                    visualTransformation = if (showToken) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showToken = !showToken }) {
                            Icon(
                                imageVector = if (showToken) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = "切换显示令牌",
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = deviceId,
                        onValueChange = onDeviceIdChange,
                        label = { Text("Device ID") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = deviceName,
                        onValueChange = onDeviceNameChange,
                        label = { Text("显示名称") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
                Button(
                    onClick = onSaveAndTest,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("保存并测试连接")
                }
                Text(connectionStatus, style = MaterialTheme.typography.bodySmall, color = KeeperColors.TextSecondary)
            }
        }
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    granted: Boolean,
    actionText: String,
    actionEnabled: Boolean = true,
    onAction: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (granted) KeeperColors.Emerald else KeeperColors.TextSecondary,
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextMuted)
        }
        if (granted) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = "已授权", tint = KeeperColors.Emerald, modifier = Modifier.size(20.dp))
        } else if (actionEnabled) {
            OutlinedButton(onClick = onAction) {
                Text(actionText)
            }
        } else {
            Icon(Icons.Rounded.ErrorOutline, contentDescription = "未就绪", tint = KeeperColors.Amber, modifier = Modifier.size(20.dp))
        }
    }
}
