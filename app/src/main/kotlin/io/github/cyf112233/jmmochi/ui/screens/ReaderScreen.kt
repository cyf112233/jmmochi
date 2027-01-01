package io.github.cyf112233.jmmochi.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.github.cyf112233.jmmochi.JmApp
import io.github.cyf112233.jmmochi.data.Chapter
import io.github.cyf112233.jmmochi.data.DownloadRecord
import io.github.cyf112233.jmmochi.data.JmRepository
import io.github.cyf112233.jmmochi.data.PageImage
import io.github.cyf112233.jmmochi.data.PhotoDetail
import io.github.cyf112233.jmmochi.data.toPhotoDetail
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ui.feice.mochi.basic.MochiActivityIndicator
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.theme.MochiTheme
import java.io.File

private sealed interface PageUi {
    data object Loading : PageUi
    data class Ready(val image: PageImage) : PageUi
    data class Failed(val message: String) : PageUi
}

private class ReaderPageLoader(
    private val scope: CoroutineScope,
    private val repo: JmRepository,
    private val photo: PhotoDetail,
    private val states: SnapshotStateMap<String, PageUi>,
) {
    private val inFlight = mutableSetOf<Int>()

    private fun stateKey(index: Int) = "${photo.id}:$index"

    fun state(index: Int): PageUi? = states[stateKey(index)]

    fun load(index: Int, prefetch: Boolean = true) {
        if (index !in 0 until photo.pageCount) return
        val key = stateKey(index)
        if (states[key] is PageUi.Ready) return
        if (index in inFlight) return
        inFlight += index
        states[key] = PageUi.Loading
        scope.launch {
            val result = runCatching { repo.fetchPage(photo.id, index, photo.albumId, download = false) }
            inFlight -= index
            result.onSuccess { image ->
                states[key] = PageUi.Ready(image)
                if (prefetch) {
                    load(index + 1, prefetch = false)
                    load(index + 2, prefetch = false)
                }
            }.onFailure { error ->
                states[key] = PageUi.Failed(error.message ?: "图片加载失败")
            }
        }
    }

    fun retry(index: Int) {
        if (index in inFlight) return
        states.remove(stateKey(index))
        load(index)
    }
}

private sealed interface ReaderItem {
    val key: String

    data class Header(val chapterId: String, val title: String, val number: Int) : ReaderItem {
        override val key: String get() = "h:$chapterId"
    }

    data class Page(val chapterId: String, val pageIndex: Int, val pageCount: Int) : ReaderItem {
        override val key: String get() = "p:$chapterId:$pageIndex"
    }

    data class Status(val chapterId: String, val title: String, val number: Int, val error: String?) : ReaderItem {
        override val key: String get() = "s:$chapterId"
    }
}

private data class ReaderPosition(
    val chapterId: String,
    val page: Int,
    val pageCount: Int,
    val chapterIndex: Int,
)

/** `pageIndex == null` means the chapter header (top of that chapter). */
private data class ScrollTarget(val chapterId: String, val pageIndex: Int? = null)

private fun buildReaderItems(
    chapters: List<Chapter>,
    details: Map<String, PhotoDetail>,
    statuses: Map<String, String>,
): List<ReaderItem> {
    if (chapters.isEmpty()) return emptyList()
    val loaded = chapters.indices.filter { details.containsKey(chapters[it].id) }
    if (loaded.isEmpty()) return emptyList()
    val first = loaded.first()
    val last = loaded.last()
    val out = ArrayList<ReaderItem>()
    if (first > 0) {
        val c = chapters[first - 1]
        if (statuses.containsKey(c.id)) {
            out += ReaderItem.Status(c.id, c.title, first - 1, statuses[c.id]?.takeIf { it.isNotBlank() })
        }
    }
    for (i in first..last) {
        val c = chapters[i]
        val detail = details[c.id] ?: continue
        out += ReaderItem.Header(c.id, c.title.ifBlank { "第 ${c.index + 1} 话" }, i)
        for (p in 0 until detail.pageCount) {
            out += ReaderItem.Page(c.id, p, detail.pageCount)
        }
    }
    if (last < chapters.lastIndex) {
        val c = chapters[last + 1]
        if (statuses.containsKey(c.id)) {
            out += ReaderItem.Status(c.id, c.title, last + 1, statuses[c.id]?.takeIf { it.isNotBlank() })
        }
    }
    return out
}

@Composable
fun ReaderScreen(
    app: JmApp,
    initialPhotoId: String,
    albumId: String,
    offlineRecord: DownloadRecord?,
    onBack: () -> Unit,
) {
    var initialDetail by remember { mutableStateOf<PhotoDetail?>(null) }
    var initialLoading by remember { mutableStateOf(true) }
    var initialError by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }

    val chapterDetails = remember { mutableStateMapOf<String, PhotoDetail>() }
    /** Present while a chapter is loading (empty string) or failed (message). */
    val chapterStatus = remember { mutableStateMapOf<String, String>() }
    val pageStates = remember { mutableStateMapOf<String, PageUi>() }
    val loaders = remember { mutableStateMapOf<String, ReaderPageLoader>() }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var pendingScroll by remember { mutableStateOf<ScrollTarget?>(null) }
    var restored by remember { mutableStateOf(false) }
    var chromeVisible by remember { mutableStateOf(true) }
    var userScrolled by remember { mutableStateOf(false) }

    val initialSaved = remember(albumId) { app.settings.readingProgress.value[albumId] }
    val chapters = remember(initialDetail) {
        val d = initialDetail
        if (d == null) {
            emptyList()
        } else if (d.chapters.isEmpty() || d.chapters.none { it.id == d.id }) {
            listOf(Chapter(id = d.id, title = d.title, index = d.index.coerceAtLeast(0)))
        } else {
            d.chapters
        }
    }
    val readerItemsState = remember(chapters) {
        derivedStateOf { buildReaderItems(chapters, chapterDetails, chapterStatus) }
    }
    val readerItems by readerItemsState

    fun ensureLoader(detail: PhotoDetail) {
        loaders.getOrPut(detail.id) {
            ReaderPageLoader(scope, app.repository, detail, pageStates)
        }
    }

    fun requestChapter(chapterId: String, force: Boolean = false) {
        if (chapterId in chapterDetails) return
        if (chapterStatus.containsKey(chapterId)) {
            if (!force) return
            chapterStatus.remove(chapterId)
        }
        if (chapters.none { it.id == chapterId }) return
        chapterStatus[chapterId] = ""
        scope.launch {
            val result = runCatching {
                offlineRecord?.toPhotoDetail(chapterId) ?: app.repository.photo(chapterId)
            }
            result.onSuccess { detail ->
                // Capture before mutating chapterDetails/chapterStatus, because the Status
                // placeholder disappears from readerItems as soon as the chapter is loaded.
                val firstVisible = readerItemsState.value
                    .getOrNull(listState.firstVisibleItemIndex.coerceAtLeast(0))
                val wasStatusAtTop = firstVisible is ReaderItem.Status && firstVisible.chapterId == chapterId
                val index = chapters.indexOfFirst { it.id == chapterId }
                val firstLoaded = chapters.indexOfFirst { it.id in chapterDetails }
                val isPrepend = firstLoaded > 0 && index == firstLoaded - 1
                if (wasStatusAtTop && isPrepend && detail.pageCount > 0) {
                    // Keep reading continuous: land on the last page of the newly prepended
                    // chapter instead of jumping to its header.
                    pendingScroll = ScrollTarget(chapterId, detail.pageCount - 1)
                }
                ensureLoader(detail)
                chapterDetails[chapterId] = detail
                chapterStatus.remove(chapterId)
                val loader = loaders[chapterId]
                val initialIndex = chapters.indexOfFirst { it.id == initialDetail?.id }
                if (loader != null && index >= 0 && initialIndex >= 0) {
                    if (index > initialIndex) {
                        // Next chapter: warm up the first pages.
                        loader.load(0, prefetch = true)
                    } else {
                        // Previous chapter: warm up the pages next to the current chapter.
                        val last = detail.pageCount - 1
                        for (p in listOf(last - 2, last - 1, last)) {
                            if (p in 0 until detail.pageCount) loader.load(p, prefetch = false)
                        }
                    }
                }
            }.onFailure { error ->
                chapterStatus[chapterId] = error.message?.takeIf { it.isNotBlank() } ?: "加载章节失败"
            }
        }
    }

    fun jumpToChapter(chapterId: String) {
        if (chapterId !in chapterDetails) {
            if (chapterStatus[chapterId]?.isNotBlank() == true) chapterStatus.remove(chapterId)
            requestChapter(chapterId)
        }
        pendingScroll = ScrollTarget(chapterId, null)
    }

    LaunchedEffect(initialPhotoId, reloadKey) {
        initialLoading = true
        initialError = null
        initialDetail = null
        chapterDetails.clear()
        chapterStatus.clear()
        pageStates.clear()
        loaders.clear()
        pendingScroll = null
        restored = false
        val result = runCatching {
            offlineRecord?.toPhotoDetail(initialPhotoId) ?: app.repository.photo(initialPhotoId)
        }
        result.onSuccess { detail ->
            ensureLoader(detail)
            chapterDetails[detail.id] = detail
            initialDetail = detail
        }.onFailure { error ->
            initialError = error.message?.takeIf { it.isNotBlank() } ?: "加载章节失败"
        }
        initialLoading = false
    }

    val position by remember(readerItems, chapters) {
        derivedStateOf {
            val item = readerItems.getOrNull(listState.firstVisibleItemIndex.coerceAtLeast(0))
                ?: return@derivedStateOf null
            when (item) {
                is ReaderItem.Page -> {
                    val detail = chapterDetails[item.chapterId]
                    val idx = chapters.indexOfFirst { it.id == item.chapterId }
                    ReaderPosition(item.chapterId, item.pageIndex, detail?.pageCount ?: item.pageCount, idx)
                }
                is ReaderItem.Header -> {
                    val detail = chapterDetails[item.chapterId]
                    ReaderPosition(item.chapterId, 0, detail?.pageCount ?: 0, item.number)
                }
                is ReaderItem.Status -> ReaderPosition(item.chapterId, 0, 0, item.number)
            }
        }
    }

    val nearEnd by remember(readerItems) {
        derivedStateOf {
            val info = listState.layoutInfo
            val last = info.visibleItemsInfo.lastOrNull()?.index ?: return@derivedStateOf false
            readerItems.isNotEmpty() && last >= readerItems.lastIndex - 3
        }
    }
    val nearStart by remember(readerItems) {
        derivedStateOf {
            val info = listState.layoutInfo
            val first = info.visibleItemsInfo.firstOrNull()?.index ?: return@derivedStateOf false
            if (readerItems.isEmpty() || first > 1) return@derivedStateOf false
            first == 0 || readerItems.getOrNull(1) is ReaderItem.Header
        }
    }

    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            if (scrolling) userScrolled = true
        }
    }

    LaunchedEffect(readerItems, initialDetail) {
        if (restored) return@LaunchedEffect
        val detail = initialDetail ?: return@LaunchedEffect
        if (readerItems.isEmpty()) return@LaunchedEffect
        val saved = initialSaved
        val page = if (saved != null && saved.chapterId == detail.id) saved.page.coerceAtLeast(0) else 0
        val wanted = if (page > 0) {
            readerItems.indexOfFirst { it is ReaderItem.Page && it.chapterId == detail.id && it.pageIndex == page }
        } else {
            -1
        }
        val target = if (wanted >= 0) {
            wanted
        } else {
            readerItems.indexOfFirst { it is ReaderItem.Header && it.chapterId == detail.id }
        }
        if (target >= 0) {
            listState.requestScrollToItem(target)
            restored = true
        }
    }

    LaunchedEffect(readerItems, pendingScroll) {
        val target = pendingScroll ?: return@LaunchedEffect
        val index = if (target.pageIndex == null) {
            readerItems.indexOfFirst { it is ReaderItem.Header && it.chapterId == target.chapterId }
        } else {
            readerItems.indexOfFirst {
                it is ReaderItem.Page && it.chapterId == target.chapterId && it.pageIndex == target.pageIndex
            }
        }
        if (index >= 0) {
            listState.requestScrollToItem(index)
            pendingScroll = null
        }
    }

    LaunchedEffect(nearEnd, readerItems.size, chapters.size) {
        if (!nearEnd) return@LaunchedEffect
        val lastLoaded = chapters.indexOfLast { it.id in chapterDetails }
        if (lastLoaded < 0) return@LaunchedEffect
        val next = chapters.getOrNull(lastLoaded + 1) ?: return@LaunchedEffect
        if (next.id !in chapterDetails && !chapterStatus.containsKey(next.id)) {
            requestChapter(next.id)
        }
    }

    LaunchedEffect(nearStart, userScrolled, readerItems.size, chapters.size) {
        if (!nearStart || !userScrolled) return@LaunchedEffect
        val firstLoaded = chapters.indexOfFirst { it.id in chapterDetails }
        if (firstLoaded <= 0) return@LaunchedEffect
        val prev = chapters[firstLoaded - 1]
        if (prev.id in chapterDetails || chapterStatus.containsKey(prev.id)) return@LaunchedEffect
        requestChapter(prev.id)
    }

    LaunchedEffect(position?.chapterId, position?.page) {
        val pos = position ?: return@LaunchedEffect
        if (pos.pageCount <= 0) return@LaunchedEffect
        delay(400)
        app.settings.setReadingProgress(albumId, pos.chapterId, pos.page.coerceIn(0, pos.pageCount - 1))
    }

    // Persist the current position when leaving the reader, even if the debounce above
    // has not fired yet.
    val latestPosition by rememberUpdatedState(position)
    DisposableEffect(albumId) {
        onDispose {
            latestPosition?.let { pos ->
                if (pos.pageCount > 0) {
                    app.settings.setReadingProgress(albumId, pos.chapterId, pos.page.coerceIn(0, pos.pageCount - 1))
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        val detail = initialDetail
        when {
            initialLoading && detail == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                MochiActivityIndicator(size = 30.dp, color = Color.White)
            }
            initialError != null && detail == null -> Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                MochiLucideIcon(name = "circle-x", size = 36.dp, tint = Color.White.copy(alpha = 0.8f))
                Spacer(Modifier.size(12.dp))
                Text(
                    text = initialError ?: "加载失败",
                    style = MochiTheme.textStyles.body.copy(textAlign = TextAlign.Center),
                    color = Color.White,
                )
                Spacer(Modifier.size(14.dp))
                MochiButton(onClick = { reloadKey++ }, style = MochiButtonStyle.Tonal) {
                    Text("重试")
                }
            }
            detail != null -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 64.dp, bottom = 96.dp),
                ) {
                    items(
                        items = readerItems,
                        key = { it.key },
                        contentType = { item ->
                            when (item) {
                                is ReaderItem.Page -> "page"
                                is ReaderItem.Header -> "header"
                                is ReaderItem.Status -> "status"
                            }
                        },
                    ) { item ->
                        when (item) {
                            is ReaderItem.Header -> ReaderChapterHeader(
                                title = item.title,
                                number = chapters.getOrNull(item.number)?.let { it.index + 1 } ?: (item.number + 1),
                            )
                            is ReaderItem.Page -> {
                                val loader = loaders[item.chapterId]
                                LaunchedEffect(loader, item.chapterId, item.pageIndex) {
                                    loader?.load(item.pageIndex)
                                }
                                key(item.chapterId, item.pageIndex) {
                                    ReaderPageItem(
                                        index = item.pageIndex,
                                        state = loader?.state(item.pageIndex),
                                        onRetry = { loader?.retry(item.pageIndex) },
                                        onToggleChrome = { chromeVisible = !chromeVisible },
                                    )
                                }
                            }
                            is ReaderItem.Status -> ReaderChapterStatus(
                                item = item,
                                number = chapters.getOrNull(item.number)?.let { it.index + 1 } ?: (item.number + 1),
                                onRetry = { requestChapter(item.chapterId, force = true) },
                            )
                        }
                    }
                }

                val chapterIndex = position?.chapterIndex?.takeIf { it in chapters.indices }
                    ?: chapters.indexOfFirst { it.id == detail.id }
                val currentChapter = chapters.getOrNull(chapterIndex)
                val chapterNumber = currentChapter?.let { it.index + 1 } ?: (chapterIndex + 1)
                val chapterTitle = currentChapter?.title?.takeIf { it.isNotBlank() }
                    ?: if (chapterIndex >= 0) "第 $chapterNumber 话" else ""
                val albumTitle = detail.albumTitle.ifBlank { detail.title }
                val pos = position

                // Top overlay
                AnimatedVisibility(
                    visible = chromeVisible,
                    enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { -it / 3 },
                    exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { -it / 3 },
                    modifier = Modifier.align(Alignment.TopStart),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Black.copy(alpha = 0.78f), Color.Transparent),
                                ),
                            )
                            .statusBarsPadding()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ReaderCircleButton(icon = "chevron-left", description = "返回", onClick = onBack)
                        Column(
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(1.dp),
                        ) {
                            Text(
                                text = albumTitle,
                                style = MochiTheme.textStyles.subhead.copy(fontWeight = FontWeight.SemiBold),
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = chapterTitle,
                                style = MochiTheme.textStyles.footnote,
                                color = Color.White.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            text = if (pos != null && pos.pageCount > 0) "${pos.page + 1} / ${pos.pageCount}" else "…",
                            style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
                            color = Color.White,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    }
                }

                // Bottom overlay
                AnimatedVisibility(
                    visible = chromeVisible,
                    enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 3 },
                    exit = fadeOut(tween(140)) + slideOutVertically(tween(180)) { it / 3 },
                    modifier = Modifier.align(Alignment.BottomCenter),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f)),
                                ),
                            )
                            .navigationBarsPadding()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val hasPrev = chapterIndex in 1 until chapters.size
                        val hasNext = chapterIndex >= 0 && chapterIndex < chapters.lastIndex
                        ReaderPillButton(
                            label = "上一话",
                            enabled = hasPrev,
                            onClick = { if (hasPrev) jumpToChapter(chapters[chapterIndex - 1].id) },
                        )
                        Spacer(Modifier.weight(1f))
                        if (chapters.isNotEmpty() && chapterIndex in chapters.indices) {
                            val contiguous = chapters.withIndex().all { (i, c) -> c.index == i }
                            Text(
                                text = if (contiguous) {
                                    "第 $chapterNumber / ${chapters.size} 话"
                                } else {
                                    "第 $chapterNumber 话"
                                },
                                style = MochiTheme.textStyles.footnote,
                                color = Color.White.copy(alpha = 0.82f),
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        ReaderPillButton(
                            label = "下一话",
                            enabled = hasNext,
                            onClick = { if (hasNext) jumpToChapter(chapters[chapterIndex + 1].id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReaderChapterHeader(title: String, number: Int) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 24.dp, bottom = 12.dp, start = 16.dp, end = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "第 $number 话",
            style = MochiTheme.textStyles.footnote,
            color = Color.White.copy(alpha = 0.6f),
        )
        Text(
            text = title,
            style = MochiTheme.textStyles.subhead.copy(
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            ),
            color = Color.White.copy(alpha = 0.9f),
        )
    }
}

@Composable
private fun ReaderChapterStatus(
    item: ReaderItem.Status,
    number: Int,
    onRetry: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (item.error == null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                MochiActivityIndicator(size = 20.dp, color = Color.White.copy(alpha = 0.85f))
                Text(
                    text = "正在加载第 $number 话…",
                    style = MochiTheme.textStyles.footnote,
                    color = Color.White.copy(alpha = 0.8f),
                )
            }
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(horizontal = 24.dp),
            ) {
                Text(
                    text = "第 $number 话加载失败",
                    style = MochiTheme.textStyles.subhead.copy(
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    ),
                    color = Color.White,
                )
                Text(
                    text = item.error,
                    style = MochiTheme.textStyles.footnote.copy(textAlign = TextAlign.Center),
                    color = Color.White.copy(alpha = 0.65f),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                MochiButton(onClick = onRetry, style = MochiButtonStyle.Tonal) {
                    Text("重试")
                }
            }
        }
    }
}

@Composable
private fun ReaderPageItem(
    index: Int,
    state: PageUi?,
    onRetry: () -> Unit,
    onToggleChrome: () -> Unit,
) {
    when (state) {
        is PageUi.Ready -> {
            val image = state.image
            val ratio = if (image.width > 0 && image.height > 0) {
                image.width.toFloat() / image.height.toFloat()
            } else {
                0.7f
            }
            val interactionSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = File(image.path),
                    contentDescription = "第 ${index + 1} 页",
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth()
                        .aspectRatio(ratio)
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = onToggleChrome,
                        ),
                    contentScale = ContentScale.FillWidth,
                )
            }
        }
        is PageUi.Failed -> Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(0.7f),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(24.dp),
            ) {
                Text(
                    text = "第 ${index + 1} 页加载失败",
                    style = MochiTheme.textStyles.subhead.copy(
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.Center,
                    ),
                    color = Color.White,
                )
                Text(
                    text = state.message,
                    style = MochiTheme.textStyles.footnote.copy(textAlign = TextAlign.Center),
                    color = Color.White.copy(alpha = 0.65f),
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis,
                )
                MochiButton(onClick = onRetry, style = MochiButtonStyle.Tonal) {
                    Text("重试")
                }
            }
        }
        else -> Box(
            modifier = Modifier.fillMaxWidth().aspectRatio(0.7f),
            contentAlignment = Alignment.Center,
        ) {
            MochiActivityIndicator(size = 24.dp, color = Color.White.copy(alpha = 0.85f))
        }
    }
}

@Composable
private fun ReaderCircleButton(
    icon: String,
    description: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(42.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        MochiLucideIcon(
            name = icon,
            size = 24.dp,
            tint = Color.White,
            contentDescription = description,
        )
    }
}

@Composable
private fun ReaderPillButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color.White.copy(alpha = if (enabled) 0.18f else 0.06f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
            color = Color.White.copy(alpha = if (enabled) 0.95f else 0.35f),
        )
    }
}
