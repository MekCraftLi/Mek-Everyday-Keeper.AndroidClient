package com.mekcraft.everydaykeeper

import com.mekcraft.everydaykeeper.collector.RawUsageItem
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
}
