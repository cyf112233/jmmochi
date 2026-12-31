package io.github.cyf112233.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cyf112233.JmApp
import io.github.cyf112233.data.AlbumDetail
import io.github.cyf112233.data.DownloadRecord
import io.github.cyf112233.ui.CoverImage
import io.github.cyf112233.ui.ErrorBox
import io.github.cyf112233.ui.GroupedCard
import io.github.cyf112233.ui.JmBackButton
import io.github.cyf112233.ui.LinearProgressBar
import io.github.cyf112233.ui.LoadingBox
import io.github.cyf112233.ui.MutedHint
import io.github.cyf112233.ui.TagPill
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.navigation.MochiLazyCompactTitleScaffold
import ui.feice.mochi.theme.MochiTheme

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AlbumScreen(
    app: JmApp,
    albumId: String,
    onBack: () -> Unit,
    onOpenReader: (chapterId: String, offline: DownloadRecord?) -> Unit,
) {
    var album by remember(albumId) { mutableStateOf<AlbumDetail?>(null) }
    var coverPath by remember(albumId) { mutableStateOf<String?>(null) }
    var loading by remember(albumId) { mutableStateOf(true) }
    var error by remember(albumId) { mutableStateOf<String?>(null) }
    var reloadKey by remember(albumId) { mutableIntStateOf(0) }

    val records by app.downloads.records.collectAsStateWithLifecycle()
    val progressMap by app.downloads.progress.collectAsStateWithLifecycle()
    val record = records.firstOrNull { it.albumId == albumId }
    val progress = progressMap[albumId]

    LaunchedEffect(albumId, reloadKey) {
        loading = true
        error = null
        runCatching { app.repository.album(albumId) }
            .onSuccess { album = it }
            .onFailure { error = it.message ?: "加载作品详情失败" }
        loading = false
        if (error == null) {
            runCatching { app.repository.cover(albumId) }.onSuccess { path ->
                if (path != null) coverPath = path
            }
        }
    }

    val detail = album
    val canStartDownload = detail != null && record == null && (progress == null || !progress.active)

    MochiLazyCompactTitleScaffold(
        title = detail?.title?.ifBlank { "作品 $albumId" } ?: "作品详情",
        navigationIcon = { JmBackButton(onBack) },
        actions = {
            if (canStartDownload && detail != null) {
                MochiBarIconButton(onClick = { app.downloads.download(albumId, detail.title) }) {
                    MochiLucideIcon(
                        name = "download",
                        size = 20.dp,
                        contentDescription = "下载全部",
                    )
                }
            }
        },
    ) {
        when {
            loading && detail == null -> item(key = "loading") { LoadingBox() }
            error != null && detail == null -> item(key = "error") {
                ErrorBox(
                    message = error ?: "加载失败",
                    onRetry = { reloadKey++ },
                )
            }
            detail != null -> {
                item(key = "hero") {
                    val author = detail.author.ifBlank { detail.authors.joinToString(" / ") }.ifBlank { "未知作者" }
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            CoverImage(
                                albumId = detail.id,
                                coverPath = coverPath,
                                modifier = Modifier.width(118.dp).height(158.dp),
                                cornerRadius = 22.dp,
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(7.dp),
                            ) {
                                Text(
                                    text = detail.title.ifBlank { "作品 ${detail.id}" },
                                    style = MochiTheme.textStyles.titleLarge.copy(fontWeight = FontWeight.Bold),
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = author,
                                    style = MochiTheme.textStyles.subhead,
                                    color = MochiTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    detail.tags.take(3).forEach { TagPill(it) }
                                }
                                Text(
                                    text = "${detail.chapters.size} 话 · ${detail.pageCount} 页",
                                    style = MochiTheme.textStyles.footnote,
                                    color = MochiTheme.colorScheme.onSurfaceVariant,
                                )
                                val stats = buildList {
                                    if (detail.views.isNotBlank()) add("浏览 ${detail.views}")
                                    if (detail.likes.isNotBlank()) add("喜欢 ${detail.likes}")
                                    if (detail.commentCount > 0) add("评论 ${detail.commentCount}")
                                }.joinToString(" · ")
                                if (stats.isNotBlank()) {
                                    Text(
                                        text = stats,
                                        style = MochiTheme.textStyles.footnote,
                                        color = MochiTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        if (detail.description.isNotBlank()) {
                            MutedHint(
                                text = detail.description,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                item(key = "download_card") {
                    GroupedCard(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            when {
                                record != null -> {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        MochiLucideIcon(
                                            name = "circle-check",
                                            size = 20.dp,
                                            tint = MochiTheme.colorScheme.primary,
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                text = "已下载到本地",
                                                style = MochiTheme.textStyles.body.copy(fontWeight = FontWeight.Medium),
                                            )
                                            Text(
                                                text = "${record.chapters.size} 话 · ${record.totalPages} 页 · 可离线阅读",
                                                style = MochiTheme.textStyles.footnote,
                                                color = MochiTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                    MochiButton(
                                        onClick = {
                                            val first = record.chapters.firstOrNull()
                                            if (first != null) onOpenReader(first.id, record)
                                        },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        MochiLucideIcon(name = "book-open", size = 18.dp)
                                        Spacer(Modifier.width(6.dp))
                                        Text("从第一话开始阅读")
                                    }
                                }
                                progress != null && progress.active -> {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                text = progress.status.ifBlank { "下载中" },
                                                style = MochiTheme.textStyles.body.copy(fontWeight = FontWeight.Medium),
                                            )
                                            if (progress.totalPages > 0) {
                                                Text(
                                                    text = "${progress.donePages} / ${progress.totalPages} 页",
                                                    style = MochiTheme.textStyles.footnote,
                                                    color = MochiTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                        MochiButton(
                                            onClick = { app.downloads.cancel(albumId) },
                                            style = MochiButtonStyle.Tonal,
                                        ) {
                                            Text("取消")
                                        }
                                    }
                                    val fraction = if (progress.totalPages > 0) {
                                        progress.donePages.toFloat() / progress.totalPages.toFloat()
                                    } else {
                                        null
                                    }
                                    if (fraction != null) {
                                        LinearProgressBar(progress = fraction)
                                    } else {
                                        LinearProgressBar(progress = null)
                                    }
                                }
                                progress != null && progress.error != null -> {
                                    Text(
                                        text = progress.status.ifBlank { "下载失败" },
                                        style = MochiTheme.textStyles.body.copy(fontWeight = FontWeight.Medium),
                                        color = MochiTheme.colorScheme.error,
                                    )
                                    MutedHint(progress.error)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        MochiButton(
                                            onClick = { app.downloads.download(albumId, detail.title) },
                                            style = MochiButtonStyle.Tonal,
                                        ) {
                                            Text("重新下载")
                                        }
                                        MochiButton(
                                            onClick = { app.downloads.dismissProgress(albumId) },
                                            style = MochiButtonStyle.Tonal,
                                        ) {
                                            Text("关闭")
                                        }
                                    }
                                }
                                else -> {
                                    Text(
                                        text = "下载到本机",
                                        style = MochiTheme.textStyles.body.copy(fontWeight = FontWeight.Medium),
                                    )
                                    MutedHint("共 ${detail.chapters.size} 话、${detail.pageCount} 页，下载后可离线阅读")
                                    MochiButton(
                                        onClick = { app.downloads.download(albumId, detail.title) },
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        MochiLucideIcon(name = "download", size = 18.dp)
                                        Spacer(Modifier.width(6.dp))
                                        Text("下载全部")
                                    }
                                }
                            }
                        }
                    }
                }

                if (detail.tags.isNotEmpty()) {
                    mochiListSection(key = "album_tags", header = "标签") {
                        row(key = "tag_list") {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                detail.tags.forEach { tag -> TagPill(tag) }
                            }
                        }
                    }
                }

                mochiListSection(
                    key = "chapters",
                    header = "章节 · ${detail.chapters.size} 话",
                ) {
                    detail.chapters.forEach { chapter ->
                        row(key = chapter.id) {
                            MochiListRow(
                                title = chapter.title,
                                subtitle = buildString {
                                    append("第 ${chapter.index + 1} 话")
                                    if (record != null) append(" · 已下载")
                                },
                                leading = {
                                    MochiLucideIcon(
                                        name = "book-open",
                                        size = 20.dp,
                                        tint = MochiTheme.colorScheme.primary,
                                    )
                                },
                                chevron = true,
                                onClick = { onOpenReader(chapter.id, record) },
                            )
                        }
                    }
                }
                item(key = "bottom_space") { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}
