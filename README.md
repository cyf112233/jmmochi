# jmmochi

第三方 JMComic Android 客户端。界面基于 [mochi-compose](https://github.com/feice11/mochi-compose)，
漫画获取（搜索、分类、详情、章节、封面与页面图片）通过 Chaquopy 运行 Python 3.11 +
[pip 库 `jmcomic`](https://pypi.org/project/jmcomic/) 完成；UI、状态、下载编排、设置与库更新
全部由 Kotlin 实现。

> 第三方非官方客户端，与 JMComic 官方无关；漫画内容与版权归原作者及平台所有，仅供学习交流使用。

## 功能

- **发现**：最新 / 月榜 / 周榜 / 日榜，分类筛选（同人、单本、短篇、韩漫、美漫、3D、Cosplay 等），分页加载；自适应列数的大封面卡片布局（手机双列、平板自动增加列数），封面按可见卡片懒加载。
- **搜索**：按作品名 / 作者 / 标签搜索，支持最新、最多浏览、最多喜欢排序；同样使用自适应卡片布局与懒加载封面。
- **作品详情**：封面、JM号、作者、标签、数据、简介；目录为可搜索的章节号网格抽屉，下载可按章节勾选。
- **阅读器**：全屏纵向连续阅读，上下滑动自动衔接上一话 / 下一话并预加载相邻章节页面；点击画面可隐藏 / 显示浮层，底部保留上一话 / 下一话快捷跳转。
- **mochi-compose 0.8.8**：使用最新版 mochi 组件与动画，平板自动切换侧边导航栏，抽屉在宽屏以居中面板呈现。
- **离线下载**：在详情页按章节勾选（或全选）下载页面到应用外部私有目录，支持进度、取消、删除与离线阅读；下载页自适应多列卡片布局。
- **jmcomic 图形界面更新**：设置页检查 PyPI 最新版本，应用内下载 jmcomic 与纯 Python 依赖
  commonx 的 wheel、校验 SHA-256、解压到私有目录并热重载；失败自动回滚到原版本。
- **外观**：设置页「动态取色」开关
  - 开启：Android 12+ 使用系统壁纸取色（Monet）的 Mochi 风格，低版本回退到 Mochi 默认配色。
  - 关闭：Mochi iOS 风格（`MochiIosTheme`）。
  - 另有 跟随系统 / 浅色 / 深色 模式切换。

## 架构

```
app/src/main/
├── python/jm_bridge.py          # 唯一 Python 边界：封装 jmcomic 调用，返回 JSON
└── kotlin/io/github/cyf112233/jmmochi/
    ├── JmApp.kt                 # Application：启动 Chaquopy，组装各管理器
    ├── MainActivity.kt          # 单 Activity + Compose
    ├── data/
    │   ├── Models.kt            # @Serializable 数据模型
    │   ├── SettingsStore.kt     # SharedPreferences + StateFlow 设置
    │   ├── JmRepository.kt      # Chaquopy 调用、JSON 反序列化、内存缓存
    │   ├── DownloadManager.kt   # 下载队列、进度、清单持久化（downloads.json）
    │   └── JmUpdateManager.kt   # PyPI 检查、wheel 下载/校验/解压/热重载/回滚
    └── ui/
        ├── Theme.kt             # 动态取色 / iOS 风格主题切换
        ├── AppState.kt          # 首页与搜索状态
        ├── App.kt               # 导航栈与底部 Tab
        ├── Components.kt        # 通用组件
        └── screens/             # Home / Search / Album / Reader / Downloads / Settings
```

### Python / Kotlin 边界

- Python (`jm_bridge.py`) 仅负责漫画获取：`search`、`home`、`album`、`photo`、`covers`、
  `fetch_page`，以及 `init` / `reload` / `version` 生命周期函数。
- 所有函数返回 `{"ok": true, "data": ...}` 或 `{"ok": false, "error": ..., "type": ...}`。
- 下载编排、进度、取消、离线记录、更新下载与解压、设置持久化均在 Kotlin 侧。
- jmcomic 使用 `JmOption` 的 `api` 客户端 + `requests` postman；`python_wheels/curl_cffi-999.0.0-py3-none-any.whl`
  是请求转发到 `requests` 的兼容 shim，提供 `curl_cffi.requests` 的 `get/post/Session/AsyncSession` 等 API。
- Chaquopy 的 Pillow wheel 不含 WebP 解码扩展，`jm_bridge.py` 在 Pillow 无法识别图片时回退到
  Android `BitmapFactory` 解码并转码 PNG 再交给 jmcomic 做分片解密。
- 图片下载后按 `download_dir/<albumId>/<photoId>/00001.jpg` 保存，已下载页面会被阅读器直接复用；
  断网冷启动时先查本地文件，不触发网络请求。

### jmcomic 运行时更新

1. 设置页「检查更新」请求 PyPI JSON API，失败时回退到腾讯 PyPI 镜像的 simple 索引。
2. Kotlin 下载纯 Python wheel（OkHttp，带进度），校验 PyPI 提供的 SHA-256。
3. 解压 `jmcomic/` 到 `filesDir/python_site/<version>/`，并同时下载、校验并解压纯 Python 依赖
   commonx（`common/` 包），全程防目录穿越。
4. 调用 Python `reload(site_dir)`：清理 `sys.modules` 中的 `jmcomic` 与 `common` 并优先从新目录导入。
5. 失败时删除新目录、重新加载旧版本并保留原设置；成功后清理旧版本目录。
6. 已打包的原生依赖（Pillow、pycryptodome、PyYAML）与 `curl_cffi` shim 随 APK 提供，不在运行时更新。

## 构建

要求：

- JDK 21
- Android SDK（compileSdk 37，build-tools 37.0.0）
- Python 3.11（Chaquopy 构建时用于 pip 安装）
- 可访问 PyPI 镜像与 `https://chaquo.com/pypi-13.1`（下载 Android 原生 wheel）

```bash
# 调试包
./gradlew :app:assembleDebug

# 发布包（已配置签名，可直接安装）
./gradlew :app:assembleRelease
```

产物：
- `app/build/outputs/apk/debug/app-debug.apk`
- `app/build/outputs/apk/release/app-release.apk`

说明：

- Release 签名使用本地 `app/jmmochi-release.jks`（store/key 密码与 alias 均为 `jmmochi`）。
  该 keystore 已被 `.gitignore` 排除，不会提交到仓库；正式分发前请替换为自己的 keystore，
  并勿将私钥提交到公开仓库。
- 运行时依赖已通过 Chaquopy 打包：`jmcomic`、`requests`（及其 `urllib3/charset_normalizer/idna/certifi` 依赖）、
  `commonx`、`Pillow`、`pycryptodome`、`PyYAML` 以及基于 requests 的 `curl_cffi` 兼容 shim。
- ABI 过滤默认为 `arm64-v8a`（真机）；如需 x86_64 模拟器，在 `app/build.gradle.kts` 的 `abiFilters` 中加入 `"x86_64"` 后重新构建。
- Chaquopy 首次构建会下载 Pillow / pycryptodome / PyYAML 等 Android wheel，`chaquo.com` 可能较慢，
  下载完成后会缓存于 `app/build/python`。
- `local.properties` 指向本机 Android SDK（`sdk.dir=/opt/android-sdk`），请按环境修改。

## 已知限制

- 默认仅支持 `arm64-v8a` 设备（x86_64 需在 `abiFilters` 中手动开启并重新构建）。
- 运行时更新可替换 `jmcomic` 与纯 Python 依赖 `commonx`；若新版本引入新的原生依赖或要求更高
  Python 版本，需要重新构建 APK。
- 离线下载保存在应用外部私有目录 `Android/data/io.github.cyf112233.jmmochi/files/Pictures/JMComic/`，
  卸载应用会一并删除。
