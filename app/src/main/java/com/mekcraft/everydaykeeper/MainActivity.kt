package com.mekcraft.everydaykeeper

import android.Manifest
import android.app.AppOpsManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import android.net.ConnectivityManager
import android.net.Network
import com.mekcraft.everydaykeeper.collector.ShizukuScreenshotBridge
import com.mekcraft.everydaykeeper.collector.TimedScreenshotCollector
import com.mekcraft.everydaykeeper.core.category.AppClassifier
import com.mekcraft.everydaykeeper.core.model.NetworkDiagnosticResult
import com.mekcraft.everydaykeeper.data.local.AgentSettings
import com.mekcraft.everydaykeeper.data.local.KeeperDatabase
import com.mekcraft.everydaykeeper.data.local.LocalAssetEntity
import com.mekcraft.everydaykeeper.data.local.SettingsStore
import com.mekcraft.everydaykeeper.data.remote.KeeperApiClient
import com.mekcraft.everydaykeeper.data.remote.RouteManager
import java.io.File
import com.mekcraft.everydaykeeper.ui.screens.CaptureScreen
import com.mekcraft.everydaykeeper.ui.screens.NetworkScreen
import com.mekcraft.everydaykeeper.ui.screens.QueueCounts
import com.mekcraft.everydaykeeper.ui.screens.SettingsScreen
import com.mekcraft.everydaykeeper.ui.screens.TodayAppStat
import com.mekcraft.everydaykeeper.ui.screens.TodayCategoryStat
import com.mekcraft.everydaykeeper.ui.screens.TodayScreen
import com.mekcraft.everydaykeeper.ui.screens.TodayTimelineBlock
import com.mekcraft.everydaykeeper.ui.screens.TodayUiModel
import com.mekcraft.everydaykeeper.ui.theme.KeeperColors
import com.mekcraft.everydaykeeper.ui.theme.KeeperTheme
import com.mekcraft.everydaykeeper.worker.DaemonStateHolder
import com.mekcraft.everydaykeeper.worker.KeeperDaemonService
import com.mekcraft.everydaykeeper.worker.SyncWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import rikka.shizuku.Shizuku
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            KeeperTheme {
                KeeperMainScaffold()
            }
        }
    }
}

private data class NavDestination(
    val label: String,
    val icon: ImageVector,
)

@Composable
private fun KeeperMainScaffold() {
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

    var selectedTab by remember { mutableIntStateOf(0) }
    var serverStatusText by remember { mutableStateOf("尚未检测服务端连接") }
    var syncSummaryText by remember { mutableStateOf("") }
    var syncing by remember { mutableStateOf(false) }

    var usageGranted by remember { mutableStateOf(hasUsageStatsPermission(context)) }
    var mediaGranted by remember { mutableStateOf(hasMediaPermission(context)) }
    var notifGranted by remember { mutableStateOf(hasNotifPermission(context)) }
    var batteryIgnored by remember { mutableStateOf(isIgnoringBatteryOpt(context)) }
    var shizukuRunning by remember { mutableStateOf(ShizukuScreenshotBridge.isShizukuAvailable()) }
    var shizukuGranted by remember { mutableStateOf(ShizukuScreenshotBridge.hasShizukuPermission()) }

    val daemonStatus by DaemonStateHolder.state.collectAsState()
    val routeState by RouteManager.state.collectAsState()
    var queueCounts by remember { mutableStateOf(QueueCounts()) }
    var pendingAssets by remember { mutableStateOf<List<LocalAssetEntity>>(emptyList()) }
    var todayModel by remember { mutableStateOf(TodayUiModel()) }
    var netDiag by remember { mutableStateOf<NetworkDiagnosticResult?>(null) }
    var netDiagStatus by remember { mutableStateOf("等待链路检测") }
    var probingNet by remember { mutableStateOf(false) }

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

    val mediaPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> mediaGranted = granted }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        notifGranted = granted
        if (daemonEnabled) KeeperDaemonService.start(context)
    }

    DisposableEffect(Unit) {
        val permListener = Shizuku.OnRequestPermissionResultListener { _, grantResult ->
            shizukuRunning = ShizukuScreenshotBridge.isShizukuAvailable()
            shizukuGranted = grantResult == PackageManager.PERMISSION_GRANTED
        }
        val binderReceivedListener = Shizuku.OnBinderReceivedListener {
            shizukuRunning = true
            shizukuGranted = ShizukuScreenshotBridge.hasShizukuPermission()
        }
        val binderDeadListener = Shizuku.OnBinderDeadListener {
            shizukuRunning = false
            shizukuGranted = false
        }
        Shizuku.addRequestPermissionResultListener(permListener)
        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val netCb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                scope.launch { RouteManager.probeAll(context, currentSettings(), force = true) }
            }
            override fun onLost(network: Network) {
                scope.launch { RouteManager.probeAll(context, currentSettings(), force = true) }
            }
        }
        runCatching { cm?.registerDefaultNetworkCallback(netCb) }

        onDispose {
            Shizuku.removeRequestPermissionResultListener(permListener)
            Shizuku.removeBinderReceivedListener(binderReceivedListener)
            Shizuku.removeBinderDeadListener(binderDeadListener)
            runCatching { cm?.unregisterNetworkCallback(netCb) }
        }
    }

    suspend fun refreshDashboardState() {
        usageGranted = hasUsageStatsPermission(context)
        mediaGranted = hasMediaPermission(context)
        notifGranted = hasNotifPermission(context)
        batteryIgnored = isIgnoringBatteryOpt(context)
        shizukuRunning = ShizukuScreenshotBridge.isShizukuAvailable()
        shizukuGranted = ShizukuScreenshotBridge.hasShizukuPermission()

        val dao = app.database.dao()
        queueCounts = QueueCounts(
            events = dao.countUnsyncedEvents(),
            metrics = dao.countUnsyncedMetrics(),
            entities = dao.countUnsyncedEntities(),
            assets = dao.countUnsyncedAssets(),
        )
        pendingAssets = dao.getUnsyncedAssetsRecent(60)
        todayModel = loadLocalTodayInsights(context, app.database)
    }

    suspend fun runNetDiag(measureBandwidth: Boolean) {
        if (probingNet) return
        probingNet = true
        netDiagStatus = if (measureBandwidth) "正在进行 256KB 上下行测速与多链路探测…" else "正在检测延时与直连状态…"
        try {
            val activeUrl = RouteManager.resolveBaseUrl(context, currentSettings())
            apiClient.probeNetwork(activeUrl, authToken, measureBandwidth = measureBandwidth).fold(
                onSuccess = { diag ->
                    netDiag = diag
                    val tStr = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(diag.measuredAtMs))
                    netDiagStatus = "检测时间 $tStr"
                },
                onFailure = { err ->
                    netDiagStatus = "探测失败：${err.message}"
                },
            )
        } finally {
            probingNet = false
        }
    }

    suspend fun testConnection() {
        serverStatusText = "正在检测 /api/v1/status …"
        val activeUrl = RouteManager.resolveBaseUrl(context, currentSettings())
        apiClient.getStatus(activeUrl, authToken).fold(
            onSuccess = { st ->
                serverStatusText = "在线 · v${st.version} · 事件 ${st.counts["window_events"] ?: 0} · 快照 ${st.counts["assets"] ?: 0}"
            },
            onFailure = { err ->
                serverStatusText = "连接失败：${err.message}"
            },
        )
    }

    LaunchedEffect(Unit) {
        refreshDashboardState()
        if (daemonEnabled && !daemonStatus.running) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotifPermission(context)) {
                notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                KeeperDaemonService.start(context)
            }
        }
        if (authToken.isNotBlank()) {
            RouteManager.probeAll(context, currentSettings(), force = true)
            testConnection()
            runNetDiag(measureBandwidth = false)
        }
    }

    LaunchedEffect(daemonStatus.tickCount) {
        if (daemonStatus.tickCount > 0) {
            refreshDashboardState()
        }
    }

    val destinations = remember {
        listOf(
            NavDestination("今日", Icons.Rounded.Dashboard),
            NavDestination("采样", Icons.Rounded.CameraAlt),
            NavDestination("链路", Icons.Rounded.Hub),
            NavDestination("设置", Icons.Rounded.Settings),
        )
    }

    Scaffold(
        containerColor = KeeperColors.Canvas,
        bottomBar = {
            NavigationBar(
                containerColor = KeeperColors.Surface,
                contentColor = KeeperColors.TextPrimary,
            ) {
                destinations.forEachIndexed { idx, dest ->
                    NavigationBarItem(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        icon = { Icon(dest.icon, contentDescription = dest.label) },
                        label = { Text(dest.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = KeeperColors.Indigo,
                            selectedTextColor = KeeperColors.Indigo,
                            indicatorColor = KeeperColors.Indigo.copy(alpha = 0.16f),
                            unselectedIconColor = KeeperColors.TextMuted,
                            unselectedTextColor = KeeperColors.TextMuted,
                        ),
                    )
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            when (selectedTab) {
                0 -> TodayScreen(
                    model = todayModel,
                    daemonStatus = daemonStatus,
                    netDiag = netDiag,
                    onRefresh = {
                        scope.launch {
                            refreshDashboardState()
                            if (authToken.isNotBlank()) runNetDiag(measureBandwidth = false)
                        }
                    },
                    onJumpNetwork = { selectedTab = 2 },
                )

                1 -> CaptureScreen(
                    daemonStatus = daemonStatus,
                    timedScreenshotEnabled = timedScreenshotEnabled,
                    wifiOnlyMedia = wifiOnlyMedia,
                    shizukuRunning = shizukuRunning,
                    shizukuGranted = shizukuGranted,
                    queueCounts = queueCounts,
                    pendingAssets = pendingAssets,
                    syncSummaryText = syncSummaryText,
                    syncing = syncing,
                    onToggleDaemon = { enable ->
                        daemonEnabled = enable
                        settingsStore.save(currentSettings())
                        if (enable) KeeperDaemonService.start(context) else KeeperDaemonService.stop(context)
                    },
                    onToggleTimedScreenshot = { enabled ->
                        timedScreenshotEnabled = enabled
                        settingsStore.save(currentSettings())
                    },
                    onToggleWifiOnly = { enabled ->
                        wifiOnlyMedia = enabled
                        settingsStore.save(currentSettings())
                    },
                    onRequestShizuku = { runCatching { Shizuku.requestPermission(1001) } },
                    onSyncNow = {
                        if (!syncing) {
                            settingsStore.save(currentSettings())
                            scope.launch {
                                syncing = true
                                syncSummaryText = "正在执行本轮采集与上传…"
                                try {
                                    val r = SyncWorker.runOnce(context, captureTimedScreenshot = timedScreenshotEnabled)
                                    syncSummaryText = buildString {
                                        append("采集：事件 ${r.eventsCollected} · 图标 ${r.iconsCollected} · 指标 ${r.metricsCollected} · 截屏 ${r.screenshotsScanned}")
                                        r.timedCapture?.let { append("\n定时截屏：${it.detail}") }
                                        append("\n已同步：事件 ${r.eventsSynced} · 指标 ${r.metricsSynced} · 实体 ${r.entitiesSynced} · 媒体 ${r.assetsSynced}(秒传 ${r.assetsDeduped})")
                                        if (r.errors.isNotEmpty()) append("\n错误：${r.errors.joinToString("; ")}")
                                    }
                                    refreshDashboardState()
                                } finally {
                                    syncing = false
                                }
                            }
                        }
                    },
                    onDeletePendingAsset = { asset ->
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                app.database.dao().deleteAssetById(asset.id)
                                runCatching {
                                    val u = Uri.parse(asset.contentUri)
                                    val shotsDir = File(context.filesDir, TimedScreenshotCollector.SHOT_DIR_NAME).canonicalPath
                                    if (u.scheme == "file" && u.path != null) {
                                        val f = File(u.path!!)
                                        if (f.canonicalPath.startsWith(shotsDir)) f.delete()
                                    }
                                }
                            }
                            refreshDashboardState()
                        }
                    },
                )

                2 -> NetworkScreen(
                    deviceName = deviceName,
                    serverStatusText = serverStatusText,
                    routeState = routeState,
                    netDiag = netDiag,
                    netDiagStatus = netDiagStatus,
                    probing = probingNet,
                    onProbeRoutes = {
                        scope.launch {
                            RouteManager.probeAll(context, currentSettings(), force = true)
                            testConnection()
                            runNetDiag(measureBandwidth = false)
                        }
                    },
                    onSelectRoute = { routeId ->
                        RouteManager.setPinnedRoute(routeId)
                        scope.launch {
                            testConnection()
                            runNetDiag(measureBandwidth = false)
                        }
                    },
                    onRunSpeedTest = {
                        settingsStore.save(currentSettings())
                        scope.launch {
                            RouteManager.probeAll(context, currentSettings(), force = true)
                            testConnection()
                            runNetDiag(measureBandwidth = true)
                        }
                    },
                    onRunPingOnly = {
                        scope.launch {
                            RouteManager.probeAll(context, currentSettings(), force = true)
                            testConnection()
                            runNetDiag(measureBandwidth = false)
                        }
                    },
                )

                3 -> SettingsScreen(
                    baseUrl = baseUrl,
                    authToken = authToken,
                    deviceId = deviceId,
                    deviceName = deviceName,
                    connectionStatus = serverStatusText,
                    usageGranted = usageGranted,
                    shizukuRunning = shizukuRunning,
                    shizukuGranted = shizukuGranted,
                    mediaGranted = mediaGranted,
                    notifGranted = notifGranted,
                    batteryIgnored = batteryIgnored,
                    onBaseUrlChange = { baseUrl = it },
                    onAuthTokenChange = { authToken = it },
                    onDeviceIdChange = { deviceId = it },
                    onDeviceNameChange = { deviceName = it },
                    onSaveAndTest = {
                        settingsStore.save(currentSettings())
                        scope.launch {
                            testConnection()
                            runNetDiag(measureBandwidth = false)
                        }
                    },
                    onGrantUsage = { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) },
                    onGrantShizuku = { runCatching { Shizuku.requestPermission(1001) } },
                    onGrantMedia = {
                        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            Manifest.permission.READ_MEDIA_IMAGES
                        } else {
                            Manifest.permission.READ_EXTERNAL_STORAGE
                        }
                        mediaPermLauncher.launch(perm)
                    },
                    onGrantNotif = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onGrantBattery = {
                        val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        context.startActivity(intent)
                    },
                )
            }
        }
    }
}

private suspend fun loadLocalTodayInsights(context: Context, db: KeeperDatabase): TodayUiModel =
    withContext(Dispatchers.IO) {
        val dao = db.dao()
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dayStart = cal.timeInMillis
        val nowMs = System.currentTimeMillis()

        val events = dao.getEventsBetween(dayStart, nowMs).filter { !it.isIdle }
        val pickupSamples = dao.getMetricsBetween("usage.pickups", dayStart, nowMs)
        val pickups = pickupSamples.sumOf { it.value.toInt() }

        val iconMap = mutableMapOf<String, String>()
        val labelMap = mutableMapOf<String, String>()
        val json = Json { ignoreUnknownKeys = true }
        for (ent in dao.getEntitiesByKind("app_info")) {
            runCatching {
                val obj = json.parseToJsonElement(ent.dataJson).jsonObject
                val ico = obj["icon_data_url"]?.jsonPrimitive?.content
                val lbl = obj["app_label"]?.jsonPrimitive?.content
                val k = ent.externalKey.lowercase()
                if (!ico.isNullOrBlank()) iconMap[k] = ico
                if (!lbl.isNullOrBlank()) labelMap[k] = lbl
            }
        }

        val hourly = LongArray(24)
        val byPkg = mutableMapOf<String, Long>()
        val pkgLabels = mutableMapOf<String, String>()
        var totalMs = 0L

        for (ev in events) {
            val dur = ev.durationMs.coerceAtLeast(0L)
            totalMs += dur
            byPkg[ev.processName] = (byPkg[ev.processName] ?: 0L) + dur
            if (!ev.appLabel.isNullOrBlank()) pkgLabels[ev.processName] = ev.appLabel

            val c = Calendar.getInstance().apply { timeInMillis = ev.startAt }
            val hr = c.get(Calendar.HOUR_OF_DAY).coerceIn(0, 23)
            hourly[hr] += dur
        }

        val appList = byPkg.entries
            .sortedByDescending { it.value }
            .map { (pkg, dur) ->
                val lbl = labelMap[pkg.lowercase()] ?: pkgLabels[pkg] ?: pkg
                TodayAppStat(
                    packageName = pkg,
                    label = lbl,
                    category = AppClassifier.classify(pkg, lbl),
                    durationMs = dur,
                    iconDataUrl = iconMap[pkg.lowercase()],
                )
            }

        val catTotals = mutableMapOf<com.mekcraft.everydaykeeper.core.category.AppCategory, Long>()
        for (app in appList) {
            catTotals[app.category] = (catTotals[app.category] ?: 0L) + app.durationMs
        }
        val denom = totalMs.coerceAtLeast(1L).toFloat()
        val categories = catTotals.entries
            .sortedByDescending { it.value }
            .map { (cat, dur) ->
                TodayCategoryStat(
                    category = cat,
                    durationMs = dur,
                    sharePct = (dur.toFloat() / denom) * 100f,
                )
            }

        // Live battery snapshot directly from sticky intent
        val batIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val batPct = batIntent?.let {
            val lvl = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scl = it.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (lvl >= 0 && scl > 0) (lvl * 100) / scl else null
        }
        val batStatus = batIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = batStatus == BatteryManager.BATTERY_STATUS_CHARGING || batStatus == BatteryManager.BATTERY_STATUS_FULL

        val timelineBlocks = mutableListOf<TodayTimelineBlock>()
        for (ev in events.sortedBy { it.startAt }) {
            val lbl = labelMap[ev.processName.lowercase()] ?: ev.appLabel ?: ev.processName
            val cat = AppClassifier.classify(ev.processName, lbl)
            val ico = iconMap[ev.processName.lowercase()]
            val prev = timelineBlocks.lastOrNull()
            if (prev != null &&
                prev.packageName == ev.processName &&
                prev.isIdle == ev.isIdle &&
                ev.startAt - prev.endAt <= 60_000L
            ) {
                val mergedEnd = maxOf(prev.endAt, ev.endAt)
                timelineBlocks[timelineBlocks.lastIndex] = prev.copy(
                    endAt = mergedEnd,
                    durationMs = prev.durationMs + ev.durationMs.coerceAtLeast(0L),
                )
            } else {
                timelineBlocks.add(
                    TodayTimelineBlock(
                        startAt = ev.startAt,
                        endAt = ev.endAt,
                        durationMs = ev.durationMs.coerceAtLeast(0L),
                        packageName = ev.processName,
                        label = lbl,
                        category = cat,
                        isIdle = ev.isIdle,
                        iconDataUrl = ico,
                    )
                )
            }
        }

        TodayUiModel(
            dayStartMs = dayStart,
            nowMs = nowMs,
            totalActiveMs = totalMs,
            pickupsCount = pickups,
            appCount = appList.size,
            batteryPct = batPct,
            batteryCharging = charging,
            hourlyMs = hourly,
            categories = categories,
            topApps = appList,
            timelineBlocks = timelineBlocks,
        )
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

private fun hasNotifPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}

private fun isIgnoringBatteryOpt(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}
