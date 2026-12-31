package io.github.cyf112233.jmmochi

import android.app.Application
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import io.github.cyf112233.jmmochi.data.DownloadManager
import io.github.cyf112233.jmmochi.data.JmRepository
import io.github.cyf112233.jmmochi.data.JmUpdateManager
import io.github.cyf112233.jmmochi.data.SettingsStore

class JmApp : Application() {
    lateinit var settings: SettingsStore
        private set
    lateinit var repository: JmRepository
        private set
    lateinit var downloads: DownloadManager
        private set
    lateinit var updater: JmUpdateManager
        private set

    override fun onCreate() {
        super.onCreate()
        if (!Python.isStarted()) {
            Python.start(AndroidPlatform(this))
        }
        settings = SettingsStore(this)
        repository = JmRepository(this, settings)
        downloads = DownloadManager(this, repository)
        updater = JmUpdateManager(this, repository, settings)
    }
}
