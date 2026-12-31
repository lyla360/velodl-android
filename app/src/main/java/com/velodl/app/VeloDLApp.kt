package com.velodl.app

import android.app.Application
import android.content.Intent
import android.os.Build
import android.util.Log
import com.velodl.app.ai.AiClient
import com.velodl.app.ai.AiKeyStore
import com.velodl.app.ai.AiMediaService
import com.velodl.app.ai.AiMetadataStore
import com.velodl.app.ai.AiUndoAndRulesStore
import com.velodl.app.data.HistoryRepository
import com.velodl.app.data.SettingsRepository
import com.velodl.app.engine.AudioPlayerController
import com.velodl.app.engine.ChannelSubscriptionManager
import com.velodl.app.engine.DownloadManager
import com.velodl.app.engine.LocalLibrary
import com.velodl.app.engine.LocalMediaItem
import com.velodl.app.engine.YtDlpEngine
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import kotlin.system.exitProcess

class VeloDLApp : Application() {

    private val exceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e("VeloDLApp", "Background coroutine error", throwable)
    }

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + exceptionHandler)

    lateinit var settingsRepository: SettingsRepository
        private set

    lateinit var historyRepository: HistoryRepository
        private set

    lateinit var ytDlpEngine: YtDlpEngine
        private set

    lateinit var downloadManager: DownloadManager
        private set

    lateinit var audioPlayer: AudioPlayerController
        private set

    lateinit var aiKeyStore: AiKeyStore
        private set

    lateinit var aiMetadataStore: AiMetadataStore
        private set

    lateinit var aiUndoAndRulesStore: AiUndoAndRulesStore
        private set

    lateinit var channelSubscriptionManager: ChannelSubscriptionManager
        private set

    lateinit var aiClient: AiClient
        private set

    lateinit var aiMediaService: AiMediaService
        private set

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && getProcessName().endsWith(":crash")) {
            return
        }
        installCrashShield()

        settingsRepository = SettingsRepository(this)
        historyRepository = HistoryRepository(this)
        ytDlpEngine = YtDlpEngine(this)
        downloadManager = DownloadManager(
            context = this,
            engine = ytDlpEngine,
            historyRepository = historyRepository,
            settingsRepository = settingsRepository
        )
        audioPlayer = AudioPlayerController(this)

        aiKeyStore = AiKeyStore(this)
        aiMetadataStore = AiMetadataStore(this)
        aiUndoAndRulesStore = AiUndoAndRulesStore(this)
        channelSubscriptionManager = ChannelSubscriptionManager(this)
        aiClient = AiClient(
            keyStore = aiKeyStore,
            onUsage = { reqs, tokens -> aiMetadataStore.recordUsage(reqs, tokens) }
        )
        aiMediaService = AiMediaService(
            context = this,
            keyStore = aiKeyStore,
            client = aiClient,
            metadataStore = aiMetadataStore,
            rulesStore = aiUndoAndRulesStore
        )

        downloadManager.onMediaCompleted = { mediaKey, title, uri, filePath ->
            appScope.launch {
                val fresh = runCatching { settingsRepository.settingsFlow.first() }.getOrNull() ?: return@launch
                aiMediaService.onDownloadCompleted(mediaKey, title, uri, filePath, fresh)
                if (fresh.aiAutoTranslateTitles && fresh.aiPhysicalRenameOnDisk && uri != null) {
                    val ar = aiMetadataStore.getArabicTitle(mediaKey)
                    if (!ar.isNullOrBlank()) {
                        val ext = (filePath ?: title).substringAfterLast('.', "mp4").take(6)
                        val fakeItem = LocalMediaItem(
                            uriString = uri.toString(),
                            name = (filePath ?: "$title.$ext").substringAfterLast('/'),
                            mimeType = if (ext in setOf("mp3", "m4a", "opus", "flac")) "audio/$ext" else "video/$ext",
                            sizeBytes = 0L,
                            modifiedAt = System.currentTimeMillis()
                        )
                        val res = LocalLibrary.renameItemDetailed(this@VeloDLApp, fakeItem, ar)
                        if (res.success && res.newUriString.isNotBlank() && res.newUriString != uri.toString()) {
                            aiMetadataStore.migrateKey(uri.toString(), res.newUriString, fakeItem.name)
                        }
                    }
                }
            }
        }
        downloadManager.smartOrganizer = { rawFileName, url, uploader ->
            val fresh = runCatching { settingsRepository.settingsFlow.first() }.getOrNull()
            if (fresh != null) {
                aiMediaService.suggestFolderAndFileName(rawFileName, url, uploader, fresh)
            } else null
        }

        appScope.launch {
            val fresh = runCatching { settingsRepository.settingsFlow.first() }.getOrNull()
            if (fresh != null) {
                ChannelSubscriptionManager.schedulePeriodicCheck(
                    this@VeloDLApp,
                    fresh.channelCheckHours,
                    fresh.channelCheckWifiOnly
                )
            }
            ytDlpEngine.init()
        }
    }

    private fun installCrashShield() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            try {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val report = buildString {
                    appendLine("VeloDL ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    appendLine("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                    appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
                    appendLine("Thread: ${thread.name}")
                    appendLine()
                    append(sw.toString())
                }
                runCatching {
                    File(filesDir, "last_crash.txt").writeText(report)
                }
                val intent = Intent(this, CrashActivity::class.java).apply {
                    putExtra(CrashActivity.EXTRA_STACKTRACE, report)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                startActivity(intent)
                android.os.Process.killProcess(android.os.Process.myPid())
                exitProcess(10)
            } catch (_: Throwable) {
                previous?.uncaughtException(thread, throwable)
            }
        }
    }
}
