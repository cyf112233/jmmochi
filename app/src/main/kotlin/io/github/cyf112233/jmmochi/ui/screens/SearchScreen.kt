package io.github.cyf112233.jmmochi.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.cyf112233.jmmochi.ui.AppUiState
import io.github.cyf112233.jmmochi.ui.EmptyBox
import io.github.cyf112233.jmmochi.ui.ErrorBox
import io.github.cyf112233.jmmochi.ui.LoadMoreFooter
import io.github.cyf112233.jmmochi.ui.LoadingBox
import io.github.cyf112233.jmmochi.ui.albumGrid
import io.github.cyf112233.jmmochi.ui.rememberAdaptiveColumns
import ui.feice.mochi.basic.MochiChip
import ui.feice.mochi.basic.MochiIconButton
import ui.feice.mochi.basic.MochiTextField
import ui.feice.mochi.basic.MochiTextFieldDefaults
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.navigation.MochiLazyCompactTitleScaffold
import ui.feice.mochi.theme.LocalMochiContentMaxWidth
import ui.feice.mochi.theme.MochiTheme

private data class SearchOrder(val key: String, val label: String)

private val searchOrders = listOf(
    SearchOrder("mr", "最新"),
    SearchOrder("mv", "最多浏览"),
    SearchOrder("tf", "最多喜欢"),
)

@Composable
fun SearchScreen(
    state: AppUiState,
    onOpenAlbum: (String) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val search = state.search
    val columns = rememberAdaptiveColumns(minItemWidth = 160.dp)

    CompositionLocalProvider(LocalMochiContentMaxWidth provides Dp.Infinity) {
    MochiLazyCompactTitleScaffold(
        title = "搜索",
        subtitle = "作品名、作者或标签",
    ) {
        item(key = "search_field") {
            MochiTextField(
                value = search.query,
                onValueChange = state::updateSearchQuery,
                placeholder = "输入关键词，留空浏览最新作品",
                clearButton = false,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(
                    onSearch = {
                        focusManager.clearFocus()
                        state.submitSearch()
                    },
                ),
                modifier = Modifier.fillMaxWidth(),
                trailing = if (search.query.isNotEmpty()) {
                    {
                        MochiIconButton(
                            onClick = { state.updateSearchQuery("") },
                            style = MochiButtonStyle.Tonal,
                            size = MochiTextFieldDefaults.TrailingButtonSize,
                        ) {
                            MochiLucideIcon(name = "x", size = 16.dp, contentDescription = "清空")
                        }
                    }
                } else {
                    null
                },
            )
        }

        item(key = "orders") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                searchOrders.forEach { order ->
                    MochiChip(
                        label = order.label,
                        selected = search.orderBy == order.key,
                        onClick = { state.setSearchOrder(order.key) },
                    )
                }
            }
        }

        when {
            !search.searched -> item(key = "hint") {
                EmptyBox(
                    title = "输入关键词开始搜索",
                    message = "留空并点击键盘搜索键可浏览最新作品",
                )
            }
            search.loading && search.items.isEmpty() -> item(key = "loading") { LoadingBox() }
            search.error != null && search.items.isEmpty() -> item(key = "error") {
                ErrorBox(
                    message = search.error,
                    onRetry = { state.submitSearch() },
                )
            }
            search.items.isEmpty() -> item(key = "empty") {
                EmptyBox(
                    title = "没有找到相关作品",
                    message = "换个关键词或排序方式试试",
                )
            }
            else -> {
                item(key = "search_header") {
                    Text(
                        text = if (search.total > 0) "搜索结果 · 共 ${search.total} 部" else "搜索结果",
                        style = MochiTheme.textStyles.subhead,
                        color = MochiTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
                albumGrid(
                    items = search.items,
                    covers = search.covers,
                    keyPrefix = "search",
                    columns = columns,
                    onOpenAlbum = onOpenAlbum,
                    onRequestCover = { state.requestSearchCover(it) },
                )
                item(key = "footer") {
                    LoadMoreFooter(
                        loadingMore = search.loadingMore,
                        hasMore = search.hasMore,
                        error = if (search.items.isNotEmpty()) search.error else null,
                        onLoadMore = { state.loadSearch(false) },
                    )
                }
            }
        }
    }
    }
}
