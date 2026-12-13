package com.mekcraft.everydaykeeper.ui.apps.manga

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mekcraft.everydaykeeper.ui.theme.KeeperColors
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Full-screen immersive Yokai-inspired Manga Reader.
 * Supports RTL (Japanese Manga), LTR, and Webtoon continuous vertical scroll,
 * double-tap zoom, tap-zone page navigation, chapter switching, and floating scrubber HUD.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MangaReaderScreen(
    store: MangaStore,
    mangaId: String,
    initialChapterId: String,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var activeChapterId by remember(mangaId, initialChapterId) { mutableStateOf(initialChapterId) }
    val manga = store.findManga(mangaId)
    val chapter = store.findChapter(mangaId, activeChapterId)

    if (manga == null || chapter == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            TextButton(onClick = onBack) { Text("章节不存在，点击返回") }
        }
        return
    }

    val totalPages = chapter.totalPages.coerceAtLeast(1)
    val readingMode = manga.preferredReadingMode
    val readerBg = store.readerBg
    val accent = manga.palette.accent

    var currentPage by remember(activeChapterId) {
        mutableIntStateOf(chapter.lastPageRead.coerceIn(0, totalPages - 1))
    }
    var controlsVisible by remember { mutableStateOf(true) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var zoomScale by remember(activeChapterId, currentPage) { mutableFloatStateOf(1f) }

    val prevChapter = remember(manga.chapters, activeChapterId) {
        store.adjacentChapter(mangaId, activeChapterId, next = false)
    }
    val nextChapter = remember(manga.chapters, activeChapterId) {
        store.adjacentChapter(mangaId, activeChapterId, next = true)
    }

    // Persist reading progress into MangaStore whenever page changes
    LaunchedEffect(activeChapterId, currentPage) {
        store.recordPageProgress(mangaId, activeChapterId, currentPage)
    }

    val pagerState = rememberPagerState(
        initialPage = currentPage.coerceIn(0, totalPages - 1),
        pageCount = { totalPages },
    )
    val webtoonListState = rememberLazyListState(
        initialFirstVisibleItemIndex = currentPage.coerceIn(0, totalPages - 1),
    )

    // Sync pager -> currentPage
    LaunchedEffect(pagerState, readingMode, activeChapterId) {
        if (readingMode != MangaReadingMode.WEBTOON) {
            pagerState.scrollToPage(currentPage.coerceIn(0, totalPages - 1))
            snapshotFlow { pagerState.currentPage }
                .distinctUntilChanged()
                .collect { p -> currentPage = p }
        }
    }

    // Sync webtoon scroll -> currentPage
    LaunchedEffect(webtoonListState, readingMode, activeChapterId) {
        if (readingMode == MangaReadingMode.WEBTOON) {
            webtoonListState.scrollToItem(currentPage.coerceIn(0, totalPages - 1))
            snapshotFlow { webtoonListState.firstVisibleItemIndex }
                .distinctUntilChanged()
                .collect { p -> currentPage = p.coerceIn(0, totalPages - 1) }
        }
    }

    fun jumpToPage(target: Int) {
        val clamped = target.coerceIn(0, totalPages - 1)
        currentPage = clamped
        scope.launch {
            if (readingMode == MangaReadingMode.WEBTOON) {
                webtoonListState.animateScrollToItem(clamped)
            } else {
                pagerState.animateScrollToPage(clamped)
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(readerBg.background),
    ) {
        // Reader viewport
        if (readingMode == MangaReadingMode.WEBTOON) {
            LazyColumn(
                state = webtoonListState,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = { zoomScale = if (zoomScale > 1.1f) 1f else 1.85f },
                            onTap = { controlsVisible = !controlsVisible },
                        )
                    },
                contentPadding = PaddingValues(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(totalPages, key = { "${activeChapterId}_$it" }) { pageIdx ->
                    MangaStoryboardPage(
                        manga = manga,
                        chapter = chapter,
                        pageIndex = pageIdx,
                        totalPages = totalPages,
                        readerBg = readerBg,
                        isWebtoon = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer(scaleX = zoomScale, scaleY = zoomScale),
                    )
                }
                if (nextChapter != null) {
                    item(key = "next_ch_footer") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = accent,
                                modifier = Modifier.clickable { activeChapterId = nextChapter.id },
                            ) {
                                Text(
                                    text = "进入下一话：${nextChapter.name}",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                                )
                            }
                        }
                    }
                }
            }
        } else {
            val isRtl = readingMode == MangaReadingMode.RTL
            HorizontalPager(
                state = pagerState,
                reverseLayout = isRtl,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(isRtl, totalPages) {
                        detectTapGestures(
                            onDoubleTap = { zoomScale = if (zoomScale > 1.1f) 1f else 2.0f },
                            onTap = { offset ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val ratio = offset.x / w
                                when {
                                    ratio < 0.28f -> {
                                        val delta = if (isRtl) +1 else -1
                                        jumpToPage(pagerState.currentPage + delta)
                                    }
                                    ratio > 0.72f -> {
                                        val delta = if (isRtl) -1 else +1
                                        jumpToPage(pagerState.currentPage + delta)
                                    }
                                    else -> controlsVisible = !controlsVisible
                                }
                            },
                        )
                    },
            ) { pageIdx ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp, vertical = 14.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    MangaStoryboardPage(
                        manga = manga,
                        chapter = chapter,
                        pageIndex = pageIdx,
                        totalPages = totalPages,
                        readerBg = readerBg,
                        isWebtoon = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer(scaleX = zoomScale, scaleY = zoomScale),
                    )
                }
            }
        }

        // Subtle persistent bottom page counter when HUD hidden
        if (store.showPageNumber && !controlsVisible) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color.Black.copy(alpha = 0.55f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 14.dp),
            ) {
                Text(
                    text = "${currentPage + 1} / $totalPages",
                    color = Color.White.copy(alpha = 0.9f),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }

        // Top Floating Control Bar
        AnimatedVisibility(
            visible = controlsVisible,
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Surface(
                color = Color(0xE6141518),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "退出阅读",
                            tint = Color.White,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = manga.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "${chapter.name} · ${readingMode.shortLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(onClick = { store.toggleChapterBookmark(mangaId, activeChapterId) }) {
                        Icon(
                            imageVector = if (chapter.isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                            contentDescription = "书签",
                            tint = if (chapter.isBookmarked) accent else Color.White,
                        )
                    }
                    IconButton(onClick = { showSettingsSheet = true }) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = "阅读设置",
                            tint = Color.White,
                        )
                    }
                }
            }
        }

        // Bottom Floating Scrubber Bar (Yokai pill controls)
        AnimatedVisibility(
            visible = controlsVisible,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xE6141518))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    IconButton(
                        onClick = { prevChapter?.let { activeChapterId = it.id } },
                        enabled = prevChapter != null,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "上一话",
                            tint = if (prevChapter != null) Color.White else Color.White.copy(alpha = 0.3f),
                        )
                    }

                    Text(
                        text = "${currentPage + 1}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                    )

                    Slider(
                        value = currentPage.toFloat(),
                        onValueChange = { jumpToPage(it.toInt()) },
                        valueRange = 0f..(totalPages - 1).coerceAtLeast(1).toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                        ),
                        modifier = Modifier.weight(1f),
                    )

                    Text(
                        text = "$totalPages",
                        color = Color.White.copy(alpha = 0.75f),
                        style = MaterialTheme.typography.labelMedium,
                    )

                    IconButton(
                        onClick = { nextChapter?.let { activeChapterId = it.id } },
                        enabled = nextChapter != null,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "下一话",
                            tint = if (nextChapter != null) Color.White else Color.White.copy(alpha = 0.3f),
                        )
                    }
                }

                // Quick mode & zoom chips
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        MangaReadingMode.entries.forEach { m ->
                            val selected = m == readingMode
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) accent else Color.White.copy(alpha = 0.10f),
                                modifier = Modifier.clickable { store.setMangaReadingMode(mangaId, m) },
                            ) {
                                Text(
                                    text = m.shortLabel,
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.White.copy(alpha = 0.12f),
                        modifier = Modifier.clickable { showSettingsSheet = true },
                    ) {
                        Text(
                            text = if (zoomScale > 1.1f) "缩放 2x" else "背景: ${readerBg.label}",
                            color = Color.White.copy(alpha = 0.9f),
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
    }

    if (showSettingsSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showSettingsSheet = false },
            sheetState = sheetState,
            containerColor = KeeperColors.Surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("阅读器设置", style = MaterialTheme.typography.titleMedium)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("阅读方向", style = MaterialTheme.typography.labelMedium, color = KeeperColors.TextMuted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MangaReadingMode.entries.forEach { m ->
                            val selected = m == readingMode
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) accent else KeeperColors.Canvas,
                                border = BorderStroke(1.dp, if (selected) accent else KeeperColors.Border),
                                modifier = Modifier.clickable { store.setMangaReadingMode(mangaId, m) },
                            ) {
                                Text(
                                    text = m.shortLabel,
                                    color = if (selected) Color.White else KeeperColors.TextSecondary,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("画布背景色", style = MaterialTheme.typography.labelMedium, color = KeeperColors.TextMuted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MangaReaderBg.entries.forEach { bg ->
                            val selected = bg == store.readerBg
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = bg.background,
                                border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) accent else KeeperColors.Border),
                                modifier = Modifier.clickable { store.readerBg = bg },
                            ) {
                                Text(
                                    text = bg.label,
                                    color = bg.onBackground,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text("沉浸模式常驻页码", style = MaterialTheme.typography.bodyMedium)
                        Text("隐藏工具栏时在底部显示当前页码", style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextMuted)
                    }
                    Switch(
                        checked = store.showPageNumber,
                        onCheckedChange = { store.showPageNumber = it },
                        colors = SwitchDefaults.colors(checkedTrackColor = accent),
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
            }
        }
    }
}

/**
 * Renders high-craft manga storyboard panels for frontend UI/UX verification
 * (title splash page, varied multi-panel compositions with speech bubbles & halftone accents, and chapter end card).
 */
@Composable
private fun MangaStoryboardPage(
    manga: MangaItem,
    chapter: MangaChapter,
    pageIndex: Int,
    totalPages: Int,
    readerBg: MangaReaderBg,
    isWebtoon: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = manga.palette.accent
    val paperColor = if (readerBg == MangaReaderBg.WARM_PAPER) Color(0xFFFDFBF6) else Color(0xFFF8F7F3)
    val inkColor = Color(0xFF1A1917)

    Box(
        modifier = modifier
            .aspectRatio(if (isWebtoon) 0.62f else 0.71f)
            .clip(RoundedCornerShape(if (isWebtoon) 2.dp else 6.dp))
            .background(paperColor),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val pad = w * 0.055f
            val gutter = w * 0.028f
            val innerW = w - pad * 2
            val innerH = h - pad * 2
            val strokeW = 2.dp.toPx()

            fun drawPanel(x: Float, y: Float, pw: Float, ph: Float, toneAlpha: Float = 0.05f, tinted: Boolean = false) {
                drawRect(
                    color = if (tinted) accent.copy(alpha = 0.14f) else inkColor.copy(alpha = toneAlpha),
                    topLeft = Offset(x, y),
                    size = Size(pw, ph),
                )
                drawRect(
                    color = inkColor,
                    topLeft = Offset(x, y),
                    size = Size(pw, ph),
                    style = Stroke(width = strokeW),
                )
            }

            fun drawSpeechBubble(cx: Float, cy: Float, bw: Float, bh: Float) {
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(cx - bw / 2f, cy - bh / 2f),
                    size = Size(bw, bh),
                    cornerRadius = CornerRadius(bh * 0.45f, bh * 0.45f),
                )
                drawRoundRect(
                    color = inkColor,
                    topLeft = Offset(cx - bw / 2f, cy - bh / 2f),
                    size = Size(bw, bh),
                    cornerRadius = CornerRadius(bh * 0.45f, bh * 0.45f),
                    style = Stroke(width = 1.4.dp.toPx()),
                )
            }

            when {
                pageIndex == 0 -> {
                    // Chapter splash title page
                    drawPanel(pad, pad, innerW, innerH, tinted = true)
                    drawCircle(
                        color = accent.copy(alpha = 0.22f),
                        radius = innerW * 0.34f,
                        center = Offset(w * 0.56f, h * 0.42f),
                    )
                    drawCircle(
                        color = inkColor.copy(alpha = 0.65f),
                        radius = innerW * 0.24f,
                        center = Offset(w * 0.56f, h * 0.42f),
                        style = Stroke(width = 1.5.dp.toPx()),
                    )
                }
                pageIndex == totalPages - 1 -> {
                    // Closing panel + cliffhanger spread
                    val topH = innerH * 0.54f
                    drawPanel(pad, pad, innerW, topH, tinted = true)
                    drawPanel(pad, pad + topH + gutter, innerW, innerH - topH - gutter, toneAlpha = 0.04f)
                    drawSpeechBubble(w * 0.32f, pad + topH * 0.35f, innerW * 0.26f, topH * 0.34f)
                }
                pageIndex % 3 == 1 -> {
                    // 3-row classic Japanese manga layout
                    val r1 = innerH * 0.34f
                    val r2 = innerH * 0.32f
                    val r3 = innerH - r1 - r2 - gutter * 2
                    val leftW = innerW * 0.46f
                    val rightW = innerW - leftW - gutter

                    drawPanel(pad, pad, innerW, r1, tinted = true)
                    drawPanel(pad, pad + r1 + gutter, leftW, r2, toneAlpha = 0.06f)
                    drawPanel(pad + leftW + gutter, pad + r1 + gutter, rightW, r2, toneAlpha = 0.03f)
                    drawPanel(pad, pad + r1 + r2 + gutter * 2, innerW, r3, toneAlpha = 0.08f)

                    drawSpeechBubble(pad + innerW * 0.74f, pad + r1 * 0.46f, innerW * 0.22f, r1 * 0.52f)
                    drawSpeechBubble(pad + leftW * 0.45f, pad + r1 + gutter + r2 * 0.35f, leftW * 0.42f, r2 * 0.38f)
                }
                pageIndex % 3 == 2 -> {
                    // Dramatic tall vertical + 2-stack side panels
                    val leftW = innerW * 0.54f
                    val rightW = innerW - leftW - gutter
                    val halfH = (innerH - gutter) / 2f

                    drawPanel(pad, pad, leftW, innerH, tinted = true)
                    drawPanel(pad + leftW + gutter, pad, rightW, halfH, toneAlpha = 0.04f)
                    drawPanel(pad + leftW + gutter, pad + halfH + gutter, rightW, halfH, toneAlpha = 0.09f)

                    drawSpeechBubble(pad + leftW * 0.35f, pad + innerH * 0.24f, leftW * 0.36f, innerH * 0.16f)
                    drawSpeechBubble(pad + leftW + gutter + rightW * 0.55f, pad + halfH * 0.52f, rightW * 0.5f, halfH * 0.32f)
                }
                else -> {
                    // 4-panel balanced grid
                    val halfW = (innerW - gutter) / 2f
                    val topH = innerH * 0.28f
                    val midH = innerH * 0.40f
                    val botH = innerH - topH - midH - gutter * 2

                    drawPanel(pad, pad, halfW, topH, toneAlpha = 0.04f)
                    drawPanel(pad + halfW + gutter, pad, halfW, topH, toneAlpha = 0.07f)
                    drawPanel(pad, pad + topH + gutter, innerW, midH, tinted = true)
                    drawPanel(pad, pad + topH + midH + gutter * 2, innerW, botH, toneAlpha = 0.05f)

                    drawSpeechBubble(pad + innerW * 0.26f, pad + topH + gutter + midH * 0.36f, innerW * 0.24f, midH * 0.36f)
                }
            }
        }

        // Overlay editorial caption so user can verify exact page progression in RTL / LTR / Webtoon
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            if (pageIndex == 0) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = manga.volumeBadge,
                        color = accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.sp,
                    )
                    Text(
                        text = manga.title,
                        color = inkColor,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = chapter.name,
                        color = inkColor.copy(alpha = 0.72f),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(1.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Text(
                    text = if (pageIndex == totalPages - 1) "— 本话完 —" else "P.${pageIndex + 1} · ${manga.preferredReadingMode.shortLabel} 演示分镜",
                    color = inkColor.copy(alpha = 0.55f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = "${pageIndex + 1} / $totalPages",
                    color = accent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
