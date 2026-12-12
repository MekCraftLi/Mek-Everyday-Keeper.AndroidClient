package com.mekcraft.everydaykeeper

import com.mekcraft.everydaykeeper.collector.RawUsageItem
import com.mekcraft.everydaykeeper.collector.UsageSegment
import com.mekcraft.everydaykeeper.collector.UsageStateMachine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsageStateMachineTest {
    @Test
    fun buildsMergedSegmentsAndFiltersFlickersAndLaunchers() {
        val base = 1796280000000L
        val items = listOf(
            RawUsageItem(base, UsageStateMachine.ACTIVITY_RESUMED, "com.android.launcher3"),
            RawUsageItem(base + 5000, UsageStateMachine.ACTIVITY_PAUSED, "com.android.launcher3"),
            // Real foreground session
            RawUsageItem(base + 5100, UsageStateMachine.ACTIVITY_RESUMED, "com.tencent.mm"),
            // Brief sub-second flicker skipped
            RawUsageItem(base + 15100, UsageStateMachine.ACTIVITY_PAUSED, "com.tencent.mm"),
            RawUsageItem(base + 15200, UsageStateMachine.ACTIVITY_RESUMED, "com.android.systemui"),
            RawUsageItem(base + 15600, UsageStateMachine.ACTIVITY_PAUSED, "com.android.systemui"),
            // Back to WeChat within 1.5s gap -> merges cleanly!
            RawUsageItem(base + 15800, UsageStateMachine.ACTIVITY_RESUMED, "com.tencent.mm"),
            RawUsageItem(base + 45800, UsageStateMachine.ACTIVITY_PAUSED, "com.tencent.mm"),
            // Sensitive app gets redacted
            RawUsageItem(base + 46000, UsageStateMachine.ACTIVITY_RESUMED, "com.x8bit.bitwarden"),
            RawUsageItem(base + 56000, UsageStateMachine.SCREEN_NON_INTERACTIVE, "android"),
        )

        val segs = UsageStateMachine.buildSegments(items, minDurationMs = 1000L)
        assertEquals(2, segs.size)
        assertEquals("com.tencent.mm", segs[0].packageName)
        assertEquals(base + 5100, segs[0].startAt)
        assertEquals(base + 45800, segs[0].endAt)
        assertFalse(segs[0].isIdle)

        assertEquals("[REDACTED_APP]", segs[1].packageName)
        assertTrue(segs[1].endAt - segs[1].startAt == 10000L)
    }

    @Test
    fun reproducesAndFixesContinuousVideoAcross60sTicks() {
        // Exact reproduction of 2026-12-12 14:57:05..15:37:06 RMX3700 dumpsys trace:
        // User opens Bilibili, rotates to landscape at 14:59:41 (CONFIGURATION_CHANGE = 5),
        // then watches uninterrupted for 37m25s with only USER_INTERACTION (7) / notifications (12)
        // before pausing at 15:37:06.
        val t0 = 1_797_058_620_000L // 14:57:00
        fun sec(offsetSec: Long) = t0 + offsetSec * 1000L
        val configChange = 5
        val userInteraction = 7
        val notifInterruption = 12

        val fullStream = listOf(
            RawUsageItem(sec(5), UsageStateMachine.SCREEN_INTERACTIVE, "android"),
            RawUsageItem(sec(7), UsageStateMachine.ACTIVITY_RESUMED, "com.android.launcher", "Launcher"),
            RawUsageItem(sec(9), UsageStateMachine.ACTIVITY_PAUSED, "com.android.launcher", "Launcher"),
            RawUsageItem(sec(9), UsageStateMachine.ACTIVITY_RESUMED, "tv.danmaku.bili", "UnitedBizDetailsActivity"),
            RawUsageItem(sec(158), UsageStateMachine.ACTIVITY_PAUSED, "tv.danmaku.bili", "UnitedBizDetailsActivity"),
            RawUsageItem(sec(158), UsageStateMachine.ACTIVITY_RESUMED, "tv.danmaku.bili", "MainActivityV2"),
            RawUsageItem(sec(158 + 3), configChange, "android"), // 14:59:41 landscape rotation
            RawUsageItem(sec(213), userInteraction, "tv.danmaku.bili"), // 15:00:33 media event
            RawUsageItem(sec(586), userInteraction, "tv.danmaku.bili"),
            RawUsageItem(sec(1996), notifInterruption, "com.ss.android.lark"), // 15:30:16 background notif
            RawUsageItem(sec(2403), configChange, "android"), // 15:37:03 back to portrait
            RawUsageItem(sec(2406), UsageStateMachine.ACTIVITY_PAUSED, "tv.danmaku.bili", "MainActivityV2"),
            RawUsageItem(sec(2407), UsageStateMachine.SCREEN_NON_INTERACTIVE, "android"),
        )

        // Simulate 60-second daemon ticks across the entire 41-minute window.
        val collected = mutableListOf<UsageSegment>()
        var cursor = sec(0)
        for (minute in 1..42) {
            val tickNow = sec(minute * 60L)
            val visibleEvents = fullStream.filter { it.timestampMs < tickNow }
            val interactiveNow = tickNow < sec(2407)
            val segs = UsageStateMachine.buildSegmentsForWindow(
                events = visibleEvents,
                windowStartMs = cursor,
                windowEndMs = tickNow,
                isEndInteractive = interactiveNow,
            )
            collected.addAll(segs)
            cursor = tickNow
        }

        val biliSegs = collected.filter { it.packageName == "tv.danmaku.bili" }
        val totalBiliMs = biliSegs.sumOf { it.endAt - it.startAt }
        // Expected exact total: 14:57:09 -> 15:37:06 = 2397 seconds, ZERO seconds dropped!
        assertEquals(2397_000L, totalBiliMs)

        // Verify zero overlap between consecutive segments across ticks.
        for (i in 1 until biliSegs.size) {
            assertTrue(
                "Overlap detected between ${biliSegs[i - 1]} and ${biliSegs[i]}",
                biliSegs[i].startAt >= biliSegs[i - 1].endAt,
            )
        }
    }

    @Test
    fun samePackageActivitySwitchDelayedPauseDoesNotDropSession() {
        val base = 1_797_060_000_000L
        val events = listOf(
            RawUsageItem(base, UsageStateMachine.ACTIVITY_RESUMED, "tv.danmaku.bili", "ActivityA"),
            // ActivityB resumes BEFORE delayed ActivityA pause arrives
            RawUsageItem(base + 10_000, UsageStateMachine.ACTIVITY_RESUMED, "tv.danmaku.bili", "ActivityB"),
            RawUsageItem(base + 10_200, UsageStateMachine.ACTIVITY_PAUSED, "tv.danmaku.bili", "ActivityA"),
            // User stays in ActivityB for 5 minutes until ActivityB pauses
            RawUsageItem(base + 310_000, UsageStateMachine.ACTIVITY_PAUSED, "tv.danmaku.bili", "ActivityB"),
        )

        val segs = UsageStateMachine.buildSegmentsForWindow(
            events = events,
            windowStartMs = base,
            windowEndMs = base + 320_000,
            isEndInteractive = true,
        )
        assertEquals(1, segs.size)
        assertEquals("tv.danmaku.bili", segs[0].packageName)
        assertEquals(310_000L, segs[0].endAt - segs[0].startAt)
    }

    @Test
    fun screenOffAndNonInteractiveEndNeverCreditsIdleTime() {
        val base = 1_797_060_000_000L
        val events = listOf(
            RawUsageItem(base - 30_000, UsageStateMachine.ACTIVITY_RESUMED, "com.tencent.mm", "ChatUI"),
            RawUsageItem(base - 10_000, UsageStateMachine.SCREEN_NON_INTERACTIVE, "android"),
            // Brief lockscreen wake without unlocking or resuming an app
            RawUsageItem(base + 15_000, UsageStateMachine.SCREEN_INTERACTIVE, "android"),
            RawUsageItem(base + 20_000, UsageStateMachine.SCREEN_NON_INTERACTIVE, "android"),
        )

        val segs = UsageStateMachine.buildSegmentsForWindow(
            events = events,
            windowStartMs = base,
            windowEndMs = base + 60_000,
            isEndInteractive = false,
        )
        assertTrue("Expected no foreground usage while locked, got $segs", segs.isEmpty())
    }

    @Test
    fun subtractCoveredRecoversOnlyMissingGapsIdempotently() {
        val t0 = 1_797_058_629_000L // 14:57:09
        fun s(offsetSec: Long) = t0 + offsetSec * 1000L

        val groundTruth = listOf(
            UsageSegment(s(0), s(4375), "tv.danmaku.bili", false), // 14:57:09..16:10:04 (72.9m)
        )
        // Fragmented segments already recorded by the buggy collector
        val alreadyRecorded = listOf(
            s(1) to s(6),       // 14:57:10..14:57:15 (5s)
            s(6) to s(152),     // 14:57:15..14:59:41 (146s)
            s(2397) to s(2440), // 15:37:06..15:37:49 (43s)
            s(2493) to s(2527), // 15:38:42..15:39:16 (34s)
            s(2533) to s(2535), // 15:39:22..15:39:24 (2s)
        )

        val gaps = UsageStateMachine.subtractCovered(groundTruth, alreadyRecorded, minGapMs = 5_000L)
        assertEquals(4, gaps.size)
        assertEquals(s(152) to s(2397), gaps[0].startAt to gaps[0].endAt) // 37.4m gap
        assertEquals(s(2440) to s(2493), gaps[1].startAt to gaps[1].endAt) // 53s gap
        assertEquals(s(2527) to s(2533), gaps[2].startAt to gaps[2].endAt) // 6s gap
        assertEquals(s(2535) to s(4375), gaps[3].startAt to gaps[3].endAt) // 30.7m gap

        // Running backfill a second time with the newly inserted gaps included must produce ZERO duplicates!
        val afterInsert = alreadyRecorded + gaps.map { it.startAt to it.endAt }
        val secondRun = UsageStateMachine.subtractCovered(groundTruth, afterInsert, minGapMs = 5_000L)
        assertTrue("Second backfill run must be idempotent, got $secondRun", secondRun.isEmpty())
    }
}
