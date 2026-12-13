package com.mekcraft.everydaykeeper.ui.apps.journal

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.mekcraft.everydaykeeper.core.model.JournalEntryPayload
import com.mekcraft.everydaykeeper.data.remote.NetworkClientProvider
import com.mekcraft.everydaykeeper.ui.theme.KeeperColors
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun JournalEditorScreen(
    repository: JournalRepository,
    editingEntry: JournalEntryPayload?,
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val imageLoader = remember(context) { NetworkClientProvider.imageLoader(context) }

    val initialDraft = remember(editingEntry?.id) {
        if (editingEntry != null) {
            JournalDraft(
                title = editingEntry.title,
                tagsText = editingEntry.tags.joinToString(", "),
                bodyMd = editingEntry.bodyMd,
            )
        } else {
            repository.loadDraft()
        }
    }

    var title by remember(editingEntry?.id) { mutableStateOf(initialDraft.title) }
    var tagsText by remember(editingEntry?.id) { mutableStateOf(initialDraft.tagsText) }
    var bodyMd by remember(editingEntry?.id) { mutableStateOf(initialDraft.bodyMd) }
    var previewMode by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var uploadingImg by remember { mutableStateOf(false) }
    var activeBaseUrl by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        activeBaseUrl = repository.resolveBaseUrlAndToken().first
    }

    // Auto-save local draft for new entries
    LaunchedEffect(title, tagsText, bodyMd, editingEntry?.id) {
        if (editingEntry == null) {
            repository.saveDraft(JournalDraft(title, tagsText, bodyMd))
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 5),
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            uploadingImg = true
            var added = 0
            val sb = StringBuilder(bodyMd)
            for (uri in uris) {
                repository.uploadImageUri(uri)
                    .onSuccess { uploaded ->
                        if (sb.isNotEmpty() && !sb.endsWith("\n")) sb.append('\n')
                        sb.append(uploaded.markdownSnippet).append('\n')
                        added++
                    }
                    .onFailure { err ->
                        Toast.makeText(context, "图片上传失败: ${err.message}", Toast.LENGTH_SHORT).show()
                    }
            }
            if (added > 0) {
                bodyMd = sb.toString()
                Toast.makeText(context, "已插入 $added 张图片", Toast.LENGTH_SHORT).show()
            }
            uploadingImg = false
        }
    }

    fun submit() {
        if (bodyMd.isBlank() || saving) {
            if (bodyMd.isBlank()) Toast.makeText(context, "正文不能为空", Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            saving = true
            val tags = tagsText.split(",", "，", " ")
                .map { it.trim().removePrefix("#") }
                .filter { it.isNotEmpty() }
                .distinct()
            val occurredAt = editingEntry?.occurredAt ?: System.currentTimeMillis()
            val res = if (editingEntry != null) {
                repository.updateEntry(editingEntry.id, title, bodyMd, tags, occurredAt)
            } else {
                repository.createEntry(title, bodyMd, tags, occurredAt)
            }
            saving = false
            res.onSuccess {
                if (editingEntry == null) repository.clearDraft()
                Toast.makeText(context, if (editingEntry != null) "日记已更新" else "日记已保存并同步", Toast.LENGTH_SHORT).show()
                onSaved()
            }.onFailure { err ->
                Toast.makeText(context, "保存失败: ${err.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    Scaffold(
        containerColor = KeeperColors.Canvas,
        modifier = Modifier.imePadding(),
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
                            text = if (editingEntry != null) "编辑日记" else "撰写日记",
                            style = MaterialTheme.typography.titleMedium,
                            color = KeeperColors.TextPrimary,
                        )
                        Text(
                            text = if (editingEntry == null) "草稿自动本地保护" else "修改后同步至服务端",
                            style = MaterialTheme.typography.labelSmall,
                            color = KeeperColors.TextMuted,
                        )
                    }
                    IconButton(onClick = { previewMode = !previewMode }) {
                        Icon(
                            imageVector = if (previewMode) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = "切换预览",
                            tint = if (previewMode) KeeperColors.Primary else KeeperColors.TextSecondary,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (bodyMd.isNotBlank() && !saving) KeeperColors.Primary else KeeperColors.SurfaceElevated,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .clickable(enabled = bodyMd.isNotBlank() && !saving) { submit() },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (saving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = KeeperColors.OnPrimary,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = if (bodyMd.isNotBlank()) KeeperColors.OnPrimary else KeeperColors.TextMuted,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Text(
                                text = "保存",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (bodyMd.isNotBlank()) KeeperColors.OnPrimary else KeeperColors.TextMuted,
                            )
                        }
                    }
                }
                HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.Border)
            }
        },
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth().background(KeeperColors.Surface)) {
                HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.Border)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = KeeperColors.PrimarySoft,
                        modifier = Modifier.clickable(enabled = !uploadingImg) {
                            photoPicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                            )
                        },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (uploadingImg) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(15.dp),
                                    strokeWidth = 2.dp,
                                    color = KeeperColors.Primary,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.AddPhotoAlternate,
                                    contentDescription = null,
                                    tint = KeeperColors.Primary,
                                    modifier = Modifier.size(17.dp),
                                )
                            }
                            Text(
                                text = if (uploadingImg) "上传中…" else "插入相册图片",
                                style = MaterialTheme.typography.labelMedium,
                                color = KeeperColors.Primary,
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = KeeperColors.Canvas,
                        border = BorderStroke(1.dp, KeeperColors.Border),
                        modifier = Modifier.clickable {
                            val stamp = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                            bodyMd = if (bodyMd.isEmpty() || bodyMd.endsWith("\n")) {
                                "$bodyMd[$stamp] "
                            } else {
                                "$bodyMd\n[$stamp] "
                            }
                        },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccessTime,
                                contentDescription = null,
                                tint = KeeperColors.TextSecondary,
                                modifier = Modifier.size(15.dp),
                            )
                            Text("时间戳", style = MaterialTheme.typography.labelMedium, color = KeeperColors.TextSecondary)
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))
                    Text(
                        text = "${bodyMd.length} 字",
                        style = MaterialTheme.typography.labelSmall,
                        color = KeeperColors.TextMuted,
                    )
                }
            }
        },
    ) { innerPadding ->
        if (previewMode) {
            val blocks = remember(bodyMd) { parseJournalBlocks(bodyMd) }
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(
                        text = title.ifBlank { "无标题日记" },
                        style = MaterialTheme.typography.headlineSmall,
                        color = KeeperColors.TextPrimary,
                    )
                }
                items(blocks) { blk ->
                    when (blk) {
                        is JournalBlock.Paragraph -> {
                            Text(
                                text = blk.text,
                                style = MaterialTheme.typography.bodyMedium,
                                lineHeight = 24.sp,
                                color = KeeperColors.TextPrimary,
                            )
                        }
                        is JournalBlock.AssetImage -> {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(210.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(KeeperColors.SurfaceElevated),
                                ) {
                                    if (activeBaseUrl.isNotBlank()) {
                                        AsyncImage(
                                            model = ImageRequest.Builder(context)
                                                .data("$activeBaseUrl/api/v1/assets/${blk.assetId}?thumb=1")
                                                .crossfade(true)
                                                .build(),
                                            imageLoader = imageLoader,
                                            contentDescription = blk.caption,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                                Text(blk.caption, style = MaterialTheme.typography.labelSmall, color = KeeperColors.TextMuted)
                            }
                        }
                    }
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (title.isEmpty()) {
                        Text(
                            text = "标题（可选）",
                            style = MaterialTheme.typography.headlineSmall.copy(fontSize = 20.sp),
                            color = KeeperColors.TextMuted,
                        )
                    }
                    BasicTextField(
                        value = title,
                        onValueChange = { title = it },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.headlineSmall.copy(
                            fontSize = 20.sp,
                            color = KeeperColors.TextPrimary,
                        ),
                        cursorBrush = SolidColor(KeeperColors.Primary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = KeeperColors.Surface,
                    border = BorderStroke(1.dp, KeeperColors.BorderSubtle),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                        if (tagsText.isEmpty()) {
                            Text(
                                text = "标签（逗号分隔，例如：思考, 读书, 记梦）",
                                style = MaterialTheme.typography.bodySmall,
                                color = KeeperColors.TextMuted,
                            )
                        }
                        BasicTextField(
                            value = tagsText,
                            onValueChange = { tagsText = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodySmall.copy(color = KeeperColors.Primary, fontWeight = FontWeight.Medium),
                            cursorBrush = SolidColor(KeeperColors.Primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                HorizontalDivider(thickness = 0.5.dp, color = KeeperColors.Border)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    if (bodyMd.isEmpty()) {
                        Text(
                            text = "记录今天的进展、想法或心情…\n\n支持 Markdown，点击左下角可直接上传相册图片并嵌入正文。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = KeeperColors.TextMuted,
                            lineHeight = 23.sp,
                        )
                    }
                    BasicTextField(
                        value = bodyMd,
                        onValueChange = { bodyMd = it },
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = KeeperColors.TextPrimary,
                            lineHeight = 24.sp,
                        ),
                        cursorBrush = SolidColor(KeeperColors.Primary),
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}
