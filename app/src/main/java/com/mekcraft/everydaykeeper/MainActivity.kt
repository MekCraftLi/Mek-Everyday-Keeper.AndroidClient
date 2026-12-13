package com.mekcraft.everydaykeeper

import android.Manifest
import android.app.AppOpsManager
import android.content.ClipData
import android.content.ClipboardManager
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
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.toArgb
import androidx.core.view.WindowCompat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import com.mekcraft.everydaykeeper.collector.BleLockController
import com.mekcraft.everydaykeeper.collector.BleLockScanner
import com.mekcraft.everydaykeeper.collector.LockUnlockResult
import com.mekcraft.everydaykeeper.collector.ShizukuScreenshotBridge
import com.mekcraft.everydaykeeper.collector.TimedScreenshotCollector
import com.mekcraft.everydaykeeper.collector.UsageCollector
import com.mekcraft.everydaykeeper.core.blelock.BleLockCrypto
import com.mekcraft.everydaykeeper.core.blelock.BleLockFrameBuilder
import com.mekcraft.everydaykeeper.core.blelock.BleLockProtocolAnalyzer
import com.mekcraft.everydaykeeper.core.blelock.BleLockReport
import com.mekcraft.everydaykeeper.core.blelock.BleLockReportGenerator
import com.mekcraft.everydaykeeper.core.blelock.BtsnoopAnalysisResult
import com.mekcraft.everydaykeeper.core.blelock.BtsnoopParser
import com.mekcraft.everydaykeeper.core.blelock.GattInspectionResult
import com.mekcraft.everydaykeeper.core.blelock.LockProtocol
import com.mekcraft.everydaykeeper.core.category.AppClassifier
import com.mekcraft.everydaykeeper.core.model.JournalEntryPayload
import com.mekcraft.everydaykeeper.core.model.NetworkDiagnosticResult
import com.mekcraft.everydaykeeper.core.ulid.Ulid
import com.mekcraft.everydaykeeper.data.local.AgentSettings
import com.mekcraft.everydaykeeper.data.local.KeeperDatabase
import com.mekcraft.everydaykeeper.data.local.LocalAssetEntity
import com.mekcraft.everydaykeeper.data.local.LocalMetricEntity
import com.mekcraft.everydaykeeper.data.local.SavedLockKey
import com.mekcraft.everydaykeeper.data.local.SavedLockKeyStore
import com.mekcraft.everydaykeeper.data.local.SettingsStore
import com.mekcraft.everydaykeeper.data.local.UnlockLogEntry
import com.mekcraft.everydaykeeper.data.remote.NetworkClientProvider
import com.mekcraft.everydaykeeper.data.remote.RouteManager
import java.io.File
import com.mekcraft.everydaykeeper.ui.apps.AppsHubScreen
import com.mekcraft.everydaykeeper.ui.apps.AppsHubSummary
import com.mekcraft.everydaykeeper.ui.apps.journal.JournalEditorScreen
import com.mekcraft.everydaykeeper.ui.apps.journal.JournalHomeScreen
import com.mekcraft.everydaykeeper.ui.apps.journal.JournalRepository
import com.mekcraft.everydaykeeper.ui.apps.manga.MangaDetailScreen
import com.mekcraft.everydaykeeper.ui.apps.manga.MangaLibraryScreen
import com.mekcraft.everydaykeeper.ui.apps.manga.MangaReaderScreen
import com.mekcraft.everydaykeeper.ui.apps.manga.MangaStore
import com.mekcraft.everydaykeeper.ui.navigation.AppSubRoute
import com.mekcraft.everydaykeeper.ui.screens.CaptureScreen
import com.mekcraft.everydaykeeper.ui.screens.LockAnalysisScreen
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
        @Suppress("DEPRECATION")
        window.statusBarColor = KeeperColors.Canvas.toArgb()
        @Suppress("DEPRECATION")
        window.navigationBarColor = KeeperColors.Surface.toArgb()
        val insets = WindowCompat.getInsetsController(window, window.decorView)
        insets.isAppearanceLightStatusBars = true
        insets.isAppearanceLightNavigationBars = true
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
    val lockKeyStore = remember { SavedLockKeyStore(context) }
    val apiClient = remember { NetworkClientProvider.apiClient }
    val journalRepo = remember { JournalRepository(context) }
    val mangaStore = remember { MangaStore() }
    val subRouteStack = remember { mutableStateListOf<AppSubRoute>() }
    var editingJournalEntry by remember { mutableStateOf<JournalEntryPayload?>(null) }
    var journalRefreshSignal by remember { mutableIntStateOf(0) }
    var journalCount by remember { mutableStateOf<Int?>(null) }
    val scope = rememberCoroutineScope()

    fun pushRoute(route: AppSubRoute) {
        subRouteStack.add(route)
    }

    fun popRoute() {
        if (subRouteStack.isNotEmpty()) {
            subRouteStack.removeAt(subRouteStack.lastIndex)
        }
    }

    BackHandler(enabled = subRouteStack.isNotEmpty()) {
        popRoute()
    }

    val initial = remember { settingsStore.load() }
    var baseUrl by remember { mutableStateOf(initial.baseUrl) }
    var authToken by remember { mutableStateOf(initial.authToken) }
    var deviceId by remember { mutableStateOf(initial.deviceId) }
    var deviceName by remember { mutableStateOf(initial.deviceName) }
    var wifiOnlyMedia by remember { mutableStateOf(initial.wifiOnlyMedia) }
    var timedScreenshotEnabled by remember { mutableStateOf(initial.timedScreenshotEnabled) }
    var albumSyncEnabled by remember { mutableStateOf(initial.albumSyncEnabled) }
    var daemonEnabled by remember { mutableStateOf(initial.daemonEnabled) }

    var selectedTab by remember { mutableIntStateOf(0) }
    var serverStatusText by remember { mutableStateOf("尚未检测服务端连接") }
    var syncSummaryText by remember { mutableStateOf("") }
    var syncing by remember { mutableStateOf(false) }

    var usageGranted by remember { mutableStateOf(hasUsageStatsPermission(context)) }
    var mediaGranted by remember { mutableStateOf(hasMediaPermission(context)) }
    var notifGranted by remember { mutableStateOf(hasNotifPermission(context)) }
    var batteryIgnored by remember { mutableStateOf(isIgnoringBatteryOpt(context)) }
    var bleGranted by remember { mutableStateOf(BleLockScanner.hasBlePermissions(context)) }
    var bluetoothEnabled by remember { mutableStateOf(BleLockScanner.isBluetoothEnabled(context)) }
    var shizukuRunning by remember { mutableStateOf(ShizukuScreenshotBridge.isShizukuAvailable()) }
    var shizukuGranted by remember { mutableStateOf(ShizukuScreenshotBridge.hasShizukuPermission()) }

    val daemonStatus by DaemonStateHolder.state.collectAsState()
    val routeState by RouteManager.state.collectAsState()
    val bleScanState by BleLockScanner.state.collectAsState()
    var savedLockKeys by remember { mutableStateOf(lockKeyStore.loadAll()) }
    var unlockLogs by remember { mutableStateOf(lockKeyStore.loadUnlockLogs()) }
    var unlockingKeyId by remember { mutableStateOf<String?>(null) }
    var lastUnlockResult by remember { mutableStateOf<LockUnlockResult?>(null) }
    var inspectingGattAddr by remember { mutableStateOf<String?>(null) }
    var gattResult by remember { mutableStateOf<GattInspectionResult?>(null) }
    var btsnoopResult by remember { mutableStateOf<BtsnoopAnalysisResult?>(null) }
    var shizukuBtDiag by remember { mutableStateOf<String?>(null) }
    var bleBusyMsg by remember { mutableStateOf<String?>(null) }
    var savedLockReports by remember { mutableStateOf<List<BleLockReport>>(emptyList()) }
    var pendingSnoopKeys by remember { mutableStateOf<Pair<String?, String?>>(null to null) }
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
        albumSyncEnabled = albumSyncEnabled,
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

    val blePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        bleGranted = BleLockScanner.hasBlePermissions(context)
        bluetoothEnabled = BleLockScanner.isBluetoothEnabled(context)
    }

    val btsnoopPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            bleBusyMsg = "正在解析导入的 HCI Snoop 蓝牙抓包日志…"
            try {
                val (aesHex, sm4Hex) = pendingSnoopKeys
                val aesBytes = aesHex?.let { BleLockCrypto.parseAesKeyString(it) }
                val sm4Bytes = sm4Hex?.let { BleLockCrypto.parseAesKeyString(it) }
                val fileName = resolveDisplayName(context, uri) ?: "btsnoop_hci.log"
                val parsed = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(uri)?.use { inp ->
                        BtsnoopParser.parse(inp, sourceName = fileName, aesKeyBytes = aesBytes, sm4KeyBytes = sm4Bytes)
                    }
                }
                if (parsed != null) {
                    btsnoopResult = parsed
                    Toast.makeText(context, "解析完成：重组 ${parsed.reassembledFrames} 条协议帧", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "无法读取所选文件", Toast.LENGTH_SHORT).show()
                }
            } catch (t: Throwable) {
                Toast.makeText(context, "解析失败：${t.message}", Toast.LENGTH_LONG).show()
            } finally {
                bleBusyMsg = null
            }
        }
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
            BleLockScanner.stopScan(context)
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
        bleGranted = BleLockScanner.hasBlePermissions(context)
        bluetoothEnabled = BleLockScanner.isBluetoothEnabled(context)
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
        savedLockReports = withContext(Dispatchers.IO) {
            BleLockReportGenerator.loadSavedReports(dao)
        }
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

    val activeSubRoute = subRouteStack.lastOrNull()

    // Auto-start BLE nearby lock detection when entering the Door Lock sub-screen with saved keys
    LaunchedEffect(activeSubRoute, bleGranted, savedLockKeys.size) {
        if (activeSubRoute == AppSubRoute.LockAnalysis && bleGranted && savedLockKeys.isNotEmpty() && !bleScanState.scanning && unlockingKeyId == null) {
            bluetoothEnabled = BleLockScanner.isBluetoothEnabled(context)
            if (bluetoothEnabled) {
                BleLockScanner.startScan(context)
            }
        }
    }

    val destinations = remember {
        listOf(
            NavDestination("今日", Icons.Rounded.Dashboard),
            NavDestination("应用", Icons.Rounded.Apps),
            NavDestination("守护", Icons.Rounded.Shield),
            NavDestination("设置", Icons.Rounded.Settings),
        )
    }

    Scaffold(
        containerColor = KeeperColors.Canvas,
        bottomBar = {
            if (activeSubRoute == null) {
                Column(modifier = Modifier.fillMaxWidth().background(KeeperColors.Surface)) {
                    HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.Border)
                    NavigationBar(
                        containerColor = KeeperColors.Surface,
                        contentColor = KeeperColors.TextPrimary,
                        tonalElevation = 0.dp,
                    ) {
                        destinations.forEachIndexed { idx, dest ->
                            NavigationBarItem(
                                selected = selectedTab == idx,
                                onClick = { selectedTab = idx },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = KeeperColors.Primary,
                                    selectedTextColor = KeeperColors.Primary,
                                    indicatorColor = KeeperColors.PrimarySoft,
                                    unselectedIconColor = KeeperColors.TextMuted,
                                    unselectedTextColor = KeeperColors.TextMuted,
                                ),
                            )
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (activeSubRoute != null) {
                when (activeSubRoute) {
                    AppSubRoute.JournalHome -> JournalHomeScreen(
                        repository = journalRepo,
                        refreshSignal = journalRefreshSignal,
                        onBack = { popRoute() },
                        onCreateNew = {
                            editingJournalEntry = null
                            pushRoute(AppSubRoute.JournalEditor(null))
                        },
                        onEditEntry = { entry ->
                            editingJournalEntry = entry
                            pushRoute(AppSubRoute.JournalEditor(entry.id))
                        },
                        onEntriesLoaded = { cnt -> journalCount = cnt },
                    )

                    is AppSubRoute.JournalEditor -> JournalEditorScreen(
                        repository = journalRepo,
                        editingEntry = editingJournalEntry?.takeIf { it.id == activeSubRoute.entryId },
                        onBack = { popRoute() },
                        onSaved = {
                            journalRefreshSignal++
                            popRoute()
                        },
                    )

                    AppSubRoute.MangaRoot -> MangaLibraryScreen(
                        store = mangaStore,
                        onBack = { popRoute() },
                        onOpenManga = { mangaId -> pushRoute(AppSubRoute.MangaDetail(mangaId)) },
                        onOpenReader = { mangaId, chapterId -> pushRoute(AppSubRoute.MangaReader(mangaId, chapterId)) },
                    )

                    is AppSubRoute.MangaDetail -> MangaDetailScreen(
                        store = mangaStore,
                        mangaId = activeSubRoute.mangaId,
                        onBack = { popRoute() },
                        onStartReading = { mangaId, chapterId -> pushRoute(AppSubRoute.MangaReader(mangaId, chapterId)) },
                    )

                    is AppSubRoute.MangaReader -> MangaReaderScreen(
                        store = mangaStore,
                        mangaId = activeSubRoute.mangaId,
                        initialChapterId = activeSubRoute.chapterId,
                        onBack = { popRoute() },
                    )

                    AppSubRoute.LockAnalysis -> Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(KeeperColors.Surface)
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(onClick = { popRoute() }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "返回应用",
                                    tint = KeeperColors.TextPrimary,
                                )
                            }
                            Text(
                                text = "蓝牙门锁",
                                style = MaterialTheme.typography.titleMedium,
                                color = KeeperColors.TextPrimary,
                            )
                        }
                        HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.Border)
                        Box(modifier = Modifier.weight(1f)) {
                            LockAnalysisScreen(
                    blePermGranted = bleGranted,
                    bluetoothEnabled = bluetoothEnabled,
                    shizukuReady = shizukuRunning && shizukuGranted,
                    scanState = bleScanState,
                    savedKeys = savedLockKeys,
                    unlockLogs = unlockLogs,
                    unlockingKeyId = unlockingKeyId,
                    lastUnlockResult = lastUnlockResult,
                    inspectingAddress = inspectingGattAddr,
                    gattResult = gattResult,
                    btsnoopResult = btsnoopResult,
                    shizukuDiagText = shizukuBtDiag,
                    busyMessage = bleBusyMsg,
                    savedReports = savedLockReports,
                    onRequestBlePerm = {
                        blePermLauncher.launch(BleLockScanner.requiredBlePermissions())
                    },
                    onToggleScan = {
                        bluetoothEnabled = BleLockScanner.isBluetoothEnabled(context)
                        if (bleScanState.scanning) {
                            BleLockScanner.stopScan(context)
                        } else {
                            BleLockScanner.startScan(context)
                        }
                    },
                    onSaveLockKey = { labelInput, macInput, rawData ->
                        val cred = BleLockProtocolAnalyzer.decodeCredential(rawData)
                        if (!cred.valid || (cred.protocol != LockProtocol.TTLOCK && cred.protocol != LockProtocol.ZFLK)) {
                            cred.error ?: "仅支持有效的 TTLock Base64 或 ZFLK Hex lockData"
                        } else {
                            val resolvedMac = (cred.lockMac?.takeIf { it.isNotBlank() } ?: macInput.trim().uppercase())
                            if (resolvedMac.isBlank()) {
                                "ZFLK 凭证需填写门锁 MAC 地址（如 AA:BB:CC:DD:EE:FF）"
                            } else {
                                val ttMat = if (cred.protocol == LockProtocol.TTLOCK) {
                                    BleLockFrameBuilder.parseTtlockKeyMaterial(rawData).getOrNull()
                                } else {
                                    null
                                }
                                val entry = SavedLockKey(
                                    id = Ulid.generate(),
                                    label = labelInput.trim().ifBlank { ttMat?.modelNum ?: "门锁 ${resolvedMac.takeLast(8)}" },
                                    lockMac = resolvedMac,
                                    protocol = cred.protocol,
                                    lockData = rawData.trim(),
                                    aesKeyHex = cred.extractedAesKeyHex,
                                    validFromMs = cred.validFromMs,
                                    validUntilMs = cred.validUntilMs,
                                    isAdmin = ttMat?.adminPwdNum != null,
                                )
                                savedLockKeys = lockKeyStore.upsert(entry)
                                Toast.makeText(context, "已保存本地门锁钥匙：${entry.label}", Toast.LENGTH_SHORT).show()
                                null
                            }
                        }
                    },
                    onDeleteLockKey = { key ->
                        savedLockKeys = lockKeyStore.delete(key.id)
                    },
                    onUnlockSavedKey = { key, discoveredAddr ->
                        if (unlockingKeyId == null) {
                            scope.launch {
                                unlockingKeyId = key.id
                                bleBusyMsg = "准备蓝牙开锁：${key.label}…"
                                try {
                                    val unlockedAt = System.currentTimeMillis()
                                    val res = BleLockController.unlock(
                                        context = context,
                                        savedKey = key,
                                        overrideBleAddress = discoveredAddr,
                                        onProgress = { msg -> bleBusyMsg = msg },
                                    )
                                    lastUnlockResult = res

                                    // 1. Persist local unlock timestamp log immediately
                                    val logEntry = UnlockLogEntry(
                                        id = Ulid.generate(unlockedAt),
                                        lockLabel = key.label,
                                        lockMac = res.lockMac,
                                        protocol = res.protocol,
                                        unlockedAtMs = unlockedAt,
                                        success = res.success,
                                        message = res.message,
                                        batteryPct = res.batteryPct,
                                        totalMs = res.totalMs,
                                    )
                                    unlockLogs = lockKeyStore.appendUnlockLog(logEntry)

                                    // 2. Persist communication report + telemetry metrics to Room (auto-synced to server)
                                    val report = BleLockReportGenerator.buildReport(
                                        deviceId = deviceId,
                                        sourceType = "ble_unlock",
                                        title = "${if (res.success) "蓝牙开锁成功" else "蓝牙开锁失败"} · ${key.label}",
                                        manualFrames = res.frames,
                                        environmentNotes = listOfNotNull(
                                            "目标门锁：${key.label} (${res.lockMac})",
                                            "开锁时间：${BleLockProtocolAnalyzer.formatUtc(unlockedAt)}",
                                            "结果：${res.message}",
                                            "连接耗时：${res.connectRttMs} ms · 总耗时：${res.totalMs} ms",
                                            res.batteryPct?.let { "回传电量：$it%" },
                                        ),
                                        nowMs = unlockedAt,
                                    )
                                    withContext(Dispatchers.IO) {
                                        val dao = app.database.dao()
                                        BleLockReportGenerator.saveReport(
                                            dao = dao,
                                            reportDir = File(context.filesDir, BleLockReportGenerator.REPORT_DIR_NAME),
                                            report = report,
                                        )
                                        val metrics = mutableListOf(
                                            LocalMetricEntity(
                                                deviceId = deviceId,
                                                metric = "ble_lock.unlock_ms",
                                                ts = unlockedAt,
                                                value = res.totalMs.toDouble(),
                                            ),
                                            LocalMetricEntity(
                                                deviceId = deviceId,
                                                metric = "ble_lock.unlock_ok",
                                                ts = unlockedAt,
                                                value = if (res.success) 1.0 else 0.0,
                                            ),
                                        )
                                        res.batteryPct?.let { bat ->
                                            metrics.add(
                                                LocalMetricEntity(
                                                    deviceId = deviceId,
                                                    metric = "ble_lock.battery_pct",
                                                    ts = unlockedAt,
                                                    value = bat.toDouble(),
                                                ),
                                            )
                                        }
                                        dao.insertMetrics(metrics)
                                    }
                                    refreshDashboardState()
                                    Toast.makeText(context, res.message, Toast.LENGTH_LONG).show()
                                } finally {
                                    unlockingKeyId = null
                                    bleBusyMsg = null
                                }
                            }
                        }
                    },
                    onInspectGatt = { dev ->
                        if (inspectingGattAddr == null) {
                            scope.launch {
                                inspectingGattAddr = dev.address
                                bleBusyMsg = "正在只读连接 ${dev.name} (${dev.address}) 探测 GATT 服务…"
                                try {
                                    BleLockScanner.stopScan(context)
                                    gattResult = BleLockScanner.inspectGattReadOnly(context, dev.address, dev.name)
                                } finally {
                                    inspectingGattAddr = null
                                    bleBusyMsg = null
                                }
                            }
                        }
                    },
                    onSaveScanReport = { devices, gatt ->
                        scope.launch {
                            val report = BleLockReportGenerator.buildReport(
                                deviceId = deviceId,
                                sourceType = if (gatt != null && devices.isEmpty()) "gatt_probe" else "live_scan",
                                devices = devices,
                                gattInspection = gatt,
                                environmentNotes = listOfNotNull(
                                    "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) · 蓝牙开启=$bluetoothEnabled",
                                    "Shizuku 就绪=${shizukuRunning && shizukuGranted}",
                                    shizukuBtDiag?.lines()?.firstOrNull(),
                                ),
                            )
                            withContext(Dispatchers.IO) {
                                BleLockReportGenerator.saveReport(
                                    dao = app.database.dao(),
                                    reportDir = File(context.filesDir, BleLockReportGenerator.REPORT_DIR_NAME),
                                    report = report,
                                )
                            }
                            refreshDashboardState()
                            Toast.makeText(context, "门锁探测报告已保存，将在下轮同步上传服务端", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onPickBtsnoopFile = { aesHex, sm4Hex ->
                        pendingSnoopKeys = aesHex to sm4Hex
                        btsnoopPickerLauncher.launch(arrayOf("*/*"))
                    },
                    onPullShizukuBtDiag = { aesHex, sm4Hex ->
                        scope.launch {
                            bleBusyMsg = "正在通过 Shizuku 收集系统蓝牙诊断并尝试拉取 btsnoop…"
                            try {
                                val diag = ShizukuScreenshotBridge.getBluetoothDiagnostics()
                                shizukuBtDiag = diag ?: "Shizuku 诊断调用失败，请确认 Shizuku 权限已授予"
                                val tmpSnoop = File(context.cacheDir, "shizuku_btsnoop_hci.log")
                                val rc = ShizukuScreenshotBridge.copyBtsnoop(tmpSnoop)
                                if (rc == 0 && tmpSnoop.exists() && tmpSnoop.length() > 16L) {
                                    val aesBytes = aesHex?.let { BleLockCrypto.parseAesKeyString(it) }
                                    val sm4Bytes = sm4Hex?.let { BleLockCrypto.parseAesKeyString(it) }
                                    val parsed = withContext(Dispatchers.IO) {
                                        tmpSnoop.inputStream().use { inp ->
                                            BtsnoopParser.parse(inp, "shizuku:btsnoop_hci.log", aesBytes, sm4Bytes)
                                        }
                                    }
                                    tmpSnoop.delete()
                                    btsnoopResult = parsed
                                    Toast.makeText(context, "Shizuku 已直接拉取并解析 ${parsed.reassembledFrames} 帧", Toast.LENGTH_SHORT).show()
                                } else {
                                    tmpSnoop.delete()
                                    Toast.makeText(context, "已获取蓝牙诊断（系统限制直读 snoop，可通过「导入 Snoop 日志」选择文件）", Toast.LENGTH_LONG).show()
                                }
                            } finally {
                                bleBusyMsg = null
                            }
                        }
                    },
                    onSaveBtsnoopReport = { parsed ->
                        scope.launch {
                            val report = BleLockReportGenerator.buildReport(
                                deviceId = deviceId,
                                sourceType = "btsnoop",
                                btsnoop = parsed,
                                environmentNotes = listOfNotNull(
                                    "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                                    shizukuBtDiag?.lines()?.firstOrNull(),
                                ),
                            )
                            withContext(Dispatchers.IO) {
                                BleLockReportGenerator.saveReport(
                                    dao = app.database.dao(),
                                    reportDir = File(context.filesDir, BleLockReportGenerator.REPORT_DIR_NAME),
                                    report = report,
                                )
                            }
                            refreshDashboardState()
                            Toast.makeText(context, "HCI Snoop 分析报告已保存并加入同步队列", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onSaveManualReport = { cred, frames ->
                        scope.launch {
                            val report = BleLockReportGenerator.buildReport(
                                deviceId = deviceId,
                                sourceType = "manual_decode",
                                credential = cred,
                                manualFrames = frames,
                                environmentNotes = listOf("Android ${Build.VERSION.RELEASE} 手动报文/凭证解析"),
                            )
                            withContext(Dispatchers.IO) {
                                BleLockReportGenerator.saveReport(
                                    dao = app.database.dao(),
                                    reportDir = File(context.filesDir, BleLockReportGenerator.REPORT_DIR_NAME),
                                    report = report,
                                )
                            }
                            refreshDashboardState()
                            Toast.makeText(context, "报文解析报告已保存并加入同步队列", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onCopyReport = { report ->
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText(report.title, report.markdown))
                        Toast.makeText(context, "已复制 Markdown 报告到剪贴板", Toast.LENGTH_SHORT).show()
                    },
                    onShareReport = { report ->
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, report.title)
                            putExtra(Intent.EXTRA_TEXT, report.markdown)
                        }
                        context.startActivity(Intent.createChooser(intent, "分享门锁通信分析报告"))
                    },
                    onDeleteReport = { report ->
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                app.database.dao().deleteEntityById(report.id)
                                runCatching {
                                    File(File(context.filesDir, BleLockReportGenerator.REPORT_DIR_NAME), "${report.id}.md").delete()
                                }
                            }
                            refreshDashboardState()
                        }
                    },
                )
                        }
                    }
                }
            } else {
                when (selectedTab) {
                    0 -> TodayScreen(
                        model = todayModel,
                        daemonStatus = daemonStatus,
                        netDiag = netDiag,
                        onRefresh = {
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        UsageCollector(context, app.database.dao()).collect(deviceId)
                                    }
                                }
                                refreshDashboardState()
                                if (authToken.isNotBlank()) runNetDiag(measureBandwidth = false)
                            }
                        },
                        onJumpNetwork = { selectedTab = 2 },
                    )

                    1 -> AppsHubScreen(
                        summary = AppsHubSummary(
                            journalCount = journalCount,
                            hasJournalDraft = journalRepo.loadDraft().isNotEmpty,
                            savedLockKeyCount = savedLockKeys.size,
                            mangaSummary = mangaStore.summary(),
                        ),
                        onOpenJournal = { pushRoute(AppSubRoute.JournalHome) },
                        onQuickNewJournal = {
                            editingJournalEntry = null
                            pushRoute(AppSubRoute.JournalEditor(null))
                        },
                        onOpenManga = { pushRoute(AppSubRoute.MangaRoot) },
                        onResumeManga = { mangaId, chapterId ->
                            pushRoute(AppSubRoute.MangaRoot)
                            pushRoute(AppSubRoute.MangaDetail(mangaId))
                            pushRoute(AppSubRoute.MangaReader(mangaId, chapterId))
                        },
                        onOpenLock = { pushRoute(AppSubRoute.LockAnalysis) },
                    )

                    2 -> CaptureScreen(
                    daemonStatus = daemonStatus,
                    timedScreenshotEnabled = timedScreenshotEnabled,
                    albumSyncEnabled = albumSyncEnabled,
                    wifiOnlyMedia = wifiOnlyMedia,
                    shizukuRunning = shizukuRunning,
                    shizukuGranted = shizukuGranted,
                    queueCounts = queueCounts,
                    pendingAssets = pendingAssets,
                    syncSummaryText = syncSummaryText,
                    syncing = syncing,
                    serverStatusText = serverStatusText,
                    routeState = routeState,
                    netDiag = netDiag,
                    netDiagStatus = netDiagStatus,
                    probingNet = probingNet,
                    onToggleDaemon = { enable ->
                        daemonEnabled = enable
                        settingsStore.save(currentSettings())
                        if (enable) KeeperDaemonService.start(context) else KeeperDaemonService.stop(context)
                    },
                    onToggleTimedScreenshot = { enabled ->
                        timedScreenshotEnabled = enabled
                        settingsStore.save(currentSettings())
                    },
                    onToggleAlbumSync = { enabled ->
                        albumSyncEnabled = enabled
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
                                        append("采集：事件 ${r.eventsCollected} · 图标 ${r.iconsCollected} · 指标 ${r.metricsCollected} · 截屏 ${r.screenshotsScanned} · 相册 ${r.photosScanned}")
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
                    bleGranted = bleGranted,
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
                    onGrantBle = {
                        blePermLauncher.launch(BleLockScanner.requiredBlePermissions())
                    },
                )
                }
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
        val dayEnd = dayStart + 86_400_000L
        val nowMs = System.currentTimeMillis()
        val effectiveEnd = minOf(nowMs, dayEnd)

        val events = dao.getEventsOverlapping(dayStart, effectiveEnd).filter { !it.isIdle }
        val pickupSamples = dao.getMetricsBetween("usage.pickups", dayStart, effectiveEnd)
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
            val s = maxOf(ev.startAt, dayStart)
            val e = minOf(ev.endAt, effectiveEnd)
            val dur = (e - s).coerceAtLeast(0L)
            if (dur <= 0L) continue
            totalMs += dur
            byPkg[ev.processName] = (byPkg[ev.processName] ?: 0L) + dur
            if (!ev.appLabel.isNullOrBlank()) pkgLabels[ev.processName] = ev.appLabel

            // Split duration accurately across hour boundaries (e.g. 14:57..15:37).
            var cursor = s
            while (cursor < e) {
                val hrIdx = (((cursor - dayStart) / 3_600_000L).toInt()).coerceIn(0, 23)
                val nextHourStart = dayStart + (hrIdx + 1) * 3_600_000L
                val sliceEnd = minOf(e, nextHourStart)
                hourly[hrIdx] += (sliceEnd - cursor).coerceAtLeast(0L)
                cursor = sliceEnd
            }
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

private fun resolveDisplayName(context: Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment
}
