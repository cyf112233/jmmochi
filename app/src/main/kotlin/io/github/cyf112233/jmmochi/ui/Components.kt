package io.github.cyf112233.jmmochi.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.cyf112233.jmmochi.data.AlbumSummary
import ui.feice.mochi.basic.MochiActivityIndicator
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiEmptyState
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListLeadingStyle
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.theme.MochiDefaults
import ui.feice.mochi.theme.MochiTheme
import java.io.File

@Composable
fun JmBackButton(onBack: () -> Unit) {
    MochiBarIconButton(onClick = onBack) {
        MochiLucideIcon(
            name = "chevron-left",
            size = 22.dp,
            contentDescription = "返回",
        )
    }
}

@Composable
fun CoverImage(
    albumId: String,
    coverPath: String?,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 14.dp,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val colors = MochiTheme.colorScheme
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(colors.surfaceVariant.copy(alpha = 0.65f)),
        contentAlignment = Alignment.Center,
    ) {
        val file = coverPath?.let { File(it) }
        if (file != null && file.isFile) {
            AsyncImage(
                model = file,
                contentDescription = "作品 $albumId 封面",
                modifier = Modifier.matchParentSize(),
                contentScale = contentScale,
            )
        } else {
            MochiLucideIcon(
                name = "image",
                size = 26.dp,
                tint = colors.onSurfaceVariant.copy(alpha = 0.55f),
            )
        }
    }
}

@Composable
fun TagPill(text: String, modifier: Modifier = Modifier) {
    val colors = MochiTheme.colorScheme
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(colors.secondaryContainer)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            style = MochiTheme.textStyles.labelMedium,
            color = colors.onSecondaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun LinearProgressBar(
    progress: Float?,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
) {
    val colors = MochiTheme.colorScheme
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(50))
            .background(colors.surfaceVariant.copy(alpha = 0.7f)),
    ) {
        if (progress == null) {
            MochiActivityIndicator(
                modifier = Modifier.align(Alignment.CenterStart).padding(start = 4.dp),
                size = 14.dp,
            )
        } else {
            Box(
                Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .height(height)
                    .clip(RoundedCornerShape(50))
                    .background(colors.primary),
            )
        }
    }
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxWidth().padding(vertical = 48.dp),
        contentAlignment = Alignment.Center,
    ) {
        MochiActivityIndicator(size = 28.dp)
    }
}

@Composable
fun ErrorBox(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        MochiLucideIcon(
            name = "circle-x",
            size = 34.dp,
            tint = MochiTheme.colorScheme.error,
        )
        Text(
            text = message,
            style = MochiTheme.textStyles.subhead.copy(textAlign = TextAlign.Center),
            color = MochiTheme.colorScheme.onSurfaceVariant,
        )
        MochiButton(onClick = onRetry, style = MochiButtonStyle.Tonal) {
            Text("重试")
        }
    }
}

@Composable
fun EmptyBox(
    title: String,
    message: String? = null,
    modifier: Modifier = Modifier,
) {
    MochiEmptyState(
        title = title,
        message = message,
        modifier = modifier,
        icon = {
            MochiLucideIcon(
                name = "book-open",
                size = 36.dp,
                tint = MochiTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}

@Composable
fun AlbumGridCard(
    album: AlbumSummary,
    coverPath: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MochiTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surfaceVariant.copy(alpha = 0.65f)),
            contentAlignment = Alignment.Center,
        ) {
            val file = coverPath?.let { File(it) }
            if (file != null && file.isFile) {
                AsyncImage(
                    model = file,
                    contentDescription = "作品 ${album.id} 封面",
                    modifier = Modifier.matchParentSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                MochiLucideIcon(
                    name = "image",
                    size = 30.dp,
                    tint = colors.onSurfaceVariant.copy(alpha = 0.5f),
                )
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            text = album.title.ifBlank { "作品 ${album.id}" },
            style = MochiTheme.textStyles.subhead.copy(fontWeight = FontWeight.SemiBold),
            color = colors.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        if (album.date.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text(
                text = album.date,
                style = MochiTheme.textStyles.footnote,
                color = colors.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

/** Number of grid columns that fit the current window width. */
@Composable
fun rememberAdaptiveColumns(
    minItemWidth: Dp,
    minColumns: Int = 2,
    maxColumns: Int = 6,
    horizontalPadding: Dp = 32.dp,
    spacing: Dp = 12.dp,
): Int {
    val available = MochiDefaults.availableWidth()
    val usable = (available - horizontalPadding).coerceAtLeast(0.dp)
    val count = ((usable + spacing) / (minItemWidth + spacing)).toInt()
    return count.coerceIn(minColumns, maxColumns)
}

/** Adaptive album card grid, emitted as lazy rows so covers load on demand. */
fun LazyListScope.albumGrid(
    items: List<AlbumSummary>,
    covers: Map<String, String>,
    keyPrefix: String,
    columns: Int,
    onOpenAlbum: (String) -> Unit,
    onRequestCover: (String) -> Unit,
) {
    val columnCount = columns.coerceAtLeast(1)
    val rows = items.chunked(columnCount)
    items(rows.size, key = { "$keyPrefix-${rows[it].firstOrNull()?.id ?: it}" }) { rowIndex ->
        val row = rows[rowIndex]
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            row.forEach { album ->
                androidx.compose.runtime.key(album.id) {
                    val cover = covers[album.id]
                    AlbumGridCard(
                        album = album,
                        coverPath = cover,
                        onClick = { onOpenAlbum(album.id) },
                        modifier = Modifier.weight(1f),
                    )
                    LaunchedEffect(album.id, cover == null) {
                        if (cover == null) onRequestCover(album.id)
                    }
                }
            }
            repeat(columnCount - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
fun AlbumListRow(
    album: AlbumSummary,
    coverPath: String?,
    onClick: () -> Unit,
) {
    val subtitle = listOf(album.author, album.category, album.categorySub)
        .filter { it.isNotBlank() }
        .distinct()
        .joinToString(" · ")
        .ifBlank { null }
    MochiListRow(
        title = album.title.ifBlank { "作品 ${album.id}" },
        subtitle = subtitle,
        leading = {
            CoverImage(
                albumId = album.id,
                coverPath = coverPath,
                modifier = Modifier.width(44.dp).height(58.dp),
                cornerRadius = 8.dp,
            )
        },
        leadingStyle = MochiListLeadingStyle.Symbol,
        leadingSize = 44.dp,
        chevron = true,
        onClick = onClick,
        modifier = Modifier.padding(vertical = 3.dp),
    )
}

@Composable
fun LoadMoreFooter(
    loadingMore: Boolean,
    hasMore: Boolean,
    error: String?,
    onLoadMore: () -> Unit,
    endText: String = "已经到底了",
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when {
            loadingMore -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MochiActivityIndicator(size = 18.dp)
                    Text(
                        text = "加载中…",
                        style = MochiTheme.textStyles.footnote,
                        color = MochiTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            error != null -> {
                Text(
                    text = error,
                    style = MochiTheme.textStyles.footnote.copy(textAlign = TextAlign.Center),
                    color = MochiTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 24.dp),
                )
                MochiButton(onClick = onLoadMore, style = MochiButtonStyle.Tonal) {
                    Text("重试")
                }
            }
            hasMore -> {
                LaunchedEffect(hasMore, error) { onLoadMore() }
                MochiButton(onClick = onLoadMore, style = MochiButtonStyle.Tonal) {
                    Text("加载更多")
                }
            }
            else -> {
                Text(
                    text = endText,
                    style = MochiTheme.textStyles.footnote,
                    color = MochiTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
fun InfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MochiTheme.textStyles.body,
            color = MochiTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = value,
            style = MochiTheme.textStyles.body.copy(fontWeight = FontWeight.Medium),
            color = MochiTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun MutedHint(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MochiTheme.textStyles.footnote,
        color = MochiTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
    )
}

@Composable
fun GroupedCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MochiDefaults.groupedContainer())
            .padding(14.dp),
    ) {
        content()
    }
}
