package com.mekcraft.everydaykeeper.ui.apps.manga

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MangaStoreTest {

    @Test
    fun categoryCollapseAndCreationWorks() {
        val store = MangaStore(nowMs = 1_700_000_000_000L)
        val firstCat = store.categories.first()
        assertFalse(firstCat.id in store.collapsedCategoryIds)

        store.toggleCategoryCollapsed(firstCat.id)
        assertTrue(firstCat.id in store.collapsedCategoryIds)

        store.toggleCategoryCollapsed(firstCat.id)
        assertFalse(firstCat.id in store.collapsedCategoryIds)

        val initialCount = store.categories.size
        assertTrue(store.addCategory("科幻精选"))
        assertEquals(initialCount + 1, store.categories.size)
        // Duplicate category rejected
        assertFalse(store.addCategory("科幻精选"))
    }

    @Test
    fun recordPageProgressUpdatesChapterReadAndHistory() {
        val store = MangaStore(nowMs = 1_700_000_000_000L)
        val manga = store.mangas.first()
        val unreadChapter = manga.chapters.first { !it.isRead }

        // Mid-chapter page progress
        store.recordPageProgress(manga.id, unreadChapter.id, pageIndex = 3, nowMs = 1_700_000_100_000L)
        val midCh = store.findChapter(manga.id, unreadChapter.id)
        assertNotNull(midCh)
        assertEquals(3, midCh!!.lastPageRead)
        assertFalse(midCh.isRead)
        assertEquals(unreadChapter.id, store.history.first().chapterId)
        assertEquals(3, store.history.first().pageIndex)

        // Reaching last page auto-marks chapter read
        val lastIdx = unreadChapter.totalPages - 1
        store.recordPageProgress(manga.id, unreadChapter.id, pageIndex = lastIdx, nowMs = 1_700_000_200_000L)
        val doneCh = store.findChapter(manga.id, unreadChapter.id)
        assertTrue(doneCh!!.isRead)
        assertEquals(lastIdx, doneCh.lastPageRead)
    }

    @Test
    fun favoriteAndReadingModeMutationsPersistInState() {
        val store = MangaStore(nowMs = 1_700_000_000_000L)
        val mangaId = store.mangas.first().id

        store.setMangaReadingMode(mangaId, MangaReadingMode.WEBTOON)
        assertEquals(MangaReadingMode.WEBTOON, store.findManga(mangaId)!!.preferredReadingMode)

        store.toggleFavorite(mangaId)
        assertFalse(store.findManga(mangaId)!!.inLibrary)
        store.toggleFavorite(mangaId)
        assertTrue(store.findManga(mangaId)!!.inLibrary)
    }
}
