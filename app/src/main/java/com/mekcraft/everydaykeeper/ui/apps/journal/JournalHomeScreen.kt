package com.mekcraft.everydaykeeper.ui.apps.journal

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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.mekcraft.everydaykeeper.core.model.JournalEntryPayload
import com.mekcraft.everydaykeeper.data.remote.NetworkClientProvider
import com.mekcraft.everydaykeeper.ui.theme.KeeperColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal sealed interface JournalBlock {
    data class Paragraph(val text: String) : JournalBlock
    data class AssetImage(val assetId: String, val caption: String) : JournalBlock
}

private val mdImgRegex = Regex("""!\[([^\]]*)\]\(keeper://(?:asset|screenshot)/([A-Za-z0-9]+)\)""")
private val bareAssetRegex = Regex("""keeper://(?:asset|screenshot)/([A-Za-z0-9]+)""")

internal fun parseJournalBlocks(bodyMd: String): List<JournalBlock> {
    if (bodyMd.isBlank()) return emptyList()
    val blocks = mutableListOf<JournalBlock>()
    val textBuf = StringBuilder()

    fun flushText() {
        val t = textBuf.toString().trim()
        if (t.isNotEmpty()) blocks.add(JournalBlock.Paragraph(t))
        textBuf.clear()
    }

    for (line in bodyMd.lines()) {
        val mdMatches = mdImgRegex.findAll(line).toList()
        if (mdMatches.isNotEmpty()) {
            var cursor = 0
            for (m in mdMatches) {
                val before = line.substring(cursor, m.range.first).trim()
                if (before.isNotEmpty()) {
                    if (textBuf.isNotEmpty()) textBuf.append('\n')
                    textBuf.append(before)
                }
                flushText()
                val alt = m.groupValues[1].ifBlank { "插图 ${m.groupValues[2].takeLast(6)}" }
                blocks.add(JournalBlock.AssetImage(m.groupValues[2], alt))
                cursor = m.range.last + 1
            }
            val tail = line.substring(cursor).trim()
            if (tail.isNotEmpty()) {
                if (textBuf.isNotEmpty()) textBuf.append('\n')
                textBuf.append(tail)
            }
            continue
        }

        val bareMatches = bareAssetRegex.findAll(line).toList()
        if (bareMatches.isNotEmpty()) {
            var cursor = 0
            for (m in bareMatches) {
                val before = line.substring(cursor, m.range.first).trim()
                if (before.isNotEmpty()) {
                    if (textBuf.isNotEmpty()) textBuf.append('\n')
                    textBuf.append(before)
                }
                flushText()
                val id = m.groupValues[1]
                blocks.add(JournalBlock.AssetImage(id, "快照 ${id.takeLast(6)}"))
                cursor = m.range.last + 1
            }
            val tail = line.substring(cursor).trim()
            if (tail.isNotEmpty()) {
                if (textBuf.isNotEmpty()) textBuf.append('\n')
                textBuf.append(tail)
            }
            continue
        }

        if (textBuf.isNotEmpty()) textBuf.append('\n')
        textBuf.append(line)
    }
    flushText()
    return blocks
}

@Composable
fun JournalHomeScreen(
    repository: JournalRepository,
    refreshSignal: Int,
    onBack: () -> Unit,
    onCreateNew: () -> Unit,
    onEditEntry: (JournalEntryPayload) -> Unit,
    onEntriesLoaded: (Int) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val imageLoader = remember(context) { NetworkClientProvider.imageLoader(context) }

    var entries by remember { mutableStateOf<List<JournalEntryPayload>>(emptyList()) }
    var activeBaseUrl by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedTag by remember { mutableStateOf<String?>(null) }
    var detailEntry by remember { mutableStateOf<JournalEntryPayload?>(null) }
    var deletingEntry by remember { mutableStateOf<JournalEntryPayload?>(null) }
    var lightboxAssetId by remember { mutableStateOf<String?>(null) }

    fun reload() {
        scope.launch {
            loading = true
            errorMsg = null
            repository.loadEntries(daysBack = 730, limit = 150)
                .onSuccess { (url, list) ->
                    activeBaseUrl = url
                    entries = list
                    onEntriesLoaded(list.size)
                }
                .onFailure { e ->
                    errorMsg = e.message ?: "加载失败"
                }
            loading = false
        }
    }

    LaunchedEffect(refreshSignal) { reload() }

    val allTags = remember(entries) {
        entries.flatMap { it.tags }.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
    }
    val filteredEntries = remember(entries, searchQuery, selectedTag) {
        val q = searchQuery.trim().lowercase()
        entries.filter { e ->
            val tagOk = selectedTag == null || e.tags.any { it.equals(selectedTag, ignoreCase = true) }
            val queryOk = q.isEmpty() ||
                e.title.lowercase().contains(q) ||
                e.bodyMd.lowercase().contains(q) ||
                e.tags.any { it.lowercase().contains(q) }
            tagOk && queryOk
        }
    }
    val groupedByMonth = remember(filteredEntries) {
        val monthFmt = SimpleDateFormat("yyyy年 M月", Locale.getDefault())
        filteredEntries.groupBy { monthFmt.format(Date(it.occurredAt)) }
    }

    Scaffold(
        containerColor = KeeperColors.Canvas,
        topBar = {
            Column(modifier = Modifier.fillMaxWidth().background(KeeperColors.Surface)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "返回",
                            tint = KeeperColors.TextPrimary,
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "日记系统",
                            style = MaterialTheme.typography.titleMedium,
                            color = KeeperColors.TextPrimary,
                        )
                        Text(
                            text = if (loading) "同步中…" else "共 ${entries.size} 篇 · 与 Web 双向同步",
                            style = MaterialTheme.typography.labelSmall,
                            color = KeeperColors.TextMuted,
                        )
                    }
                    IconButton(onClick = { reload() }) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "刷新",
                            tint = KeeperColors.TextSecondary,
                        )
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.Border)
            }
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onCreateNew,
                containerColor = KeeperColors.Primary,
                contentColor = KeeperColors.OnPrimary,
                shape = RoundedCornerShape(16.dp),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "写日记")
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // Search & tag filter header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = KeeperColors.Surface,
                    border = BorderStroke(1.dp, KeeperColors.Border),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = KeeperColors.TextMuted,
                            modifier = Modifier.size(18.dp),
                        )
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "搜索标题、正文或标签…",
                                    style = MaterialTheme.typography.bodySmall,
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
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "清除",
                                tint = KeeperColors.TextMuted,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clickable { searchQuery = "" },
                            )
                        }
                    }
                }

                if (allTags.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        JournalFilterChip(
                            label = "全部",
                            selected = selectedTag == null,
                            onClick = { selectedTag = null },
                        )
                        allTags.forEach { tag ->
                            JournalFilterChip(
                                label = "#$tag",
                                selected = selectedTag == tag,
                                onClick = { selectedTag = if (selectedTag == tag) null else tag },
                            )
                        }
                    }
                }
            }

            when {
                loading && entries.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = KeeperColors.Primary, strokeWidth = 2.5.dp)
                    }
                }
                errorMsg != null && entries.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = errorMsg.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = KeeperColors.Rose,
                            )
                            TextButton(onClick = { reload() }) {
                                Text("重试同步", color = KeeperColors.Primary)
                            }
                        }
                    }
                }
                filteredEntries.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (entries.isEmpty()) "还没有日记，点击右下角 + 写下第一篇吧" else "没有匹配的日记记录",
                            style = MaterialTheme.typography.bodyMedium,
                            color = KeeperColors.TextMuted,
                        )
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        groupedByMonth.forEach { (monthLabel, monthEntries) ->
                            item(key = "hdr_$monthLabel") {
                                Text(
                                    text = "$monthLabel · ${monthEntries.size} 篇",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = KeeperColors.TextMuted,
                                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                                )
                            }
                            items(monthEntries, key = { it.id }) { entry ->
                                JournalEntryCard(
                                    entry = entry,
                                    baseUrl = activeBaseUrl,
                                    imageLoader = imageLoader,
                                    onClick = { detailEntry = entry },
                                    onEdit = { onEditEntry(entry) },
                                    onDelete = { deletingEntry = entry },
                                    onImageClick = { lightboxAssetId = it },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Detail dialog with full rich text + images
    detailEntry?.let { entry ->
        JournalDetailDialog(
            entry = entry,
            baseUrl = activeBaseUrl,
            imageLoader = imageLoader,
            onDismiss = { detailEntry = null },
            onEdit = {
                detailEntry = null
                onEditEntry(entry)
            },
            onDelete = {
                detailEntry = null
                deletingEntry = entry
            },
            onImageClick = { lightboxAssetId = it },
        )
    }

    // Delete confirm dialog
    deletingEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { deletingEntry = null },
            containerColor = KeeperColors.Surface,
            title = { Text("删除日记", style = MaterialTheme.typography.titleMedium) },
            text = {
                Text(
                    text = "确定要删除「${entry.title.ifBlank { "无标题日记" }}」吗？此操作将从服务端移除。",
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val targetId = entry.id
                        deletingEntry = null
                        scope.launch {
                            repository.deleteEntry(targetId).onSuccess {
                                entries = entries.filterNot { it.id == targetId }
                                onEntriesLoaded(entries.size)
                            }.onFailure { err ->
                                errorMsg = err.message
                            }
                        }
                    },
                ) {
                    Text("删除", color = KeeperColors.Rose, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingEntry = null }) {
                    Text("取消", color = KeeperColors.TextSecondary)
                }
            },
        )
    }

    // Fullscreen image lightbox
    lightboxAssetId?.let { assetId ->
        if (activeBaseUrl.isNotBlank()) {
            Dialog(
                onDismissRequest = { lightboxAssetId = null },
                properties = DialogProperties(usePlatformDefaultWidth = false),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.94f))
                        .clickable { lightboxAssetId = null },
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data("$activeBaseUrl/api/v1/assets/$assetId")
                            .crossfade(true)
                            .build(),
                        imageLoader = imageLoader,
                        contentDescription = "原图预览",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(12.dp),
                    )
                    IconButton(
                        onClick = { lightboxAssetId = null },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(16.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.16f)),
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun JournalFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (selected) KeeperColors.Primary else KeeperColors.Surface,
        border = BorderStroke(1.dp, if (selected) KeeperColors.Primary else KeeperColors.Border),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) KeeperColors.OnPrimary else KeeperColors.TextSecondary,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun JournalEntryCard(
    entry: JournalEntryPayload,
    baseUrl: String,
    imageLoader: coil.ImageLoader,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onImageClick: (String) -> Unit,
) {
    val context = LocalContext.current
    val blocks = remember(entry.bodyMd) { parseJournalBlocks(entry.bodyMd) }
    val previewText = remember(blocks) {
        blocks.filterIsInstance<JournalBlock.Paragraph>().joinToString("\n") { it.text }
    }
    val images = remember(blocks) { blocks.filterIsInstance<JournalBlock.AssetImage>() }
    val dateStr = remember(entry.occurredAt) {
        SimpleDateFormat("MM-dd HH:mm · E", Locale.getDefault()).format(Date(entry.occurredAt))
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = KeeperColors.Surface,
        border = BorderStroke(1.dp, KeeperColors.Border),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.title.ifBlank { "无标题记录" },
                        style = MaterialTheme.typography.titleMedium,
                        color = KeeperColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = KeeperColors.TextMuted,
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "编辑",
                            tint = KeeperColors.TextMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = "删除",
                            tint = KeeperColors.TextMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            if (entry.tags.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    entry.tags.forEach { tag ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = KeeperColors.PrimarySoft,
                        ) {
                            Text(
                                text = "#$tag",
                                style = MaterialTheme.typography.labelSmall,
                                color = KeeperColors.Primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }

            if (previewText.isNotEmpty()) {
                Text(
                    text = previewText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = KeeperColors.TextSecondary,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 21.sp,
                )
            }

            if (images.isNotEmpty() && baseUrl.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    images.take(4).forEach { img ->
                        Box(
                            modifier = Modifier
                                .size(width = 120.dp, height = 84.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(KeeperColors.SurfaceElevated)
                                .clickable { onImageClick(img.assetId) },
                            contentAlignment = Alignment.Center,
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data("$baseUrl/api/v1/assets/${img.assetId}?thumb=1")
                                    .crossfade(true)
                                    .build(),
                                imageLoader = imageLoader,
                                contentDescription = img.caption,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    if (images.size > 4) {
                        Box(
                            modifier = Modifier
                                .size(width = 64.dp, height = 84.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(KeeperColors.SurfaceElevated),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "+${images.size - 4}",
                                style = MaterialTheme.typography.labelLarge,
                                color = KeeperColors.TextSecondary,
                            )
                        }
                    }
                }
            } else if (images.isNotEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, tint = KeeperColors.TextMuted, modifier = Modifier.size(14.dp))
                    Text("${images.size} 张附带图片", style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextMuted)
                }
            }
        }
    }
}

@Composable
private fun JournalDetailDialog(
    entry: JournalEntryPayload,
    baseUrl: String,
    imageLoader: coil.ImageLoader,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onImageClick: (String) -> Unit,
) {
    val context = LocalContext.current
    val blocks = remember(entry.bodyMd) { parseJournalBlocks(entry.bodyMd) }
    val dateStr = remember(entry.occurredAt) {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(entry.occurredAt))
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 32.dp)
                .heightIn(max = 640.dp),
            shape = RoundedCornerShape(20.dp),
            color = KeeperColors.Surface,
            border = BorderStroke(1.dp, KeeperColors.Border),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 14.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = entry.title.ifBlank { "无标题记录" },
                            style = MaterialTheme.typography.titleMedium,
                            color = KeeperColors.TextPrimary,
                        )
                        Text(
                            text = dateStr,
                            style = MaterialTheme.typography.labelSmall,
                            color = KeeperColors.TextMuted,
                        )
                    }
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Rounded.Edit, contentDescription = "编辑", tint = KeeperColors.Primary)
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = KeeperColors.Rose)
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = KeeperColors.TextMuted)
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.Border)

                LazyColumn(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (entry.tags.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                entry.tags.forEach { tag ->
                                    Surface(shape = RoundedCornerShape(8.dp), color = KeeperColors.PrimarySoft) {
                                        Text(
                                            text = "#$tag",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = KeeperColors.Primary,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    items(blocks) { blk ->
                        when (blk) {
                            is JournalBlock.Paragraph -> {
                                Text(
                                    text = blk.text,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = KeeperColors.TextPrimary,
                                    lineHeight = 23.sp,
                                )
                            }
                            is JournalBlock.AssetImage -> {
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(200.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(KeeperColors.SurfaceElevated)
                                            .clickable { onImageClick(blk.assetId) },
                                    ) {
                                        if (baseUrl.isNotBlank()) {
                                            AsyncImage(
                                                model = ImageRequest.Builder(context)
                                                    .data("$baseUrl/api/v1/assets/${blk.assetId}?thumb=1")
                                                    .crossfade(true)
                                                    .build(),
                                                imageLoader = imageLoader,
                                                contentDescription = blk.caption,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        }
                                    }
                                    Text(
                                        text = blk.caption,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = KeeperColors.TextMuted,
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
