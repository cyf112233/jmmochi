package io.github.cyf112233.jmmochi.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.cyf112233.jmmochi.JmApp
import io.github.cyf112233.jmmochi.data.DownloadRecord
import io.github.cyf112233.jmmochi.ui.screens.AlbumScreen
import io.github.cyf112233.jmmochi.ui.screens.DownloadsScreen
import io.github.cyf112233.jmmochi.ui.screens.HomeScreen
import io.github.cyf112233.jmmochi.ui.screens.ReaderScreen
import io.github.cyf112233.jmmochi.ui.screens.SearchScreen
import io.github.cyf112233.jmmochi.ui.screens.SettingsScreen
import kotlinx.collections.immutable.persistentListOf
import ui.feice.mochi.basic.MochiTabItem
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.navigation.MochiTabScaffold
import ui.feice.mochi.navigation.rememberMochiTabScaffoldState
import ui.feice.mochi.theme.MochiDefaults

private sealed interface AppScreen {
    data class Album(val albumId: String) : AppScreen
    data class Reader(
        val photoId: String,
        val albumId: String,
        val offline: DownloadRecord? = null,
    ) : AppScreen
}

@Composable
fun App() {
    val context = LocalContext.current
    val app = remember(context) { context.applicationContext as JmApp }

    JMMochiTheme(app.settings) {
        val state = remember(app) { AppUiState(app) }
        val backStack = remember { mutableStateListOf<AppScreen>() }
        val tabState = rememberMochiTabScaffoldState()

        BackHandler(enabled = backStack.isNotEmpty()) {
            backStack.removeAt(backStack.lastIndex)
        }
        BackHandler(enabled = backStack.isEmpty() && tabState.selectedIndex != 0) {
            tabState.select(0)
        }

        when (val screen = backStack.lastOrNull()) {
            null -> MainTabs(
                app = app,
                state = state,
                tabState = tabState,
                onOpenAlbum = { albumId -> backStack.add(AppScreen.Album(albumId)) },
                onOpenDownloaded = { record, chapterId ->
                    backStack.add(AppScreen.Reader(chapterId, record.albumId, record))
                },
            )
            is AppScreen.Album -> AlbumScreen(
                app = app,
                albumId = screen.albumId,
                onBack = { backStack.removeAt(backStack.lastIndex) },
                onOpenReader = { chapterId, offline ->
                    backStack.add(AppScreen.Reader(chapterId, screen.albumId, offline))
                },
            )
            is AppScreen.Reader -> ReaderScreen(
                app = app,
                initialPhotoId = screen.photoId,
                albumId = screen.albumId,
                offlineRecord = screen.offline,
                onBack = { backStack.removeAt(backStack.lastIndex) },
            )
        }
    }
}

@Composable
private fun MainTabs(
    app: JmApp,
    state: AppUiState,
    tabState: ui.feice.mochi.navigation.MochiTabScaffoldState,
    onOpenAlbum: (String) -> Unit,
    onOpenDownloaded: (DownloadRecord, String) -> Unit,
) {
    val tabs = remember {
        persistentListOf(
            MochiTabItem(
                label = "首页",
                icon = { tint -> MochiLucideIcon("house", tint = tint, size = 24.dp) },
            ),
            MochiTabItem(
                label = "搜索",
                icon = { tint -> MochiLucideIcon("search", tint = tint, size = 24.dp) },
            ),
            MochiTabItem(
                label = "下载",
                icon = { tint -> MochiLucideIcon("download", tint = tint, size = 24.dp) },
            ),
            MochiTabItem(
                label = "设置",
                icon = { tint -> MochiLucideIcon("settings", tint = tint, size = 24.dp) },
            ),
        )
    }

    MochiTabScaffold(
        items = tabs,
        state = tabState,
        background = MochiDefaults.groupedBackground(),
    ) { page ->
        when (page) {
            0 -> HomeScreen(state = state, onOpenAlbum = onOpenAlbum)
            1 -> SearchScreen(state = state, onOpenAlbum = onOpenAlbum)
            2 -> DownloadsScreen(
                app = app,
                onRead = { record ->
                    val saved = app.settings.readingProgress.value[record.albumId]?.chapterId
                        ?.takeIf { id -> record.chapters.any { it.id == id } }
                    val target = saved ?: record.chapters.firstOrNull()?.id
                    if (target != null) onOpenDownloaded(record, target)
                },
            )
            else -> SettingsScreen(app = app)
        }
    }
}
