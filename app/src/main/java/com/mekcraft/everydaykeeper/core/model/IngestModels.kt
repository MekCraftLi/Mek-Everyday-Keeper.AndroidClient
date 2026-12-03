package com.mekcraft.everydaykeeper.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

@Serializable
data class DevicePayload(
    val id: String,
    val name: String,
    val os: String = "android",
    @SerialName("last_seen_at") val lastSeenAt: Long,
)

@Serializable
data class WindowEventPayload(
    val id: String,
    @SerialName("device_id") val deviceId: String,
    @SerialName("start_at") val startAt: Long,
    @SerialName("end_at") val endAt: Long,
    @SerialName("duration_ms") val durationMs: Long,
    @SerialName("process_name") val processName: String,
    @SerialName("exe_path") val exePath: String? = null,
    @SerialName("window_title") val windowTitle: String? = null,
    val domain: String? = null,
    val url: String? = null,
    val document: String? = null,
    @SerialName("is_idle") val isIdle: Boolean = false,
    @SerialName("in_meeting") val inMeeting: Boolean = false,
    @SerialName("activity_pct") val activityPct: Int? = null,
    @SerialName("auto_tags") val autoTags: List<String> = emptyList(),
    val metadata: JsonElement? = null,
)

@Serializable
data class IngestEventsRequest(
    val device: DevicePayload,
    @SerialName("window_events") val windowEvents: List<WindowEventPayload> = emptyList(),
)

@Serializable
data class MetricSamplePayload(
    @SerialName("device_id") val deviceId: String,
    val metric: String,
    val ts: Long,
    val value: Double,
    val labels: JsonElement? = null,
)

@Serializable
data class IngestMetricsRequest(
    @SerialName("device_id") val deviceId: String,
    val samples: List<MetricSamplePayload>,
)

@Serializable
data class EntityPayload(
    val id: String,
    val kind: String,
    @SerialName("device_id") val deviceId: String,
    @SerialName("external_key") val externalKey: String,
    @SerialName("data_hash") val dataHash: String,
    @SerialName("data_json") val dataJson: JsonObject,
    @SerialName("updated_at") val updatedAt: Long,
)

@Serializable
data class IngestEntitiesRequest(
    val entities: List<EntityPayload>,
)

@Serializable
data class ServerStatusResponse(
    val status: String,
    val service: String = "",
    val version: String = "",
    @SerialName("uptime_sec") val uptimeSec: Long = 0,
    @SerialName("server_time_ms") val serverTimeMs: Long = 0,
    val counts: Map<String, Long> = emptyMap(),
)
