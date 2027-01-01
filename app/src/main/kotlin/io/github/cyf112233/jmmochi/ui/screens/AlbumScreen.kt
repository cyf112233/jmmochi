package io.github.cyf112233.jmmochi.ui.screens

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
import androidx.compose.foundation.lazy.items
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
import io.github.cyf112233.jmmochi.JmApp
import io.github.cyf112233.jmmochi.data.AlbumDetail
import io.github.cyf112233.jmmochi.data.Chapter
import io.github.cyf112233.jmmochi.data.DownloadRecord
import io.github.cyf112233.jmmochi.ui.CoverImage
import io.github.cyf112233.jmmochi.ui.ErrorBox
import io.github.cyf112233.jmmochi.ui.GroupedCard
import io.github.cyf112233.jmmochi.ui.JmBackButton
import io.github.cyf112233.jmmochi.ui.LinearProgressBar
import io.github.cyf112233.jmmochi.ui.LoadingBox
import io.github.cyf112233.jmmochi.ui.MutedHint
import io.github.cyf112233.jmmochi.ui.TagPill
import io.github.cyf112233.jmmochi.ui.rememberAdaptiveColumns
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiLazySheetScaffold
import ui.feice.mochi.basic.MochiSheet
import ui.feice.mochi.basic.MochiSheetHeader
import ui.feice.mochi.basic.MochiSheetPresentation
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.basic.Text
import ui.feice.mochi.basic.rememberMochiSheetState
import ui.feice.mochi.icons.MochiLucideIcon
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
    val readingProgress by app.settings.readingProgress.collectAsStateWithLifecycle()
    val catalogSheet = rememberMochiSheetState()
    val downloadSheet = rememberMochiSheetState()
    var selectedChapters by remember(albumId) { mutableStateOf<Set<String>>(emptySet()) }
    var catalogQuery by remember(albumId) { mutableStateOf("") }
    var downloadQuery by remember(albumId) { mutableStateOf("") }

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
    val downloadedIds = record?.chapters?.map { it.id }?.toSet().orEmpty()
    val lastReadId = readingProgress[albumId]?.chapterId?.takeIf { id ->
        detail?.chapters?.any { it.id == id } == true
    }
    val openDownloadSheet = {
        selectedChapters = detail?.chapters
            ?.map { it.id }
            ?.filterNot { it in downloadedIds }
            ?.toSet()
            .orEmpty()
        downloadQuery = ""
        downloadSheet.show()
    }
    val allChapters = detail?.chapters.orEmpty()
    val catalogChapters = remember(allChapters, catalogQuery) {
        filterChapters(allChapters, catalogQuery)
    }
    val downloadChapters = remember(allChapters, downloadQuery) {
        filterChapters(allChapters, downloadQuery)
    }

    MochiLazyCompactTitleScaffold(
        title = detail?.title?.ifBlank { "作品 $albumId" } ?: "作品详情",
        navigationIcon = { JmBackButton(onBack) },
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
                                Text(
                                    text = "JM号：${detail.id}",
                                    style = MochiTheme.textStyles.footnote,
                                    color = MochiTheme.colorScheme.onSurfaceVariant,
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

                        val readChapterId = lastReadId ?: detail.chapters.firstOrNull()?.id
                        if (readChapterId != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                MochiButton(
                                    onClick = { onOpenReader(readChapterId, record) },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    MochiLucideIcon(name = "book-open", size = 18.dp)
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (lastReadId != null) "继续阅读" else "立即阅读")
                                }
                                MochiButton(
                                    onClick = {
                                        catalogQuery = ""
                                        catalogSheet.show()
                                    },
                                    style = MochiButtonStyle.Tonal,
                                ) {
                                    MochiLucideIcon(name = "list", size = 18.dp)
                                    Spacer(Modifier.width(6.dp))
                                    Text("目录")
                                }
                            }
                        }
                    }
                }

                item(key = "download_card") {
                    GroupedCard(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            when {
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
                                            onClick = openDownloadSheet,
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
                                    if (record.chapters.size < detail.chapters.size) {
                                        MochiButton(
                                            onClick = openDownloadSheet,
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            MochiLucideIcon(name = "download", size = 18.dp)
                                            Spacer(Modifier.width(6.dp))
                                            Text("选择章节下载")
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
                                        onClick = openDownloadSheet,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        MochiLucideIcon(name = "download", size = 18.dp)
                                        Spacer(Modifier.width(6.dp))
                                        Text("选择章节下载")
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

                item(key = "bottom_space") { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    if (detail != null) {
        val selectedIds = detail.chapters.map { it.id }.filter { it in selectedChapters }
        val sheetColumns = rememberAdaptiveColumns(
            minItemWidth = 64.dp,
            minColumns = 5,
            maxColumns = 8,
            horizontalPadding = 32.dp,
            spacing = 8.dp,
        )
        MochiSheet(
            state = catalogSheet,
            liftCenteredOnIme = true,
            onDismiss = { catalogSheet.hide() },
            presentation = MochiSheetPresentation.Adaptive,
        ) {
            MochiLazySheetScaffold(
                header = {
                    Column {
                        MochiSheetHeader(title = "目录 · ${detail.chapters.size} 话")
                        MochiTextField(
                            value = catalogQuery,
                            onValueChange = { catalogQuery = it },
                            placeholder = "搜索话数或标题",
                            clearButton = false,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                    }
                },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (catalogChapters.isEmpty()) {
                    item(key = "catalog_empty") {
                        MutedHint(
                            text = "没有匹配的章节",
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                        )
                    }
                } else {
                    items(catalogChapters.chunked(sheetColumns), key = { row -> row.first().id }) { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            row.forEach { chapter ->
                                MochiChip(
                                    label = "${chapter.index + 1}",
                                    selected = chapter.id == lastReadId,
                                    onClick = {
                                        catalogSheet.hide()
                                        onOpenReader(chapter.id, record)
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(sheetColumns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }

        MochiSheet(
            state = downloadSheet,
            liftCenteredOnIme = true,
            onDismiss = { downloadSheet.hide() },
            presentation = MochiSheetPresentation.Adaptive,
        ) {
            MochiLazySheetScaffold(
                header = {
                    Column {
                        MochiSheetHeader(title = "选择章节 · ${detail.chapters.size} 话")
                        MochiTextField(
                            value = downloadQuery,
                            onValueChange = { downloadQuery = it },
                            placeholder = "搜索话数或标题",
                            clearButton = false,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MochiButton(
                                onClick = {
                                    selectedChapters = selectedChapters + downloadChapters.map { it.id }
                                },
                                style = MochiButtonStyle.Tonal,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("全选")
                            }
                            MochiButton(
                                onClick = {
                                    selectedChapters = selectedChapters - downloadChapters.map { it.id }.toSet()
                                },
                                style = MochiButtonStyle.Tonal,
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("全不选")
                            }
                        }
                        MochiButton(
                            onClick = {
                                if (selectedIds.isNotEmpty()) {
                                    downloadSheet.hide()
                                    app.downloads.download(albumId, detail.title, selectedIds)
                                }
                            },
                            enabled = selectedIds.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                        ) {
                            MochiLucideIcon(name = "download", size = 18.dp)
                            Spacer(Modifier.width(6.dp))
                            Text(
                                when {
                                    selectedIds.isEmpty() -> "选择章节"
                                    selectedIds.size == detail.chapters.size -> "下载全部 (${selectedIds.size})"
                                    else -> "下载所选 (${selectedIds.size})"
                                },
                            )
                        }
                        MutedHint(
                            text = "已选 ${selectedIds.size} 话 · 带 ✓ 的章节已下载",
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                        )
                    }
                },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (downloadChapters.isEmpty()) {
                    item(key = "download_empty") {
                        MutedHint(
                            text = "没有匹配的章节",
                            modifier = Modifier.fillMaxWidth().padding(24.dp),
                        )
                    }
                } else {
                    items(downloadChapters.chunked(sheetColumns), key = { row -> row.first().id }) { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            row.forEach { chapter ->
                                val selected = chapter.id in selectedChapters
                                val downloaded = chapter.id in downloadedIds
                                MochiChip(
                                    label = buildString {
                                        append(chapter.index + 1)
                                        if (downloaded) append("✓")
                                    },
                                    selected = selected,
                                    onClick = {
                                        selectedChapters = if (selected) {
                                            selectedChapters - chapter.id
                                        } else {
                                            selectedChapters + chapter.id
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            repeat(sheetColumns - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        }
    }
}

private fun filterChapters(chapters: List<Chapter>, query: String): List<Chapter> {
    val q = query.trim()
    if (q.isEmpty()) return chapters
    val number = q.toIntOrNull()
    return chapters.filter { chapter ->
        (number != null && chapter.index + 1 == number) ||
            chapter.title.contains(q, ignoreCase = true)
    }
}
