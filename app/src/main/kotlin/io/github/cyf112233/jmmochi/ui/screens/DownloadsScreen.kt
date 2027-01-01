package io.github.cyf112233.jmmochi.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cyf112233.jmmochi.JmApp
import io.github.cyf112233.jmmochi.data.DownloadProgress
import io.github.cyf112233.jmmochi.data.DownloadRecord
import io.github.cyf112233.jmmochi.ui.CoverImage
import io.github.cyf112233.jmmochi.ui.EmptyBox
import io.github.cyf112233.jmmochi.ui.GroupedCard
import io.github.cyf112233.jmmochi.ui.LinearProgressBar
import io.github.cyf112233.jmmochi.ui.MutedHint
import io.github.cyf112233.jmmochi.ui.rememberAdaptiveColumns
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiDialog
import ui.feice.mochi.basic.MochiDialogAction
import ui.feice.mochi.basic.MochiDialogActionRole
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.navigation.MochiLazyCompactTitleScaffold
import ui.feice.mochi.theme.LocalMochiContentMaxWidth
import ui.feice.mochi.theme.MochiTheme

@Composable
fun DownloadsScreen(
    app: JmApp,
    onRead: (DownloadRecord) -> Unit,
) {
    val records by app.downloads.records.collectAsStateWithLifecycle()
    val progressMap by app.downloads.progress.collectAsStateWithLifecycle()
    var covers by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var pendingDelete by remember { mutableStateOf<DownloadRecord?>(null) }

    LaunchedEffect(records) {
        val missing = records.map { it.albumId }.filter { it !in covers }
        if (missing.isNotEmpty()) {
            runCatching { app.repository.covers(missing) }.onSuccess { map ->
                if (map.isNotEmpty()) covers = covers + map
            }
        }
    }

    val activeProgress = progressMap.values
        .filter { it.albumId !in records.map { record -> record.albumId } && (it.active || it.error != null) }
        .sortedBy { it.title }
    val columns = rememberAdaptiveColumns(
        minItemWidth = 340.dp,
        minColumns = 1,
        maxColumns = 4,
        horizontalPadding = 32.dp,
        spacing = 12.dp,
    )
    val sortedRecords = remember(records) { records.sortedByDescending { it.savedAt } }

    CompositionLocalProvider(LocalMochiContentMaxWidth provides Dp.Infinity) {
    MochiLazyCompactTitleScaffold(
        title = "下载",
    ) {
        if (activeProgress.isNotEmpty()) {
            item(key = "progress_header") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                    Text(
                        text = "正在下载",
                        style = MochiTheme.textStyles.subhead.copy(fontWeight = FontWeight.SemiBold),
                        color = MochiTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            activeProgress.forEach { progress ->
                item(key = "progress_${progress.albumId}") {
                    DownloadProgressCard(
                        progress = progress,
                        onCancel = { app.downloads.cancel(progress.albumId) },
                        onDismiss = { app.downloads.dismissProgress(progress.albumId) },
                    )
                }
            }
        }

        if (records.isEmpty() && activeProgress.isEmpty()) {
            item(key = "empty") {
                EmptyBox(
                    title = "还没有下载的漫画",
                    message = "在作品详情页点击“选择章节下载”，下载完成后即可离线阅读",
                )
            }
        } else if (records.isNotEmpty()) {
            item(key = "records_header") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp)) {
                    Text(
                        text = "已下载 · ${records.size} 部",
                        style = MochiTheme.textStyles.subhead.copy(fontWeight = FontWeight.SemiBold),
                        color = MochiTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            sortedRecords.chunked(columns).forEach { row ->
                item(key = "record_row_${row.first().albumId}") {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        row.forEach { record ->
                            key(record.albumId) {
                                DownloadRecordCard(
                                    record = record,
                                    coverPath = covers[record.albumId],
                                    onRead = { onRead(record) },
                                    onDelete = { pendingDelete = record },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }

        item(key = "bottom_space") { Spacer(Modifier.height(24.dp)) }
    }
    }

    val deleting = pendingDelete
    MochiDialog(
        visible = deleting != null,
        onDismiss = { pendingDelete = null },
        title = "删除下载",
        message = deleting?.let { "将删除《${it.title}》的全部本地图片，删除后无法恢复。" } ?: "",
        actions = persistentListOf(
            MochiDialogAction(
                label = "取消",
                role = MochiDialogActionRole.Cancel,
                onClick = { pendingDelete = null },
            ),
            MochiDialogAction(
                label = "删除",
                role = MochiDialogActionRole.Destructive,
                onClick = {
                    deleting?.let { app.downloads.remove(it.albumId) }
                    pendingDelete = null
                },
            ),
        ),
    )
}

@Composable
private fun DownloadProgressCard(
    progress: DownloadProgress,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    GroupedCard(modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = progress.title.ifBlank { "作品 ${progress.albumId}" },
                        style = MochiTheme.textStyles.body.copy(fontWeight = FontWeight.Medium),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append(progress.status.ifBlank { if (progress.active) "下载中" else "已停止" })
                            if (progress.totalPages > 0) append(" · ${progress.donePages}/${progress.totalPages} 页")
                        },
                        style = MochiTheme.textStyles.footnote,
                        color = if (progress.error != null) MochiTheme.colorScheme.error else MochiTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (progress.active) {
                    MochiButton(onClick = onCancel, style = MochiButtonStyle.Tonal) {
                        Text("取消")
                    }
                } else {
                    MochiButton(onClick = onDismiss, style = MochiButtonStyle.Tonal) {
                        Text("关闭")
                    }
                }
            }
            if (progress.error != null) {
                MutedHint(progress.error)
            }
            val fraction = if (progress.totalPages > 0) {
                progress.donePages.toFloat() / progress.totalPages.toFloat()
            } else {
                null
            }
            if (progress.active) {
                LinearProgressBar(progress = fraction)
            }
        }
    }
}

@Composable
private fun DownloadRecordCard(
    record: DownloadRecord,
    coverPath: String?,
    onRead: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GroupedCard(modifier = modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CoverImage(
                albumId = record.albumId,
                coverPath = coverPath,
                modifier = Modifier.width(58.dp).height(78.dp),
                cornerRadius = 12.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text(
                    text = record.title.ifBlank { "作品 ${record.albumId}" },
                    style = MochiTheme.textStyles.body.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (record.author.isNotBlank()) {
                    Text(
                        text = record.author,
                        style = MochiTheme.textStyles.footnote,
                        color = MochiTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = "${record.chapters.size} 话 · ${record.totalPages} 页 · 可离线阅读",
                    style = MochiTheme.textStyles.footnote,
                    color = MochiTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MochiButton(
                        onClick = onRead,
                        enabled = record.chapters.isNotEmpty(),
                        style = MochiButtonStyle.Tonal,
                        minHeight = 36.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    ) {
                        MochiLucideIcon(name = "book-open", size = 16.dp)
                        Spacer(Modifier.width(5.dp))
                        Text("阅读")
                    }
                    MochiBarIconButton(onClick = onDelete) {
                        MochiLucideIcon(
                            name = "trash",
                            size = 18.dp,
                            tint = MochiTheme.colorScheme.error,
                            contentDescription = "删除下载",
                        )
                    }
                }
            }
        }
    }
}
