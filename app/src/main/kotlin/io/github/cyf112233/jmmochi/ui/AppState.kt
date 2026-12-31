package io.github.cyf112233.jmmochi.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.cyf112233.jmmochi.JmApp
import io.github.cyf112233.jmmochi.data.AlbumSummary
import io.github.cyf112233.jmmochi.data.PageResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

data class RankingOption(val key: String, val label: String, val orderBy: String, val time: String)

val rankingOptions = listOf(
    RankingOption("latest", "最新", "mr", "a"),
    RankingOption("month", "月榜", "mv", "m"),
    RankingOption("week", "周榜", "mv", "w"),
    RankingOption("day", "日榜", "mv", "t"),
)

data class CategoryOption(val id: String, val label: String)

val categoryOptions = listOf(
    CategoryOption("0", "全部"),
    CategoryOption("doujin", "同人"),
    CategoryOption("single", "单本"),
    CategoryOption("short", "短篇"),
    CategoryOption("another", "其他"),
    CategoryOption("hanman", "韩漫"),
    CategoryOption("meiman", "美漫"),
    CategoryOption("3D", "3D"),
    CategoryOption("doujin_cosplay", "Cosplay"),
)

data class HomeState(
    val items: List<AlbumSummary> = emptyList(),
    val covers: Map<String, String> = emptyMap(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val page: Int = 1,
    val total: Int = 0,
    val hasMore: Boolean = false,
    val category: String = "0",
    val ranking: String = "latest",
    val loaded: Boolean = false,
)

data class SearchState(
    val query: String = "",
    val submittedQuery: String = "",
    val orderBy: String = "mr",
    val items: List<AlbumSummary> = emptyList(),
    val covers: Map<String, String> = emptyMap(),
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
    val page: Int = 1,
    val total: Int = 0,
    val hasMore: Boolean = false,
    val searched: Boolean = false,
)

/**
 * UI state that must survive tab switches. Lives as long as the activity's composition.
 */
class AppUiState(private val app: JmApp) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val repo = app.repository

    var home by mutableStateOf(HomeState())
        private set
    var search by mutableStateOf(SearchState())
        private set

    private var homeJob: Job? = null
    private var homeRequest = 0
    private var searchJob: Job? = null
    private var searchRequest = 0

    // Covers are fetched a few at a time so a slow image CDN does not block the
    // whole grid; a shared pending set avoids fetching the same album twice when
    // it appears on both Home and Search.
    private val coverSemaphore = Semaphore(4)
    private val coverPending = mutableSetOf<String>()

    // ---- home ----

    fun loadHome(reset: Boolean) {
        val current = home
        if (!reset && (current.loading || current.loadingMore)) return
        if (!reset && !current.hasMore && current.loaded) return
        if (reset) homeJob?.cancel()
        val page = if (reset) 1 else current.page + 1
        val category = current.category
        val ranking = rankingOptions.firstOrNull { it.key == current.ranking } ?: rankingOptions.first()
        val requestId = ++homeRequest
        home = current.copy(
            loading = reset,
            loadingMore = !reset,
            error = null,
            loaded = current.loaded || reset,
            items = if (reset) emptyList() else current.items,
        )
        homeJob = scope.launch {
            try {
                val result = repo.home(page, category, ranking.orderBy, ranking.time)
                if (requestId != homeRequest) return@launch
                applyHomePage(page, result, reset)
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (requestId != homeRequest) return@launch
                home = home.copy(
                    loading = false,
                    loadingMore = false,
                    error = t.message ?: "加载失败",
                    loaded = true,
                )
            }
        }
    }

    private fun applyHomePage(page: Int, result: PageResult, reset: Boolean) {
        home = home.copy(
            items = if (reset) result.items else (home.items + result.items).distinctBy { it.id },
            page = page,
            total = result.total,
            hasMore = result.hasMore,
            loading = false,
            loadingMore = false,
            error = null,
            loaded = true,
        )
    }

    /** Called lazily by visible grid cards; only visible covers are fetched. */
    fun requestHomeCover(albumId: String) {
        requestCover(albumId)
    }

    private fun requestCover(albumId: String) {
        if (albumId.isBlank()) return
        val known = home.covers[albumId] ?: search.covers[albumId]
        if (known != null) {
            if (albumId !in home.covers) home = home.copy(covers = home.covers + (albumId to known))
            if (albumId !in search.covers) search = search.copy(covers = search.covers + (albumId to known))
            return
        }
        if (!coverPending.add(albumId)) return
        scope.launch {
            try {
                val path = fetchCoverWithRetry(albumId)
                if (path != null) {
                    home = home.copy(covers = home.covers + (albumId to path))
                    search = search.copy(covers = search.covers + (albumId to path))
                }
            } finally {
                coverPending.remove(albumId)
            }
        }
    }

    private suspend fun fetchCoverWithRetry(albumId: String): String? {
        repeat(3) { attempt ->
            val path = try {
                coverSemaphore.withPermit { repo.cover(albumId) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                null
            }
            if (path != null) return path
            if (attempt < 2) delay(400L * (attempt + 1))
        }
        return null
    }

    fun selectHomeCategory(category: String) {
        if (home.category == category) return
        home = home.copy(category = category, items = emptyList(), page = 1, hasMore = false, loaded = false)
        loadHome(true)
    }

    fun selectHomeRanking(ranking: String) {
        if (home.ranking == ranking) return
        home = home.copy(ranking = ranking, items = emptyList(), page = 1, hasMore = false, loaded = false)
        loadHome(true)
    }

    fun refreshHome() {
        home = home.copy(loaded = false, hasMore = false, page = 1)
        loadHome(true)
    }

    // ---- search ----

    fun updateSearchQuery(query: String) {
        search = search.copy(query = query)
    }

    fun setSearchOrder(orderBy: String) {
        if (search.orderBy == orderBy) return
        search = search.copy(orderBy = orderBy)
        if (search.searched) loadSearch(true)
    }

    fun submitSearch() {
        search = search.copy(submittedQuery = search.query.trim(), items = emptyList(), page = 1, hasMore = false, searched = true)
        loadSearch(true)
    }

    fun refreshSearch() {
        if (!search.searched) return
        search = search.copy(items = emptyList(), page = 1, hasMore = false)
        loadSearch(true)
    }

    fun loadSearch(reset: Boolean) {
        val current = search
        if (!current.searched) return
        if (!reset && (current.loading || current.loadingMore)) return
        if (!reset && !current.hasMore) return
        if (reset) searchJob?.cancel()
        val page = if (reset) 1 else current.page + 1
        val query = current.submittedQuery
        val orderBy = current.orderBy
        val requestId = ++searchRequest
        search = current.copy(
            loading = reset,
            loadingMore = !reset,
            error = null,
            items = if (reset) emptyList() else current.items,
        )
        searchJob = scope.launch {
            try {
                val result = if (query.isBlank()) {
                    repo.home(page, "0", orderBy, "a")
                } else {
                    repo.search(query, page, orderBy, "a")
                }
                if (requestId != searchRequest) return@launch
                search = search.copy(
                    items = if (reset) result.items else (search.items + result.items).distinctBy { it.id },
                    page = page,
                    total = result.total,
                    hasMore = result.hasMore,
                    loading = false,
                    loadingMore = false,
                    error = null,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                if (requestId != searchRequest) return@launch
                search = search.copy(
                    loading = false,
                    loadingMore = false,
                    error = t.message ?: "搜索失败",
                )
            }
        }
    }

    fun requestSearchCover(albumId: String) {
        requestCover(albumId)
    }
}
