package com.velodl.app.engine

import android.content.Context
import android.os.Environment
import android.util.Log
import com.velodl.app.data.DownloadConfig
import com.velodl.app.data.ExtractedFormat
import com.velodl.app.data.MediaPreview
import com.velodl.app.data.MediaType
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class YtDlpEngine(private val context: Context) {

    @Volatile
    var isInitialized: Boolean = false
        private set

    @Volatile
    var initError: String? = null
        private set

    fun init() {
        if (isInitialized) return
        try {
            YoutubeDL.getInstance().init(context)
            FFmpeg.getInstance().init(context)
            runCatching { Aria2c.getInstance().init(context) }
            isInitialized = true
            initError = null
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize yt-dlp engine", e)
            initError = e.message ?: "فشل تهيئة محرك yt-dlp"
        }
    }

    fun getOutputDirectory(): File {
        val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        val veloDir = File(downloadsDir, "VeloDL")
        if (!veloDir.exists()) {
            veloDir.mkdirs()
        }
        return veloDir
    }

    fun getVersion(): String {
        return runCatching {
            YoutubeDL.getInstance().version(context) ?: "غير معروف"
        }.getOrDefault("غير معروف")
    }

    suspend fun updateEngine(nightly: Boolean): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val channel = if (nightly) {
                YoutubeDL.UpdateChannel._NIGHTLY
            } else {
                YoutubeDL.UpdateChannel._STABLE
            }
            val status = YoutubeDL.getInstance().updateYoutubeDL(context, channel)
            val newVersion = getVersion()
            when (status) {
                YoutubeDL.UpdateStatus.DONE -> "تم التحديث بنجاح إلى الإصدار $newVersion"
                YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "المحرك محدّث بالفعل ($newVersion)"
                else -> "اكتمل الفحص ($newVersion)"
            }
        }
    }

    suspend fun fetchPreview(url: String, cookiesContent: String): Result<MediaPreview> =
        withContext(Dispatchers.IO) {
            runCatching {
                ensureInitialized()
                val request = YoutubeDLRequest(url.trim()).apply {
                    addOption("--no-playlist")
                    addOption("--no-warnings")
                    applyCookies(this, cookiesContent)
                }
                val info = YoutubeDL.getInstance().getInfo(request)
                val formats = info.formats
                    ?.mapNotNull { fmt ->
                        val id = fmt.formatId ?: return@mapNotNull null
                        val ext = fmt.ext ?: "unknown"
                        val vcodec = fmt.vcodec ?: "none"
                        val acodec = fmt.acodec ?: "none"
                        val isAudioOnly = vcodec == "none" && acodec != "none"
                        val height = fmt.height
                        val width = fmt.width
                        val resolution = when {
                            isAudioOnly -> "صوت ${fmt.abr}kbps"
                            height > 0 -> "${height}p"
                            width > 0 -> "${width}w"
                            else -> fmt.formatNote ?: "غير محدد"
                        }
                        val size = if (fmt.fileSize > 0L) fmt.fileSize else fmt.fileSizeApproximate
                        ExtractedFormat(
                            formatId = id,
                            ext = ext,
                            resolution = resolution,
                            note = fmt.formatNote ?: "",
                            fileSizeBytes = size.coerceAtLeast(0L),
                            isAudioOnly = isAudioOnly,
                            vcodec = vcodec,
                            acodec = acodec,
                            fps = fmt.fps.takeIf { it > 0 }
                        )
                    }
                    ?.filter { it.vcodec != "none" || it.acodec != "none" }
                    ?.sortedWith(
                        compareBy<ExtractedFormat> { it.isAudioOnly }
                            .thenByDescending { it.resolution.substringBefore("p").toIntOrNull() ?: 0 }
                            .thenByDescending { it.fileSizeBytes }
                    )
                    ?: emptyList()

                MediaPreview(
                    url = url.trim(),
                    title = info.title?.takeIf { it.isNotBlank() } ?: "فيديو بدون عنوان",
                    uploader = info.uploader ?: "",
                    durationSeconds = info.duration.toLong().coerceAtLeast(0L),
                    thumbnailUrl = info.thumbnail,
                    isPlaylist = url.contains("list=", ignoreCase = true) ||
                        url.contains("/playlist", ignoreCase = true),
                    formats = formats
                )
            }
        }

    suspend fun executeDownload(
        processId: String,
        config: DownloadConfig,
        cookiesContent: String,
        onProgress: (progress: Float, etaSeconds: Long, line: String) -> Unit
    ): Result<String?> = withContext(Dispatchers.IO) {
        runCatching {
            ensureInitialized()
            val outDir = getOutputDirectory()
            val request = buildDownloadRequest(config, outDir, cookiesContent)
            var finalFilePath: String? = null

            val response = YoutubeDL.getInstance().execute(request, processId) { progress, etaInSeconds, line ->
                val cleanLine = line.trim()
                if (cleanLine.startsWith(PATH_MARKER)) {
                    finalFilePath = cleanLine.removePrefix(PATH_MARKER).trim()
                }
                onProgress(progress, etaInSeconds, cleanLine)
            }

            if (finalFilePath == null) {
                response.out
                    .lineSequence()
                    .map { it.trim() }
                    .lastOrNull { it.startsWith(PATH_MARKER) }
                    ?.let { finalFilePath = it.removePrefix(PATH_MARKER).trim() }
            }

            finalFilePath
        }
    }

    fun cancel(processId: String) {
        runCatching {
            YoutubeDL.getInstance().destroyProcessById(processId)
        }
    }

    private fun buildDownloadRequest(
        config: DownloadConfig,
        outDir: File,
        cookiesContent: String
    ): YoutubeDLRequest {
        val request = YoutubeDLRequest(config.url.trim())

        val template = if (config.downloadPlaylist) {
            "${outDir.absolutePath}/%(playlist_title,title)s/%(playlist_index)02d - %(title).120B.%(ext)s"
        } else {
            "${outDir.absolutePath}/%(title).150B [%(id)s].%(ext)s"
        }

        request.addOption("-o", template)
        request.addOption("--no-mtime")
        request.addOption("--print", "after_move:${PATH_MARKER}%(filepath)s")

        if (config.downloadPlaylist) {
            request.addOption("--yes-playlist")
        } else {
            request.addOption("--no-playlist")
        }

        if (config.mediaType == MediaType.AUDIO) {
            request.addOption("-x")
            request.addOption("--audio-format", config.audioContainer.ext)
            request.addOption("--audio-quality", "0")
            if (!config.customFormatId.isNullOrBlank()) {
                request.addOption("-f", config.customFormatId)
            } else {
                request.addOption("-f", "bestaudio/best")
            }
        } else {
            val formatSelector = when {
                !config.customFormatId.isNullOrBlank() -> "${config.customFormatId}+bestaudio/best"
                config.qualityPreset.maxHeight != null -> {
                    val h = config.qualityPreset.maxHeight
                    "bestvideo[height<=$h]+bestaudio/best[height<=$h]/best"
                }
                else -> "bestvideo+bestaudio/best"
            }
            request.addOption("-f", formatSelector)
            request.addOption("--merge-output-format", config.videoContainer.ext)
        }

        if (config.embedMetadata) {
            request.addOption("--embed-metadata")
        }
        if (config.embedThumbnail) {
            request.addOption("--embed-thumbnail")
        }
        if (config.downloadSubtitles) {
            request.addOption("--write-subs")
            request.addOption("--write-auto-subs")
            request.addOption("--sub-langs", "ar.*,en.*")
            if (config.mediaType == MediaType.VIDEO) {
                request.addOption("--embed-subs")
            }
        }
        if (config.useSponsorBlock) {
            request.addOption("--sponsorblock-remove", "sponsor,selfpromo,interaction")
        }
        if (config.useAria2c) {
            request.addOption("--downloader", "libaria2c.so")
            request.addOption("--external-downloader-args", "aria2c:'--summary-interval=1'")
        }

        applyCookies(request, cookiesContent)

        if (config.customArgs.isNotBlank()) {
            parseCustomArgs(config.customArgs).forEach { token ->
                request.addOption(token)
            }
        }

        return request
    }

    private fun applyCookies(request: YoutubeDLRequest, cookiesContent: String) {
        if (cookiesContent.isNotBlank()) {
            val cookiesFile = File(context.cacheDir, "cookies.txt")
            cookiesFile.writeText(cookiesContent)
            request.addOption("--cookies", cookiesFile.absolutePath)
        }
    }

    private fun parseCustomArgs(raw: String): List<String> {
        val result = mutableListOf<String>()
        val current = StringBuilder()
        var inQuotes = false
        var quoteChar = '"'

        for (ch in raw) {
            when {
                inQuotes -> {
                    if (ch == quoteChar) {
                        inQuotes = false
                    } else {
                        current.append(ch)
                    }
                }
                ch == '"' || ch == '\'' -> {
                    inQuotes = true
                    quoteChar = ch
                }
                ch.isWhitespace() -> {
                    if (current.isNotEmpty()) {
                        result.add(current.toString())
                        current.clear()
                    }
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotEmpty()) {
            result.add(current.toString())
        }
        return result
    }

    private fun ensureInitialized() {
        if (!isInitialized) {
            init()
        }
        if (!isInitialized) {
            throw IllegalStateException(initError ?: "محرك yt-dlp غير مهيأ")
        }
    }

    companion object {
        private const val TAG = "YtDlpEngine"
        private const val PATH_MARKER = "VELODL_FILEPATH:"
    }
}
