package io.github.cyf112233.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.cyf112233.JmApp
import io.github.cyf112233.data.AppThemeMode
import io.github.cyf112233.ui.InfoRow
import io.github.cyf112233.ui.LinearProgressBar
import io.github.cyf112233.ui.MutedHint
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import ui.feice.mochi.basic.MochiActivityIndicator
import ui.feice.mochi.basic.MochiButton
import ui.feice.mochi.basic.MochiButtonStyle
import ui.feice.mochi.basic.MochiSwitch
import ui.feice.mochi.basic.Text
import ui.feice.mochi.icons.MochiLucideIcon
import ui.feice.mochi.list.MochiListPickerRow
import ui.feice.mochi.list.MochiListRow
import ui.feice.mochi.list.mochiListSection
import ui.feice.mochi.navigation.MochiLazyCompactTitleScaffold
import ui.feice.mochi.theme.MochiTheme

@Composable
fun SettingsScreen(app: JmApp) {
    val dynamicColor by app.settings.dynamicColor.collectAsStateWithLifecycle()
    val themeMode by app.settings.themeMode.collectAsStateWithLifecycle()
    val update by app.updater.state.collectAsStateWithLifecycle()
    val appVersion = rememberAppVersion(app)

    val modeLabels = persistentListOf("跟随系统", "浅色", "深色")
    val modeIndex = when (themeMode) {
        AppThemeMode.SYSTEM -> 0
        AppThemeMode.LIGHT -> 1
        AppThemeMode.DARK -> 2
    }

    MochiLazyCompactTitleScaffold(
        title = "设置",
        subtitle = "外观与 jmcomic",
    ) {
        mochiListSection(
            key = "appearance",
            header = "外观",
            footer = if (dynamicColor) {
                "已开启动态取色：Android 12+ 使用系统标准壁纸取色（Monet），低版本自动回退到 Mochi 默认配色。"
            } else {
                "已关闭动态取色：界面使用 Mochi 的 iOS 风格（分组列表、材质与排版）。"
            },
        ) {
            row(key = "dynamic_color") {
                MochiListRow(
                    title = "动态取色",
                    subtitle = if (dynamicColor) "开启 · 壁纸取色 Mochi 风格" else "关闭 · Mochi iOS 风格",
                    leading = {
                        MochiLucideIcon(
                            name = "palette",
                            size = 22.dp,
                            tint = MochiTheme.colorScheme.primary,
                        )
                    },
                    trailing = {
                        MochiSwitch(
                            checked = dynamicColor,
                            onCheckedChange = { app.settings.setDynamicColor(it) },
                        )
                    },
                )
            }
            row(key = "theme_mode") {
                MochiListPickerRow(
                    title = "深浅模式",
                    options = modeLabels,
                    selectedIndex = modeIndex,
                    onSelect = { index ->
                        app.settings.setThemeMode(AppThemeMode.entries.getOrElse(index) { AppThemeMode.SYSTEM })
                    },
                    leading = {
                        MochiLucideIcon(
                            name = "moon",
                            size = 22.dp,
                            tint = MochiTheme.colorScheme.primary,
                        )
                    },
                )
            }
        }

        mochiListSection(
            key = "jmcomic",
            header = "jmcomic 库",
            footer = "仅更新 jmcomic 纯 Python 包：从 PyPI（失败时回退镜像）下载 wheel 并解压到应用私有目录，加载失败会自动回滚。Pillow、pycryptodome、PyYAML 等依赖随 APK 打包，不在此处更新。",
        ) {
            row(key = "current_version") {
                MochiListRow(
                    title = "当前版本",
                    value = update.currentVersion.ifBlank { "加载中…" },
                    leading = {
                        MochiLucideIcon(
                            name = "hard-drive-download",
                            size = 22.dp,
                            tint = MochiTheme.colorScheme.primary,
                        )
                    },
                )
            }
            row(key = "latest_version") {
                MochiListRow(
                    title = "最新版本",
                    value = update.latestVersion ?: "未检查",
                    leading = {
                        MochiLucideIcon(
                            name = "refresh-cw",
                            size = 22.dp,
                            tint = MochiTheme.colorScheme.primary,
                        )
                    },
                )
            }
            row(key = "update_actions") {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    when {
                        update.updating -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                MochiActivityIndicator(size = 16.dp)
                                Text(
                                    text = update.message ?: "正在更新…",
                                    style = MochiTheme.textStyles.footnote,
                                    color = MochiTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            LinearProgressBar(progress = update.progress)
                        }
                        update.checking -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                MochiActivityIndicator(size = 16.dp)
                                Text(
                                    text = "正在检查 PyPI 上的最新版本…",
                                    style = MochiTheme.textStyles.footnote,
                                    color = MochiTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        update.error != null -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                MochiLucideIcon(
                                    name = "circle-x",
                                    size = 18.dp,
                                    tint = MochiTheme.colorScheme.error,
                                )
                                Text(
                                    text = update.error ?: "",
                                    style = MochiTheme.textStyles.footnote,
                                    color = MochiTheme.colorScheme.error,
                                )
                            }
                        }
                        update.message != null -> {
                            Text(
                                text = update.message + if (update.updatedThisSession) "（重启应用后仍然生效）" else "",
                                style = MochiTheme.textStyles.footnote.copy(fontWeight = FontWeight.Medium),
                                color = MochiTheme.colorScheme.primary,
                            )
                        }
                        else -> {
                            MutedHint("检查 PyPI 上是否有新版 jmcomic，可直接在应用内下载、安装并热重载。")
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MochiButton(
                            onClick = { app.updater.checkForUpdate() },
                            enabled = !update.busy,
                            style = MochiButtonStyle.Tonal,
                        ) {
                            Text(if (update.checking) "检查中…" else "检查更新")
                        }
                        if (update.updateAvailable && update.latestVersion != null) {
                            MochiButton(
                                onClick = { app.updater.update() },
                                enabled = !update.busy,
                            ) {
                                MochiLucideIcon(name = "download", size = 17.dp)
                                Spacer(Modifier.width(5.dp))
                                Text(if (update.updating) "更新中…" else "更新到 ${update.latestVersion}")
                            }
                        }
                    }
                }
            }
        }

        mochiListSection(
            key = "about",
            header = "关于",
            footer = "第三方非官方客户端，与 JMComic 官方无关；漫画内容与版权归原作者及平台所有，仅供学习交流使用。",
        ) {
            row(key = "app_version") {
                InfoRow(label = "应用版本", value = appVersion)
            }
            row(key = "python_backend") {
                InfoRow(label = "漫画获取", value = "jmcomic · Python 3.11")
            }
            row(key = "ui_kit") {
                InfoRow(label = "界面框架", value = "mochi-compose")
            }
        }

        item(key = "bottom_space") { Spacer(Modifier.height(24.dp)) }
    }
}

@Composable
private fun rememberAppVersion(app: JmApp): String {
    return androidx.compose.runtime.remember(app) {
        runCatching {
            app.packageManager.getPackageInfo(app.packageName, 0).versionName ?: "0.1.0"
        }.getOrDefault("0.1.0")
    }
}
