package com.velodl.app

import android.app.Application
import com.velodl.app.data.HistoryRepository
import com.velodl.app.data.SettingsRepository
import com.velodl.app.engine.DownloadManager
import com.velodl.app.engine.YtDlpEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class VeloDLApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var historyRepository: HistoryRepository
        private set

    lateinit var ytDlpEngine: YtDlpEngine
        private set

    lateinit var downloadManager: DownloadManager
        private set

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsRepository(this)
        historyRepository = HistoryRepository(this)
        ytDlpEngine = YtDlpEngine(this)
        downloadManager = DownloadManager(
            context = this,
            engine = ytDlpEngine,
            historyRepository = historyRepository,
            settingsRepository = settingsRepository
        )

        // Initialize yt-dlp, FFmpeg, and Aria2c off the main thread
        appScope.launch {
            ytDlpEngine.init()
        }
    }
}
