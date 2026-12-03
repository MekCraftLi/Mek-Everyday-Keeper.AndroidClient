package com.mekcraft.everydaykeeper

import com.mekcraft.everydaykeeper.collector.DHashUtil
import com.mekcraft.everydaykeeper.collector.TimedScreenshotCollector
import com.mekcraft.everydaykeeper.core.category.AppClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TimedScreenshotPolicyTest {
    @Test
    fun dHashDetectsIdenticalVsChangedLumaGrids() {
        val gridA = IntArray(9 * 8) { i -> (i * 3) % 256 }
        val hashA = DHashUtil.computeFromLuma9x8(gridA)

        // Identical grid produces 0 Hamming distance (skips)
        assertEquals(0, DHashUtil.hammingDistance(hashA, DHashUtil.computeFromLuma9x8(gridA)))

        // Inverted gradient produces large Hamming distance (captures)
        val gridB = IntArray(9 * 8) { i -> 255 - ((i * 3) % 256) }
        val hashB = DHashUtil.computeFromLuma9x8(gridB)
        assertTrue(DHashUtil.hammingDistance(hashA, hashB) > TimedScreenshotCollector.DHASH_SKIP_THRESHOLD)
    }

    @Test
    fun classifierMapsCommonMobileAppsToSemanticCategories() {
        assertEquals("media", AppClassifier.classify("tv.danmaku.bili", "哔哩哔哩").key)
        assertEquals("social", AppClassifier.classify("com.tencent.mm", "微信").key)
        assertEquals("reading", AppClassifier.classify("com.jiaohua_browser", "JMComic2").key)
        assertEquals("utility", AppClassifier.classify("com.tailscale.ipn", "Tailscale").key)
    }
}
