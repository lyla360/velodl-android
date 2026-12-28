package com.velodl.app.engine

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.core.content.ContextCompat
import com.velodl.app.ai.SmartRenamePlan
import com.velodl.app.data.DownloadConfig
import com.velodl.app.data.DownloadStatus
import com.velodl.app.data.DownloadTask
import com.velodl.app.data.HistoryRepository
import com.velodl.app.data.MediaPreview
import com.velodl.app.data.MediaType
import com.velodl.app.data.SettingsRepository
import com.velodl.app.service.DownloadService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class DownloadManager(
    private val context: Context,
    private val engine: YtDlpEngine,
    private val historyRepository: HistoryRepository,
    private val settingsRepository: SettingsRepository
) {

    private class SlotWaiter {
        val signal = CompletableDeferred<Unit>()
        var granted = false
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    /** Optional background hook invoked after a download completes (used by AiMediaService). */
    var onMediaCompleted: ((mediaKey: String, title: String, uri: Uri?, filePath: String?) -> Unit)? = null

    /** Optional AI hook invoked right before exporting from staging to choose folder & clean filename. */
    var smartOrganizer: (suspend (rawFileName: String, url: String, uploader: String) -> SmartRenamePlan?)? = null
    private val pausingForWifiIds = ConcurrentHashMap.newKeySet<String>()
    private val manualPauseIds = ConcurrentHashMap.newKeySet<String>()
    private val policyMutex = Mutex()

    // Dynamic concurrency limiter (supports live changes from Settings; 0 = unlimited)
    private val slotMutex = Mutex()
    private var runningCount = 0
    @Volatile
    private var maxConcurrentLimit: Int = 6
    private val slotWaiters = ArrayDeque<SlotWaiter>()

    @Volatile
    private var wifiOnlyEnabled: Boolean = false

    val tasks: StateFlow<List<DownloadTask>> = historyRepository.tasks

    init {
        observeSettings()
        registerNetworkMonitor()
        // Auto-resume downloads that were interrupted by app death (marked PAUSED+autoResume
        // by HistoryRepository on load). Staging is per-task, so yt-dlp reuses the .part file.
        scope.launch {
            tasks.value
                .filter { it.status == DownloadStatus.PAUSED && it.autoResume }
                .forEach { retryDownload(it) }
        }
    }

    private fun observeSettings() {
        scope.launch {
            settingsRepository.settingsFlow.collect { s ->
                val newLimit = if (s.maxConcurrentDownloads <= 0) 0 else s.maxConcurrentDownloads.coerceIn(1, 20)
                val limitChanged = newLimit != maxConcurrentLimit
                maxConcurrentLimit = newLimit
                if (limitChanged) {
                    dispatchWaiters()
                }
                wifiOnlyEnabled = s.wifiOnly
                evaluateWifiPolicy()
            }
        }
    }

    private fun registerNetworkMonitor() {
        runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    scope.launch { evaluateWifiPolicy() }
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    scope.launch { evaluateWifiPolicy() }
                }

                override fun onLost(network: Network) {
                    scope.launch { evaluateWifiPolicy() }
                }

                override fun onUnavailable() {
                    scope.launch { evaluateWifiPolicy() }
                }
            })
        }
    }

    /**
     * Strictly returns the active Wi-Fi/Ethernet Network ONLY when it has validated internet
     * and is NOT cellular (or a metered/cellular-backed VPN). Fails CLOSED (returns null) on error
     * so mobile data can never leak when Wi-Fi Only mode is enabled.
     */
    fun findStrictWifiNetwork(): Network? {
        return runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java) ?: return null
            val net = cm.activeNetwork ?: return null
            val caps = cm.getNetworkCapabilities(net) ?: return null

            val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val isValidated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (!hasInternet || !isValidated) return null

            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                return null
            }

            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            ) {
                return net
            }

            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                val unmetered = !cm.isActiveNetworkMetered &&
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
                return if (unmetered) net else null
            }

            null
        }.getOrDefault(null)
    }

    fun isStrictWifiConnected(): Boolean = findStrictWifiNetwork() != null

    private fun isNetworkAllowed(requireWifi: Boolean = wifiOnlyEnabled): Boolean {
        if (!requireWifi) return true
        return isStrictWifiConnected()
    }

    private suspend fun evaluateWifiPolicy() {
        policyMutex.withLock {
            val requireWifi = wifiOnlyEnabled
            val allowed = isNetworkAllowed(requireWifi)
            if (!allowed) {
                pauseAllForWifi()
            } else {
                resumeWaitingWifiTasks()
            }
        }
    }

    private suspend fun pauseAllForWifi() {
        val idsToPause = activeJobs.keys.toList()
        if (idsToPause.isEmpty()) return

        idsToPause.forEach { taskId ->
            pausingForWifiIds.add(taskId)
            // Kill running network process immediately before disk I/O to prevent mobile data leak
            engine.cancel(taskId)
            activeJobs.remove(taskId)?.cancel()
        }
        idsToPause.forEach { taskId ->
            historyRepository.updateTask(taskId) {
                it.copy(
                    status = DownloadStatus.WAITING_WIFI,
                    etaSeconds = -1L,
                    statusLine = WIFI_WAIT_STATUS_LINE,
                    errorMessage = null,
                    fullErrorLog = null
                )
            }
        }
        stopServiceIfIdle()
    }

    private fun resumeWaitingWifiTasks() {
        val waiting = tasks.value.filter {
            it.status == DownloadStatus.WAITING_WIFI && !activeJobs.containsKey(it.id)
        }
        waiting.forEach { task ->
            pausingForWifiIds.remove(task.id)
            launchTaskJob(
                task.copy(
                    status = DownloadStatus.QUEUED,
                    etaSeconds = -1L,
                    statusLine = queuedStatusLine(),
                    errorMessage = null,
                    fullErrorLog = null
                )
            )
        }
    }

    private fun queuedStatusLine(): String {
        val limit = maxConcurrentLimit
        return if (limit <= 0) {
            "في قائمة الانتظار (بلا حد متزامن)..."
        } else {
            "في قائمة الانتظار (حتى $limit تحميلات معاً)..."
        }
    }

    private suspend fun <T> withDynamicSlot(block: suspend () -> T): T {
        val waiter = slotMutex.withLock {
            val limit = maxConcurrentLimit
            if (limit <= 0 || runningCount < limit) {
                runningCount++
                null
            } else {
                SlotWaiter().also { slotWaiters.addLast(it) }
            }
        }

        if (waiter != null) {
            try {
                waiter.signal.await()
            } catch (ce: CancellationException) {
                val grantedBeforeCancel = slotMutex.withLock {
                    slotWaiters.remove(waiter)
                    if (waiter.granted) {
                        runningCount = (runningCount - 1).coerceAtLeast(0)
                        true
                    } else {
                        false
                    }
                }
                if (grantedBeforeCancel) dispatchWaiters()
                throw ce
            }
        }

        return try {
            block()
        } finally {
            slotMutex.withLock {
                runningCount = (runningCount - 1).coerceAtLeast(0)
            }
            dispatchWaiters()
        }
    }

    private suspend fun dispatchWaiters() {
        slotMutex.withLock {
            while (slotWaiters.isNotEmpty() && (maxConcurrentLimit <= 0 || runningCount < maxConcurrentLimit)) {
                val next = slotWaiters.removeFirst()
                if (next.signal.complete(Unit)) {
                    next.granted = true
                    runningCount++
                }
            }
        }
    }

    private fun launchTaskJob(task: DownloadTask) {
        val job = scope.launch {
            historyRepository.upsert(task)
            startServiceIfNeeded()
            runDownload(task)
        }
        activeJobs[task.id] = job
    }

    fun enqueueDownload(
        config: DownloadConfig,
        preview: MediaPreview? = null
    ): DownloadTask {
        val trimTag = if (config.trimStartSec != null && config.trimEndSec != null && config.trimEndSec > config.trimStartSec) {
            " • ✂️"
        } else ""

        val formatLabel = if (config.mediaType == MediaType.AUDIO) {
            val kbps = config.audioBitrateKbps?.let { " ${it}K" } ?: ""
            "صوت • ${config.audioContainer.label}$kbps$trimTag"
        } else {
            val quality = config.customFormatId?.let { "ID:$it" } ?: config.qualityPreset.shortLabel
            "فيديو • $quality • ${config.videoContainer.label}$trimTag"
        }

        val initialTask = DownloadTask(
            url = config.url.trim(),
            title = preview?.title ?: config.url.trim(),
            uploader = preview?.uploader ?: "",
            thumbnailUrl = preview?.thumbnailUrl,
            formatLabel = formatLabel,
            mediaType = config.mediaType,
            status = DownloadStatus.QUEUED,
            statusLine = queuedStatusLine(),
            config = config
        )

        launchTaskJob(initialTask)
        return initialTask
    }

    fun addConvertedAudioRecord(exported: ExportedMedia, formatLabel: String) {
        val task = DownloadTask(
            url = "local://converted",
            title = exported.fileName.substringBeforeLast('.'),
            formatLabel = formatLabel,
            mediaType = MediaType.AUDIO,
            status = DownloadStatus.COMPLETED,
            progress = 1f,
            statusLine = "محفوظ في ${exported.displayPath}",
            outputPath = exported.displayPath,
            outputUri = exported.uriString,
            mimeType = exported.mimeType,
            fileSizeBytes = exported.sizeBytes,
            config = DownloadConfig(url = "local://converted", mediaType = MediaType.AUDIO)
        )
        scope.launch { historyRepository.upsert(task) }
    }

    fun retryDownload(task: DownloadTask) {
        pausingForWifiIds.remove(task.id)
        manualPauseIds.remove(task.id)
        val wasPaused = task.status == DownloadStatus.PAUSED
        val resetTask = task.copy(
            status = DownloadStatus.QUEUED,
            progress = if (wasPaused) task.progress else 0f,
            etaSeconds = -1L,
            statusLine = if (wasPaused) "استئناف التحميل..." else "إعادة المحاولة...",
            errorMessage = null,
            fullErrorLog = null
        )
        launchTaskJob(resetTask)
    }

    fun cancelDownload(taskId: String) {
        pausingForWifiIds.remove(taskId)
        engine.cancel(taskId)
        activeJobs.remove(taskId)?.cancel()
        scope.launch {
            historyRepository.updateTask(taskId) {
                it.copy(
                    status = DownloadStatus.CANCELED,
                    statusLine = "تم إلغاء التحميل"
                )
            }
            stopServiceIfIdle()
        }
    }

    fun cancelAllActive() {
        val activeIds = activeJobs.keys.toList()
        val waitingIds = tasks.value
            .filter { it.status == DownloadStatus.WAITING_WIFI }
            .map { it.id }
        (activeIds + waitingIds).distinct().forEach { cancelDownload(it) }
    }

    /** Manual pause: keeps the partial file in the per-task staging dir so resume continues it. */
    fun pauseDownload(taskId: String) {
        manualPauseIds.add(taskId)
        pausingForWifiIds.remove(taskId)
        engine.cancel(taskId)
        activeJobs.remove(taskId)?.cancel()
        scope.launch {
            historyRepository.updateTask(taskId) {
                it.copy(
                    status = DownloadStatus.PAUSED,
                    autoResume = false,
                    etaSeconds = -1L,
                    statusLine = "متوقف مؤقتاً — اضغط «استئناف» للمتابعة"
                )
            }
            stopServiceIfIdle()
        }
    }

    fun pauseAllActive() {
        val ids = (activeJobs.keys.toList() +
            tasks.value.filter {
                it.status == DownloadStatus.WAITING_WIFI || it.status == DownloadStatus.QUEUED
            }.map { it.id }).distinct()
        ids.forEach { pauseDownload(it) }
    }

    /** Called by DownloadService.onTimeout() on Android 15 so .part files are kept and auto-resumed. */
    fun pauseAllForSystemTimeout() {
        tasks.value
            .filter {
                it.status == DownloadStatus.QUEUED ||
                    it.status == DownloadStatus.FETCHING ||
                    it.status == DownloadStatus.DOWNLOADING ||
                    it.status == DownloadStatus.MERGING
            }
            .forEach { task ->
                engine.cancel(task.id)
                activeJobs.remove(task.id)?.cancel()
                scope.launch {
                    historyRepository.updateTask(task.id) {
                        it.copy(
                            status = DownloadStatus.PAUSED,
                            autoResume = true,
                            etaSeconds = -1L,
                            statusLine = "أوقف النظام الخدمة مؤقتاً (حد 6 ساعات) — اضغط استئناف للمتابعة"
                        )
                    }
                }
            }
    }

    fun resumeAllPaused() {
        tasks.value
            .filter { it.status == DownloadStatus.PAUSED }
            .forEach { retryDownload(it) }
    }

    fun deleteTask(taskId: String, deleteFile: Boolean = false) {
        if (activeJobs.containsKey(taskId)) {
            cancelDownload(taskId)
        }
        val task = tasks.value.firstOrNull { it.id == taskId }
        if (deleteFile && task != null) {
            runCatching {
                if (!task.outputUri.isNullOrBlank()) {
                    context.contentResolver.delete(Uri.parse(task.outputUri), null, null)
                } else if (!task.outputPath.isNullOrBlank()) {
                    File(task.outputPath).delete()
                }
            }
        }
        scope.launch {
            historyRepository.remove(taskId)
        }
    }

    fun clearFinished() {
        scope.launch {
            historyRepository.clearFinished()
        }
    }

    private suspend fun markWaitingForWifi(taskId: String) {
        historyRepository.updateTask(taskId) {
            it.copy(
                status = DownloadStatus.WAITING_WIFI,
                etaSeconds = -1L,
                statusLine = WIFI_WAIT_STATUS_LINE,
                errorMessage = null,
                fullErrorLog = null
            )
        }
    }

    private suspend fun runDownload(initialTask: DownloadTask) {
        val taskId = initialTask.id
        try {
            val settings = settingsRepository.settingsFlow.first()
            wifiOnlyEnabled = settings.wifiOnly
            maxConcurrentLimit = if (settings.maxConcurrentDownloads <= 0) 0 else settings.maxConcurrentDownloads.coerceIn(1, 20)

            if (settings.wifiOnly && !isStrictWifiConnected()) {
                markWaitingForWifi(taskId)
                return
            }

            historyRepository.updateTask(taskId) {
                it.copy(
                    status = DownloadStatus.QUEUED,
                    statusLine = queuedStatusLine()
                )
            }

            withDynamicSlot {
                // Re-check latest settings & Wi-Fi RIGHT after acquiring a slot
                val freshSettings = settingsRepository.settingsFlow.first()
                wifiOnlyEnabled = freshSettings.wifiOnly
                if (freshSettings.wifiOnly && !isStrictWifiConnected()) {
                    markWaitingForWifi(taskId)
                    return@withDynamicSlot
                }

                historyRepository.updateTask(taskId) {
                    it.copy(
                        status = DownloadStatus.DOWNLOADING,
                        statusLine = "جاري بدء التحميل في الخلفية..."
                    )
                }

                val mergedConfig = initialTask.config.copy(
                    concurrentFragments = freshSettings.concurrentFragments,
                    youtubeClient = freshSettings.youtubeClient,
                    downloadEngine = freshSettings.downloadEngine,
                    preventRedownload = freshSettings.preventRedownload,
                    organizeByChannel = freshSettings.organizeByChannel,
                    speedLimitKBps = freshSettings.speedLimitKBps
                )

                val useDedicatedTikTok = TikTokNoWatermarkEngine.isTikTokUrl(mergedConfig.url) &&
                    mergedConfig.trimStartSec == null &&
                    mergedConfig.customArgs.isBlank()

                val onProgressCallback: (Float, Long, String) -> Unit = { progress, eta, line ->
                    val isMerging = line.contains("[Merger]", ignoreCase = true) ||
                        line.contains("[ExtractAudio]", ignoreCase = true) ||
                        line.contains("[EmbedThumbnail]", ignoreCase = true) ||
                        line.contains("[Metadata]", ignoreCase = true) ||
                        line.contains("Downloads/VeloDL", ignoreCase = true)

                    val normalizedProgress = if (progress >= 0f) (progress / 100f).coerceIn(0f, 1f) else -1f
                    val displayLine = when {
                        line.contains("Downloads/VeloDL") -> line
                        isMerging -> "جاري الدمج والمعالجة عبر FFmpeg..."
                        line.startsWith("VELODL_FILEPATH:") -> "جاري نقل الملف النهائي..."
                        line.isNotBlank() -> line.take(90)
                        else -> "جاري التحميل..."
                    }

                    scope.launch {
                        historyRepository.updateTask(taskId) { current ->
                            if (current.status == DownloadStatus.WAITING_WIFI ||
                                current.status == DownloadStatus.CANCELED ||
                                current.status == DownloadStatus.PAUSED
                            ) {
                                current
                            } else {
                                current.copy(
                                    status = if (isMerging) DownloadStatus.MERGING else DownloadStatus.DOWNLOADING,
                                    progress = if (normalizedProgress >= 0f) normalizedProgress else current.progress,
                                    etaSeconds = eta,
                                    statusLine = displayLine
                                )
                            }
                        }
                    }
                }

                // Dedicated TikTok engine bypasses yt-dlp's archive: dedupe via history instead.
                val tiktokAlreadyDownloaded = useDedicatedTikTok && mergedConfig.preventRedownload &&
                    tasks.value.any {
                        it.id != taskId &&
                            it.status == DownloadStatus.COMPLETED &&
                            it.url.trim().trimEnd('/') == mergedConfig.url.trim().trimEnd('/')
                    }

                var result: Result<ExportedMedia> = if (tiktokAlreadyDownloaded) {
                    Result.failure<ExportedMedia>(
                        AlreadyDownloadedException("تم تحميل هذا الفيديو من قبل وهو موجود في Downloads/VeloDL")
                    )
                } else {
                    Result.failure(IllegalStateException("لم يبدأ التحميل"))
                }

                if (!tiktokAlreadyDownloaded) {
                    val maxAttempts = if (useDedicatedTikTok) 1 else 3
                    for (attempt in 1..maxAttempts) {
                        if (attempt > 1) {
                            val backoffSec = attempt * 3L
                            historyRepository.updateTask(taskId) {
                                it.copy(statusLine = "انقطع الاتصال — إعادة المحاولة ($attempt/$maxAttempts) خلال $backoffSec ث...")
                            }
                            delay(backoffSec * 1000L)
                            if (freshSettings.wifiOnly && !isStrictWifiConnected()) {
                                markWaitingForWifi(taskId)
                                return@withDynamicSlot
                            }
                            val statusNow = tasks.value.firstOrNull { it.id == taskId }?.status
                            if (statusNow == DownloadStatus.CANCELED || manualPauseIds.contains(taskId)) {
                                return@withDynamicSlot
                            }
                        }

                        result = if (useDedicatedTikTok) {
                            val ttResult = TikTokNoWatermarkEngine.downloadNoWatermark(
                                context = context,
                                taskId = taskId,
                                config = mergedConfig,
                                wifiOnly = freshSettings.wifiOnly,
                                wifiNetworkProvider = { findStrictWifiNetwork() },
                                onProgress = onProgressCallback
                            )
                            if (ttResult.isSuccess || ttResult.exceptionOrNull() is TikTokNoWatermarkEngine.WifiRequiredException) {
                                ttResult
                            } else if (wifiOnlyEnabled && !isStrictWifiConnected()) {
                                Result.failure(TikTokNoWatermarkEngine.WifiRequiredException())
                            } else {
                                engine.executeDownload(
                                    processId = taskId,
                                    config = mergedConfig,
                                    cookiesContent = freshSettings.cookiesContent,
                                    autoSyncBrowserCookies = freshSettings.autoSyncBrowserCookies,
                                    smartOrganizer = { rawName, url ->
                                        smartOrganizer?.invoke(rawName, url, initialTask.uploader)
                                    },
                                    onProgress = onProgressCallback
                                )
                            }
                        } else {
                            engine.executeDownload(
                                processId = taskId,
                                config = mergedConfig,
                                cookiesContent = freshSettings.cookiesContent,
                                autoSyncBrowserCookies = freshSettings.autoSyncBrowserCookies,
                                smartOrganizer = { rawName, url ->
                                    smartOrganizer?.invoke(rawName, url, initialTask.uploader)
                                },
                                onProgress = onProgressCallback
                            )
                        }

                        if (result.isSuccess) break
                        val err = result.exceptionOrNull()
                        if (err is CancellationException ||
                            err is AlreadyDownloadedException ||
                            err is TikTokNoWatermarkEngine.WifiRequiredException ||
                            manualPauseIds.contains(taskId) ||
                            pausingForWifiIds.contains(taskId) ||
                            tasks.value.firstOrNull { it.id == taskId }?.status == DownloadStatus.CANCELED
                        ) {
                            break
                        }
                        val errText = err?.message.orEmpty()
                        val isTransient = errText.isBlank() ||
                            errText.contains("timed out", true) ||
                            errText.contains("Connection reset", true) ||
                            errText.contains("Connection aborted", true) ||
                            errText.contains("Temporary failure", true) ||
                            errText.contains("HTTP Error 403", true) ||
                            errText.contains("HTTP Error 5", true) ||
                            errText.contains("EOF", true) ||
                            errText.contains("Broken pipe", true) ||
                            errText.contains("بدون رسالة خطأ", true)
                        if (!isTransient) break
                    }
                }

                result.fold(
                    onSuccess = { exported ->
                        val finalTitle = if (initialTask.title == initialTask.url) {
                            exported.fileName.substringBeforeLast('.')
                        } else {
                            initialTask.title
                        }

                        historyRepository.updateTask(taskId) {
                            it.copy(
                                title = finalTitle,
                                status = DownloadStatus.COMPLETED,
                                progress = 1f,
                                etaSeconds = 0L,
                                statusLine = "محفوظ في ${exported.displayPath}",
                                outputPath = exported.displayPath,
                                outputUri = exported.uriString,
                                mimeType = exported.mimeType,
                                fileSizeBytes = exported.sizeBytes
                            )
                        }
                        val mediaKey = exported.uriString?.takeIf { it.isNotBlank() } ?: exported.displayPath
                        onMediaCompleted?.invoke(
                            mediaKey,
                            finalTitle,
                            exported.uriString?.let { runCatching { Uri.parse(it) }.getOrNull() },
                            exported.displayPath
                        )
                    },
                    onFailure = { error ->
                        val wasPausedForWifi = pausingForWifiIds.remove(taskId) ||
                            error is TikTokNoWatermarkEngine.WifiRequiredException ||
                            tasks.value.firstOrNull { it.id == taskId }?.status == DownloadStatus.WAITING_WIFI
                        val currentStatus = tasks.value.firstOrNull { it.id == taskId }?.status
                        if (manualPauseIds.remove(taskId)) {
                            historyRepository.updateTask(taskId) {
                                it.copy(
                                    status = DownloadStatus.PAUSED,
                                    autoResume = false,
                                    etaSeconds = -1L,
                                    statusLine = "متوقف مؤقتاً — اضغط «استئناف» للمتابعة"
                                )
                            }
                        } else if (error is AlreadyDownloadedException && currentStatus != DownloadStatus.CANCELED) {
                            // Archive hit: not a failure — complete the task pointing at the existing file.
                            val targetUrl = initialTask.url.trim().trimEnd('/')
                            val existing = tasks.value
                                .filter {
                                    it.id != taskId &&
                                        it.status == DownloadStatus.COMPLETED &&
                                        it.url.trim().trimEnd('/') == targetUrl
                                }
                                .maxByOrNull { it.createdAt }
                            historyRepository.updateTask(taskId) {
                                it.copy(
                                    status = DownloadStatus.COMPLETED,
                                    progress = 1f,
                                    etaSeconds = 0L,
                                    statusLine = "تم تحميله سابقاً — موجود في ${existing?.outputPath ?: "Downloads/VeloDL"}",
                                    outputPath = existing?.outputPath ?: "Downloads/VeloDL",
                                    outputUri = existing?.outputUri,
                                    mimeType = existing?.mimeType ?: it.mimeType,
                                    fileSizeBytes = existing?.fileSizeBytes ?: it.fileSizeBytes,
                                    errorMessage = null,
                                    fullErrorLog = null
                                )
                            }
                        } else if (wasPausedForWifi) {
                            markWaitingForWifi(taskId)
                        } else if (currentStatus != DownloadStatus.CANCELED) {
                            val rawError = error.message?.takeIf { it.isNotBlank() }
                                ?: error.stackTraceToString().take(2000).ifBlank { "حدث خطأ غير متوقع (${error::class.java.simpleName})" }
                            historyRepository.updateTask(taskId) {
                                it.copy(
                                    status = DownloadStatus.FAILED,
                                    statusLine = "فشل التحميل",
                                    errorMessage = engine.extractReadableError(rawError),
                                    fullErrorLog = rawError
                                )
                            }
                        }
                    }
                )
            }
        } catch (_: CancellationException) {
            val wasPausedForWifi = pausingForWifiIds.remove(taskId) ||
                tasks.value.firstOrNull { it.id == taskId }?.status == DownloadStatus.WAITING_WIFI
            if (manualPauseIds.remove(taskId)) {
                historyRepository.updateTask(taskId) {
                    it.copy(
                        status = DownloadStatus.PAUSED,
                        autoResume = false,
                        etaSeconds = -1L,
                        statusLine = "متوقف مؤقتاً — اضغط «استئناف» للمتابعة"
                    )
                }
            } else if (wasPausedForWifi) {
                markWaitingForWifi(taskId)
            } else {
                historyRepository.updateTask(taskId) {
                    it.copy(
                        status = DownloadStatus.CANCELED,
                        statusLine = "تم إلغاء التحميل"
                    )
                }
            }
        } finally {
            activeJobs.remove(taskId)
            stopServiceIfIdle()
        }
    }

    private fun startServiceIfNeeded() {
        runCatching {
            val intent = Intent(context, DownloadService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }
    }

    private fun stopServiceIfIdle() {
        if (activeJobs.isEmpty()) {
            runCatching {
                context.stopService(Intent(context, DownloadService::class.java))
            }
        }
    }

    companion object {
        const val WIFI_WAIT_STATUS_LINE = "متوقف مؤقتاً — بانتظار شبكة Wi-Fi"
    }
}
