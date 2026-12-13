package com.mekcraft.everydaykeeper.ui.apps.manga

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ViewComfy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mekcraft.everydaykeeper.ui.theme.KeeperColors

private enum class MangaSubTab(val label: String, val icon: ImageVector) {
    LIBRARY("书架", Icons.Rounded.AutoStories),
    HISTORY("最近", Icons.Rounded.History),
    CATEGORIES("分类", Icons.Rounded.FolderCopy),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MangaLibraryScreen(
    store: MangaStore,
    onBack: () -> Unit,
    onOpenManga: (String) -> Unit,
    onOpenReader: (mangaId: String, chapterId: String) -> Unit,
) {
    var activeTabIndex by remember { mutableIntStateOf(0) }
    val activeTab = MangaSubTab.entries[activeTabIndex]
    var searchQuery by remember { mutableStateOf("") }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showNewCategoryDialog by remember { mutableStateOf(false) }
    var newCategoryName by remember { mutableStateOf("") }

    val filteredMangas = remember(
        store.mangas,
        searchQuery,
        store.activeFilter,
        store.activeSort,
    ) {
        val q = searchQuery.trim().lowercase()
        val base = store.mangas.filter { m ->
            if (!m.inLibrary) return@filter false
            val matchesQuery = q.isEmpty() ||
                m.title.lowercase().contains(q) ||
                m.subtitle.lowercase().contains(q) ||
                m.author.lowercase().contains(q) ||
                m.genres.any { it.lowercase().contains(q) }
            val matchesFilter = when (store.activeFilter) {
                MangaFilter.ALL -> true
                MangaFilter.UNREAD -> m.unreadCount > 0
                MangaFilter.ONGOING -> m.status == MangaStatus.ONGOING
                MangaFilter.COMPLETED -> m.status == MangaStatus.COMPLETED
            }
            matchesQuery && matchesFilter
        }
        when (store.activeSort) {
            MangaSort.LAST_READ -> base.sortedByDescending { it.lastReadAtMs ?: 0L }
            MangaSort.FAVORITED_AT -> base.sortedByDescending { it.favoritedAtMs }
            MangaSort.UNREAD_COUNT -> base.sortedByDescending { it.unreadCount }
            MangaSort.TITLE -> base.sortedBy { it.title }
        }
    }

    Scaffold(
        containerColor = KeeperColors.Canvas,
        bottomBar = {
            // Yokai-inspired clean floating pill sub-navigation
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(KeeperColors.Canvas)
                    .padding(horizontal = 24.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = KeeperColors.Surface,
                    border = BorderStroke(1.dp, KeeperColors.Border),
                    shadowElevation = 4.dp,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        MangaSubTab.entries.forEachIndexed { idx, tab ->
                            val selected = idx == activeTabIndex
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (selected) KeeperColors.PrimarySoft else Color.Transparent,
                                modifier = Modifier.clickable { activeTabIndex = idx },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tab.label,
                                        tint = if (selected) KeeperColors.Primary else KeeperColors.TextMuted,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = tab.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) KeeperColors.Primary else KeeperColors.TextSecondary,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // Yokai signature floating search bar header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = KeeperColors.Surface,
                    border = BorderStroke(1.dp, KeeperColors.Border),
                    shadowElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onBack, modifier = Modifier.size(38.dp)) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "返回应用中心",
                                tint = KeeperColors.TextPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        if (activeTab == MangaSubTab.LIBRARY) {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = KeeperColors.TextMuted,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(modifier = Modifier.weight(1f)) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = "搜索书架（${filteredMangas.size} 部）…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = KeeperColors.TextMuted,
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.bodyMedium.copy(color = KeeperColors.TextPrimary),
                                    cursorBrush = SolidColor(KeeperColors.Primary),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(34.dp)) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "清除",
                                        tint = KeeperColors.TextMuted,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                            // Cycle layout button (Yokai quick toggle)
                            IconButton(
                                onClick = {
                                    val entries = MangaLibraryLayout.entries
                                    store.layout = entries[(store.layout.ordinal + 1) % entries.size]
                                },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = when (store.layout) {
                                        MangaLibraryLayout.COMFORTABLE_GRID -> Icons.Rounded.GridView
                                        MangaLibraryLayout.COMPACT_GRID -> Icons.Rounded.ViewComfy
                                        MangaLibraryLayout.LIST -> Icons.AutoMirrored.Rounded.ViewList
                                    },
                                    contentDescription = "切换视图",
                                    tint = KeeperColors.TextSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            IconButton(
                                onClick = { showFilterSheet = true },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.FilterList,
                                    contentDescription = "筛选与排序",
                                    tint = if (store.activeFilter != MangaFilter.ALL) KeeperColors.Primary else KeeperColors.TextSecondary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        } else {
                            Text(
                                text = if (activeTab == MangaSubTab.HISTORY) "最近阅读" else "收藏分类",
                                style = MaterialTheme.typography.titleMedium,
                                color = KeeperColors.TextPrimary,
                                modifier = Modifier.weight(1f).padding(start = 6.dp),
                            )
                            if (activeTab == MangaSubTab.CATEGORIES) {
                                IconButton(
                                    onClick = { showNewCategoryDialog = true },
                                    modifier = Modifier.size(38.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = "新建分类",
                                        tint = KeeperColors.Primary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            when (activeTab) {
                MangaSubTab.LIBRARY -> {
                    MangaLibraryContent(
                        store = store,
                        filteredMangas = filteredMangas,
                        onOpenManga = onOpenManga,
                        onQuickResume = onOpenReader,
                    )
                }
                MangaSubTab.HISTORY -> {
                    MangaHistoryContent(
                        store = store,
                        onOpenManga = onOpenManga,
                        onResume = onOpenReader,
                    )
                }
                MangaSubTab.CATEGORIES -> {
                    MangaCategoriesContent(
                        store = store,
                        onAddCategory = { showNewCategoryDialog = true },
                        onJumpCategory = { activeTabIndex = 0 },
                    )
                }
            }
        }
    }

    if (showFilterSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            sheetState = sheetState,
            containerColor = KeeperColors.Surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("显示与筛选", style = MaterialTheme.typography.titleMedium)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("按分类折叠单列视图", style = MaterialTheme.typography.bodyMedium)
                        Text("Yokai 风格：点击分类头快速收起或展开", style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextMuted)
                    }
                    Switch(
                        checked = store.singleListByCategory,
                        onCheckedChange = { store.singleListByCategory = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = KeeperColors.Primary),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("布局模式", style = MaterialTheme.typography.labelMedium, color = KeeperColors.TextMuted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MangaLibraryLayout.entries.forEach { mode ->
                            YokaiChip(
                                label = mode.label,
                                selected = store.layout == mode,
                                onClick = { store.layout = mode },
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("筛选条件", style = MaterialTheme.typography.labelMedium, color = KeeperColors.TextMuted)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MangaFilter.entries.forEach { f ->
                            YokaiChip(
                                label = f.label,
                                selected = store.activeFilter == f,
                                onClick = { store.activeFilter = f },
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("排序方式", style = MaterialTheme.typography.labelMedium, color = KeeperColors.TextMuted)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MangaSort.entries.forEach { s ->
                            YokaiChip(
                                label = s.label,
                                selected = store.activeSort == s,
                                onClick = { store.activeSort = s },
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showNewCategoryDialog) {
        AlertDialog(
            onDismissRequest = { showNewCategoryDialog = false },
            containerColor = KeeperColors.Surface,
            title = { Text("新建收藏分类", style = MaterialTheme.typography.titleMedium) },
            text = {
                OutlinedTextField(
                    value = newCategoryName,
                    onValueChange = { newCategoryName = it },
                    singleLine = true,
                    placeholder = { Text("例如：科幻佳作、周末补番") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (store.addCategory(newCategoryName)) {
                            newCategoryName = ""
                            showNewCategoryDialog = false
                        }
                    },
                ) {
                    Text("添加", color = KeeperColors.Primary, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewCategoryDialog = false }) {
                    Text("取消", color = KeeperColors.TextSecondary)
                }
            },
        )
    }
}

@Composable
private fun MangaLibraryContent(
    store: MangaStore,
    filteredMangas: List<MangaItem>,
    onOpenManga: (String) -> Unit,
    onQuickResume: (mangaId: String, chapterId: String) -> Unit,
) {
    if (filteredMangas.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("当前筛选条件下暂无漫画", style = MaterialTheme.typography.bodyMedium, color = KeeperColors.TextMuted)
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Active filter strip
        if (store.activeFilter != MangaFilter.ALL) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    YokaiChip(
                        label = "筛选: ${store.activeFilter.label} ×",
                        selected = true,
                        onClick = { store.activeFilter = MangaFilter.ALL },
                    )
                    Text(
                        text = "排序: ${store.activeSort.label}",
                        style = MaterialTheme.typography.labelSmall,
                        color = KeeperColors.TextMuted,
                    )
                }
            }
        }

        if (store.singleListByCategory) {
            store.categories.forEach { cat ->
                val catItems = filteredMangas.filter { cat.id in it.categoryIds }
                if (catItems.isEmpty()) return@forEach
                val collapsed = cat.id in store.collapsedCategoryIds

                item(key = "cat_hdr_${cat.id}") {
                    val chevronRot by animateFloatAsState(
                        targetValue = if (collapsed) -90f else 0f,
                        label = "catChevron",
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { store.toggleCategoryCollapsed(cat.id) }
                            .padding(vertical = 6.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = cat.name,
                                style = MaterialTheme.typography.titleSmall,
                                color = KeeperColors.TextPrimary,
                            )
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = KeeperColors.SurfaceElevated,
                            ) {
                                Text(
                                    text = "${catItems.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = KeeperColors.TextSecondary,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Rounded.ExpandMore,
                            contentDescription = if (collapsed) "展开" else "折叠",
                            tint = KeeperColors.TextMuted,
                            modifier = Modifier.size(20.dp).rotate(chevronRot),
                        )
                    }
                }

                item(key = "cat_body_${cat.id}") {
                    AnimatedVisibility(visible = !collapsed) {
                        MangaItemsLayoutBlock(
                            items = catItems,
                            layout = store.layout,
                            onOpenManga = onOpenManga,
                            onQuickResume = onQuickResume,
                        )
                    }
                }
            }
        } else {
            item(key = "flat_body") {
                MangaItemsLayoutBlock(
                    items = filteredMangas,
                    layout = store.layout,
                    onOpenManga = onOpenManga,
                    onQuickResume = onQuickResume,
                )
            }
        }
    }
}

@Composable
private fun MangaItemsLayoutBlock(
    items: List<MangaItem>,
    layout: MangaLibraryLayout,
    onOpenManga: (String) -> Unit,
    onQuickResume: (mangaId: String, chapterId: String) -> Unit,
) {
    when (layout) {
        MangaLibraryLayout.COMFORTABLE_GRID,
        MangaLibraryLayout.COMPACT_GRID,
        -> {
            val compact = layout == MangaLibraryLayout.COMPACT_GRID
            val rows = items.chunked(3)
            Column(verticalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 14.dp)) {
                rows.forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        rowItems.forEach { manga ->
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onOpenManga(manga.id) },
                                verticalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                MangaCoverArt(
                                    manga = manga,
                                    modifier = Modifier.fillMaxWidth(),
                                    showOverlayTitle = compact,
                                )
                                if (!compact) {
                                    Text(
                                        text = manga.title,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontSize = 12.5.sp,
                                        color = KeeperColors.TextPrimary,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        MangaLibraryLayout.LIST -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items.forEach { manga ->
                    val nextCh = manga.nextChapterToRead()
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = KeeperColors.Surface,
                        border = BorderStroke(1.dp, KeeperColors.Border),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenManga(manga.id) },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            MangaCoverArt(
                                manga = manga,
                                modifier = Modifier.width(54.dp),
                                cornerRadius = 8.dp,
                                showUnreadBadge = false,
                                showProgressBar = true,
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                            ) {
                                Text(
                                    text = manga.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${manga.author} · ${manga.status.label} · ${manga.preferredReadingMode.shortLabel}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = KeeperColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = if (manga.unreadCount > 0) "剩余 ${manga.unreadCount} 话未读" else "已全部读完",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (manga.unreadCount > 0) manga.palette.accent else KeeperColors.TextMuted,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                            if (nextCh != null) {
                                Surface(
                                    shape = CircleShape,
                                    color = manga.palette.accent.copy(alpha = 0.14f),
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clickable { onQuickResume(manga.id, nextCh.id) },
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = "继续阅读",
                                            tint = manga.palette.accent,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MangaHistoryContent(
    store: MangaStore,
    onOpenManga: (String) -> Unit,
    onResume: (mangaId: String, chapterId: String) -> Unit,
) {
    if (store.history.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("还没有阅读记录，去书架挑一本开始读吧", style = MaterialTheme.typography.bodyMedium, color = KeeperColors.TextMuted)
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(store.history, key = { "${it.mangaId}_${it.chapterId}" }) { entry ->
            val manga = store.findManga(entry.mangaId) ?: return@items
            val chapter = store.findChapter(entry.mangaId, entry.chapterId) ?: return@items
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = KeeperColors.Surface,
                border = BorderStroke(1.dp, KeeperColors.Border),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onResume(manga.id, chapter.id) },
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    MangaCoverArt(
                        manga = manga,
                        modifier = Modifier
                            .width(52.dp)
                            .clickable { onOpenManga(manga.id) },
                        cornerRadius = 8.dp,
                        showUnreadBadge = false,
                        showProgressBar = false,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Text(
                            text = manga.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = chapter.name,
                            style = MaterialTheme.typography.bodySmall,
                            color = KeeperColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "第 ${entry.pageIndex + 1} / ${entry.totalPages} 页 · ${formatRelativeTime(entry.readAtMs)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = KeeperColors.TextMuted,
                        )
                    }
                    IconButton(
                        onClick = { store.clearHistoryEntry(entry.mangaId, entry.chapterId) },
                        modifier = Modifier.size(34.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "移除记录",
                            tint = KeeperColors.TextMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = manga.palette.accent,
                        modifier = Modifier
                            .size(34.dp)
                            .clickable { onResume(manga.id, chapter.id) },
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "继续阅读",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MangaCategoriesContent(
    store: MangaStore,
    onAddCategory: () -> Unit,
    onJumpCategory: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(store.categories, key = { it.id }) { cat ->
            val count = store.mangas.count { it.inLibrary && cat.id in it.categoryIds }
            val unread = store.mangas.filter { it.inLibrary && cat.id in it.categoryIds }.sumOf { it.unreadCount }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = KeeperColors.Surface,
                border = BorderStroke(1.dp, KeeperColors.Border),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onJumpCategory),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(cat.name, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "$count 部收藏 · $unread 话未读",
                            style = MaterialTheme.typography.labelSmall,
                            color = KeeperColors.TextMuted,
                        )
                    }
                    Surface(shape = RoundedCornerShape(10.dp), color = KeeperColors.PrimarySoft) {
                        Text(
                            text = "$count",
                            style = MaterialTheme.typography.labelLarge,
                            color = KeeperColors.Primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
        item {
            HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.Border, modifier = Modifier.padding(vertical = 4.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = KeeperColors.PrimarySoft,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onAddCategory),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, tint = KeeperColors.Primary, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("新建自定义分类", style = MaterialTheme.typography.labelLarge, color = KeeperColors.Primary)
                }
            }
        }
    }
}

@Composable
private fun YokaiChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) KeeperColors.Primary else KeeperColors.Canvas,
        border = BorderStroke(1.dp, if (selected) KeeperColors.Primary else KeeperColors.Border),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) KeeperColors.OnPrimary else KeeperColors.TextSecondary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        )
    }
}

private fun formatRelativeTime(tsMs: Long): String {
    val diffSec = ((System.currentTimeMillis() - tsMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60 -> "刚刚"
        diffSec < 3600 -> "${diffSec / 60} 分钟前"
        diffSec < 86400 -> "${diffSec / 3600} 小时前"
        else -> "${diffSec / 86400} 天前"
    }
}
