package com.mekcraft.everydaykeeper.ui.apps.manga

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * In-memory reactive state store for the Yokai-inspired Manga Reader frontend.
 * Structured to map 1:1 with the server `003_manga.sql` schema for seamless Phase-2 sync.
 */
class MangaStore(nowMs: Long = System.currentTimeMillis()) {
    var categories by mutableStateOf(SampleMangaCatalog.initialCategories())
        private set

    var mangas by mutableStateOf(SampleMangaCatalog.initialMangas(nowMs))
        private set

    var history by mutableStateOf(buildInitialHistory(mangas))
        private set

    var collapsedCategoryIds by mutableStateOf<Set<String>>(emptySet())
        private set

    var layout by mutableStateOf(MangaLibraryLayout.COMFORTABLE_GRID)
    var activeFilter by mutableStateOf(MangaFilter.ALL)
    var activeSort by mutableStateOf(MangaSort.LAST_READ)
    var readerBg by mutableStateOf(MangaReaderBg.PURE_BLACK)
    var showPageNumber by mutableStateOf(true)
    var singleListByCategory by mutableStateOf(true)

    fun findManga(mangaId: String): MangaItem? = mangas.firstOrNull { it.id == mangaId }

    fun findChapter(mangaId: String, chapterId: String): MangaChapter? =
        findManga(mangaId)?.chapters?.firstOrNull { it.id == chapterId }

    fun summary(): MangaLibrarySummary {
        val lib = mangas.filter { it.inLibrary }
        val unread = lib.sumOf { it.unreadCount }
        val lastHist = history.firstOrNull()
        val preview = lastHist?.let { h ->
            val m = findManga(h.mangaId)
            val c = m?.chapters?.firstOrNull { it.id == h.chapterId }
            if (m != null && c != null) {
                MangaLastReadPreview(
                    mangaId = m.id,
                    mangaTitle = m.title,
                    chapterId = c.id,
                    chapterName = c.name,
                    pageIndex = h.pageIndex,
                    totalPages = h.totalPages,
                    accentColor = m.palette.accent,
                )
            } else {
                null
            }
        }
        return MangaLibrarySummary(
            libraryCount = lib.size,
            unreadChapters = unread,
            lastRead = preview,
        )
    }

    fun toggleCategoryCollapsed(categoryId: String) {
        collapsedCategoryIds = if (categoryId in collapsedCategoryIds) {
            collapsedCategoryIds - categoryId
        } else {
            collapsedCategoryIds + categoryId
        }
    }

    fun addCategory(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty() || categories.any { it.name.equals(trimmed, ignoreCase = true) }) {
            return false
        }
        val id = "cat_custom_${System.currentTimeMillis()}"
        categories = categories + MangaCategory(id = id, name = trimmed, sortOrder = categories.size)
        return true
    }

    fun toggleFavorite(mangaId: String, nowMs: Long = System.currentTimeMillis()) {
        mangas = mangas.map { m ->
            if (m.id != mangaId) return@map m
            val nextFav = !m.inLibrary
            m.copy(
                inLibrary = nextFav,
                favoritedAtMs = if (nextFav) nowMs else m.favoritedAtMs,
                categoryIds = if (nextFav && m.categoryIds.isEmpty()) setOf(categories.first().id) else m.categoryIds,
            )
        }
    }

    fun setMangaCategories(mangaId: String, categoryIds: Set<String>) {
        mangas = mangas.map { m ->
            if (m.id != mangaId) m else m.copy(
                categoryIds = categoryIds,
                inLibrary = categoryIds.isNotEmpty() || m.inLibrary,
            )
        }
    }

    fun setMangaReadingMode(mangaId: String, mode: MangaReadingMode) {
        mangas = mangas.map { m ->
            if (m.id != mangaId) m else m.copy(preferredReadingMode = mode)
        }
    }

    fun toggleChapterRead(mangaId: String, chapterId: String, nowMs: Long = System.currentTimeMillis()) {
        mangas = mangas.map { m ->
            if (m.id != mangaId) return@map m
            m.copy(
                chapters = m.chapters.map { c ->
                    if (c.id != chapterId) c else {
                        val nextRead = !c.isRead
                        c.copy(
                            isRead = nextRead,
                            lastPageRead = if (nextRead) (c.totalPages - 1).coerceAtLeast(0) else 0,
                            lastReadAtMs = if (nextRead) nowMs else c.lastReadAtMs,
                        )
                    }
                },
            )
        }
    }

    fun markAllChaptersRead(mangaId: String, nowMs: Long = System.currentTimeMillis()) {
        mangas = mangas.map { m ->
            if (m.id != mangaId) return@map m
            m.copy(
                chapters = m.chapters.map { c ->
                    c.copy(
                        isRead = true,
                        lastPageRead = (c.totalPages - 1).coerceAtLeast(0),
                        lastReadAtMs = c.lastReadAtMs ?: nowMs,
                    )
                },
            )
        }
    }

    fun toggleChapterBookmark(mangaId: String, chapterId: String) {
        mangas = mangas.map { m ->
            if (m.id != mangaId) return@map m
            m.copy(
                chapters = m.chapters.map { c ->
                    if (c.id != chapterId) c else c.copy(isBookmarked = !c.isBookmarked)
                },
            )
        }
    }

    fun recordPageProgress(
        mangaId: String,
        chapterId: String,
        pageIndex: Int,
        nowMs: Long = System.currentTimeMillis(),
    ) {
        var totalPages = 0
        mangas = mangas.map { m ->
            if (m.id != mangaId) return@map m
            m.copy(
                chapters = m.chapters.map { c ->
                    if (c.id != chapterId) c else {
                        totalPages = c.totalPages
                        val clamped = pageIndex.coerceIn(0, (c.totalPages - 1).coerceAtLeast(0))
                        val completed = c.isRead || clamped >= (c.totalPages - 1).coerceAtLeast(0)
                        c.copy(
                            lastPageRead = clamped,
                            isRead = completed,
                            lastReadAtMs = nowMs,
                        )
                    }
                },
            )
        }
        if (totalPages > 0) {
            val clamped = pageIndex.coerceIn(0, totalPages - 1)
            val newEntry = MangaHistoryEntry(
                mangaId = mangaId,
                chapterId = chapterId,
                pageIndex = clamped,
                totalPages = totalPages,
                readAtMs = nowMs,
            )
            history = listOf(newEntry) + history.filterNot { it.mangaId == mangaId && it.chapterId == chapterId }
        }
    }

    fun adjacentChapter(mangaId: String, chapterId: String, next: Boolean): MangaChapter? {
        val m = findManga(mangaId) ?: return null
        val ordered = m.chapters.sortedBy { it.number }
        val idx = ordered.indexOfFirst { it.id == chapterId }
        if (idx < 0) return null
        val target = if (next) idx + 1 else idx - 1
        return ordered.getOrNull(target)
    }

    fun clearHistoryEntry(mangaId: String, chapterId: String) {
        history = history.filterNot { it.mangaId == mangaId && it.chapterId == chapterId }
    }

    private fun buildInitialHistory(items: List<MangaItem>): List<MangaHistoryEntry> {
        return items
            .flatMap { m ->
                m.chapters.mapNotNull { c ->
                    c.lastReadAtMs?.let { ts ->
                        MangaHistoryEntry(
                            mangaId = m.id,
                            chapterId = c.id,
                            pageIndex = c.lastPageRead,
                            totalPages = c.totalPages,
                            readAtMs = ts,
                        )
                    }
                }
            }
            .sortedByDescending { it.readAtMs }
            .distinctBy { it.mangaId }
    }
}
