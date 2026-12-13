package com.mekcraft.everydaykeeper

import com.mekcraft.everydaykeeper.collector.MediaSyncClassifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaSyncClassifierTest {
    @Test
    fun classifiesScreenshotsSeparatelyFromAlbumPhotos() {
        assertTrue(MediaSyncClassifier.isScreenshot("Pictures/Screenshots/", "Screenshot_2026-12-13.png"))
        assertTrue(MediaSyncClassifier.isScreenshot("DCIM/Screenshots/", "Screenshot_123.jpg"))
        assertTrue(MediaSyncClassifier.isScreenshot("/storage/emulated/0/Pictures/Screenshots/a.png", "a.png"))
        assertTrue(MediaSyncClassifier.isScreenshot("DCIM/Camera/", "截屏_20261213.png"))

        assertFalse(MediaSyncClassifier.isScreenshot("DCIM/Camera/", "IMG_20261213_190000.jpg"))
        assertFalse(MediaSyncClassifier.isScreenshot("Pictures/WeChat/", "mmexport1796.jpg"))
    }

    @Test
    fun filtersThumbnailsCachesAndEmptyFiles() {
        assertTrue(MediaSyncClassifier.shouldSkipMedia("DCIM/.thumbnails/", "123.jpg", 1024))
        assertTrue(MediaSyncClassifier.shouldSkipMedia("Android/data/com.foo/cache/", "x.png", 1024))
        assertTrue(MediaSyncClassifier.shouldSkipMedia("DCIM/Camera/", ".pending-IMG.jpg", 1024))
        assertTrue(MediaSyncClassifier.shouldSkipMedia("DCIM/Camera/", "IMG.jpg", 0))

        assertFalse(MediaSyncClassifier.shouldSkipMedia("DCIM/Camera/", "IMG_20261213.jpg", 204800))
        assertFalse(MediaSyncClassifier.shouldSkipMedia("Pictures/Screenshots/", "Screenshot_1.png", 102400))
    }

    @Test
    fun extractsBucketAndBuildsMetadataJson() {
        assertEquals("DCIM/Camera", MediaSyncClassifier.extractBucket("DCIM/Camera/", isFullFilePath = false))
        assertEquals(
            "Pictures/Screenshots",
            MediaSyncClassifier.extractBucket("/storage/emulated/0/Pictures/Screenshots/a.png", isFullFilePath = true),
        )
        val meta = MediaSyncClassifier.buildMetadataJson("photo", "DCIM/Camera", "IMG_001.jpg")
        assertTrue(meta.contains("\"source\":\"album\""))
        assertTrue(meta.contains("\"bucket\":\"DCIM/Camera\""))
        assertTrue(meta.contains("\"display_name\":\"IMG_001.jpg\""))
    }
}
