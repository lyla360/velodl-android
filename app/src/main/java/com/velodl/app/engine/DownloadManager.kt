package com.velodl.app.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.ContextCompat
import com.velodl.app.data.DownloadConfig
import com.velodl.app.data.DownloadStatus
import com.velodl.app.data.DownloadTask
import com.velodl.app.data.HistoryRepository
import com.velodl.app.data.MediaPreview
import com.velodl.app.data.MediaType
import com.velodl.app.data.SettingsRepository
import com.velodl.app.service.DownloadService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class DownloadManager(
    private val context: Context,
    private val engine: YtDlpEngine,
    private val historyRepository: HistoryRepository,
    private val settingsRepository: SettingsRepository
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeJobs = ConcurrentHashMap<String, Job>()

    val tasks: StateFlow<List<DownloadTask>> = historyRepository.tasks

    fun enqueueDownload(
        config: DownloadConfig,
        preview: MediaPreview? = null
    ): DownloadTask {
        val formatLabel = if (config.mediaType == MediaType.AUDIO) {
            val kbps = config.audioBitrateKbps?.let { " ${it}K" } ?: ""
            "صوت • ${config.audioContainer.label}$kbps"
        } else {
            val quality = config.customFormatId?.let { "ID:$it" } ?: config.qualityPreset.shortLabel
            "فيديو • $quality • ${config.videoContainer.label}"
        }

        val task = DownloadTask(
            url = config.url.trim(),
            title = preview?.title ?: config.url.trim(),
            uploader = preview?.uploader ?: "",
            thumbnailUrl = preview?.thumbnailUrl,
            formatLabel = formatLabel,
            mediaType = config.mediaType,
            status = DownloadStatus.QUEUED,
            statusLine = "في قائمة الانتظار...",
            config = config
        )

        val job = scope.launch {
            historyRepository.upsert(task)
            startServiceIfNeeded()
            runDownload(task)
        }
        activeJobs[task.id] = job
        return task
    }

    fun retryDownload(task: DownloadTask) {
        val resetTask = task.copy(
            status = DownloadStatus.QUEUED,
            progress = 0f,
            etaSeconds = -1L,
            statusLine = "إعادة المحاولة...",
            errorMessage = null,
            fullErrorLog = null
        )
        val job = scope.launch {
            historyRepository.upsert(resetTask)
            startServiceIfNeeded()
            runDownload(resetTask)
        }
        activeJobs[task.id] = job
    }

    fun cancelDownload(taskId: String) {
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

    fun deleteTask(taskId: String, deleteFile: Boolean = false) {
        val task = tasks.value.firstOrNull { it.id == taskId }
        if (activeJobs.containsKey(taskId)) {
            cancelDownload(taskId)
        }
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

    private suspend fun runDownload(initialTask: DownloadTask) {
        val taskId = initialTask.id
        try {
            val settings = settingsRepository.settingsFlow.first()
            historyRepository.updateTask(taskId) {
                it.copy(
                    status = DownloadStatus.DOWNLOADING,
                    statusLine = "جاري بدء التحميل..."
                )
            }

            val mergedConfig = initialTask.config.copy(
                concurrentFragments = settings.concurrentFragments,
                youtubeClient = settings.youtubeClient
            )

            val result = engine.executeDownload(
                processId = taskId,
                config = mergedConfig,
                cookiesContent = settings.cookiesContent
            ) { progress, eta, line ->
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
                        current.copy(
                            status = if (isMerging) DownloadStatus.MERGING else DownloadStatus.DOWNLOADING,
                            progress = if (normalizedProgress >= 0f) normalizedProgress else current.progress,
                            etaSeconds = eta,
                            statusLine = displayLine
                        )
                    }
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
                },
                onFailure = { error ->
                    val currentStatus = tasks.value.firstOrNull { it.id == taskId }?.status
                    if (currentStatus != DownloadStatus.CANCELED) {
                        val rawError = error.message ?: "حدث خطأ غير متوقع"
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
        } catch (_: CancellationException) {
            historyRepository.updateTask(taskId) {
                it.copy(
                    status = DownloadStatus.CANCELED,
                    statusLine = "تم إلغاء التحميل"
                )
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
}
