package io.github.cyf112233.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

data class UpdateState(
    val currentVersion: String = "",
    val latestVersion: String? = null,
    val checking: Boolean = false,
    val updating: Boolean = false,
    val progress: Float? = null,
    val message: String? = null,
    val error: String? = null,
    val updateAvailable: Boolean = false,
    val updatedThisSession: Boolean = false,
) {
    val busy: Boolean get() = checking || updating
}

private data class ReleaseInfo(
    val version: String,
    val wheelUrl: String,
    val mirrorUrl: String?,
    val sha256: String?,
)

private data class MirrorCandidate(
    val version: String,
    val url: String,
    val sha256: String?,
)

/**
 * Checks PyPI for a newer pure-Python jmcomic wheel, downloads it in Kotlin,
 * unpacks it under filesDir/python_site/<version>, then asks the Python bridge
 * to reload jmcomic from that directory. The pure-Python commonx dependency
 * (which provides the `common` package) is updated alongside jmcomic; compiled
 * dependencies (Pillow, pycryptodome, PyYAML) stay as bundled at build time,
 * and curl_cffi remains the bundled requests-backed shim.
 */
class JmUpdateManager(
    context: Context,
    private val repo: JmRepository,
    private val settings: SettingsStore,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val apiHttp = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    private val downloadHttp = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(10, TimeUnit.MINUTES)
        .build()

    private val _state = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = _state

    @Volatile
    private var pending: ReleaseInfo? = null

    init {
        scope.launch {
            runCatching { repo.currentVersion() }
                .onSuccess { version ->
                    _state.update { it.copy(currentVersion = version.version) }
                }
                .onFailure { error ->
                    _state.update { it.copy(error = error.message ?: "无法加载 Python 环境") }
                }
        }
    }

    fun checkForUpdate() {
        if (_state.value.busy) return
        _state.update { it.copy(checking = true, error = null, message = null) }
        scope.launch {
            try {
                val current = repo.currentVersion().version
                val release = fetchLatestRelease("jmcomic", "jmcomic")
                pending = release
                val available = compareVersions(release.version, current) > 0
                _state.update {
                    it.copy(
                        currentVersion = current,
                        latestVersion = release.version,
                        checking = false,
                        updateAvailable = available,
                        message = if (available) "发现新版本 ${release.version}" else "已是最新版本",
                    )
                }
            } catch (t: Throwable) {
                _state.update {
                    it.copy(
                        checking = false,
                        error = "检查更新失败：${t.message ?: "网络错误"}",
                    )
                }
            }
        }
    }

    fun update() {
        if (_state.value.busy) return
        val release = pending
        if (release == null) {
            checkForUpdate()
            return
        }
        _state.update { it.copy(updating = true, progress = 0f, error = null, message = "正在下载 ${release.version}…") }
        scope.launch {
            val oldVersion = settings.jmcomicSiteVersion.value
            val oldSite = settings.activeJmcomicSiteDir()
            val staging = File(appContext.filesDir, "python_site/${release.version}.staging")
            val target = settings.jmcomicSiteDirFor(release.version)
            var depVersion: String? = null
            var depError: String? = null
            try {
                val wheel = downloadWheel("jmcomic", release) { fraction ->
                    _state.update { it.copy(progress = fraction * 0.55f) }
                }
                verifySha256(wheel, release.sha256)
                _state.update { it.copy(progress = 0.6f, message = "正在解压 ${release.version}…") }
                extractPackage(wheel, staging, "jmcomic", clearTarget = true)
                wheel.delete()

                // Update the pure-Python commonx dependency alongside jmcomic.
                try {
                    _state.update { it.copy(progress = 0.62f, message = "正在下载依赖 commonx…") }
                    val dep = fetchLatestRelease("commonx", "commonx")
                    val depWheel = downloadWheel("commonx", dep) { fraction ->
                        _state.update { it.copy(progress = 0.62f + fraction * 0.18f) }
                    }
                    verifySha256(depWheel, dep.sha256)
                    extractPackage(depWheel, staging, "common", clearTarget = false)
                    depWheel.delete()
                    depVersion = dep.version
                } catch (t: Throwable) {
                    File(staging, "common").deleteRecursively()
                    depError = t.message ?: "未知错误"
                }

                target.deleteRecursively()
                target.parentFile?.mkdirs()
                if (!staging.renameTo(target)) {
                    staging.copyRecursively(target, overwrite = true)
                    staging.deleteRecursively()
                }

                _state.update { it.copy(progress = 0.9f, message = "正在重新加载 jmcomic…") }
                val version = try {
                    repo.reload(target.absolutePath)
                } catch (t: Throwable) {
                    target.deleteRecursively()
                    settings.setJmcomicSiteVersion(oldVersion)
                    runCatching { repo.reload(oldSite) }
                    throw IllegalStateException("新版本加载失败，已回滚到原版本：${t.message ?: "未知错误"}", t)
                }

                settings.setJmcomicSiteVersion(release.version)
                cleanupOtherSites(keep = target)
                _state.update {
                    it.copy(
                        currentVersion = version.version,
                        updating = false,
                        progress = null,
                        updateAvailable = false,
                        updatedThisSession = true,
                        message = buildString {
                            append("已更新到 jmcomic ${version.version}")
                            if (depVersion != null) append(" · commonx $depVersion")
                            if (depError != null) append("（commonx 更新失败：$depError）")
                        },
                    )
                }
            } catch (t: Throwable) {
                staging.deleteRecursively()
                _state.update {
                    it.copy(
                        updating = false,
                        progress = null,
                        error = t.message ?: "更新失败",
                    )
                }
            }
        }
    }

    private fun cleanupOtherSites(keep: File) {
        val parent = keep.parentFile ?: return
        parent.listFiles()?.forEach { file ->
            if (file.absolutePath != keep.absolutePath) {
                runCatching { file.deleteRecursively() }
            }
        }
    }

    // -----------------------------------------------------------------------
    // network
    // -----------------------------------------------------------------------

    private fun getText(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "JMMochi-Android/${appContext.packageName}")
            .header("Accept", "application/json,text/html;q=0.9,*/*;q=0.8")
            .build()
        apiHttp.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
            return response.body?.string() ?: throw IllegalStateException("空响应")
        }
    }

    private fun fetchLatestRelease(pkg: String, prefix: String): ReleaseInfo {
        val failures = mutableListOf<String>()
        try {
            return fetchFromPypiJson(pkg, prefix)
        } catch (t: Throwable) {
            failures += "PyPI: ${t.message}"
        }
        try {
            return fetchFromMirror(pkg, prefix)
        } catch (t: Throwable) {
            failures += "镜像: ${t.message}"
        }
        throw IllegalStateException(failures.joinToString("；"))
    }

    private fun fetchFromPypiJson(pkg: String, prefix: String): ReleaseInfo {
        val text = getText("https://pypi.org/pypi/$pkg/json")
        val root = json.parseToJsonElement(text).jsonObject
        val latest = root["info"]?.jsonObject?.get("version")?.jsonPrimitive?.contentOrNull
            ?: throw IllegalStateException("缺少版本信息")
        val files = root["urls"]?.jsonArray
            ?: throw IllegalStateException("缺少文件列表")
        var wheelUrl: String? = null
        var sha256: String? = null
        for (element in files) {
            val obj = element.jsonObject
            val filename = obj["filename"]?.jsonPrimitive?.contentOrNull.orEmpty()
            if (filename.startsWith("$prefix-") && filename.endsWith("-py3-none-any.whl")) {
                wheelUrl = obj["url"]?.jsonPrimitive?.contentOrNull
                sha256 = obj["digests"]?.jsonObject?.get("sha256")?.jsonPrimitive?.contentOrNull
                break
            }
        }
        val url = wheelUrl ?: throw IllegalStateException("未找到纯 Python wheel")
        return ReleaseInfo(version = latest, wheelUrl = url, mirrorUrl = null, sha256 = sha256)
    }

    private fun fetchFromMirror(pkg: String, prefix: String): ReleaseInfo {
        val indexUrl = "https://mirrors.cloud.tencent.com/pypi/simple/$pkg/"
        val html = getText(indexUrl)
        val wheelRegex = Regex("""href="([^"]*${Regex.escape(prefix)}-([0-9]+(?:\.[0-9]+)*)-py3-none-any\.whl[^"]*)"""")
        val candidates = wheelRegex.findAll(html).mapNotNull { match ->
            val rawHref = match.groupValues[1]
            val href = rawHref.substringBefore('#').replace("&amp;", "&")
            val version = match.groupValues[2]
            val absolute = java.net.URI(indexUrl).resolve(href).toString()
            val sha256 = Regex("""#sha256=([0-9a-fA-F]{64})""")
                .find(rawHref)?.groupValues?.get(1)
            MirrorCandidate(version, absolute, sha256)
        }.toList()
        if (candidates.isEmpty()) throw IllegalStateException("镜像中没有可用 wheel")
        val best = candidates.maxWithOrNull { a, b -> compareVersions(a.version, b.version) }
            ?: throw IllegalStateException("镜像中没有可用 wheel")
        return ReleaseInfo(
            version = best.version,
            wheelUrl = best.url,
            mirrorUrl = best.url,
            sha256 = best.sha256,
        )
    }

    private fun downloadWheel(prefix: String, release: ReleaseInfo, onProgress: (Float) -> Unit): File {
        val dir = File(appContext.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "$prefix-${release.version}.whl")
        val part = File(dir, "$prefix-${release.version}.whl.part")
        val urls = listOfNotNull(release.wheelUrl, release.mirrorUrl).distinct()
        var lastError: Throwable? = null
        for (url in urls) {
            try {
                downloadTo(url, part, onProgress)
                if (target.exists()) target.delete()
                if (!part.renameTo(target)) {
                    part.copyTo(target, overwrite = true)
                    part.delete()
                }
                return target
            } catch (t: Throwable) {
                lastError = t
                part.delete()
            }
        }
        throw IllegalStateException("下载 wheel 失败：${lastError?.message ?: "网络错误"}", lastError)
    }

    private fun downloadTo(url: String, target: File, onProgress: (Float) -> Unit) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "JMMochi-Android/${appContext.packageName}")
            .build()
        downloadHttp.newCall(request).execute().use { response: Response ->
            if (!response.isSuccessful) throw IllegalStateException("HTTP ${response.code}")
            val body = response.body ?: throw IllegalStateException("空响应")
            val total = body.contentLength()
            var written = 0L
            var lastReported = -1
            FileOutputStream(target).use { out ->
                body.byteStream().use { input ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        out.write(buffer, 0, read)
                        written += read
                        if (total > 0) {
                            val percent = ((written * 100) / total).toInt()
                            if (percent != lastReported) {
                                lastReported = percent
                                onProgress((written.toFloat() / total.toFloat()).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            }
            if (written <= 0L) throw IllegalStateException("下载内容为空")
            onProgress(1f)
        }
    }

    private fun verifySha256(file: File, expected: String?) {
        if (expected.isNullOrBlank()) return
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        if (!actual.equals(expected, ignoreCase = true)) {
            file.delete()
            throw IllegalStateException("wheel 校验失败（SHA-256 不匹配）")
        }
    }

    private fun extractPackage(wheel: File, targetDir: File, packageDir: String, clearTarget: Boolean) {
        if (clearTarget) {
            targetDir.deleteRecursively()
            targetDir.mkdirs()
        }
        targetDir.mkdirs()
        val root = targetDir.canonicalFile
        var extracted = 0
        ZipInputStream(wheel.inputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name.replace('\\', '/')
                if (entry.isDirectory || !name.startsWith("$packageDir/")) continue
                val outFile = File(root, name).canonicalFile
                if (!outFile.path.startsWith(root.path + File.separator)) {
                    throw IllegalStateException("wheel 包含非法路径：$name")
                }
                outFile.parentFile?.mkdirs()
                outFile.outputStream().use { output -> zip.copyTo(output) }
                extracted++
            }
        }
        if (extracted == 0 || !File(root, "$packageDir/__init__.py").isFile) {
            if (clearTarget) targetDir.deleteRecursively()
            throw IllegalStateException("wheel 中未找到 $packageDir 包")
        }
    }

    private fun compareVersions(a: String, b: String): Int {
        val pa = parseVersion(a)
        val pb = parseVersion(b)
        val size = maxOf(pa.size, pb.size)
        for (i in 0 until size) {
            val x = pa.getOrElse(i) { 0 }
            val y = pb.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    private fun parseVersion(value: String): List<Int> {
        return value.split('.', '-', '+', '_').mapNotNull { part ->
            part.takeWhile { it.isDigit() }.toIntOrNull()
        }
    }
}
