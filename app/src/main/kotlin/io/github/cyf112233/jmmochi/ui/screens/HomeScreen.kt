package io.github.cyf112233.jmmochi.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.cyf112233.jmmochi.ui.AppUiState
import io.github.cyf112233.jmmochi.ui.EmptyBox
import io.github.cyf112233.jmmochi.ui.ErrorBox
import io.github.cyf112233.jmmochi.ui.LoadMoreFooter
import io.github.cyf112233.jmmochi.ui.LoadingBox
import io.github.cyf112233.jmmochi.ui.albumGrid
import io.github.cyf112233.jmmochi.ui.categoryOptions
import io.github.cyf112233.jmmochi.ui.rankingOptions
import io.github.cyf112233.jmmochi.ui.rememberAdaptiveColumns
import ui.feice.mochi.basic.MochiBarIconButton
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.navigation.MochiLazyCompactTitleScaffold
import ui.feice.mochi.theme.LocalMochiContentMaxWidth
import ui.feice.mochi.theme.MochiTheme

@Composable
fun HomeScreen(
    state: AppUiState,
    onOpenAlbum: (String) -> Unit,
) {
    LaunchedEffect(Unit) {
        if (!state.home.loaded) state.loadHome(true)
    }
    val home = state.home
    val ranking = rankingOptions.firstOrNull { it.key == home.ranking } ?: rankingOptions.first()
    val category = categoryOptions.firstOrNull { it.id == home.category } ?: categoryOptions.first()
    val columns = rememberAdaptiveColumns(minItemWidth = 160.dp)

    CompositionLocalProvider(LocalMochiContentMaxWidth provides Dp.Infinity) {
    MochiLazyCompactTitleScaffold(
        title = "发现",
        actions = {
            MochiBarIconButton(onClick = { state.refreshHome() }) {
                MochiLucideIcon(
                    name = "refresh-cw",
                    size = 20.dp,
                    contentDescription = "刷新",
                )
            }
        },
    ) {
        item(key = "filters") {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    rankingOptions.forEach { option ->
                        MochiChip(
                            label = option.label,
                            selected = home.ranking == option.key,
                            onClick = { state.selectHomeRanking(option.key) },
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    categoryOptions.forEach { option ->
                        MochiChip(
                            label = option.label,
                            selected = home.category == option.id,
                            onClick = { state.selectHomeCategory(option.id) },
                        )
                    }
                }
            }
        }

        when {
            home.loading && home.items.isEmpty() -> item(key = "loading") { LoadingBox() }
            home.error != null && home.items.isEmpty() -> item(key = "error") {
                ErrorBox(
                    message = home.error,
                    onRetry = { state.refreshHome() },
                )
            }
            home.items.isEmpty() && home.loaded -> item(key = "empty") {
                EmptyBox(
                    title = "这个分类暂时没有作品",
                    message = "换一个分类或榜单看看",
                )
            }
            else -> {
                item(key = "home_header") {
                    Text(
                        text = "${ranking.label} · ${category.label}",
                        style = MochiTheme.textStyles.subhead,
                        color = MochiTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                albumGrid(
                    items = home.items,
                    covers = home.covers,
                    keyPrefix = "home",
                    columns = columns,
                    onOpenAlbum = onOpenAlbum,
                    onRequestCover = { state.requestHomeCover(it) },
                )
                item(key = "footer") {
                    LoadMoreFooter(
                        loadingMore = home.loadingMore,
                        hasMore = home.hasMore,
                        error = if (home.items.isNotEmpty()) home.error else null,
                        onLoadMore = { state.loadHome(false) },
                    )
                }
            }
        }
    }
    }
}
