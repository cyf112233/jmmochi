package io.github.cyf112233.jmmochi.data

import kotlinx.serialization.Serializable

@Serializable
data class BridgeResponse<T>(
    val ok: Boolean = false,
    val data: T? = null,
    val error: String? = null,
    val type: String? = null,
)

@Serializable
data class BridgeVersion(
    val version: String = "unknown",
    val file: String = "",
)

@Serializable
data class AlbumSummary(
    val id: String,
    val title: String = "",
    val author: String = "",
    val description: String = "",
    val category: String = "",
    val categorySub: String = "",
    val tags: List<String> = emptyList(),
    val date: String = "",
)

@Serializable
data class PageResult(
    val items: List<AlbumSummary> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    val pageCount: Int = 0,
    val hasMore: Boolean = false,
)

@Serializable
data class Chapter(
    val id: String,
    val title: String = "",
    val index: Int = 0,
    val sort: String = "",
)

@Serializable
data class AlbumDetail(
    val id: String,
    val title: String = "",
    val author: String = "",
    val authors: List<String> = emptyList(),
    val description: String = "",
    val tags: List<String> = emptyList(),
    val works: List<String> = emptyList(),
    val actors: List<String> = emptyList(),
    val views: String = "",
    val likes: String = "",
    val pageCount: Int = 0,
    val commentCount: Int = 0,
    val pubDate: String = "",
    val updateDate: String = "",
    val chapters: List<Chapter> = emptyList(),
)

@Serializable
data class PhotoDetail(
    val id: String,
    val title: String = "",
    val albumId: String = "",
    val albumTitle: String = "",
    val index: Int = -1,
    val pageCount: Int = 0,
    val tags: List<String> = emptyList(),
    val chapters: List<Chapter> = emptyList(),
)

@Serializable
data class PageImage(
    val path: String,
    val width: Int = 0,
    val height: Int = 0,
    val cached: Boolean = false,
)

@Serializable
data class DownloadRecord(
    val albumId: String,
    val title: String = "",
    val author: String = "",
    val chapters: List<DownloadedChapter> = emptyList(),
    val totalPages: Int = 0,
    val savedAt: Long = 0L,
)

@Serializable
data class DownloadedChapter(
    val id: String,
    val title: String = "",
    val index: Int = 0,
    val pageCount: Int = 0,
)

fun DownloadRecord.toPhotoDetail(chapterId: String): PhotoDetail? {
    val chapter = chapters.firstOrNull { it.id == chapterId } ?: return null
    return PhotoDetail(
        id = chapter.id,
        title = chapter.title,
        albumId = albumId,
        albumTitle = title,
        index = chapter.index,
        pageCount = chapter.pageCount,
        chapters = chapters.mapIndexed { i, c -> Chapter(id = c.id, title = c.title, index = i, sort = "") },
    )
}

class JmException(message: String, cause: Throwable? = null) : Exception(message, cause)
