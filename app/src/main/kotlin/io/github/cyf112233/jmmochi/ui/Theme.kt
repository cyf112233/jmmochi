package io.github.cyf112233.jmmochi.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cyf112233.jmmochi.data.AppThemeMode
import io.github.cyf112233.jmmochi.data.SettingsStore
import ui.feice.mochi.ios.MochiIosTheme
import ui.feice.mochi.theme.ColorSchemeMode
import ui.feice.mochi.theme.MochiTheme
import ui.feice.mochi.theme.ThemeController

/**
 * Dynamic color ON  -> Mochi theme using Android 12+ wallpaper colors
 *                      (MonetSystem/MonetLight/MonetDark fall back to Mochi's
 *                      default seed below Android 12).
 * Dynamic color OFF -> Mochi's iOS visual style.
 */
@Composable
fun JMMochiTheme(
    settings: SettingsStore,
    content: @Composable () -> Unit,
) {
    val dynamicColor by settings.dynamicColor.collectAsStateWithLifecycle()
    val mode by settings.themeMode.collectAsStateWithLifecycle()
    val dark = when (mode) {
        AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        AppThemeMode.LIGHT -> false
        AppThemeMode.DARK -> true
    }

    val view = LocalView.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }

    if (dynamicColor) {
        val schemeMode = when (mode) {
            AppThemeMode.SYSTEM -> ColorSchemeMode.MonetSystem
            AppThemeMode.LIGHT -> ColorSchemeMode.MonetLight
            AppThemeMode.DARK -> ColorSchemeMode.MonetDark
        }
        val controller = remember(schemeMode) { ThemeController(colorSchemeMode = schemeMode) }
        MochiTheme(
            controller = controller,
            content = content,
        )
    } else {
        MochiIosTheme(
            isDark = dark,
            content = content,
        )
    }
}
