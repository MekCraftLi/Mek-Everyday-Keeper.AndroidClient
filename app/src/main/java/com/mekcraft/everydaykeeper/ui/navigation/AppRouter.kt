package com.mekcraft.everydaykeeper.ui.navigation

enum class TopTab(val label: String) {
    TODAY("今日"),
    APPS("应用"),
    GUARD("守护"),
    SETTINGS("设置"),
}

sealed interface AppSubRoute {
    data object LockAnalysis : AppSubRoute
    data object JournalHome : AppSubRoute
    data class JournalEditor(val entryId: String? = null) : AppSubRoute
    data object MangaRoot : AppSubRoute
    data class MangaDetail(val mangaId: String) : AppSubRoute
    data class MangaReader(val mangaId: String, val chapterId: String) : AppSubRoute
}
