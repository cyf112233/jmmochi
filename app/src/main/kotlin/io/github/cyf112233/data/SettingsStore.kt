package io.github.cyf112233.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

enum class AppThemeMode { SYSTEM, LIGHT, DARK }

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
    }
}
