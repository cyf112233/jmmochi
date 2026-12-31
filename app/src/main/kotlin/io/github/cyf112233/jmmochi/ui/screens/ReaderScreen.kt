package io.github.cyf112233.jmmochi.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import coil3.compose.AsyncImage
import io.github.cyf112233.jmmochi.JmApp
import io.github.cyf112233.jmmochi.data.DownloadRecord
import io.github.cyf112233.jmmochi.data.JmRepository
import io.github.cyf112233.jmmochi.data.PageImage
import io.github.cyf112233.jmmochi.data.PhotoDetail
import io.github.cyf112233.jmmochi.data.toPhotoDetail
import io.github.cyf112233.jmmochi.ui.JmBackButton
import kotlinx.coroutines.CoroutineScope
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
    private val states: SnapshotStateMap<Int, PageUi>,
) {
    private val inFlight = mutableSetOf<Int>()

    fun load(index: Int, prefetch: Boolean = true) {
        if (index !in 0 until photo.pageCount) return
        if (states[index] is PageUi.Ready) return
        if (index in inFlight) return
        inFlight += index
        states[index] = PageUi.Loading
        scope.launch {
            val result = runCatching { repo.fetchPage(photo.id, index, photo.albumId, download = false) }
            inFlight -= index
            result.onSuccess { image ->
                states[index] = PageUi.Ready(image)
                if (prefetch) {
                    load(index + 1, prefetch = false)
                    load(index + 2, prefetch = false)
                }
            }.onFailure { error ->
                states[index] = PageUi.Failed(error.message ?: "图片加载失败")
            }
        }
    }

    fun retry(index: Int) {
        if (index in inFlight) return
        states.remove(index)
        load(index)
    }
}

@Composable
fun ReaderScreen(
    app: JmApp,
    initialPhotoId: String,
    albumId: String,
    offlineRecord: DownloadRecord?,
    onBack: () -> Unit,
) {
    var currentPhotoId by rememberSaveable { mutableStateOf(initialPhotoId) }
    var photo by remember { mutableStateOf<PhotoDetail?>(null) }
    var loading by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    val readingProgress by app.settings.readingProgress.collectAsStateWithLifecycle()

    LaunchedEffect(currentPhotoId, reloadKey, offlineRecord) {
        loading = true
        loadError = null
        photo = null
        val offline = offlineRecord?.toPhotoDetail(currentPhotoId)
        if (offline != null) {
            photo = offline
        } else {
            runCatching { app.repository.photo(currentPhotoId) }
                .onSuccess { photo = it }
                .onFailure { loadError = it.message ?: "加载章节失败" }
        }
        if (photo != null) app.settings.setLastReadChapter(albumId, currentPhotoId)
        loading = false
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        val current = photo
        when {
            loading && current == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                MochiActivityIndicator(size = 30.dp, color = Color.White)
            }
            loadError != null && current == null -> Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                MochiLucideIcon(name = "circle-x", size = 36.dp, tint = Color.White.copy(alpha = 0.8f))
                Spacer(Modifier.size(12.dp))
                Text(
                    text = loadError ?: "加载失败",
                    style = MochiTheme.textStyles.body.copy(textAlign = TextAlign.Center),
                    color = Color.White,
                )
                Spacer(Modifier.size(14.dp))
                MochiButton(onClick = { reloadKey++ }, style = MochiButtonStyle.Tonal) {
                    Text("重试")
                }
            }
            current != null -> {
                val pageStates = remember(currentPhotoId) { mutableStateMapOf<Int, PageUi>() }
                val scope = rememberCoroutineScope()
                val loader = remember(current.id, current.pageCount) {
                    ReaderPageLoader(scope, app.repository, current, pageStates)
                }
                val listState = rememberLazyListState()
                val firstVisible by remember(current.id, current.pageCount) {
                    derivedStateOf { listState.firstVisibleItemIndex.coerceIn(0, (current.pageCount - 1).coerceAtLeast(0)) }
                }
                LaunchedEffect(current.id) {
                    val saved = readingProgress[albumId]
                    val target = if (
                        saved != null && saved.chapterId == current.id && saved.page in 0 until current.pageCount
                    ) {
                        saved.page
                    } else {
                        0
                    }
                    if (target > 0 || listState.firstVisibleItemIndex != 0) {
                        listState.scrollToItem(target)
                    }
                }
                LaunchedEffect(currentPhotoId, firstVisible) {
                    delay(400)
                    app.settings.setReadingPage(albumId, currentPhotoId, firstVisible)
                }
                val chapters = current.chapters
                val chapterIndex = chapters.indexOfFirst { it.id == current.id }.let { if (it >= 0) it else current.index }

                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 64.dp, bottom = 88.dp),
                ) {
                    items(current.pageCount) { index ->
                        androidx.compose.runtime.key(index) {
                            LaunchedEffect(loader, index) { loader.load(index) }
                            ReaderPageItem(
                                index = index,
                                state = pageStates[index],
                                onRetry = { loader.retry(index) },
                            )
                        }
                    }
                }

                // Top overlay
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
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
                            text = current.albumTitle.ifBlank { current.title },
                            style = MochiTheme.textStyles.subhead.copy(fontWeight = FontWeight.SemiBold),
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = current.title,
                            style = MochiTheme.textStyles.footnote,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = "${firstVisible + 1} / ${current.pageCount}",
                        style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
                        color = Color.White,
                        modifier = Modifier.padding(end = 8.dp),
                    )
                }

                // Bottom overlay
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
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
                    val hasPrev = chapterIndex > 0 && chapterIndex < chapters.size
                    val hasNext = chapterIndex >= 0 && chapterIndex < chapters.size - 1
                    ReaderPillButton(
                        label = "上一话",
                        enabled = hasPrev,
                        onClick = { currentPhotoId = chapters[chapterIndex - 1].id },
                    )
                    Spacer(Modifier.weight(1f))
                    if (chapters.isNotEmpty() && chapterIndex >= 0) {
                        Text(
                            text = "第 ${chapterIndex + 1} / ${chapters.size} 话",
                            style = MochiTheme.textStyles.footnote,
                            color = Color.White.copy(alpha = 0.82f),
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    ReaderPillButton(
                        label = "下一话",
                        enabled = hasNext,
                        onClick = { currentPhotoId = chapters[chapterIndex + 1].id },
                    )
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
) {
    when (state) {
        is PageUi.Ready -> {
            val image = state.image
            val ratio = if (image.width > 0 && image.height > 0) {
                image.width.toFloat() / image.height.toFloat()
            } else {
                0.7f
            }
            AsyncImage(
                model = File(image.path),
                contentDescription = "第 ${index + 1} 页",
                modifier = Modifier.fillMaxWidth().aspectRatio(ratio),
                contentScale = ContentScale.FillWidth,
            )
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
