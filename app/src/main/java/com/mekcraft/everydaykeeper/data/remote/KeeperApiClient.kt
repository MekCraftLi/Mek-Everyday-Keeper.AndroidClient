package com.mekcraft.everydaykeeper.data.remote

import com.mekcraft.everydaykeeper.core.model.IngestEntitiesRequest
import com.mekcraft.everydaykeeper.core.model.IngestEventsRequest
import com.mekcraft.everydaykeeper.core.model.IngestMetricsRequest
import com.mekcraft.everydaykeeper.core.model.JournalDeleteResponse
import com.mekcraft.everydaykeeper.core.model.JournalEntryPayload
import com.mekcraft.everydaykeeper.core.model.JournalListResponse
import com.mekcraft.everydaykeeper.core.model.JournalUpsertRequest
import com.mekcraft.everydaykeeper.core.model.JournalUpsertResponse
import com.mekcraft.everydaykeeper.core.model.NetProbeResponse
import com.mekcraft.everydaykeeper.core.model.NetworkDiagnosticResult
import com.mekcraft.everydaykeeper.core.model.ServerStatusResponse
import com.mekcraft.everydaykeeper.core.model.TailscalePeerInfo
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.GzipSink
import okio.buffer
import java.io.InputStream
import java.util.concurrent.TimeUnit

class KeeperApiClient(
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .build(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    suspend fun getStatus(baseUrl: String, token: String): Result<ServerStatusResponse> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${baseUrl.trimEnd('/')}/api/v1/status")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                http.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        error("HTTP ${resp.code}: $body")
                    }
                    json.decodeFromString<ServerStatusResponse>(body)
                }
            }
        }

    suspend fun probeNetwork(
        baseUrl: String,
        token: String,
        sampleBytes: Int = 262_144,
        measureBandwidth: Boolean = true,
    ): Result<NetworkDiagnosticResult> = withContext(Dispatchers.IO) {
        runCatching {
            val base = baseUrl.trimEnd('/')
            val pingCount = 3
            val rtts = mutableListOf<Double>()
            var latestInfo: NetProbeResponse? = null

            repeat(pingCount) {
                val req = Request.Builder()
                    .url("$base/api/v1/net/probe?mode=info")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                val t0 = System.nanoTime()
                http.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        error("HTTP ${resp.code}: $body")
                    }
                    latestInfo = json.decodeFromString<NetProbeResponse>(body)
                }
                val dtMs = (System.nanoTime() - t0) / 1_000_000.0
                rtts.add(dtMs)
            }

            var dlBps: Double? = null
            var ulBps: Double? = null
            if (measureBandwidth && sampleBytes > 0) {
                val dlReq = Request.Builder()
                    .url("$base/api/v1/net/probe?mode=download&bytes=$sampleBytes")
                    .header("Authorization", "Bearer $token")
                    .get()
                    .build()
                val dlStart = System.nanoTime()
                var dlTotal = 0L
                http.newCall(dlReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("下载测速 HTTP ${resp.code}")
                    }
                    val stream = resp.body?.byteStream() ?: error("下载测速响应体为空")
                    val buf = ByteArray(16384)
                    while (true) {
                        val n = stream.read(buf)
                        if (n <= 0) break
                        dlTotal += n
                    }
                }
                val dlNs = (System.nanoTime() - dlStart).coerceAtLeast(1_000_000L)
                dlBps = dlTotal * 1_000_000_000.0 / dlNs

                val uploadPayload = ByteArray(sampleBytes) { i -> (i * 31 + 7).toByte() }
                val ulReq = Request.Builder()
                    .url("$base/api/v1/net/probe")
                    .header("Authorization", "Bearer $token")
                    .post(uploadPayload.toRequestBody("application/octet-stream".toMediaType()))
                    .build()
                val ulStart = System.nanoTime()
                http.newCall(ulReq).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        error("上传测速 HTTP ${resp.code}: $body")
                    }
                    latestInfo = json.decodeFromString<NetProbeResponse>(body)
                }
                val ulNs = (System.nanoTime() - ulStart).coerceAtLeast(1_000_000L)
                ulBps = sampleBytes * 1_000_000_000.0 / ulNs
            }

            val info = latestInfo
            NetworkDiagnosticResult(
                minRttMs = rtts.minOrNull() ?: 0.0,
                avgRttMs = if (rtts.isNotEmpty()) rtts.average() else 0.0,
                firstRttMs = rtts.firstOrNull() ?: 0.0,
                downloadBps = dlBps,
                uploadBps = ulBps,
                clientIp = info?.clientIp.orEmpty(),
                tailscale = info?.tailscale ?: TailscalePeerInfo(),
                measuredAtMs = System.currentTimeMillis(),
            )
        }
    }

    suspend fun postEvents(baseUrl: String, token: String, payload: IngestEventsRequest): Result<Unit> =
        postGzipJson("${baseUrl.trimEnd('/')}/api/v1/ingest/events", token, json.encodeToString(payload))

    suspend fun postMetrics(baseUrl: String, token: String, payload: IngestMetricsRequest): Result<Unit> =
        postGzipJson("${baseUrl.trimEnd('/')}/api/v1/ingest/metrics", token, json.encodeToString(payload))

    suspend fun postEntities(baseUrl: String, token: String, payload: IngestEntitiesRequest): Result<Unit> =
        postGzipJson("${baseUrl.trimEnd('/')}/api/v1/ingest/entities", token, json.encodeToString(payload))

    suspend fun listJournal(
        baseUrl: String,
        token: String,
        fromMs: Long,
        toMs: Long,
        limit: Int = 100,
        query: String = "",
    ): Result<List<JournalEntryPayload>> = withContext(Dispatchers.IO) {
        runCatching {
            val qPart = if (query.isNotBlank()) {
                "&q=${URLEncoder.encode(query.trim(), "UTF-8")}"
            } else {
                ""
            }
            val url = "${baseUrl.trimEnd('/')}/api/v1/journal?from=$fromMs&to=$toMs&limit=$limit$qPart"
            val req = Request.Builder()
                .url(url)
                .header("Authorization", "Bearer $token")
                .get()
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("HTTP ${resp.code}: $body")
                }
                json.decodeFromString<JournalListResponse>(body).entries
            }
        }
    }

    suspend fun createJournal(
        baseUrl: String,
        token: String,
        payload: JournalUpsertRequest,
    ): Result<JournalEntryPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val reqBody = json.encodeToString(payload)
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/v1/journal")
                .header("Authorization", "Bearer $token")
                .post(reqBody)
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("HTTP ${resp.code}: $body")
                }
                json.decodeFromString<JournalUpsertResponse>(body).entry
            }
        }
    }

    suspend fun updateJournal(
        baseUrl: String,
        token: String,
        entryId: String,
        payload: JournalUpsertRequest,
    ): Result<JournalEntryPayload> = withContext(Dispatchers.IO) {
        runCatching {
            val reqBody = json.encodeToString(payload)
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/v1/journal/$entryId")
                .header("Authorization", "Bearer $token")
                .put(reqBody)
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("HTTP ${resp.code}: $body")
                }
                json.decodeFromString<JournalUpsertResponse>(body).entry
            }
        }
    }

    suspend fun deleteJournal(
        baseUrl: String,
        token: String,
        entryId: String,
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/v1/journal/$entryId")
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    error("HTTP ${resp.code}: $body")
                }
                json.decodeFromString<JournalDeleteResponse>(body).deleted
            }
        }
    }

    suspend fun headAssetExists(baseUrl: String, token: String, sha256: String): Result<Boolean> =
        withContext(Dispatchers.IO) {
            runCatching {
                val req = Request.Builder()
                    .url("${baseUrl.trimEnd('/')}/api/v1/ingest/assets?sha256=$sha256")
                    .header("Authorization", "Bearer $token")
                    .head()
                    .build()
                http.newCall(req).execute().use { resp ->
                    when (resp.code) {
                        200 -> true
                        404 -> false
                        else -> error("HEAD asset HTTP ${resp.code}")
                    }
                }
            }
        }

    suspend fun putAssetStream(
        baseUrl: String,
        token: String,
        assetId: String,
        deviceId: String,
        kind: String,
        mimeType: String,
        sha256: String,
        capturedAtMs: Long,
        instantDedup: Boolean,
        openStream: (() -> InputStream?)?,
        sizeBytes: Long,
        width: Int?,
        height: Int?,
        metadataJson: String? = null,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val body: RequestBody = if (instantDedup) {
                ByteArray(0).toRequestBody(mimeType.toMediaType())
            } else {
                object : RequestBody() {
                    override fun contentType() = mimeType.toMediaType()
                    override fun contentLength() = if (sizeBytes > 0) sizeBytes else -1L
                    override fun writeTo(sink: BufferedSink) {
                        val stream = openStream?.invoke() ?: error("cannot open media stream")
                        stream.use { input ->
                            val buf = ByteArray(16384)
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                sink.write(buf, 0, n)
                            }
                        }
                    }
                }
            }

            val reqBuilder = Request.Builder()
                .url("${baseUrl.trimEnd('/')}/api/v1/ingest/assets/$assetId")
                .header("Authorization", "Bearer $token")
                .header("X-Device-Id", deviceId)
                .header("X-Asset-Kind", kind)
                .header("X-Sha256", sha256)
                .header("X-Captured-At", capturedAtMs.toString())
            if (instantDedup) reqBuilder.header("X-Instant-Dedup", "true")
            if (width != null && width > 0) reqBuilder.header("X-Width", width.toString())
            if (height != null && height > 0) reqBuilder.header("X-Height", height.toString())
            if (!metadataJson.isNullOrBlank()) {
                reqBuilder.header("X-Metadata", escapeJsonAscii(metadataJson))
            }

            http.newCall(reqBuilder.put(body).build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("PUT asset HTTP ${resp.code}: ${resp.body?.string().orEmpty()}")
                }
            }
        }
    }

    private suspend fun postGzipJson(url: String, token: String, jsonText: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val gzipBody = object : RequestBody() {
                    override fun contentType() = "application/json; charset=utf-8".toMediaType()
                    override fun writeTo(sink: BufferedSink) {
                        GzipSink(sink).buffer().use { gz ->
                            gz.writeUtf8(jsonText)
                        }
                    }
                }
                val req = Request.Builder()
                    .url(url)
                    .header("Authorization", "Bearer $token")
                    .header("Content-Encoding", "gzip")
                    .post(gzipBody)
                    .build()
                http.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("POST $url HTTP ${resp.code}: ${resp.body?.string().orEmpty()}")
                    }
                }
            }
        }

    private fun escapeJsonAscii(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            when {
                ch.code in 0x20..0x7E -> sb.append(ch)
                ch.code < 0x20 -> sb.append(' ')
                else -> sb.append("\\u%04x".format(ch.code))
            }
        }
        return sb.toString()
    }
}
