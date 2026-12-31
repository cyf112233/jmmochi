package io.github.cyf112233.data

import android.content.Context
import android.os.Environment
import com.chaquo.python.Python
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Thin Kotlin side of the Chaquopy bridge. All manga network access goes through
 * jm_bridge.py -> jmcomic; this class only marshals JSON and caches results.
 */
class JmRepository(
    context: Context,
    private val settings: SettingsStore,
) {
    private val appContext = context.applicationContext
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val py by lazy { Python.getInstance().getModule("jm_bridge") }
    private val initMutex = Mutex()

    @Volatile
    private var initialized = false

    val cacheDir: File = File(appContext.cacheDir, "jm")
    val downloadDir: File = File(
        appContext.getExternalFilesDir(Environment.DIRECTORY_PICTURES) ?: File(appContext.filesDir, "pictures"),
        "JMComic",
    )

    private val albumCache = ConcurrentHashMap<String, AlbumDetail>()
    private val photoCache = ConcurrentHashMap<String, PhotoDetail>()
    private val pageCache = ConcurrentHashMap<String, PageImage>()

    private suspend fun ensureInit() {
        if (initialized) return
        initMutex.withLock {
            if (initialized) return
            withContext(Dispatchers.IO) {
                callRaw("init", settings.activeJmcomicSiteDir(), cacheDir.absolutePath, downloadDir.absolutePath)
            }
            initialized = true
        }
    }

    private fun callRaw(method: String, vararg args: Any?): String {
        return try {
            py.callAttr(method, *args).toString()
        } catch (t: Throwable) {
            throw JmException(t.message?.substringAfterLast("Exception: ")?.trim()?.ifBlank { t.message ?: "Python 调用失败" } ?: "Python 调用失败", t)
        }
    }

    private suspend fun <T> call(
        method: String,
        vararg args: Any?,
        deserializer: KSerializer<T>,
    ): T = withContext(Dispatchers.IO) {
        ensureInit()
        val raw = callRaw(method, *args)
        val response = try {
            json.decodeFromString(BridgeResponse.serializer(deserializer), raw)
        } catch (t: Throwable) {
            throw JmException("无法解析 Python 返回：${raw.take(200)}", t)
        }
        if (!response.ok) throw JmException(response.error ?: "jmcomic 请求失败")
        response.data ?: throw JmException("jmcomic 返回了空数据")
    }

    suspend fun currentVersion(): BridgeVersion = call("version", deserializer = BridgeVersion.serializer())

    suspend fun reload(siteDir: String?): BridgeVersion {
        val version = call("reload", siteDir, deserializer = BridgeVersion.serializer())
        albumCache.clear()
        photoCache.clear()
        pageCache.clear()
        return version
    }

    suspend fun search(query: String, page: Int, orderBy: String, time: String = "a"): PageResult =
        call("search", query, page, orderBy, time, deserializer = PageResult.serializer())

    suspend fun home(page: Int, category: String, orderBy: String, time: String): PageResult =
        call("home", page, category, orderBy, time, deserializer = PageResult.serializer())

    suspend fun album(albumId: String): AlbumDetail {
        albumCache[albumId]?.let { return it }
        val detail = call("album", albumId, deserializer = AlbumDetail.serializer())
        albumCache[albumId] = detail
        return detail
    }

    suspend fun photo(photoId: String): PhotoDetail {
        photoCache[photoId]?.let { return it }
        val detail = call("photo", photoId, deserializer = PhotoDetail.serializer())
        photoCache[photoId] = detail
        return detail
    }

    suspend fun covers(albumIds: List<String>, size: String = "_3x4"): Map<String, String> {
        if (albumIds.isEmpty()) return emptyMap()
        val idsJson = json.encodeToString(ListSerializer(String.serializer()), albumIds)
        return call(
            "covers",
            idsJson,
            size,
            deserializer = MapSerializer(String.serializer(), String.serializer()),
        )
    }

    suspend fun cover(albumId: String): String? = covers(listOf(albumId)).values.firstOrNull()

    suspend fun fetchPage(photoId: String, index: Int, albumId: String, download: Boolean = false): PageImage {
        val key = "$photoId:$index:$download"
        if (!download) {
            pageCache[key]?.let { cached ->
                if (File(cached.path).isFile) return cached
                pageCache.remove(key)
            }
        }
        val image = call(
            "fetch_page",
            photoId,
            index,
            albumId,
            download,
            deserializer = PageImage.serializer(),
        )
        if (!download) pageCache[key] = image
        return image
    }

    fun invalidatePhoto(photoId: String) {
        photoCache.remove(photoId)
    }

    fun forgetAlbum(albumId: String) {
        albumCache.remove(albumId)
    }
}
