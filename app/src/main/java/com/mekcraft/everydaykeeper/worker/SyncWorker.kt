package com.mekcraft.everydaykeeper.worker

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mekcraft.everydaykeeper.KeeperApp
import com.mekcraft.everydaykeeper.collector.AppIconCollector
import com.mekcraft.everydaykeeper.collector.CaptureStatus
import com.mekcraft.everydaykeeper.collector.DeviceMetricsCollector
import com.mekcraft.everydaykeeper.collector.MediaSyncCollector
import com.mekcraft.everydaykeeper.collector.TimedCaptureResult
import com.mekcraft.everydaykeeper.collector.TimedScreenshotCollector
import com.mekcraft.everydaykeeper.collector.UsageCollector
import com.mekcraft.everydaykeeper.core.model.DevicePayload
import com.mekcraft.everydaykeeper.core.model.EntityPayload
import com.mekcraft.everydaykeeper.core.model.IngestEntitiesRequest
import com.mekcraft.everydaykeeper.core.model.IngestEventsRequest
import com.mekcraft.everydaykeeper.core.model.IngestMetricsRequest
import com.mekcraft.everydaykeeper.core.model.MetricSamplePayload
import com.mekcraft.everydaykeeper.core.model.WindowEventPayload
import com.mekcraft.everydaykeeper.data.local.AgentSettings
import com.mekcraft.everydaykeeper.data.local.KeeperDao
import com.mekcraft.everydaykeeper.data.local.LocalAssetEntity
import com.mekcraft.everydaykeeper.data.local.SettingsStore
import com.mekcraft.everydaykeeper.data.remote.KeeperApiClient
import com.mekcraft.everydaykeeper.data.remote.RouteManager
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit

data class SyncSummary(
    val eventsCollected: Int = 0,
    val iconsCollected: Int = 0,
    val metricsCollected: Int = 0,
    val screenshotsScanned: Int = 0,
    val photosScanned: Int = 0,
    val timedCapture: TimedCaptureResult? = null,
    val eventsSynced: Int = 0,
    val metricsSynced: Int = 0,
    val entitiesSynced: Int = 0,
    val assetsSynced: Int = 0,
    val assetsDeduped: Int = 0,
    val errors: List<String> = emptyList(),
)

class SyncEngine(
    private val dao: KeeperDao,
    private val api: KeeperApiClient,
    private val openAssetStream: (String) -> InputStream?,
    private val isWifiConnected: () -> Boolean,
    private val onAssetSynced: (LocalAssetEntity) -> Unit = {},
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun flushOutbox(settings: AgentSettings, nowMs: Long = System.currentTimeMillis()): SyncSummary {
        if (settings.baseUrl.isBlank() || settings.authToken.isBlank()) {
            return SyncSummary(errors = listOf("server URL or token not configured"))
        }

        val errs = mutableListOf<String>()
        var evSynced = 0
        var mtSynced = 0
        var entSynced = 0
        var asSynced = 0
        var asDeduped = 0

        // 1. Events batch (idempotent ULID + gzip; drain up to 10 batches so backfills flush promptly)
        for (batchIdx in 0 until 10) {
            val pendingEvents = dao.getUnsyncedEvents(200)
            if (pendingEvents.isEmpty()) break
            val payload = IngestEventsRequest(
                device = DevicePayload(
                    id = settings.deviceId,
                    name = settings.deviceName,
                    os = "android",
                    lastSeenAt = nowMs,
                ),
                windowEvents = pendingEvents.map { ev ->
                    val tags = runCatching { json.decodeFromString<List<String>>(ev.autoTagsJson) }.getOrDefault(emptyList())
                    WindowEventPayload(
                        id = ev.id,
                        deviceId = ev.deviceId,
                        startAt = ev.startAt,
                        endAt = ev.endAt,
                        durationMs = ev.durationMs,
                        processName = ev.processName,
                        windowTitle = ev.appLabel,
                        isIdle = ev.isIdle,
                        autoTags = tags,
                    )
                },
            )
            var batchFailed = false
            api.postEvents(settings.baseUrl, settings.authToken, payload)
                .onSuccess {
                    dao.markEventsSynced(pendingEvents.map { it.id })
                    evSynced += pendingEvents.size
                }
                .onFailure {
                    errs.add("events: ${it.message}")
                    batchFailed = true
                }
            if (batchFailed || pendingEvents.size < 200) break
        }

        // 2. Metrics batch
        val pendingMetrics = dao.getUnsyncedMetrics(500)
        if (pendingMetrics.isNotEmpty()) {
            val payload = IngestMetricsRequest(
                deviceId = settings.deviceId,
                samples = pendingMetrics.map {
                    MetricSamplePayload(deviceId = it.deviceId, metric = it.metric, ts = it.ts, value = it.value)
                },
            )
            api.postMetrics(settings.baseUrl, settings.authToken, payload)
                .onSuccess {
                    dao.markMetricsSynced(pendingMetrics.map { it.rowId })
                    mtSynced = pendingMetrics.size
                }
                .onFailure { errs.add("metrics: ${it.message}") }
        }

        // 3. App icon entities
        val pendingEntities = dao.getUnsyncedEntities(50)
        if (pendingEntities.isNotEmpty()) {
            val payload = IngestEntitiesRequest(
                entities = pendingEntities.map { ent ->
                    EntityPayload(
                        id = ent.id,
                        kind = ent.kind,
                        deviceId = ent.deviceId,
                        externalKey = ent.externalKey,
                        dataHash = ent.dataHash,
                        dataJson = json.parseToJsonElement(ent.dataJson).jsonObject,
                        updatedAt = ent.updatedAt,
                    )
                },
            )
            api.postEntities(settings.baseUrl, settings.authToken, payload)
                .onSuccess {
                    dao.markEntitiesSynced(pendingEntities.map { it.id })
                    entSynced = pendingEntities.size
                }
                .onFailure { errs.add("entities: ${it.message}") }
        }

        // 4. Media assets (Wi-Fi gated when configured + CAS HEAD instant dedup; drain full queue)
        if (!settings.wifiOnlyMedia || isWifiConnected()) {
            while (true) {
                val pendingAssets = dao.getUnsyncedAssets(20)
                if (pendingAssets.isEmpty()) break
                var progressedInBatch = 0
                var failedInBatch = false
                for (asset in pendingAssets) {
                    val existsRes = api.headAssetExists(settings.baseUrl, settings.authToken, asset.sha256)
                    if (existsRes.isFailure) {
                        errs.add("head asset ${asset.id}: ${existsRes.exceptionOrNull()?.message}")
                        failedInBatch = true
                        break
                    }
                    val exists = existsRes.getOrDefault(false)
                    val putRes = api.putAssetStream(
                        baseUrl = settings.baseUrl,
                        token = settings.authToken,
                        assetId = asset.id,
                        deviceId = settings.deviceId,
                        kind = asset.kind,
                        mimeType = asset.mimeType,
                        sha256 = asset.sha256,
                        capturedAtMs = asset.capturedAt,
                        instantDedup = exists,
                        openStream = if (exists) null else ({ openAssetStream(asset.contentUri) }),
                        sizeBytes = asset.sizeBytes,
                        width = asset.width,
                        height = asset.height,
                        metadataJson = asset.metadataJson,
                    )
                    putRes.onSuccess {
                        dao.markAssetSynced(asset.id)
                        onAssetSynced(asset)
                        progressedInBatch++
                        if (exists) asDeduped++ else asSynced++
                    }.onFailure {
                        errs.add("put asset ${asset.id}: ${it.message}")
                        failedInBatch = true
                    }
                    if (failedInBatch) break
                }
                if (failedInBatch || progressedInBatch == 0) break
            }
        }

        return SyncSummary(
            eventsSynced = evSynced,
            metricsSynced = mtSynced,
            entitiesSynced = entSynced,
            assetsSynced = asSynced,
            assetsDeduped = asDeduped,
            errors = errs,
        )
    }
}

class SyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settings = SettingsStore(applicationContext).load()
        if (settings.daemonEnabled && !DaemonStateHolder.state.value.running) {
            val intervalMs = (settings.screenshotIntervalSec.coerceIn(15, 3600)) * 1000L
            KeeperDaemonService.scheduleNextAlarm(applicationContext, intervalMs)
            KeeperDaemonService.start(applicationContext)
        }
        val summary = runOnce(
            applicationContext,
            captureTimedScreenshot = settings.timedScreenshotEnabled,
        )
        return if (summary.errors.isEmpty()) Result.success() else Result.retry()
    }

    companion object {
        private const val WORK_NAME = "keeper_periodic_sync"
        private val runMutex = Mutex()

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<SyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                req,
            )
        }

        suspend fun runOnce(
            context: Context,
            captureTimedScreenshot: Boolean = false,
        ): SyncSummary = runMutex.withLock {
            val app = context.applicationContext as KeeperApp
            val dao = app.database.dao()
            val settings = SettingsStore(context).load()
            val nowMs = System.currentTimeMillis()

            val evs = UsageCollector(context, dao).collect(settings.deviceId, nowMs)
            val iconCnt = AppIconCollector(context, dao).collectForPackages(
                settings.deviceId,
                evs.map { it.processName },
                nowMs,
            )
            val mets = DeviceMetricsCollector(context, dao).collect(settings.deviceId, nowMs)
            val mediaReport = MediaSyncCollector(context, dao).scanMedia(
                nowMs = nowMs,
                includeAlbumPhotos = settings.albumSyncEnabled,
            )

            val timedCap = if (captureTimedScreenshot && settings.timedScreenshotEnabled) {
                TimedScreenshotCollector(context, dao).captureIfEligible(nowMs)
            } else {
                null
            }

            val internalShotsDir = File(context.filesDir, TimedScreenshotCollector.SHOT_DIR_NAME).canonicalPath
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val engine = SyncEngine(
                dao = dao,
                api = com.mekcraft.everydaykeeper.data.remote.NetworkClientProvider.apiClient,
                openAssetStream = { raw ->
                    runCatching {
                        val u = Uri.parse(raw)
                        if (u.scheme == "file" && u.path != null) {
                            File(u.path!!).inputStream()
                        } else {
                            context.contentResolver.openInputStream(u)
                        }
                    }.getOrNull()
                },
                isWifiConnected = {
                    val caps = cm.getNetworkCapabilities(cm.activeNetwork)
                    caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true
                },
                onAssetSynced = { syncedAsset ->
                    runCatching {
                        val u = Uri.parse(syncedAsset.contentUri)
                        if (u.scheme == "file" && u.path != null) {
                            val f = File(u.path!!)
                            if (f.canonicalPath.startsWith(internalShotsDir)) {
                                f.delete()
                            }
                        }
                    }
                },
            )
            val resolvedUrl = RouteManager.resolveBaseUrl(context, settings)
            var effectiveSettings = settings.copy(baseUrl = resolvedUrl)
            var flushed = engine.flushOutbox(effectiveSettings, nowMs)
            if (flushed.errors.isNotEmpty() && flushed.eventsSynced == 0 && flushed.assetsSynced == 0 && flushed.metricsSynced == 0) {
                val fallbackUrl = RouteManager.markFailedAndFailover(context, settings, resolvedUrl)
                if (fallbackUrl != null) {
                    effectiveSettings = settings.copy(baseUrl = fallbackUrl)
                    flushed = engine.flushOutbox(effectiveSettings, nowMs)
                }
            }
            flushed.copy(
                eventsCollected = evs.size,
                iconsCollected = iconCnt,
                metricsCollected = mets.size,
                screenshotsScanned = mediaReport.screenshotsScanned + if (timedCap?.status == CaptureStatus.CAPTURED) 1 else 0,
                photosScanned = mediaReport.photosScanned,
                timedCapture = timedCap,
            )
        }
    }
}
