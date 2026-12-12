package com.mekcraft.everydaykeeper.collector

import android.app.KeyguardManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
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
    val className: String = "",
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
    const val DEVICE_SHUTDOWN = 26

    /**
     * Legacy whole-stream builder (preserved for callers without explicit window bounds).
     */
    fun buildSegments(
        events: List<RawUsageItem>,
        minDurationMs: Long = 1000L,
        privacyFilter: PrivacyFilter = PrivacyFilter(),
    ): List<UsageSegment> {
        if (events.isEmpty()) return emptyList()
        val sorted = events.sortedBy { it.timestampMs }
        val firstTs = sorted.first().timestampMs
        val lastTs = sorted.last().timestampMs
        if (lastTs <= firstTs) return emptyList()
        return buildSegmentsForWindow(
            events = sorted,
            windowStartMs = firstTs,
            windowEndMs = lastTs,
            isEndInteractive = true,
            minDurationMs = minDurationMs,
            privacyFilter = privacyFilter,
        )
    }

    /**
     * Windowed, lookback-seeded state machine.
     *
     * Events before [windowStartMs] are replayed strictly to reconstruct which package/activity
     * was ALREADY in the foreground at [windowStartMs], eliminating session loss across 60s
     * incremental collection ticks when the user stays continuously inside one app (e.g. watching
     * a 40-minute video without triggering a new ACTIVITY_RESUMED).
     *
     * Events within `[windowStartMs, windowEndMs)` drive transitions and segment emission.
     * If an app remains open at [windowEndMs] and [isEndInteractive] is true, the open slice
     * `[activeStart, windowEndMs]` is emitted cleanly so the next tick resumes seamlessly at
     * [windowEndMs] with zero gap and zero double-counting.
     */
    fun buildSegmentsForWindow(
        events: List<RawUsageItem>,
        windowStartMs: Long,
        windowEndMs: Long,
        isEndInteractive: Boolean = true,
        minDurationMs: Long = 1000L,
        privacyFilter: PrivacyFilter = PrivacyFilter(),
    ): List<UsageSegment> {
        if (events.isEmpty() || windowEndMs <= windowStartMs) return emptyList()
        val sorted = events.sortedBy { it.timestampMs }
        val result = mutableListOf<UsageSegment>()

        var activePkg: String? = null
        var activeClass = ""
        var activeStart = 0L
        var screenLockedOrOff = false

        fun shouldCloseActive(ev: RawUsageItem): Boolean {
            if (activePkg != ev.packageName) return false
            return ev.className.isEmpty() || activeClass.isEmpty() || ev.className == activeClass
        }

        // Phase 1: Seed state from lookback events strictly before windowStartMs.
        var idx = 0
        while (idx < sorted.size && sorted[idx].timestampMs < windowStartMs) {
            val ev = sorted[idx]
            when (ev.eventType) {
                SCREEN_NON_INTERACTIVE, KEYGUARD_SHOWN, DEVICE_SHUTDOWN -> {
                    activePkg = null
                    activeClass = ""
                    screenLockedOrOff = true
                }
                SCREEN_INTERACTIVE, KEYGUARD_HIDDEN -> {
                    screenLockedOrOff = false
                }
                ACTIVITY_RESUMED -> {
                    activePkg = ev.packageName
                    activeClass = ev.className
                    screenLockedOrOff = false
                }
                ACTIVITY_PAUSED -> {
                    if (shouldCloseActive(ev)) {
                        activePkg = null
                        activeClass = ""
                    }
                }
            }
            idx++
        }

        if (screenLockedOrOff) {
            activePkg = null
            activeClass = ""
        } else if (activePkg != null) {
            activeStart = windowStartMs
        }

        fun flush(endAt: Long) {
            val pkg = activePkg ?: return
            val clampedStart = activeStart.coerceAtLeast(windowStartMs)
            val clampedEnd = endAt.coerceAtMost(windowEndMs)
            activePkg = null
            activeClass = ""
            val dur = clampedEnd - clampedStart
            if (dur < minDurationMs) return
            when (privacyFilter.evaluate(pkg)) {
                PrivacyFilter.Action.SKIP -> return
                PrivacyFilter.Action.REDACT -> result.add(UsageSegment(clampedStart, clampedEnd, "[REDACTED_APP]", screenLockedOrOff))
                PrivacyFilter.Action.KEEP -> result.add(UsageSegment(clampedStart, clampedEnd, pkg, screenLockedOrOff))
            }
        }

        // Phase 2: Replay events inside [windowStartMs, windowEndMs).
        var lastEventTsInWindow = windowStartMs
        while (idx < sorted.size && sorted[idx].timestampMs < windowEndMs) {
            val ev = sorted[idx]
            lastEventTsInWindow = ev.timestampMs
            when (ev.eventType) {
                SCREEN_NON_INTERACTIVE, KEYGUARD_SHOWN, DEVICE_SHUTDOWN -> {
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
                        activeClass = ev.className
                        activeStart = ev.timestampMs
                    } else {
                        // Same-package activity switch: keep session unbroken, track latest class.
                        activeClass = ev.className
                    }
                    screenLockedOrOff = false
                }
                ACTIVITY_PAUSED -> {
                    if (shouldCloseActive(ev)) {
                        flush(ev.timestampMs)
                    }
                }
            }
            idx++
        }

        // Handle any terminal event sitting right on windowEndMs when called by legacy buildSegments.
        while (idx < sorted.size && sorted[idx].timestampMs == windowEndMs) {
            val ev = sorted[idx]
            when (ev.eventType) {
                SCREEN_NON_INTERACTIVE, KEYGUARD_SHOWN, DEVICE_SHUTDOWN -> {
                    flush(windowEndMs)
                    screenLockedOrOff = true
                }
                ACTIVITY_PAUSED -> {
                    if (shouldCloseActive(ev)) {
                        flush(windowEndMs)
                    }
                }
            }
            idx++
        }

        // Phase 3: Flush open foreground session at windowEndMs if screen is still interactive.
        if (activePkg != null && !screenLockedOrOff) {
            if (isEndInteractive) {
                flush(windowEndMs)
            } else if (lastEventTsInWindow > activeStart) {
                flush(lastEventTsInWindow)
            }
        }

        return mergeAdjacent(result, maxGapMs = 1500L)
    }

    /**
     * Subtracts already-recorded [existingIntervals] from [candidateSegments], returning only
     * uncovered gap sub-segments whose duration is at least [minGapMs].
     * Used for idempotent historical gap backfill without creating duplicate records.
     */
    fun subtractCovered(
        candidateSegments: List<UsageSegment>,
        existingIntervals: List<Pair<Long, Long>>,
        minGapMs: Long = 5_000L,
    ): List<UsageSegment> {
        if (candidateSegments.isEmpty()) return emptyList()
        if (existingIntervals.isEmpty()) {
            return candidateSegments.filter { it.endAt - it.startAt >= minGapMs }
        }

        // Merge sorted existing intervals for O(N + M) subtraction.
        val sortedExisting = existingIntervals
            .filter { it.second > it.first }
            .sortedBy { it.first }
        val mergedExisting = mutableListOf<Pair<Long, Long>>()
        for (iv in sortedExisting) {
            val prev = mergedExisting.lastOrNull()
            if (prev != null && iv.first <= prev.second) {
                mergedExisting[mergedExisting.lastIndex] = prev.first to maxOf(prev.second, iv.second)
            } else {
                mergedExisting.add(iv)
            }
        }

        val gaps = mutableListOf<UsageSegment>()
        for (seg in candidateSegments) {
            var cursor = seg.startAt
            for ((exStart, exEnd) in mergedExisting) {
                if (exEnd <= cursor) continue
                if (exStart >= seg.endAt) break
                if (exStart > cursor) {
                    val gapEnd = minOf(exStart, seg.endAt)
                    if (gapEnd - cursor >= minGapMs) {
                        gaps.add(seg.copy(startAt = cursor, endAt = gapEnd))
                    }
                }
                cursor = maxOf(cursor, exEnd)
                if (cursor >= seg.endAt) break
            }
            if (cursor < seg.endAt && seg.endAt - cursor >= minGapMs) {
                gaps.add(seg.copy(startAt = cursor, endAt = seg.endAt))
            }
        }
        return gaps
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
        const val PICKUP_CURSOR_KEY = "last_usage_pickup_ms"
        const val BACKFILL_V1_KEY = "usage_gap_backfill_v1_at"
        private const val LOOKBACK_FALLBACK_MS = 6 * 3600 * 1000L
        private const val SEED_LOOKBACK_MS = 24 * 3600 * 1000L
        private const val MAX_COLLECT_SPAN_MS = 3 * 86400 * 1000L
        private const val BACKFILL_SPAN_MS = 48 * 3600 * 1000L
    }

    suspend fun collect(deviceId: String, nowMs: Long = System.currentTimeMillis()): List<LocalEventEntity> {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyList()

        val lastCursor = dao.getCursor(CURSOR_KEY) ?: (nowMs - LOOKBACK_FALLBACK_MS)
        val windowStartMs = maxOf(lastCursor, nowMs - MAX_COLLECT_SPAN_MS)
        if (nowMs <= windowStartMs + 1000L) return emptyList()

        val queryStartMs = (windowStartMs - SEED_LOOKBACK_MS).coerceAtLeast(0L)
        val raw = queryRawEvents(usm, queryStartMs, nowMs)
        if (raw.isEmpty()) return emptyList()

        val collected = mutableListOf<LocalEventEntity>()

        // One-time idempotent 48h gap backfill to recover sessions lost by the old stateless collector.
        if (dao.getCursor(BACKFILL_V1_KEY) == null) {
            val backfillFrom = (nowMs - BACKFILL_SPAN_MS).coerceAtLeast(0L)
            if (windowStartMs > backfillFrom + 5_000L) {
                val backfilled = backfillGapsInternal(
                    usm = usm,
                    deviceId = deviceId,
                    fromMs = backfillFrom,
                    toMs = windowStartMs,
                )
                collected.addAll(backfilled)
            }
            dao.putCursor(SyncCursorEntity(BACKFILL_V1_KEY, nowMs))
        }

        val isInteractiveNow = isDeviceInteractiveNow()
        val segments = UsageStateMachine.buildSegmentsForWindow(
            events = raw,
            windowStartMs = windowStartMs,
            windowEndMs = nowMs,
            isEndInteractive = isInteractiveNow,
        )

        val entities = segmentsToEntities(deviceId, segments)
        if (entities.isNotEmpty()) {
            dao.insertEvents(entities)
            collected.addAll(entities)
        }

        // Advance cursor to windowEndMs (nowMs) unconditionally once raw events are readable:
        // lookback seeding guarantees any still-open foreground session seamlessly continues at nowMs.
        dao.putCursor(SyncCursorEntity(CURSOR_KEY, nowMs))

        // Count screen-on pickups strictly once per interval using an independent watermark.
        val pickupStartMs = dao.getCursor(PICKUP_CURSOR_KEY) ?: windowStartMs
        val pickups = raw.count {
            it.timestampMs >= pickupStartMs &&
                it.timestampMs < nowMs &&
                it.eventType == UsageStateMachine.SCREEN_INTERACTIVE
        }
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
        dao.putCursor(SyncCursorEntity(PICKUP_CURSOR_KEY, nowMs))

        return collected
    }

    /**
     * Reconstructs ground-truth segments for [fromMs, toMs) from Android UsageStatsManager
     * and inserts ONLY missing uncovered gap intervals (>= 5s) into Room for sync.
     */
    suspend fun backfillGaps(
        deviceId: String,
        fromMs: Long,
        toMs: Long,
    ): List<LocalEventEntity> {
        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return emptyList()
        if (toMs <= fromMs + 5_000L) return emptyList()
        return backfillGapsInternal(usm, deviceId, fromMs, toMs)
    }

    private suspend fun backfillGapsInternal(
        usm: UsageStatsManager,
        deviceId: String,
        fromMs: Long,
        toMs: Long,
    ): List<LocalEventEntity> {
        val seedStartMs = (fromMs - SEED_LOOKBACK_MS).coerceAtLeast(0L)
        val raw = queryRawEvents(usm, seedStartMs, toMs)
        if (raw.isEmpty()) return emptyList()

        val groundTruth = UsageStateMachine.buildSegmentsForWindow(
            events = raw,
            windowStartMs = fromMs,
            windowEndMs = toMs,
            isEndInteractive = false,
        )
        if (groundTruth.isEmpty()) return emptyList()

        val existing = dao.getEventsOverlapping(fromMs, toMs)
            .map { it.startAt to it.endAt }

        val missing = UsageStateMachine.subtractCovered(
            candidateSegments = groundTruth,
            existingIntervals = existing,
            minGapMs = 5_000L,
        )
        if (missing.isEmpty()) return emptyList()

        val entities = segmentsToEntities(deviceId, missing)
        dao.insertEvents(entities)
        return entities
    }

    private fun queryRawEvents(usm: UsageStatsManager, startMs: Long, endMs: Long): List<RawUsageItem> {
        val usageEvents = usm.queryEvents(startMs, endMs) ?: return emptyList()
        val raw = mutableListOf<RawUsageItem>()
        val eventOut = UsageEvents.Event()
        while (usageEvents.hasNextEvent()) {
            usageEvents.getNextEvent(eventOut)
            raw.add(
                RawUsageItem(
                    timestampMs = eventOut.timeStamp,
                    eventType = eventOut.eventType,
                    packageName = eventOut.packageName.orEmpty(),
                    className = eventOut.className.orEmpty(),
                )
            )
        }
        return raw
    }

    private fun isDeviceInteractiveNow(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val km = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val interactive = pm?.isInteractive ?: true
        val locked = km?.isKeyguardLocked ?: false
        return interactive && !locked
    }

    private fun segmentsToEntities(deviceId: String, segments: List<UsageSegment>): List<LocalEventEntity> {
        val pm = context.packageManager
        val labelCache = mutableMapOf<String, String>()
        return segments.map { seg ->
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
    }

    private fun resolveAppLabel(pm: PackageManager, pkg: String): String {
        return runCatching {
            val info = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(info).toString()
        }.getOrDefault(pkg)
    }
}
