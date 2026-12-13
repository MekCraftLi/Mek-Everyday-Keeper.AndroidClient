package com.mekcraft.everydaykeeper.ui.apps.manga

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mekcraft.everydaykeeper.ui.theme.KeeperColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Yokai-inspired Manga Detail Screen with Dynamic Cover Accent theming.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MangaDetailScreen(
    store: MangaStore,
    mangaId: String,
    onBack: () -> Unit,
    onStartReading: (mangaId: String, chapterId: String) -> Unit,
) {
    val manga = store.findManga(mangaId)
    if (manga == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            TextButton(onClick = onBack) { Text("未找到该漫画，点击返回") }
        }
        return
    }

    val accent = manga.palette.accent
    val accentSoft = manga.palette.surface
    var descExpanded by remember(mangaId) { mutableStateOf(false) }
    var reverseSort by remember(mangaId) { mutableStateOf(true) }
    var unreadOnly by remember(mangaId) { mutableStateOf(false) }
    var showCategorySheet by remember { mutableStateOf(false) }

    val displayedChapters = remember(manga.chapters, reverseSort, unreadOnly) {
        val base = if (unreadOnly) manga.chapters.filter { !it.isRead } else manga.chapters
        if (reverseSort) base.sortedByDescending { it.number } else base.sortedBy { it.number }
    }
    val nextChapter = remember(manga.chapters) { manga.nextChapterToRead() }

    Scaffold(
        containerColor = KeeperColors.Canvas,
        floatingActionButton = {
            if (nextChapter != null) {
                ExtendedFloatingActionButton(
                    onClick = { onStartReading(manga.id, nextChapter.id) },
                    containerColor = accent,
                    contentColor = Color.White,
                    shape = RoundedCornerShape(16.dp),
                    icon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                    text = {
                        val label = if (nextChapter.lastPageRead > 0 && !nextChapter.isRead) {
                            "继续 · 第 ${nextChapter.number.toInt()} 话"
                        } else {
                            "开始阅读 · 第 ${nextChapter.number.toInt()} 话"
                        }
                        Text(label, fontWeight = FontWeight.SemiBold)
                    },
                )
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            // Dynamic Cover Accent Hero Banner
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    accent.copy(alpha = 0.24f),
                                    accentSoft.copy(alpha = 0.45f),
                                    KeeperColors.Canvas,
                                ),
                            ),
                        ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IconButton(onClick = onBack) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "返回书架",
                                    tint = KeeperColors.TextPrimary,
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = accent.copy(alpha = 0.14f),
                            ) {
                                Text(
                                    text = manga.preferredReadingMode.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accent,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MangaCoverArt(
                                manga = manga,
                                modifier = Modifier.width(114.dp),
                                cornerRadius = 12.dp,
                                showUnreadBadge = false,
                                showProgressBar = true,
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = manga.title,
                                    style = MaterialTheme.typography.headlineSmall.copy(fontSize = 21.sp),
                                    color = KeeperColors.TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = manga.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = KeeperColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "作者 ${manga.author}" + if (manga.artist != manga.author) " · 作画 ${manga.artist}" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = KeeperColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = accent.copy(alpha = 0.15f),
                                    ) {
                                        Text(
                                            text = manga.status.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = accent,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = KeeperColors.Surface,
                                        border = BorderStroke(1.dp, KeeperColors.Border),
                                    ) {
                                        Text(
                                            text = "${manga.readCount}/${manga.chapters.size} 已读",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = KeeperColors.TextSecondary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }
                        }

                        // Action Bar (Yokai quick actions)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            DetailActionButton(
                                icon = if (manga.inLibrary) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                                label = if (manga.inLibrary) "已收藏" else "收藏",
                                active = manga.inLibrary,
                                accent = accent,
                                onClick = { store.toggleFavorite(manga.id) },
                            )
                            DetailActionButton(
                                icon = Icons.Rounded.FolderOpen,
                                label = "分类 (${manga.categoryIds.size})",
                                active = manga.categoryIds.isNotEmpty(),
                                accent = accent,
                                onClick = { showCategorySheet = true },
                            )
                            DetailActionButton(
                                icon = Icons.Rounded.MenuBook,
                                label = manga.preferredReadingMode.shortLabel,
                                active = false,
                                accent = accent,
                                onClick = {
                                    val modes = MangaReadingMode.entries
                                    val next = modes[(manga.preferredReadingMode.ordinal + 1) % modes.size]
                                    store.setMangaReadingMode(manga.id, next)
                                },
                            )
                            DetailActionButton(
                                icon = Icons.Rounded.DoneAll,
                                label = "全部已读",
                                active = manga.unreadCount == 0,
                                accent = accent,
                                onClick = { store.markAllChaptersRead(manga.id) },
                            )
                        }
                    }
                }
            }

            // Synopsis & Genres
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { descExpanded = !descExpanded },
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = manga.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = KeeperColors.TextSecondary,
                            lineHeight = 20.sp,
                            maxLines = if (descExpanded) Int.MAX_VALUE else 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = if (descExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                tint = KeeperColors.TextMuted,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        manga.genres.forEach { genre ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = KeeperColors.Surface,
                                border = BorderStroke(1.dp, KeeperColors.Border),
                            ) {
                                Text(
                                    text = genre,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = KeeperColors.TextSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }
                }
            }

            // Chapter list header
            item {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = KeeperColors.Border,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${displayedChapters.size} 话",
                        style = MaterialTheme.typography.titleMedium,
                        color = KeeperColors.TextPrimary,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (unreadOnly) accent.copy(alpha = 0.14f) else KeeperColors.Surface,
                            border = BorderStroke(1.dp, if (unreadOnly) accent else KeeperColors.Border),
                            modifier = Modifier.clickable { unreadOnly = !unreadOnly },
                        ) {
                            Text(
                                text = "仅未读",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (unreadOnly) accent else KeeperColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = KeeperColors.Surface,
                            border = BorderStroke(1.dp, KeeperColors.Border),
                            modifier = Modifier.clickable { reverseSort = !reverseSort },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Icon(Icons.Rounded.SwapVert, contentDescription = null, tint = KeeperColors.TextSecondary, modifier = Modifier.size(14.dp))
                                Text(
                                    text = if (reverseSort) "最新优先" else "从头排序",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = KeeperColors.TextSecondary,
                                )
                            }
                        }
                    }
                }
            }

            // Chapters
            items(displayedChapters, key = { it.id }) { chapter ->
                ChapterRow(
                    chapter = chapter,
                    accent = accent,
                    onOpen = { onStartReading(manga.id, chapter.id) },
                    onToggleRead = { store.toggleChapterRead(manga.id, chapter.id) },
                    onToggleBookmark = { store.toggleChapterBookmark(manga.id, chapter.id) },
                )
            }
        }
    }

    if (showCategorySheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var draftSelection by remember(manga.categoryIds) { mutableStateOf(manga.categoryIds) }
        ModalBottomSheet(
            onDismissRequest = { showCategorySheet = false },
            sheetState = sheetState,
            containerColor = KeeperColors.Surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("选择收藏分类", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(4.dp))
                store.categories.forEach { cat ->
                    val checked = cat.id in draftSelection
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                draftSelection = if (checked) draftSelection - cat.id else draftSelection + cat.id
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = checked,
                            onCheckedChange = {
                                draftSelection = if (it) draftSelection + cat.id else draftSelection - cat.id
                            },
                            colors = CheckboxDefaults.colors(checkedColor = accent),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(cat.name, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 14.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(onClick = { showCategorySheet = false }) {
                        Text("取消", color = KeeperColors.TextSecondary)
                    }
                    TextButton(
                        onClick = {
                            store.setMangaCategories(manga.id, draftSelection)
                            showCategorySheet = false
                        },
                    ) {
                        Text("确认", color = accent, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailActionButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) accent else KeeperColors.TextSecondary,
            modifier = Modifier.size(22.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) accent else KeeperColors.TextSecondary,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun ChapterRow(
    chapter: MangaChapter,
    accent: Color,
    onOpen: () -> Unit,
    onToggleRead: () -> Unit,
    onToggleBookmark: () -> Unit,
) {
    val dateStr = remember(chapter.dateUploadMs) {
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(chapter.dateUploadMs))
    }
    val titleColor = if (chapter.isRead) KeeperColors.TextMuted else KeeperColors.TextPrimary

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (chapter.isBookmarked) {
                    Icon(
                        imageVector = Icons.Rounded.Bookmark,
                        contentDescription = "已加书签",
                        tint = accent,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Text(
                    text = chapter.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = titleColor,
                    fontWeight = if (chapter.isRead) FontWeight.Normal else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val progressNote = when {
                chapter.isRead -> "已读完 · ${chapter.totalPages} 页"
                chapter.lastPageRead > 0 -> "读至第 ${chapter.lastPageRead + 1}/${chapter.totalPages} 页"
                else -> "${chapter.totalPages} 页"
            }
            Text(
                text = "$dateStr · $progressNote · ${chapter.scanlator}",
                style = MaterialTheme.typography.labelSmall,
                color = if (!chapter.isRead && chapter.lastPageRead > 0) accent else KeeperColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        IconButton(onClick = onToggleBookmark, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = if (chapter.isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                contentDescription = "书签",
                tint = if (chapter.isBookmarked) accent else KeeperColors.TextMuted,
                modifier = Modifier.size(18.dp),
            )
        }
        IconButton(onClick = onToggleRead, modifier = Modifier.size(34.dp)) {
            Icon(
                imageVector = if (chapter.isRead) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = "切换已读",
                tint = if (chapter.isRead) accent else KeeperColors.TextMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
