package io.github.cyf112233.jmmochi.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import java.io.File

enum class AppThemeMode { SYSTEM, LIGHT, DARK }

data class ReadingProgress(
    val albumId: String,
    val chapterId: String,
    val page: Int = 0,
)

class SettingsStore(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("jmmochi_settings", Context.MODE_PRIVATE)

    private val _dynamicColor = MutableStateFlow(prefs.getBoolean(KEY_DYNAMIC_COLOR, true))
    val dynamicColor: StateFlow<Boolean> = _dynamicColor

    private val _themeMode = MutableStateFlow(
        runCatching { AppThemeMode.valueOf(prefs.getString(KEY_THEME_MODE, null) ?: AppThemeMode.SYSTEM.name) }
            .getOrDefault(AppThemeMode.SYSTEM)
    )
    val themeMode: StateFlow<AppThemeMode> = _themeMode

    private val _jmcomicSiteVersion = MutableStateFlow(prefs.getString(KEY_JMCOMIC_VERSION, null))
    val jmcomicSiteVersion: StateFlow<String?> = _jmcomicSiteVersion

    private val _readingProgress = MutableStateFlow(loadReadingProgress())
    val readingProgress: StateFlow<Map<String, ReadingProgress>> = _readingProgress

    private fun loadReadingProgress(): Map<String, ReadingProgress> {
        val result = mutableMapOf<String, ReadingProgress>()
        prefs.all.forEach { (key, value) ->
            if (!key.startsWith(KEY_READ_PREFIX)) return@forEach
            val albumId = key.removePrefix(KEY_READ_PREFIX)
            val raw = value as? String ?: return@forEach
            val separator = raw.lastIndexOf('|')
            val chapterId = if (separator >= 0) raw.substring(0, separator) else raw
            val page = if (separator >= 0) {
                raw.substring(separator + 1).toIntOrNull()?.coerceAtLeast(0) ?: 0
            } else {
                0
            }
            if (albumId.isNotBlank() && chapterId.isNotBlank()) {
                result[albumId] = ReadingProgress(albumId = albumId, chapterId = chapterId, page = page)
            }
        }
        return result
    }

    fun setLastReadChapter(albumId: String, chapterId: String) {
        if (albumId.isBlank() || chapterId.isBlank()) return
        if (_readingProgress.value[albumId]?.chapterId == chapterId) return
        prefs.edit().putString(KEY_READ_PREFIX + albumId, "$chapterId|0").apply()
        _readingProgress.update { it + (albumId to ReadingProgress(albumId, chapterId, 0)) }
    }

    fun setReadingPage(albumId: String, chapterId: String, page: Int) {
        if (albumId.isBlank() || chapterId.isBlank() || page < 0) return
        val current = _readingProgress.value[albumId]
        if (current != null && current.chapterId != chapterId) return
        if (current != null && current.page == page) return
        prefs.edit().putString(KEY_READ_PREFIX + albumId, "$chapterId|$page").apply()
        _readingProgress.update { it + (albumId to ReadingProgress(albumId, chapterId, page)) }
    }

    fun setDynamicColor(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_DYNAMIC_COLOR, enabled).apply()
        _dynamicColor.value = enabled
    }

    fun setThemeMode(mode: AppThemeMode) {
        prefs.edit().putString(KEY_THEME_MODE, mode.name).apply()
        _themeMode.value = mode
    }

    fun setJmcomicSiteVersion(version: String?) {
        if (version == null) prefs.edit().remove(KEY_JMCOMIC_VERSION).apply()
        else prefs.edit().putString(KEY_JMCOMIC_VERSION, version).apply()
        _jmcomicSiteVersion.value = version
    }

    /** Directory of the user-installed jmcomic package, or null to use the bundled one. */
    fun activeJmcomicSiteDir(): String? {
        val version = _jmcomicSiteVersion.value ?: return null
        val dir = File(appContext.filesDir, "python_site/$version")
        return if (File(dir, "jmcomic/__init__.py").isFile) dir.absolutePath else null
    }

    fun jmcomicSiteDirFor(version: String): File = File(appContext.filesDir, "python_site/$version")

    private companion object {
        const val KEY_DYNAMIC_COLOR = "dynamic_color"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_JMCOMIC_VERSION = "jmcomic_site_version"
        const val KEY_READ_PREFIX = "last_read_"
    }
}
