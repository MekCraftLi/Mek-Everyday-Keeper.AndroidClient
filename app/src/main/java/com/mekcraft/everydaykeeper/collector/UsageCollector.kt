package com.mekcraft.everydaykeeper.collector

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import com.mekcraft.everydaykeeper.core.privacy.PrivacyFilter
import com.mekcraft.everydaykeeper.core.ulid.Ulid
import com.mekcraft.everydaykeeper.data.local.KeeperDao
import com.mekcraft.everydaykeeper.data.local.LocalEventEntity
import com.mekcraft.everydaykeeper.data.local.LocalMetricEntity
import com.mekcraft.everydaykeeper.data.local.SyncCursorEntity

data class RawUsageItem(
    val timestampMs: Long,
    val eventType: Int,
    val packageName: String,
)

data class UsageSegment(
    val startAt: Long,
    val endAt: Long,
    val packageName: String,
    val isIdle: Boolean,
)

/**
 * Pure JVM state machine reconstructing contiguous foreground usage segments
 * from Android UsageEvents stream without polling.
 */
object UsageStateMachine {
    // Standard Android UsageEvents.Event constants
    const val ACTIVITY_RESUMED = 1
    const val ACTIVITY_PAUSED = 2
    const val SCREEN_INTERACTIVE = 15
    const val SCREEN_NON_INTERACTIVE = 16
    const val KEYGUARD_SHOWN = 17
    const val KEYGUARD_HIDDEN = 18

    fun buildSegments(
        events: List<RawUsageItem>,
        minDurationMs: Long = 1000L,
        privacyFilter: PrivacyFilter = PrivacyFilter(),
    ): List<UsageSegment> {
        if (events.isEmpty()) return emptyList()
        val sorted = events.sortedBy { it.timestampMs }
        val result = mutableListOf<UsageSegment>()

        var activePkg: String? = null
        var activeStart = 0L
        var screenLockedOrOff = false

        fun flush(endAt: Long) {
            val pkg = activePkg ?: return
            val dur = endAt - activeStart
            activePkg = null
            if (dur < minDurationMs) return
            when (privacyFilter.evaluate(pkg)) {
                PrivacyFilter.Action.SKIP -> return
                PrivacyFilter.Action.REDACT -> result.add(UsageSegment(activeStart, endAt, "[REDACTED_APP]", screenLockedOrOff))
                PrivacyFilter.Action.KEEP -> result.add(UsageSegment(activeStart, endAt, pkg, screenLockedOrOff))
            }
        }

        for (ev in sorted) {
            when (ev.eventType) {
                SCREEN_NON_INTERACTIVE, KEYGUARD_SHOWN -> {
                    flush(ev.timestampMs)
                    screenLockedOrOff = true
                }
                SCREEN_INTERACTIVE, KEYGUARD_HIDDEN -> {
                    screenLockedOrOff = false
                }
                ACTIVITY_RESUMED -> {
                    if (activePkg != ev.packageName) {
                        flush(ev.timestampMs)
                        activePkg = ev.packageName
                        activeStart = ev.timestampMs
                    }
                    screenLockedOrOff = false
                }
                ACTIVITY_PAUSED -> {
                    if (activePkg == ev.packageName) {
                        flush(ev.timestampMs)
                    }
                }
            }
        }

        val lastTs = sorted.last().timestampMs
        flush(lastTs)
        return mergeAdjacent(result, maxGapMs = 1500L)
    }

    private fun mergeAdjacent(segments: List<UsageSegment>, maxGapMs: Long): List<UsageSegment> {
        if (segments.size <= 1) return segments
        val out = mutableListOf(segments[0])
        for (i in 1 until segments.size) {
            val prev = out.last()
            val cur = segments[i]
            if (prev.packageName == cur.packageName &&
                prev.isIdle == cur.isIdle &&
                cur.startAt - prev.endAt in 0..maxGapMs
            ) {
                out[out.lastIndex] = prev.copy(endAt = maxOf(prev.endAt, cur.endAt))
            } else {
                out.add(cur)
            }
        }
        return out
    }
}

class UsageCollector(
    private val context: Context,
    private val dao: KeeperDao,
) {
    companion object {
        const val CURSOR_KEY = "last_usage_event_ms"
        private const val LOOKBACK_FALLBACK_MS = 6 * 3600 * 1000L
    }

    suspend fun collect(deviceId: String, nowMs: Long = System.currentTimeMillis()): List<LocalEventEntity> {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyList()

        val lastCursor = dao.getCursor(CURSOR_KEY) ?: (nowMs - LOOKBACK_FALLBACK_MS)
        val startMs = maxOf(lastCursor, nowMs - 3 * 86400 * 1000L)
        if (nowMs <= startMs + 1000L) return emptyList()

        val usageEvents = usm.queryEvents(startMs, nowMs) ?: return emptyList()
        val raw = mutableListOf<RawUsageItem>()
        val eventOut = UsageEvents.Event()
        while (usageEvents.hasNextEvent()) {
            usageEvents.getNextEvent(eventOut)
            raw.add(
                RawUsageItem(
                    timestampMs = eventOut.timeStamp,
                    eventType = eventOut.eventType,
                    packageName = eventOut.packageName.orEmpty(),
                )
            )
        }
        if (raw.isEmpty()) return emptyList()

        val segments = UsageStateMachine.buildSegments(raw)
        val pm = context.packageManager
        val labelCache = mutableMapOf<String, String>()

        val entities = segments.map { seg ->
            val label = if (seg.packageName == "[REDACTED_APP]") {
                "[REDACTED]"
            } else {
                labelCache.getOrPut(seg.packageName) { resolveAppLabel(pm, seg.packageName) }
            }
            LocalEventEntity(
                id = Ulid.generate(seg.startAt),
                deviceId = deviceId,
                startAt = seg.startAt,
                endAt = seg.endAt,
                durationMs = seg.endAt - seg.startAt,
                processName = seg.packageName,
                appLabel = label,
                isIdle = seg.isIdle,
                autoTagsJson = "[\"mobile\"]",
                synced = false,
            )
        }

        val pickups = raw.count { it.eventType == UsageStateMachine.SCREEN_INTERACTIVE }
        if (pickups > 0) {
            dao.insertMetrics(
                listOf(
                    LocalMetricEntity(
                        deviceId = deviceId,
                        metric = "usage.pickups",
                        ts = nowMs,
                        value = pickups.toDouble(),
                    )
                )
            )
        }

        if (entities.isNotEmpty()) {
            dao.insertEvents(entities)
            val newCursor = segments.maxOf { it.endAt }
            dao.putCursor(SyncCursorEntity(CURSOR_KEY, newCursor))
        }
        return entities
    }

    private fun resolveAppLabel(pm: PackageManager, pkg: String): String {
        return runCatching {
            val info = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(info).toString()
        }.getOrDefault(pkg)
    }
}
