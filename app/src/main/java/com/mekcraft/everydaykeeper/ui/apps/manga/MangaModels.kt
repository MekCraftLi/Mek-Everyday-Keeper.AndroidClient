package com.mekcraft.everydaykeeper.ui.apps.manga

import androidx.compose.ui.graphics.Color

enum class MangaReadingMode(val label: String, val shortLabel: String) {
    RTL("日漫（从右到左）", "右→左"),
    LTR("单页（从左到右）", "左→右"),
    WEBTOON("条漫（纵向连续）", "条漫"),
}

enum class MangaLibraryLayout(val label: String) {
    COMFORTABLE_GRID("舒适网格"),
    COMPACT_GRID("紧凑网格"),
    LIST("详细列表"),
}

enum class MangaStatus(val label: String) {
    ONGOING("连载中"),
    COMPLETED("已完结"),
    HIATUS("休刊中"),
}

enum class MangaFilter(val label: String) {
    ALL("全部"),
    UNREAD("有未读"),
    ONGOING("连载中"),
    COMPLETED("已完结"),
}

enum class MangaSort(val label: String) {
    LAST_READ("最近阅读"),
    FAVORITED_AT("收藏时间"),
    UNREAD_COUNT("未读话数"),
    TITLE("按书名"),
}

enum class MangaReaderBg(val label: String, val background: Color, val onBackground: Color) {
    PURE_BLACK("纯黑", Color(0xFF0A0A0C), Color(0xFFE5E5EA)),
    DARK_SLATE("暗灰", Color(0xFF1A1C1F), Color(0xFFE5E5EA)),
    WARM_PAPER("暖纸", Color(0xFFF3EFE6), Color(0xFF23201B)),
    PURE_WHITE("纯白", Color(0xFFFFFFFF), Color(0xFF1C1B18)),
}

data class MangaCoverPalette(
    val accent: Color,
    val secondary: Color,
    val surface: Color,
    val ink: Color,
    val motifSeed: Int,
)

data class MangaCategory(
    val id: String,
    val name: String,
    val sortOrder: Int,
)

data class MangaChapter(
    val id: String,
    val mangaId: String,
    val number: Float,
    val name: String,
    val scanlator: String,
    val totalPages: Int,
    val lastPageRead: Int = 0,
    val isRead: Boolean = false,
    val isBookmarked: Boolean = false,
    val dateUploadMs: Long,
    val lastReadAtMs: Long? = null,
)

data class MangaItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val author: String,
    val artist: String,
    val status: MangaStatus,
    val genres: List<String>,
    val description: String,
    val coverUrl: String? = null,
    val palette: MangaCoverPalette,
    val volumeBadge: String,
    val inLibrary: Boolean = true,
    val favoritedAtMs: Long,
    val categoryIds: Set<String>,
    val preferredReadingMode: MangaReadingMode = MangaReadingMode.RTL,
    val chapters: List<MangaChapter>,
) {
    val unreadCount: Int
        get() = chapters.count { !it.isRead }

    val readCount: Int
        get() = chapters.count { it.isRead }

    val lastReadAtMs: Long?
        get() = chapters.mapNotNull { it.lastReadAtMs }.maxOrNull()

    fun nextChapterToRead(): MangaChapter? {
        val inProgress = chapters
            .filter { !it.isRead && it.lastPageRead > 0 }
            .maxByOrNull { it.lastReadAtMs ?: 0L }
        if (inProgress != null) return inProgress
        val firstUnread = chapters
            .filter { !it.isRead }
            .minByOrNull { it.number }
        return firstUnread ?: chapters.maxByOrNull { it.number }
    }
}

data class MangaHistoryEntry(
    val mangaId: String,
    val chapterId: String,
    val pageIndex: Int,
    val totalPages: Int,
    val readAtMs: Long,
)

data class MangaLastReadPreview(
    val mangaId: String,
    val mangaTitle: String,
    val chapterId: String,
    val chapterName: String,
    val pageIndex: Int,
    val totalPages: Int,
    val accentColor: Color,
)

data class MangaLibrarySummary(
    val libraryCount: Int,
    val unreadChapters: Int,
    val lastRead: MangaLastReadPreview?,
)

object SampleMangaCatalog {
    fun initialCategories(): List<MangaCategory> = listOf(
        MangaCategory(id = "cat_reading", name = "正在追更", sortOrder = 0),
        MangaCategory(id = "cat_hall", name = "殿堂收藏", sortOrder = 1),
        MangaCategory(id = "cat_webtoon", name = "条漫精选", sortOrder = 2),
        MangaCategory(id = "cat_backlog", name = "待看清单", sortOrder = 3),
    )

    fun initialMangas(nowMs: Long = System.currentTimeMillis()): List<MangaItem> {
        val day = 86_400_000L
        val hour = 3_600_000L

        fun buildChapters(
            mangaId: String,
            titles: List<String>,
            readUpTo: Int,
            inProgressIndex: Int = -1,
            inProgressPage: Int = 0,
            scanlator: String,
            baseDaysAgo: Int,
        ): List<MangaChapter> {
            return titles.mapIndexed { idx, chTitle ->
                val chNum = (idx + 1).toFloat()
                val pages = 14 + (idx * 3) % 9
                val isRead = idx < readUpTo
                val pageRead = when {
                    isRead -> pages - 1
                    idx == inProgressIndex -> inProgressPage.coerceIn(0, pages - 1)
                    else -> 0
                }
                val readAt = when {
                    idx == inProgressIndex -> nowMs - 2 * hour
                    isRead -> nowMs - (readUpTo - idx).toLong() * day
                    else -> null
                }
                MangaChapter(
                    id = "${mangaId}_ch_${idx + 1}",
                    mangaId = mangaId,
                    number = chNum,
                    name = "第 ${idx + 1} 话  $chTitle",
                    scanlator = scanlator,
                    totalPages = pages,
                    lastPageRead = pageRead,
                    isRead = isRead,
                    isBookmarked = idx == inProgressIndex,
                    dateUploadMs = nowMs - (baseDaysAgo - idx * 3).coerceAtLeast(1).toLong() * day,
                    lastReadAtMs = readAt,
                )
            }.sortedByDescending { it.number }
        }

        return listOf(
            MangaItem(
                id = "manga_frieren",
                title = "葬送的芙莉莲",
                subtitle = "Sousou no Frieren",
                author = "山田钟人",
                artist = "阿部司",
                status = MangaStatus.ONGOING,
                genres = listOf("奇幻", "公路", "治愈", "时间"),
                description = "打倒魔王的勇者一行凯旋之后，寿命漫长的精灵魔法使芙莉莲在昔日同伴离世后，踏上了重新理解「人类」与追忆旅途的北方之旅。本作以克制而细腻的分镜与留白节奏著称。",
                palette = MangaCoverPalette(
                    accent = Color(0xFF1F6E5C),
                    secondary = Color(0xFF5FA693),
                    surface = Color(0xFFE7F2EE),
                    ink = Color(0xFF12362D),
                    motifSeed = 11,
                ),
                volumeBadge = "VOL.13",
                favoritedAtMs = nowMs - 30 * day,
                categoryIds = setOf("cat_reading", "cat_hall"),
                preferredReadingMode = MangaReadingMode.RTL,
                chapters = buildChapters(
                    mangaId = "manga_frieren",
                    titles = listOf(
                        "冒险的终点",
                        "僧侣的谎言",
                        "苍月草",
                        "魔法使的隐藏之物",
                        "杀人的魔法",
                        "新年祭",
                        "灵魂沉眠之地",
                        "百分之一",
                        "幻影鬼",
                        "黄金乡的余晖",
                    ),
                    readUpTo = 6,
                    inProgressIndex = 6,
                    inProgressPage = 7,
                    scanlator = "北境汉化组",
                    baseDaysAgo = 40,
                ),
            ),
            MangaItem(
                id = "manga_dungeon",
                title = "迷宫饭",
                subtitle = "Dungeon Meshi",
                author = "九井谅子",
                artist = "九井谅子",
                status = MangaStatus.COMPLETED,
                genres = listOf("奇幻", "美食", "生态", "冒险"),
                description = "为了在妹妹被红龙消化前赶回迷宫深处，莱欧斯一行在没有盘缠的绝境下决定「就地取材」，把史莱姆、走路菇、宝虫与翼狮统统烹成珍馐，逐步揭开整座地下迷宫精妙绝伦的生态与秘密。",
                palette = MangaCoverPalette(
                    accent = Color(0xFFB45309),
                    secondary = Color(0xFFE09F3E),
                    surface = Color(0xFFFDF3E3),
                    ink = Color(0xFF472104),
                    motifSeed = 23,
                ),
                volumeBadge = "全14卷",
                favoritedAtMs = nowMs - 45 * day,
                categoryIds = setOf("cat_hall"),
                preferredReadingMode = MangaReadingMode.RTL,
                chapters = buildChapters(
                    mangaId = "manga_dungeon",
                    titles = listOf(
                        "水煮蝎子与走路菇",
                        "罗勒烤鸡蛇",
                        "会动的铠甲",
                        "水栖马炖菜",
                        "人鱼与冰霜鱼汤",
                        "红龙之宴",
                        "狂乱魔法师",
                        "黄金乡的餐桌",
                    ),
                    readUpTo = 8,
                    scanlator = "迷宫料理协会",
                    baseDaysAgo = 90,
                ),
            ),
            MangaItem(
                id = "manga_witch_hat",
                title = "尖帽子的魔法工坊",
                subtitle = "Tongari Boushi no Atelier",
                author = "白浜鸥",
                artist = "白浜鸥",
                status = MangaStatus.ONGOING,
                genres = listOf("奇幻", "线条美学", "成长", "悬疑"),
                description = "憧憬魔法的普通女孩可可，偶然窥见了「画下魔法阵便能发动魔法」的禁忌真相。极致的钢笔排线与装饰艺术构图，将魔法工坊的每一页都雕琢成插画集。",
                palette = MangaCoverPalette(
                    accent = Color(0xFF2B4C7E),
                    secondary = Color(0xFF6B8EBF),
                    surface = Color(0xFFEAF0F8),
                    ink = Color(0xFF152742),
                    motifSeed = 37,
                ),
                volumeBadge = "VOL.12",
                favoritedAtMs = nowMs - 14 * day,
                categoryIds = setOf("cat_reading"),
                preferredReadingMode = MangaReadingMode.RTL,
                chapters = buildChapters(
                    mangaId = "manga_witch_hat",
                    titles = listOf(
                        "不可见的魔法阵",
                        "星之泉的试炼",
                        "银夜祭前夕",
                        "墨水与羽毛笔",
                        "帽檐下的秘密",
                        "大讲堂之夜",
                        "双子风环",
                    ),
                    readUpTo = 3,
                    inProgressIndex = 3,
                    inProgressPage = 4,
                    scanlator = "白昼工坊",
                    baseDaysAgo = 30,
                ),
            ),
            MangaItem(
                id = "manga_tower",
                title = "星轨回廊",
                subtitle = "Orbit Corridor",
                author = "林野",
                artist = "林野",
                status = MangaStatus.ONGOING,
                genres = listOf("科幻", "条漫", "赛博", "建筑"),
                description = "专为全彩纵向条漫分镜打造的科幻长卷：在环形轨道电梯停摆三十年后，维修师阿澈带着一只记录仪沿着 42 层废弃站点向上攀登，拼凑城市失落的声景与记忆。",
                palette = MangaCoverPalette(
                    accent = Color(0xFF0E7490),
                    secondary = Color(0xFF38BDF8),
                    surface = Color(0xFFE6F6FA),
                    ink = Color(0xFF083344),
                    motifSeed = 51,
                ),
                volumeBadge = "WEBTOON",
                favoritedAtMs = nowMs - 8 * day,
                categoryIds = setOf("cat_reading", "cat_webtoon"),
                preferredReadingMode = MangaReadingMode.WEBTOON,
                chapters = buildChapters(
                    mangaId = "manga_tower",
                    titles = listOf(
                        "零号中继站",
                        "失重雨水",
                        "旧电台频率",
                        "玻璃穹顶之下",
                        "回声电梯",
                        "黎明轨道",
                    ),
                    readUpTo = 2,
                    inProgressIndex = 2,
                    inProgressPage = 5,
                    scanlator = "原画直供",
                    baseDaysAgo = 25,
                ),
            ),
            MangaItem(
                id = "manga_slam",
                title = "蓝色时期",
                subtitle = "Blue Period",
                author = "山口飞翔",
                artist = "山口飞翔",
                status = MangaStatus.ONGOING,
                genres = listOf("青春", "艺术", "热血", "校园"),
                description = "成绩优异却对未来毫无热情的高中生矢口八虎，在清晨涩谷那抹令人屏息的蓝色中第一次感受到绘画的悸动，决心以零基础挑战录取率最低的东京艺术大学。",
                palette = MangaCoverPalette(
                    accent = Color(0xFF1D4ED8),
                    secondary = Color(0xFF60A5FA),
                    surface = Color(0xFFE9F0FE),
                    ink = Color(0xFF172554),
                    motifSeed = 67,
                ),
                volumeBadge = "VOL.15",
                favoritedAtMs = nowMs - 20 * day,
                categoryIds = setOf("cat_hall", "cat_backlog"),
                preferredReadingMode = MangaReadingMode.RTL,
                chapters = buildChapters(
                    mangaId = "manga_slam",
                    titles = listOf(
                        "清晨五点的涩谷蓝",
                        "石膏像的凝视",
                        "第一次自画像",
                        "夏季合宿",
                        "二次考试的画室",
                        "调色盘之外",
                    ),
                    readUpTo = 1,
                    scanlator = "画室汉化",
                    baseDaysAgo = 35,
                ),
            ),
            MangaItem(
                id = "manga_solanin",
                title = "晚安布布 · 建筑素描集",
                subtitle = "Solanin & Sketches",
                author = "浅野一二〇",
                artist = "浅野一二〇",
                status = MangaStatus.COMPLETED,
                genres = listOf("日常", "青年", "写实", "都市"),
                description = "高密度写实背景与极富张力的留白构图，描绘东京郊区电车沿线年轻人的迷茫、乐队排练与夏日骤雨。",
                palette = MangaCoverPalette(
                    accent = Color(0xFF9F1239),
                    secondary = Color(0xFFFB7185),
                    surface = Color(0xFFFDECEF),
                    ink = Color(0xFF4C0519),
                    motifSeed = 79,
                ),
                volumeBadge = "全2卷",
                favoritedAtMs = nowMs - 60 * day,
                categoryIds = setOf("cat_backlog"),
                preferredReadingMode = MangaReadingMode.LTR,
                chapters = buildChapters(
                    mangaId = "manga_solanin",
                    titles = listOf(
                        "四月的阳台",
                        "电车驶过河堤",
                        "二手吉他与暴雨",
                        "最后一首安可",
                    ),
                    readUpTo = 0,
                    scanlator = "单行本整理",
                    baseDaysAgo = 100,
                ),
            ),
        )
    }
}
