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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.mekcraft.everydaykeeper.core.ulid.Ulid
import com.mekcraft.everydaykeeper.data.local.AgentSettings
import com.mekcraft.everydaykeeper.data.local.SettingsStore
import com.mekcraft.everydaykeeper.data.remote.KeeperApiClient
import com.mekcraft.everydaykeeper.worker.SyncWorker
import kotlinx.coroutines.launch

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

    var statusText by remember { mutableStateOf("尚未检测连接") }
    var syncSummaryText by remember { mutableStateOf("等待手动或定时同步") }
    var usageGranted by remember { mutableStateOf(hasUsageStatsPermission(context)) }
    var mediaGranted by remember { mutableStateOf(hasMediaPermission(context)) }
    var batteryIgnored by remember { mutableStateOf(isIgnoringBatteryOpt(context)) }
    var localQueueStats by remember { mutableStateOf("加载中…") }

    val mediaPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> mediaGranted = granted }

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
    }

    LaunchedEffect(Unit) {
        refreshLocalCounts()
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
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = {
                        settingsStore.save(
                            AgentSettings(baseUrl, authToken, deviceId, deviceName, wifiOnlyMedia)
                        )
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
                        settingsStore.save(
                            AgentSettings(baseUrl, authToken, deviceId, deviceName, wifiOnlyMedia)
                        )
                        syncSummaryText = "正在采集 UsageStats / 图标 / 指标 / 截屏并上传…"
                        scope.launch {
                            val r = SyncWorker.runOnce(context)
                            syncSummaryText = buildString {
                                append("采集: 事件=${r.eventsCollected} 图标=${r.iconsCollected} 指标=${r.metricsCollected} 截屏=${r.screenshotsScanned}\n")
                                append("同步: 事件=${r.eventsSynced} 实体=${r.entitiesSynced} 指标=${r.metricsSynced} 媒体=${r.assetsSynced}(秒传${r.assetsDeduped})")
                                if (r.errors.isNotEmpty()) append("\n错误: ${r.errors.joinToString("; ")}")
                            }
                            refreshLocalCounts()
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("立即采集并全量同步")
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
                Text("系统采集权限与防杀自检", style = MaterialTheme.typography.titleMedium)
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
