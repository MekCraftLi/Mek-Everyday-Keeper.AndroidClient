package com.mekcraft.everydaykeeper.data.remote

import com.mekcraft.everydaykeeper.core.model.IngestEntitiesRequest
import com.mekcraft.everydaykeeper.core.model.IngestEventsRequest
import com.mekcraft.everydaykeeper.core.model.IngestMetricsRequest
import com.mekcraft.everydaykeeper.core.model.ServerStatusResponse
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
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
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

    suspend fun postEvents(baseUrl: String, token: String, payload: IngestEventsRequest): Result<Unit> =
        postGzipJson("${baseUrl.trimEnd('/')}/api/v1/ingest/events", token, json.encodeToString(payload))

    suspend fun postMetrics(baseUrl: String, token: String, payload: IngestMetricsRequest): Result<Unit> =
        postGzipJson("${baseUrl.trimEnd('/')}/api/v1/ingest/metrics", token, json.encodeToString(payload))

    suspend fun postEntities(baseUrl: String, token: String, payload: IngestEntitiesRequest): Result<Unit> =
        postGzipJson("${baseUrl.trimEnd('/')}/api/v1/ingest/entities", token, json.encodeToString(payload))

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
}
