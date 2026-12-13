package com.mekcraft.everydaykeeper.ui.apps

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mekcraft.everydaykeeper.ui.apps.manga.MangaLibrarySummary
import com.mekcraft.everydaykeeper.ui.theme.KeeperColors

data class AppsHubSummary(
    val journalCount: Int?,
    val hasJournalDraft: Boolean,
    val savedLockKeyCount: Int,
    val mangaSummary: MangaLibrarySummary,
)

@Composable
fun AppsHubScreen(
    summary: AppsHubSummary,
    onOpenJournal: () -> Unit,
    onQuickNewJournal: () -> Unit,
    onOpenManga: () -> Unit,
    onResumeManga: (mangaId: String, chapterId: String) -> Unit,
    onOpenLock: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(KeeperColors.Canvas),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "应用",
                        style = MaterialTheme.typography.headlineSmall,
                        color = KeeperColors.TextPrimary,
                    )
                    Text(
                        text = "阅读、记录与个人工具空间",
                        style = MaterialTheme.typography.bodySmall,
                        color = KeeperColors.TextMuted,
                    )
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = KeeperColors.Primary,
                    modifier = Modifier.clickable(onClick = onQuickNewJournal),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EditNote,
                            contentDescription = null,
                            tint = KeeperColors.OnPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = if (summary.hasJournalDraft) "继续草稿" else "记一笔",
                            style = MaterialTheme.typography.labelLarge,
                            color = KeeperColors.OnPrimary,
                        )
                    }
                }
            }
        }

        // Continue reading spotlight bar (if recent manga progress exists)
        summary.mangaSummary.lastRead?.let { last ->
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = KeeperColors.Surface,
                    border = BorderStroke(1.dp, KeeperColors.Border),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onResumeManga(last.mangaId, last.chapterId) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(last.accentColor.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = last.accentColor,
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = "继续阅读",
                                style = MaterialTheme.typography.labelSmall,
                                color = last.accentColor,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = last.mangaTitle,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${last.chapterName} · 第 ${last.pageIndex + 1}/${last.totalPages} 页",
                                style = MaterialTheme.typography.bodySmall,
                                color = KeeperColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = KeeperColors.TextMuted,
                        )
                    }
                }
            }
        }

        // Section label
        item {
            Text(
                text = "核心应用",
                style = MaterialTheme.typography.labelMedium,
                color = KeeperColors.TextMuted,
                modifier = Modifier.padding(top = 2.dp),
            )
        }

        // 2x2 Architectural Grid
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AppTileCard(
                        modifier = Modifier.weight(1f),
                        title = "日记系统",
                        subtitle = "Markdown · 相册插图",
                        metric = when {
                            summary.journalCount != null -> "${summary.journalCount} 篇归档"
                            summary.hasJournalDraft -> "有未保存草稿"
                            else -> "云端同步"
                        },
                        icon = Icons.Rounded.MenuBook,
                        accent = KeeperColors.Primary,
                        accentSoft = KeeperColors.PrimarySoft,
                        onClick = onOpenJournal,
                    )
                    AppTileCard(
                        modifier = Modifier.weight(1f),
                        title = "漫画阅读器",
                        subtitle = "Yokai 书架 · 多模式",
                        metric = "${summary.mangaSummary.libraryCount} 部 · ${summary.mangaSummary.unreadChapters} 话未读",
                        icon = Icons.Rounded.AutoStories,
                        accent = KeeperColors.Amber,
                        accentSoft = KeeperColors.AmberSoft,
                        onClick = onOpenManga,
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AppTileCard(
                        modifier = Modifier.weight(1f),
                        title = "蓝牙门锁",
                        subtitle = "BLE 开锁 · 协议分析",
                        metric = if (summary.savedLockKeyCount > 0) "${summary.savedLockKeyCount} 把已存钥匙" else "扫描配对",
                        icon = Icons.Rounded.Lock,
                        accent = KeeperColors.Cyan,
                        accentSoft = KeeperColors.CyanSoft,
                        onClick = onOpenLock,
                    )
                    AppTileCard(
                        modifier = Modifier.weight(1f),
                        title = "音乐播放器",
                        subtitle = "悬浮条 · 离线歌单",
                        metric = "即将推出",
                        icon = Icons.Rounded.Headphones,
                        accent = KeeperColors.TextMuted,
                        accentSoft = KeeperColors.SurfaceElevated,
                        enabled = false,
                        onClick = {},
                    )
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun AppTileCard(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String,
    metric: String,
    icon: ImageVector,
    accent: Color,
    accentSoft: Color,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier
            .height(152.dp)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        shape = RoundedCornerShape(18.dp),
        color = if (enabled) KeeperColors.Surface else KeeperColors.SurfaceElevated.copy(alpha = 0.55f),
        border = BorderStroke(
            width = 1.dp,
            color = if (enabled) KeeperColors.Border else KeeperColors.BorderSubtle,
        ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accentSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = accent,
                        modifier = Modifier.size(22.dp),
                    )
                }
                if (enabled) {
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(KeeperColors.Canvas),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = null,
                            tint = KeeperColors.TextMuted,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (enabled) KeeperColors.TextPrimary else KeeperColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    fontSize = 12.sp,
                    color = KeeperColors.TextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = metric,
                    style = MaterialTheme.typography.labelSmall,
                    color = accent,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
