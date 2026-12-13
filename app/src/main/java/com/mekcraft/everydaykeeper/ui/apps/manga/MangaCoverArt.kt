package com.mekcraft.everydaykeeper.ui.apps.manga

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Tankobon / editorial manga cover component.
 * Renders a crisp printed-book aesthetic with cover-derived palette, geometric graphic motifs,
 * Yokai-style unread count pill, and subtle reading progress indicator.
 */
@Composable
fun MangaCoverArt(
    manga: MangaItem,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 10.dp,
    showUnreadBadge: Boolean = true,
    showOverlayTitle: Boolean = false,
    showProgressBar: Boolean = true,
) {
    val palette = manga.palette
    val totalChapters = manga.chapters.size.coerceAtLeast(1)
    val progress = manga.readCount.toFloat() / totalChapters.toFloat()

    Box(
        modifier = modifier
            .aspectRatio(0.68f)
            .clip(RoundedCornerShape(cornerRadius))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        palette.surface,
                        palette.accent.copy(alpha = 0.22f),
                        palette.accent.copy(alpha = 0.85f),
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(400f, 900f),
                ),
            ),
    ) {
        // Editorial geometric cover illustration
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val seed = palette.motifSeed

            // Book spine shadow along left edge
            drawRect(
                color = palette.ink.copy(alpha = 0.14f),
                topLeft = Offset.Zero,
                size = Size(w * 0.055f, h),
            )
            // Architectural concentric rings & horizon bands
            val cx = w * (0.55f + (seed % 5) * 0.05f)
            val cy = h * (0.32f + (seed % 3) * 0.06f)
            drawCircle(
                color = palette.secondary.copy(alpha = 0.32f),
                radius = w * 0.42f,
                center = Offset(cx, cy),
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.28f),
                radius = w * 0.28f,
                center = Offset(cx, cy),
                style = Stroke(width = 2.dp.toPx()),
            )
            // Diagonal editorial stripe
            drawLine(
                color = palette.ink.copy(alpha = 0.14f),
                start = Offset(w * 0.08f, h * 0.68f),
                end = Offset(w * 0.92f, h * 0.56f),
                strokeWidth = 1.5.dp.toPx(),
            )
            drawLine(
                color = Color.White.copy(alpha = 0.35f),
                start = Offset(w * 0.08f, h * 0.71f),
                end = Offset(w * 0.72f, h * 0.62f),
                strokeWidth = 1.dp.toPx(),
            )
        }

        // Cover typography (printed volume masthead)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 9.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Surface(
                    shape = RoundedCornerShape(5.dp),
                    color = palette.ink.copy(alpha = 0.72f),
                ) {
                    Text(
                        text = manga.volumeBadge,
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.4.sp,
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                }

                if (showUnreadBadge && manga.unreadCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = palette.accent,
                    ) {
                        Text(
                            text = manga.unreadCount.toString(),
                            color = Color.White,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            if (!showOverlayTitle) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = manga.title,
                        color = Color.White,
                        fontSize = 12.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = manga.author,
                        color = Color.White.copy(alpha = 0.80f),
                        fontSize = 9.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        // Compact grid overlay scrim + title
        if (showOverlayTitle) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                        ),
                    )
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                Text(
                    text = manga.title,
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Bottom reading progress hairline
        if (showProgressBar && progress > 0f) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color.Black.copy(alpha = 0.25f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.92f)),
                )
            }
        }
    }
}
