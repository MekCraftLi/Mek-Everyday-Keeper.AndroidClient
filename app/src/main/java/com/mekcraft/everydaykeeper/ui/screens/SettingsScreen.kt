package com.mekcraft.everydaykeeper.ui.screens

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.mekcraft.everydaykeeper.ui.components.PaperSurface
import com.mekcraft.everydaykeeper.ui.components.SectionHeading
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
            .padding(horizontal = 20.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(
            text = "设置",
            style = MaterialTheme.typography.headlineSmall,
            color = KeeperColors.TextPrimary,
        )

        // Permissions Grouped Paper List (quiet, zero icon clutter)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val grantedCount = listOf(
                usageGranted,
                shizukuRunning && shizukuGranted,
                bleGranted,
                mediaGranted,
                notifGranted,
                batteryIgnored,
            ).count { it }
            SectionHeading(title = "系统权限", trailing = "$grantedCount / 6 就绪")
            PaperSurface {
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)) {
                    QuietPermissionRow(
                        title = "使用情况访问",
                        subtitle = if (usageGranted) "已授权 · 统计应用切换与使用时长" else "未授权 · 无法生成今日时间轴",
                        granted = usageGranted,
                        actionText = "去开启",
                        onAction = onGrantUsage,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                    QuietPermissionRow(
                        title = "Shizuku 静默截屏",
                        subtitle = when {
                            shizukuRunning && shizukuGranted -> "已授权 · 支持每 60s 静默截屏"
                            shizukuRunning -> "服务运行中 · 点击授权"
                            else -> "Shizuku 未启动"
                        },
                        granted = shizukuRunning && shizukuGranted,
                        actionText = "授权",
                        actionEnabled = shizukuRunning,
                        onAction = onGrantShizuku,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                    QuietPermissionRow(
                        title = "蓝牙门锁探测 (BLE)",
                        subtitle = if (bleGranted) "已授权 · 支持门锁探测与一键开锁" else "未授权 · 影响门锁功能",
                        granted = bleGranted,
                        actionText = "授权",
                        onAction = onGrantBle,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                    QuietPermissionRow(
                        title = "媒体库读取",
                        subtitle = if (mediaGranted) "已授权 · 同步系统截屏与手机相册" else "未授权 · 仅影响相册与截屏扫描",
                        granted = mediaGranted,
                        actionText = "授权",
                        onAction = onGrantMedia,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                    QuietPermissionRow(
                        title = "前台守护通知",
                        subtitle = if (notifGranted) "已授权 · 保障后台定时驻留" else "建议开启以避免后台被挂起",
                        granted = notifGranted,
                        actionText = "授权",
                        onAction = onGrantNotif,
                    )
                    HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.BorderSubtle)
                    QuietPermissionRow(
                        title = "电池优化白名单",
                        subtitle = if (batteryIgnored) "已豁免 · 后台稳定运行" else "未豁免 · 建议加入白名单",
                        granted = batteryIgnored,
                        actionText = "设置",
                        onAction = onGrantBattery,
                    )
                }
            }
        }

        // Server Configuration
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionHeading(title = "服务端与设备标识")
            PaperSurface {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = onBaseUrlChange,
                        label = { Text("服务端地址") },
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
                                    contentDescription = "切换显示",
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
                            label = { Text("设备名称") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    Button(
                        onClick = onSaveAndTest,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("保存并测试连接")
                    }
                    Text(connectionStatus, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextSecondary)
                }
            }
        }
    }
}

@Composable
private fun QuietPermissionRow(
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
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextMuted)
        }
        if (granted) {
            Icon(Icons.Rounded.Check, contentDescription = "已授权", tint = KeeperColors.Primary, modifier = Modifier.size(18.dp))
        } else if (actionEnabled) {
            TextButton(onClick = onAction) {
                Text(actionText, fontWeight = FontWeight.SemiBold)
            }
        } else {
            Text("未启动", style = MaterialTheme.typography.labelSmall, color = KeeperColors.Amber)
        }
    }
}
