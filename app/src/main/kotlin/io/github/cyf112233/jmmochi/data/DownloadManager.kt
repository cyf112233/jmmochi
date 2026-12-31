package io.github.cyf112233.jmmochi.data

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.min

data class DownloadProgress(
    val albumId: String,
    val title: String,
    val donePages: Int = 0,
    val totalPages: Int = 0,
    val status: String = "",
    val error: String? = null,
    val active: Boolean = true,
    val finished: Boolean = false,
)

class DownloadManager(
    context: Context,
    private val repo: JmRepository,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val manifestFile = File(appContext.filesDir, "downloads.json")

    private val _records = MutableStateFlow(loadRecords())
    val records: StateFlow<List<DownloadRecord>> = _records

    private val _progress = MutableStateFlow<Map<String, DownloadProgress>>(emptyMap())
    val progress: StateFlow<Map<String, DownloadProgress>> = _progress

    private val jobs = ConcurrentHashMap<String, Job>()

    private fun loadRecords(): List<DownloadRecord> {
        if (!manifestFile.isFile) return emptyList()
        return runCatching {
            val list = json.decodeFromString(ListSerializer(DownloadRecord.serializer()), manifestFile.readText())
            list.filter { File(repo.downloadDir, it.albumId).isDirectory }
        }.getOrDefault(emptyList())
    }

    private fun persist() {
        runCatching {
            manifestFile.parentFile?.mkdirs()
            manifestFile.writeText(json.encodeToString(ListSerializer(DownloadRecord.serializer()), _records.value))
        }
    }

    fun recordFor(albumId: String): DownloadRecord? = _records.value.firstOrNull { it.albumId == albumId }

    fun isDownloading(albumId: String): Boolean = jobs.containsKey(albumId)

    fun download(albumId: String, titleHint: String = "", chapterIds: List<String>? = null) {
        val initialTitle = titleHint.ifBlank { "作品 $albumId" }
        val requestedIds = chapterIds?.toSet()
        lateinit var job: Job
        job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                ensureActive()
                val album = repo.album(albumId)
                ensureActive()
                val chapters = if (requestedIds == null) {
                    album.chapters
                } else {
                    album.chapters.filter { it.id in requestedIds }
                }
                if (chapters.isEmpty()) throw IllegalStateException("没有可下载的章节")
                val chapterCount = chapters.size
                val fullSelection = chapterCount == album.chapters.size
                var estimatedTotal = if (fullSelection) album.pageCount.coerceAtLeast(0) else 0
                updateIfCurrent(albumId, job) {
                    it + (albumId to DownloadProgress(
                        albumId = albumId,
                        title = album.title.ifBlank { initialTitle },
                        donePages = 0,
                        totalPages = estimatedTotal,
                        status = "下载中",
                    ))
                }

                runCatching { repo.cover(albumId) }

                val done = AtomicInteger(0)
                val downloadedChapters = mutableListOf<DownloadedChapter>()
                var discoveredPages = 0
                for ((photoIndex, chapter) in chapters.withIndex()) {
                    ensureActive()
                    val photo = repo.photo(chapter.id)
                    downloadedChapters += DownloadedChapter(
                        id = photo.id,
                        title = photo.title.ifBlank { chapter.title.ifBlank { "第 ${chapter.index + 1} 话" } },
                        index = chapter.index,
                        pageCount = photo.pageCount,
                    )
                    discoveredPages += photo.pageCount
                    if (estimatedTotal < discoveredPages) {
                        estimatedTotal = discoveredPages
                        updateIfCurrent(albumId, job) { map ->
                            val current = map[albumId] ?: return@updateIfCurrent map
                            map + (albumId to current.copy(totalPages = estimatedTotal))
                        }
                    }
                    if (photo.pageCount <= 0) continue
                    val queue = ConcurrentLinkedQueue((0 until photo.pageCount).toList())
                    val workerCount = min(3, photo.pageCount)
                    coroutineScope {
                        repeat(workerCount) {
                            launch {
                                while (true) {
                                    ensureActive()
                                    val pageIndex = queue.poll() ?: break
                                    repo.fetchPage(photo.id, pageIndex, albumId, download = true)
                                    val completed = done.incrementAndGet()
                                    updateIfCurrent(albumId, job) { map ->
                                        val current = map[albumId] ?: return@updateIfCurrent map
                                        map + (albumId to current.copy(
                                            donePages = completed,
                                            status = "下载中 · 第 ${photoIndex + 1}/$chapterCount 话",
                                        ))
                                    }
                                }
                            }
                        }
                    }
                }

                val merged = LinkedHashMap<String, DownloadedChapter>()
                _records.value.firstOrNull { it.albumId == albumId }?.chapters?.forEach { merged[it.id] = it }
                downloadedChapters.forEach { merged[it.id] = it }
                val orderedChapters = buildList {
                    album.chapters.forEach { chapter ->
                        merged[chapter.id]?.let { add(it.copy(index = chapter.index)) }
                    }
                    merged.values.filter { entry -> album.chapters.none { it.id == entry.id } }.forEach { add(it) }
                }
                val totalPages = orderedChapters.sumOf { it.pageCount }
                val record = DownloadRecord(
                    albumId = albumId,
                    title = album.title.ifBlank { initialTitle },
                    author = album.author,
                    chapters = orderedChapters,
                    totalPages = totalPages,
                    savedAt = System.currentTimeMillis(),
                )
                _records.update { list -> list.filterNot { it.albumId == albumId } + record }
                persist()
                updateIfCurrent(albumId, job) {
                    it + (albumId to DownloadProgress(
                        albumId = albumId,
                        title = record.title,
                        donePages = totalPages,
                        totalPages = totalPages,
                        status = "已完成",
                        active = false,
                        finished = true,
                    ))
                }
                jobs.remove(albumId, job)
                scope.launch {
                    delay(2600)
                    _progress.update { map ->
                        val current = map[albumId]
                        if (current == null || current.finished) map - albumId else map
                    }
                }
            } catch (ce: CancellationException) {
                // cancel() already synchronously removed the job and marked progress.
                throw ce
            } catch (t: Throwable) {
                updateIfCurrent(albumId, job) {
                    it + (albumId to DownloadProgress(
                        albumId = albumId,
                        title = initialTitle,
                        status = "下载失败",
                        error = t.message ?: "下载失败",
                        active = false,
                    ))
                }
            }
        }
        if (jobs.putIfAbsent(albumId, job) != null) {
            job.cancel()
            return
        }
        // Runs even if the lazy coroutine is cancelled before its body starts.
        job.invokeOnCompletion { jobs.remove(albumId, job) }
        _progress.update { map ->
            if (jobs[albumId] !== job) return@update map
            map + (albumId to DownloadProgress(albumId = albumId, title = initialTitle, status = "准备中…"))
        }
        if (jobs[albumId] === job) job.start()
    }

    fun cancel(albumId: String) {
        // Remove the entry synchronously so a pre-start cancellation cannot leak
        // the map slot or block an immediate re-download while the old job is
        // still waiting to run on a saturated dispatcher.
        val job = jobs.remove(albumId) ?: return
        job.cancel()
        _progress.update { map ->
            if (jobs.containsKey(albumId)) return@update map
            val current = map[albumId]
            if (current?.finished == true) {
                map - albumId
            } else {
                map + (albumId to DownloadProgress(
                    albumId = albumId,
                    title = current?.title ?: "作品 $albumId",
                    donePages = current?.donePages ?: 0,
                    totalPages = current?.totalPages ?: 0,
                    status = "已取消",
                    error = "已取消",
                    active = false,
                ))
            }
        }
    }

    fun dismissProgress(albumId: String) {
        if (jobs.containsKey(albumId)) return
        _progress.update { it - albumId }
    }

    fun remove(albumId: String) {
        jobs.remove(albumId)?.cancel()
        File(repo.downloadDir, albumId).deleteRecursively()
        _records.update { list -> list.filterNot { it.albumId == albumId } }
        persist()
        _progress.update { map ->
            if (jobs.containsKey(albumId)) map else map - albumId
        }
    }

    private fun updateIfCurrent(
        albumId: String,
        job: Job,
        transform: (Map<String, DownloadProgress>) -> Map<String, DownloadProgress>,
    ) {
        _progress.update { map ->
            if (jobs[albumId] !== job) map else transform(map)
        }
    }

    fun totalPages(albumId: String): Int = recordFor(albumId)?.totalPages ?: 0
}
