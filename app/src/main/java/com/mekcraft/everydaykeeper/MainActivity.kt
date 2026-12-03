package com.mekcraft.everydaykeeper

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.mekcraft.everydaykeeper.collector.ShizukuScreenshotBridge
import com.mekcraft.everydaykeeper.core.model.NetworkDiagnosticResult
import com.mekcraft.everydaykeeper.core.ulid.Ulid
import com.mekcraft.everydaykeeper.data.local.AgentSettings
import com.mekcraft.everydaykeeper.data.local.SettingsStore
import com.mekcraft.everydaykeeper.data.remote.KeeperApiClient
import com.mekcraft.everydaykeeper.worker.DaemonStateHolder
import com.mekcraft.everydaykeeper.worker.KeeperDaemonService
import com.mekcraft.everydaykeeper.worker.SyncWorker
import kotlinx.coroutines.launch
import rikka.shizuku.Shizuku
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    KeeperHomeScreen()
                }
            }
        }
    }
}

@Composable
private fun KeeperHomeScreen() {
    val context = LocalContext.current
    val app = context.applicationContext as KeeperApp
    val settingsStore = remember { SettingsStore(context) }
    val apiClient = remember { KeeperApiClient() }
    val scope = rememberCoroutineScope()

    val initial = remember { settingsStore.load() }
    var baseUrl by remember { mutableStateOf(initial.baseUrl) }
    var authToken by remember { mutableStateOf(initial.authToken) }
    var deviceId by remember { mutableStateOf(initial.deviceId) }
    var deviceName by remember { mutableStateOf(initial.deviceName) }
    var wifiOnlyMedia by remember { mutableStateOf(initial.wifiOnlyMedia) }
    var timedScreenshotEnabled by remember { mutableStateOf(initial.timedScreenshotEnabled) }
    var daemonEnabled by remember { mutableStateOf(initial.daemonEnabled) }

    var statusText by remember { mutableStateOf("尚未检测连接") }
    var syncSummaryText by remember { mutableStateOf("等待手动或定时同步") }
    var usageGranted by remember { mutableStateOf(hasUsageStatsPermission(context)) }
    var mediaGranted by remember { mutableStateOf(hasMediaPermission(context)) }
    var batteryIgnored by remember { mutableStateOf(isIgnoringBatteryOpt(context)) }
    var shizukuRunning by remember { mutableStateOf(ShizukuScreenshotBridge.isShizukuAvailable()) }
    var shizukuGranted by remember { mutableStateOf(ShizukuScreenshotBridge.hasShizukuPermission()) }
    val daemonStatus by DaemonStateHolder.state.collectAsState()
    var localQueueStats by remember { mutableStateOf("加载中…") }
    var netDiag by remember { mutableStateOf<NetworkDiagnosticResult?>(null) }
    var netDiagStatus by remember { mutableStateOf("尚未进行网络诊断") }
    var probingNet by remember { mutableStateOf(false) }

    val mediaPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> mediaGranted = granted }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { _ ->
        if (daemonEnabled) KeeperDaemonService.start(context)
    }

    DisposableEffect(Unit) {
        val listener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
            shizukuRunning = ShizukuScreenshotBridge.isShizukuAvailable()
            shizukuGranted = grantResult == PackageManager.PERMISSION_GRANTED
        }
        Shizuku.addRequestPermissionResultListener(listener)
        onDispose { Shizuku.removeRequestPermissionResultListener(listener) }
    }

    suspend fun runNetDiag(measureBandwidth: Boolean) {
        if (probingNet) return
        probingNet = true
        netDiagStatus = if (measureBandwidth) "正在测速与检测 Tailscale 链路…" else "正在检测延时与 Tailscale 链路…"
        try {
            val res = apiClient.probeNetwork(baseUrl, authToken, measureBandwidth = measureBandwidth)
            res.fold(
                onSuccess = { diag ->
                    netDiag = diag
                    val tStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(diag.measuredAtMs))
                    netDiagStatus = "最近检测：$tStr · 客户端 IP ${diag.clientIp.ifBlank { "-" }}"
                },
                onFailure = { err ->
                    netDiagStatus = "链路探测失败：${err.message}"
                },
            )
        } finally {
            probingNet = false
        }
    }

    suspend fun refreshLocalCounts() {
        val dao = app.database.dao()
        val ev = dao.countUnsyncedEvents()
        val mt = dao.countUnsyncedMetrics()
        val en = dao.countUnsyncedEntities()
        val asst = dao.countUnsyncedAssets()
        localQueueStats = "待同步队列：事件 $ev · 指标 $mt · 实体 $en · 媒体 $asst"
        usageGranted = hasUsageStatsPermission(context)
        mediaGranted = hasMediaPermission(context)
        batteryIgnored = isIgnoringBatteryOpt(context)
        shizukuRunning = ShizukuScreenshotBridge.isShizukuAvailable()
        shizukuGranted = ShizukuScreenshotBridge.hasShizukuPermission()
    }

    fun currentSettings() = AgentSettings(
        baseUrl = baseUrl,
        authToken = authToken,
        deviceId = deviceId,
        deviceName = deviceName,
        wifiOnlyMedia = wifiOnlyMedia,
        timedScreenshotEnabled = timedScreenshotEnabled,
        screenshotIntervalSec = 60,
        daemonEnabled = daemonEnabled,
    )

    LaunchedEffect(Unit) {
        refreshLocalCounts()
        if (daemonEnabled && !daemonStatus.running) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                KeeperDaemonService.start(context)
            }
        }
        if (baseUrl.isNotBlank() && authToken.isNotBlank()) {
            runNetDiag(measureBandwidth = false)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Mek Everyday Keeper · Android",
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = "本地实例标识样本 ULID：${remember { Ulid.generate() }}",
            style = MaterialTheme.typography.bodySmall,
        )

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("服务端与设备配置", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text("服务端地址 (Tailscale)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = authToken,
                    onValueChange = { authToken = it },
                    label = { Text("Bearer Token") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = deviceId,
                    onValueChange = { deviceId = it },
                    label = { Text("Device ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = deviceName,
                    onValueChange = { deviceName = it },
                    label = { Text("设备显示名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("仅在 Wi-Fi 下备份截屏/照片")
                    Switch(checked = wifiOnlyMedia, onCheckedChange = { wifiOnlyMedia = it })
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("每分钟定时静默截屏采样 (Shizuku)")
                    Switch(
                        checked = timedScreenshotEnabled,
                        onCheckedChange = {
                            timedScreenshotEnabled = it
                            settingsStore.save(currentSettings())
                        },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        settingsStore.save(currentSettings())
                        statusText = "配置已保存，正在测试 /api/v1/status ..."
                        scope.launch {
                            val res = apiClient.getStatus(baseUrl, authToken)
                            statusText = res.fold(
                                onSuccess = { st ->
                                    "在线 · ${st.service} v${st.version} · 事件=${st.counts["window_events"] ?: 0} 资产=${st.counts["assets"] ?: 0}"
                                },
                                onFailure = { err ->
                                    "连接失败：${err.message}"
                                },
                            )
                            runNetDiag(measureBandwidth = false)
                        }
                    }) {
                        Text("保存并测试连接")
                    }
                    OutlinedButton(onClick = { scope.launch { refreshLocalCounts() } }) {
                        Text("刷新本地队列")
                    }
                }
                Button(
                    onClick = {
                        settingsStore.save(currentSettings())
                        syncSummaryText = "正在采集 UsageStats / 图标 / 指标 / 截屏并上传…"
                        scope.launch {
                            val r = SyncWorker.runOnce(context, captureTimedScreenshot = timedScreenshotEnabled)
                            syncSummaryText = buildString {
                                append("采集: 事件=${r.eventsCollected} 图标=${r.iconsCollected} 指标=${r.metricsCollected} 截屏=${r.screenshotsScanned}\n")
                                r.timedCapture?.let { append("定时截屏: ${it.detail}\n") }
                                append("同步: 事件=${r.eventsSynced} 实体=${r.entitiesSynced} 指标=${r.metricsSynced} 媒体=${r.assetsSynced}(秒传${r.assetsDeduped})")
                                if (r.errors.isNotEmpty()) append("\n错误: ${r.errors.joinToString("; ")}")
                            }
                            refreshLocalCounts()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("立即采集（含一次截屏）并全量同步")
                }
                Text(statusText, style = MaterialTheme.typography.bodyMedium)
                Text(syncSummaryText, style = MaterialTheme.typography.bodySmall)
                Text(localQueueStats, style = MaterialTheme.typography.bodySmall)
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("网络连接质量与 Tailscale 链路", style = MaterialTheme.typography.titleMedium)
                val diag = netDiag
                val modeLabel = when (diag?.tailscale?.mode) {
                    "direct" -> "🟢 Tailscale 直连 (Direct P2P)"
                    "relay" -> "🟡 Tailscale 中转 (Relay · DERP ${diag.tailscale.relay.uppercase()})"
                    "local" -> "🔵 本地回环连接"
                    else -> if (diag != null) "⚪ 非 Tailscale / 未匹配节点" else "⏳ 点击下方按钮检测直连/中转"
                }
                val modeColor = when (diag?.tailscale?.mode) {
                    "direct" -> Color(0xFF4ADE80)
                    "relay" -> Color(0xFFFBBF24)
                    "local" -> Color(0xFF38BDF8)
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Text(
                    text = modeLabel,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = modeColor,
                )
                if (diag != null) {
                    val ts = diag.tailscale
                    if (ts.peerName.isNotBlank() || ts.curAddr.isNotBlank() || ts.relay.isNotBlank()) {
                        val endpointDetail = buildString {
                            if (ts.peerName.isNotBlank()) append("节点=${ts.peerName} ")
                            if (ts.curAddr.isNotBlank()) append("直连端点=${ts.curAddr} ")
                            if (ts.relay.isNotBlank()) append("HomeDERP=${ts.relay}")
                        }.trim()
                        if (endpointDetail.isNotEmpty()) {
                            Text(endpointDetail, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Text(
                        text = String.format(
                            Locale.US,
                            "延时 RTT：最小 %.1f ms · 平均 %.1f ms（首包 %.1f ms）",
                            diag.minRttMs,
                            diag.avgRttMs,
                            diag.firstRttMs,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    val dlTxt = diag.downloadBps?.let { formatSpeed(it) } ?: "未测速"
                    val ulTxt = diag.uploadBps?.let { formatSpeed(it) } ?: "未测速"
                    Text(
                        text = "下行速度：$dlTxt\n上行速度：$ulTxt",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Text(netDiagStatus, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = {
                            settingsStore.save(currentSettings())
                            scope.launch { runNetDiag(measureBandwidth = true) }
                        },
                        enabled = !probingNet,
                    ) {
                        Text(if (probingNet) "测速中…" else "测速并检测直连/中转")
                    }
                    OutlinedButton(
                        onClick = { scope.launch { runNetDiag(measureBandwidth = false) } },
                        enabled = !probingNet,
                    ) {
                        Text("仅刷新延时")
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("后台 1 分钟定时采样服务 (Foreground Daemon)", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = if (daemonStatus.running) "🟢 常驻采集服务运行中（每 60s 采样与同步）" else "⚪ 常驻采集服务未运行",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (daemonStatus.running) Color(0xFF4ADE80) else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val lastTickTxt = if (daemonStatus.lastTickAtMs > 0) {
                    SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(daemonStatus.lastTickAtMs))
                } else {
                    "-"
                }
                Text(
                    text = "累计轮次：${daemonStatus.tickCount} · 成功定时截屏：${daemonStatus.capturedCount} 张 · 上次采样：$lastTickTxt\n最近截屏状态：${daemonStatus.lastCaptureDetail}",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (daemonStatus.lastError.isNotBlank()) {
                    Text("最近错误：${daemonStatus.lastError}", style = MaterialTheme.typography.bodySmall, color = Color(0xFFF87171))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        daemonEnabled = true
                        settingsStore.save(currentSettings())
                        KeeperDaemonService.start(context)
                    }) {
                        Text(if (daemonStatus.running) "重启 1 分钟服务" else "启动 1 分钟采样服务")
                    }
                    if (daemonStatus.running) {
                        OutlinedButton(onClick = {
                            daemonEnabled = false
                            settingsStore.save(currentSettings())
                            KeeperDaemonService.stop(context)
                        }) {
                            Text("停止服务")
                        }
                    }
                }
            }
        }

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("系统采集权限与防杀自检", style = MaterialTheme.typography.titleMedium)
                Text(
                    text = when {
                        !shizukuRunning -> "❌ Shizuku 服务：未启动（请先在 Shizuku App 内启动服务）"
                        shizukuGranted -> "✅ Shizuku 静默截屏权限：已授权"
                        else -> "⚠️ Shizuku 服务运行中，等待授予本应用权限"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (shizukuRunning && !shizukuGranted) {
                    Button(onClick = {
                        runCatching { Shizuku.requestPermission(1001) }
                    }) {
                        Text("授权 Shizuku 静默截屏权限")
                    }
                }
                Text(
                    text = if (usageGranted) "✅ 使用情况访问权限 (UsageStats)：已授权" else "❌ 使用情况访问权限：未授权",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (!usageGranted) {
                    OutlinedButton(onClick = {
                        context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
                    }) {
                        Text("前往开启使用情况访问权限")
                    }
                }
                Text(
                    text = if (mediaGranted) "✅ 媒体库读取权限 (截屏同步)：已授权" else "⚠️ 媒体库读取权限：未授权",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (!mediaGranted) {
                    OutlinedButton(onClick = {
                        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            Manifest.permission.READ_MEDIA_IMAGES
                        } else {
                            Manifest.permission.READ_EXTERNAL_STORAGE
                        }
                        mediaPermLauncher.launch(perm)
                    }) {
                        Text("授权读取截屏/相册")
                    }
                }
                Text(
                    text = if (batteryIgnored) "✅ 电池优化白名单：已允许后台运行" else "⚠️ 电池优化：建议加入白名单（ColorOS 防杀）",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (!batteryIgnored) {
                    OutlinedButton(onClick = {
                        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        context.startActivity(intent)
                    }) {
                        Text("申请电池优化白名单")
                    }
                }
            }
        }
    }
}

private fun hasUsageStatsPermission(context: Context): Boolean {
    val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
    val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        appOps.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
    } else {
        @Suppress("DEPRECATION")
        appOps.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
    }
    return mode == AppOpsManager.MODE_ALLOWED
}

private fun hasMediaPermission(context: Context): Boolean {
    val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_IMAGES
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    return ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
}

private fun isIgnoringBatteryOpt(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}

private fun formatSpeed(bps: Double): String {
    val mbps = bps * 8.0 / 1_000_000.0
    return if (bps >= 1024.0 * 1024.0) {
        String.format(Locale.US, "%.2f MB/s (%.1f Mbps)", bps / (1024.0 * 1024.0), mbps)
    } else {
        String.format(Locale.US, "%.1f KB/s (%.2f Mbps)", bps / 1024.0, mbps)
    }
}
