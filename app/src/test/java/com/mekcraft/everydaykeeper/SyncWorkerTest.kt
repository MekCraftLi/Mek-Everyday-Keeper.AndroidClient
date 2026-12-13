package com.mekcraft.everydaykeeper

import com.mekcraft.everydaykeeper.data.local.AgentSettings
import com.mekcraft.everydaykeeper.data.local.KeeperDao
import com.mekcraft.everydaykeeper.data.local.LocalAssetEntity
import com.mekcraft.everydaykeeper.data.local.LocalEventEntity
import com.mekcraft.everydaykeeper.data.local.LocalMetricEntity
import com.mekcraft.everydaykeeper.data.local.LocalSnapshotEntity
import com.mekcraft.everydaykeeper.data.local.SyncCursorEntity
import com.mekcraft.everydaykeeper.data.remote.KeeperApiClient
import com.mekcraft.everydaykeeper.worker.SyncEngine
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.GzipSource
import okio.buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

private class FakeKeeperDao : KeeperDao {
    val events = mutableListOf<LocalEventEntity>()
    val metrics = mutableListOf<LocalMetricEntity>()
    val entities = mutableListOf<LocalSnapshotEntity>()
    val assets = mutableListOf<LocalAssetEntity>()
    val cursors = mutableMapOf<String, Long>()

    override suspend fun insertEvents(events: List<LocalEventEntity>) { this.events.addAll(events) }
    override suspend fun getUnsyncedEvents(limit: Int) = events.filter { !it.synced }.take(limit)
    override suspend fun markEventsSynced(ids: List<String>) {
        events.replaceAll { if (it.id in ids) it.copy(synced = true) else it }
    }
    override suspend fun countUnsyncedEvents() = events.count { !it.synced }

    override suspend fun insertMetrics(metrics: List<LocalMetricEntity>) {
        val nextStart = (this.metrics.maxOfOrNull { it.rowId } ?: 0L) + 1L
        metrics.forEachIndexed { idx, m -> this.metrics.add(m.copy(rowId = nextStart + idx)) }
    }
    override suspend fun getUnsyncedMetrics(limit: Int) = metrics.filter { !it.synced }.take(limit)
    override suspend fun markMetricsSynced(rowIds: List<Long>) {
        metrics.replaceAll { if (it.rowId in rowIds) it.copy(synced = true) else it }
    }
    override suspend fun countUnsyncedMetrics() = metrics.count { !it.synced }

    override suspend fun upsertEntities(entities: List<LocalSnapshotEntity>) { this.entities.addAll(entities) }
    override suspend fun getEntityHash(kind: String, key: String) =
        entities.firstOrNull { it.kind == kind && it.externalKey == key }?.dataHash
    override suspend fun getUnsyncedEntities(limit: Int) = entities.filter { !it.synced }.take(limit)
    override suspend fun markEntitiesSynced(ids: List<String>) {
        entities.replaceAll { if (it.id in ids) it.copy(synced = true) else it }
    }
    override suspend fun countUnsyncedEntities() = entities.count { !it.synced }

    override suspend fun insertAssets(assets: List<LocalAssetEntity>) { this.assets.addAll(assets) }
    override suspend fun getUnsyncedAssets(limit: Int) = assets.filter { !it.synced }.take(limit)
    override suspend fun getUnsyncedAssetsRecent(limit: Int) = assets.filter { !it.synced }.sortedByDescending { it.capturedAt }.take(limit)
    override suspend fun markAssetSynced(id: String) {
        assets.replaceAll { if (it.id == id) it.copy(synced = true) else it }
    }
    override suspend fun deleteAssetById(id: String) {
        assets.removeAll { it.id == id }
    }
    override suspend fun countUnsyncedAssets() = assets.count { !it.synced }
    override suspend fun hasAssetSha256(sha256: String) = if (assets.any { it.sha256 == sha256 }) 1 else 0

    override suspend fun getCursor(key: String) = cursors[key]
    override suspend fun putCursor(cursor: SyncCursorEntity) { cursors[cursor.key] = cursor.value }
    override suspend fun getEventsBetween(fromMs: Long, toMs: Long) =
        events.filter { it.startAt in fromMs..toMs }
    override suspend fun getEventsOverlapping(fromMs: Long, toMs: Long) =
        events.filter { it.endAt >= fromMs && it.startAt <= toMs }
    override suspend fun getMetricsBetween(metric: String, fromMs: Long, toMs: Long) =
        metrics.filter { it.metric == metric && it.ts in fromMs..toMs }
    override suspend fun getEntitiesByKind(kind: String) =
        entities.filter { it.kind == kind }
    override suspend fun deleteEntityById(id: String) {
        entities.removeAll { it.id == id }
    }
}

class SyncWorkerTest {
    @Test
    fun outageThenRecoverySyncsEventsMetricsIconsAndDedupAssetsLosslessly() = runBlocking {
        val server = MockWebServer()
        server.start()
        try {
            val dao = FakeKeeperDao()
            dao.insertEvents(
                listOf(
                    LocalEventEntity(
                        id = "01ABC000000000000000000001",
                        deviceId = "android-rmx3700",
                        startAt = 1796280000000L,
                        endAt = 1796280030000L,
                        durationMs = 30000L,
                        processName = "com.tencent.mm",
                        appLabel = "微信",
                        isIdle = false,
                        autoTagsJson = "[\"mobile\"]",
                    )
                )
            )
            dao.insertMetrics(
                listOf(LocalMetricEntity(deviceId = "android-rmx3700", metric = "battery.level_pct", ts = 1796280030000L, value = 85.0))
            )
            dao.upsertEntities(
                listOf(
                    LocalSnapshotEntity(
                        id = "01ENT000000000000000000001",
                        kind = "app_info",
                        deviceId = "android-rmx3700",
                        externalKey = "com.tencent.mm",
                        dataHash = "abcd",
                        dataJson = """{"process_name":"com.tencent.mm","icon_data_url":"data:image/png;base64,AA=="}""",
                        updatedAt = 1796280030000L,
                    )
                )
            )
            dao.insertAssets(
                listOf(
                    LocalAssetEntity(
                        id = "01AST000000000000000000001",
                        contentUri = "content://shot/1",
                        kind = "screenshot",
                        sha256 = "deadbeef",
                        mimeType = "image/png",
                        sizeBytes = 4,
                        width = 1080,
                        height = 2400,
                        capturedAt = 1796280031000L,
                    ),
                    LocalAssetEntity(
                        id = "01AST000000000000000000002",
                        contentUri = "content://photo/2",
                        kind = "photo",
                        sha256 = "deadbeef",
                        mimeType = "image/jpeg",
                        sizeBytes = 4,
                        width = 1080,
                        height = 2400,
                        capturedAt = 1796280032000L,
                        metadataJson = """{"source":"album","bucket":"DCIM/Camera","display_name":"IMG_01.jpg"}""",
                    ),
                )
            )

            // 1. Simulate outage (503 responses) -> queue must remain intact (breaks on first asset failure)
            repeat(4) { server.enqueue(MockResponse().setResponseCode(503)) }
            val settings = AgentSettings(
                baseUrl = server.url("/").toString().trimEnd('/'),
                authToken = "tok",
                deviceId = "android-rmx3700",
                deviceName = "RMX3700",
                wifiOnlyMedia = true,
            )
            val engine = SyncEngine(
                dao = dao,
                api = KeeperApiClient(),
                openAssetStream = { ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)) },
                isWifiConnected = { true },
            )
            val outRes = engine.flushOutbox(settings, 1796280040000L)
            assertTrue(outRes.errors.isNotEmpty())
            assertEquals(1, dao.countUnsyncedEvents())
            assertEquals(2, dao.countUnsyncedAssets())

            // Drain earlier requests
            repeat(server.requestCount) { server.takeRequest() }

            // 2. Recovery: events(200), metrics(200), entities(200), shot1(HEAD 404 + PUT 200), shot2(HEAD 200 + PUT dedup 200)
            server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
            server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
            server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))
            server.enqueue(MockResponse().setResponseCode(200))
            server.enqueue(MockResponse().setResponseCode(200).setBody("{}"))

            val recRes = engine.flushOutbox(settings, 1796280050000L)
            assertTrue("unexpected errors: ${recRes.errors}", recRes.errors.isEmpty())
            assertEquals(1, recRes.eventsSynced)
            assertEquals(1, recRes.metricsSynced)
            assertEquals(1, recRes.entitiesSynced)
            assertEquals(1, recRes.assetsSynced)
            assertEquals(1, recRes.assetsDeduped)
            assertEquals(0, dao.countUnsyncedEvents())
            assertEquals(0, dao.countUnsyncedAssets())

            // Verify gzipped JSON event body reached server properly
            val evReq = server.takeRequest()
            assertEquals("gzip", evReq.getHeader("Content-Encoding"))
            val decompressed = GzipSource(evReq.body).buffer().use { it.readUtf8() }
            assertTrue(decompressed.contains("com.tencent.mm"))
        } finally {
            server.shutdown()
        }
    }
}
