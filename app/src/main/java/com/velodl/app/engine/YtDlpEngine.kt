package com.velodl.app.engine

import android.content.Context
import android.os.Environment
import android.util.Log
import com.velodl.app.ai.AiSearchResult
import com.velodl.app.ai.SmartRenamePlan
import com.velodl.app.data.DownloadConfig
import com.velodl.app.data.DownloadEngine
import com.velodl.app.data.ExtractedFormat
import com.velodl.app.data.MediaPreview
import com.velodl.app.data.MediaType
import com.velodl.app.data.PlaylistEntry
import com.velodl.app.data.VideoContainer
import com.velodl.app.data.YouTubeClientMode
import com.yausername.aria2c.Aria2c
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

data class PlaylistFetchResult(
    val title: String,
    val entries: List<PlaylistEntry>
)

/** Thrown when yt-dlp skips a video because it is already in the download archive. */
class AlreadyDownloadedException(message: String) : Exception(message)

class YtDlpEngine(private val context: Context) {

    @Volatile
    var isInitialized: Boolean = false
        private set

    @Volatile
    var isAria2cAvailable: Boolean = false
        private set

    @Volatile
    var initError: String? = null
        private set

    @Synchronized
    fun init() {
        if (isInitialized) return
        try {
            YoutubeDL.getInstance().init(context)
            FFmpeg.getInstance().init(context)
            isAria2cAvailable = runCatching {
                Aria2c.getInstance().init(context)
                true
            }.onFailure {
                Log.w(TAG, "aria2c init failed; falling back to yt-dlp", it)
            }.getOrDefault(false)
            isInitialized = true
            initError = null
        } catch (e: Throwable) {
            Log.e(TAG, "Failed to initialize yt-dlp engine", e)
            initError = e.message ?: "فشل تهيئة محرك yt-dlp"
        }
    }

    fun getDisplaySaveFolder(): String = "Downloads/VeloDL"

    fun getVersion(): String {
        return runCatching {
            YoutubeDL.getInstance().version(context) ?: "غير معروف"
        }.getOrDefault("غير معروف")
    }

    fun isVersionOutdated(version: String): Boolean {
        val year = version.substringBefore('.').toIntOrNull() ?: return true
        return year < 2026
    }

    suspend fun updateEngine(nightly: Boolean): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            ensureInitialized()
            val channel = if (nightly) {
                YoutubeDL.UpdateChannel._NIGHTLY
            } else {
                YoutubeDL.UpdateChannel._STABLE
            }
            val status = YoutubeDL.getInstance().updateYoutubeDL(context, channel)
            val newVersion = getVersion()
            when (status) {
                YoutubeDL.UpdateStatus.DONE -> "تم تحديث yt-dlp إلى الإصدار $newVersion"
                YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE -> "yt-dlp على أحدث إصدار ($newVersion)"
                else -> "تم التحقق من الإصدار ($newVersion)"
            }
        }
    }

    suspend fun fetchPreview(
        url: String,
        cookiesContent: String,
        autoSyncBrowserCookies: Boolean = true,
        youtubeClient: YouTubeClientMode = YouTubeClientMode.AUTO,
        processId: String? = null
    ): Result<MediaPreview> = withContext(Dispatchers.IO) {
        var tempCookiesFile: File? = null
        try {
            ensureInitialized()
            val mergedCookies = BrowserCookieBridge.buildMergedCookies(url, cookiesContent, autoSyncBrowserCookies)
            val request = YoutubeDLRequest(url.trim()).apply {
                addOption("--dump-json")
                addOption("--no-playlist")
                addOption("--no-warnings")
                addOption("--no-check-certificates")
                addOption("--socket-timeout", "10")
                applyYouTubeClient(this, youtubeClient)
                tempCookiesFile = applyCookies(this, mergedCookies, context.cacheDir, "cookies_preview_${UUID.randomUUID()}.txt")
            }
            val response = YoutubeDL.getInstance().execute(request, processId)
            val jsonLine = response.out.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.startsWith("{") }
                ?: throw IllegalStateException("تعذر قراءة بيانات الفيديو")
            val root = JSONObject(jsonLine)

            val formats = mutableListOf<ExtractedFormat>()
            val fmtArray = root.optJSONArray("formats")
            if (fmtArray != null) {
                for (i in 0 until fmtArray.length()) {
                    val fmt = fmtArray.optJSONObject(i) ?: continue
                    val id = fmt.optString("format_id", "")
                    if (id.isBlank()) continue
                    val ext = fmt.optString("ext", "unknown")
                    val vcodec = fmt.optString("vcodec", "none")
                    val acodec = fmt.optString("acodec", "none")
                    if (vcodec == "none" && acodec == "none") continue
                    val isAudioOnly = vcodec == "none" && acodec != "none"
                    val height = fmt.optInt("height", 0)
                    val width = fmt.optInt("width", 0)
                    val abr = fmt.optDouble("abr", 0.0).toInt()
                    val fps = fmt.optDouble("fps", 0.0).toInt().takeIf { it > 0 }
                    val note = fmt.optString("format_note", "")
                    val resolution = when {
                        isAudioOnly -> if (abr > 0) "صوت ${abr}kbps" else "صوت"
                        height > 0 -> "${height}p"
                        width > 0 -> "${width}w"
                        else -> note.ifBlank { "غير محدد" }
                    }
                    val fs = fmt.optLong("filesize", 0L)
                    val fsApprox = fmt.optLong("filesize_approx", 0L)
                    val size = (if (fs > 0L) fs else fsApprox).coerceAtLeast(0L)
                    formats.add(
                        ExtractedFormat(
                            formatId = id,
                            ext = ext,
                            resolution = resolution,
                            height = height.coerceAtLeast(0),
                            note = note,
                            fileSizeBytes = size,
                            isAudioOnly = isAudioOnly,
                            vcodec = vcodec,
                            acodec = acodec,
                            fps = fps
                        )
                    )
                }
            }

            formats.sortWith(
                compareBy<ExtractedFormat> { it.isAudioOnly }
                    .thenByDescending { it.height }
                    .thenByDescending { it.fileSizeBytes }
            )

            Result.success(
                MediaPreview(
                    url = url.trim(),
                    title = root.optString("title", "").ifBlank { "فيديو بدون عنوان" },
                    uploader = root.optString("uploader", "").ifBlank { root.optString("channel", "") },
                    durationSeconds = root.optDouble("duration", 0.0).toLong().coerceAtLeast(0L),
                    thumbnailUrl = root.optString("thumbnail", "").ifBlank { null },
                    isPlaylist = url.contains("list=", ignoreCase = true) ||
                        url.contains("/playlist", ignoreCase = true),
                    formats = formats
                )
            )
        } catch (e: Throwable) {
            Result.failure(e)
        } finally {
            runCatching { tempCookiesFile?.delete() }
        }
    }

    suspend fun fetchPlaylistEntries(
        url: String,
        cookiesContent: String,
        autoSyncBrowserCookies: Boolean = true,
        youtubeClient: YouTubeClientMode = YouTubeClientMode.AUTO
    ): Result<PlaylistFetchResult> = withContext(Dispatchers.IO) {
        var tempCookiesFile: File? = null
        try {
            ensureInitialized()
            val mergedCookies = BrowserCookieBridge.buildMergedCookies(url, cookiesContent, autoSyncBrowserCookies)
            val request = YoutubeDLRequest(url.trim()).apply {
                addOption("--flat-playlist")
                addOption("--dump-single-json")
                addOption("--playlist-end", "100")
                addOption("--no-warnings")
                addOption("--no-check-certificates")
                addOption("--socket-timeout", "15")
                applyYouTubeClient(this, youtubeClient)
                tempCookiesFile = applyCookies(this, mergedCookies, context.cacheDir, "cookies_playlist_${UUID.randomUUID()}.txt")
            }
            val response = YoutubeDL.getInstance().execute(request)
            val jsonLine = response.out.lineSequence()
                .map { it.trim() }
                .lastOrNull { it.startsWith("{") && it.endsWith("}") }
                ?: response.out.trim()
            val root = JSONObject(jsonLine)
            val playlistTitle = root.optString("title", "").ifBlank { "قائمة تشغيل" }
            val entriesArray = root.optJSONArray("entries")
            val result = mutableListOf<PlaylistEntry>()
            if (entriesArray != null) {
                for (i in 0 until entriesArray.length()) {
                    val obj = entriesArray.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "item_$i")
                    val title = obj.optString("title", "فيديو #${i + 1}").ifBlank { "فيديو #${i + 1}" }
                    if (title.equals("[Deleted video]", ignoreCase = true) ||
                        title.equals("[Private video]", ignoreCase = true)
                    ) {
                        continue
                    }
                    val rawUrl = obj.optString("url", "")
                    val entryUrl = when {
                        rawUrl.startsWith("http", ignoreCase = true) -> rawUrl
                        id.isNotBlank() && id != "item_$i" -> "https://www.youtube.com/watch?v=$id"
                        else -> continue
                    }
                    val duration = obj.optDouble("duration", 0.0).toLong().coerceAtLeast(0L)
                    result.add(
                        PlaylistEntry(
                            id = id,
                            title = title,
                            url = entryUrl,
                            durationSeconds = duration,
                            selected = true
                        )
                    )
                }
            }
            if (result.isEmpty()) {
                throw IllegalStateException("لم يتم العثور على عناصر داخل قائمة التشغيل")
            }
            Result.success(PlaylistFetchResult(title = playlistTitle, entries = result))
        } catch (e: Throwable) {
            Result.failure(e)
        } finally {
            runCatching { tempCookiesFile?.delete() }
        }
    }

    suspend fun searchYouTube(
        query: String,
        limit: Int = 5,
        youtubeClient: YouTubeClientMode = YouTubeClientMode.AUTO,
        cookiesContent: String = "",
        autoSyncBrowserCookies: Boolean = true
    ): Result<List<AiSearchResult>> = withContext(Dispatchers.IO) {
        val safeQuery = query.trim()
        if (safeQuery.isBlank()) return@withContext Result.success(emptyList())
        var tempCookiesFile: File? = null
        try {
            ensureInitialized()
            val target = "ytsearch${limit.coerceIn(1, 10)}:$safeQuery"
            val mergedCookies = BrowserCookieBridge.buildMergedCookies(
                "https://www.youtube.com",
                cookiesContent,
                autoSyncBrowserCookies
            )
            val request = YoutubeDLRequest(target).apply {
                addOption("--flat-playlist")
                addOption("--dump-single-json")
                addOption("--no-warnings")
                addOption("--no-check-certificates")
                addOption("--socket-timeout", "15")
                applyYouTubeClient(this, youtubeClient)
                tempCookiesFile = applyCookies(this, mergedCookies, context.cacheDir, "cookies_search_${UUID.randomUUID()}.txt")
            }
            val response = YoutubeDL.getInstance().execute(request)
            val jsonLine = response.out.lineSequence()
                .map { it.trim() }
                .lastOrNull { it.startsWith("{") && it.endsWith("}") }
                ?: response.out.trim()
            val root = JSONObject(jsonLine)
            val arr = root.optJSONArray("entries") ?: return@withContext Result.success(emptyList())
            val results = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").trim()
                    val title = obj.optString("title", "").trim()
                    if (title.isBlank() || title.equals("[Deleted video]", true)) continue
                    val rawUrl = obj.optString("url", "")
                    val url = when {
                        rawUrl.startsWith("http", true) -> rawUrl
                        id.isNotBlank() -> "https://www.youtube.com/watch?v=$id"
                        else -> continue
                    }
                    val channel = obj.optString("channel", obj.optString("uploader", "")).trim()
                    val dur = obj.optDouble("duration", 0.0).toLong().coerceAtLeast(0L)
                    val thumb = obj.optString("thumbnail", "").ifBlank {
                        if (id.isNotBlank()) "https://i.ytimg.com/vi/$id/hqdefault.jpg" else ""
                    }.ifBlank { null }
                    add(AiSearchResult(title, url, channel, dur, thumb))
                }
            }
            Result.success(results)
        } catch (e: Throwable) {
            Result.failure(e)
        } finally {
            runCatching { tempCookiesFile?.delete() }
        }
    }

    suspend fun executeDownload(
        processId: String,
        config: DownloadConfig,
        cookiesContent: String,
        autoSyncBrowserCookies: Boolean = true,
        smartOrganizer: (suspend (rawFileName: String, url: String) -> SmartRenamePlan?)? = null,
        onProgress: (progress: Float, etaSeconds: Long, line: String) -> Unit
    ): Result<ExportedMedia> = withContext(Dispatchers.IO) {
        val stagingDir = MediaExporter.createStagingDir(context, processId)
        val recentLogs = ArrayDeque<String>(24)
        var shouldCleanupStaging = false
        try {
            ensureInitialized()
            val mergedCookies = BrowserCookieBridge.buildMergedCookies(
                config.url,
                cookiesContent,
                autoSyncBrowserCookies
            )
            val request = buildDownloadRequest(config, stagingDir, mergedCookies)
            var reportedPath: String? = null

            val response = YoutubeDL.getInstance().execute(request, processId) { progress, etaInSeconds, line ->
                val cleanLine = line.trim()
                if (cleanLine.startsWith(PATH_MARKER)) {
                    reportedPath = cleanLine.removePrefix(PATH_MARKER).trim()
                }
                if (cleanLine.isNotBlank()) {
                    recordLogLine(recentLogs, cleanLine)
                }
                onProgress(progress, etaInSeconds, cleanLine)
            }

            if (reportedPath == null) {
                response.out
                    .lineSequence()
                    .map { it.trim() }
                    .lastOrNull { it.startsWith(PATH_MARKER) }
                    ?.let { reportedPath = it.removePrefix(PATH_MARKER).trim() }
            }

            val rawExportCandidateName = reportedPath?.let { File(it).name }
                ?: stagingDir.walkTopDown()
                    .filter { it.isFile && it.length() > 0L }
                    .maxByOrNull { it.length() }
                    ?.name
                ?: ""
            var aiPlan: SmartRenamePlan? = null
            if (smartOrganizer != null && rawExportCandidateName.isNotBlank() && !isArchiveSkipOutput(response.out)) {
                onProgress(99f, 0L, "✨ جاري اختيار المجلد وتسمية الملف بالذكاء الاصطناعي...")
                aiPlan = runCatching { smartOrganizer(rawExportCandidateName, config.url) }.getOrNull()
            }

            onProgress(100f, 0L, "جاري حفظ الملف في Downloads/VeloDL...")
            val exported = MediaExporter.exportFromStaging(
                context = context,
                stagingDir = stagingDir,
                reportedPath = reportedPath,
                preferredSubFolder = aiPlan?.folderName?.takeIf { it.isNotBlank() },
                preferredBaseName = aiPlan?.baseFileName?.takeIf { it.isNotBlank() }
            )
                ?: throw (if (isArchiveSkipOutput(response.out)) {
                    AlreadyDownloadedException("تم تحميل هذا الفيديو من قبل وهو موجود في Downloads/VeloDL")
                } else {
                    IllegalStateException("اكتمل التنفيذ ولكن لم يتم العثور على ملف وسائط ناتج.")
                })

            shouldCleanupStaging = true
            Result.success(exported)
        } catch (e: Throwable) {
            if (e is AlreadyDownloadedException) {
                shouldCleanupStaging = true
            }
            // Smart YouTube subtitle 429 fallback: never fail the entire video just because YouTube rate-limited subtitles!
            val msg = e.message.orEmpty()
            val isSubtitleError = e !is CancellationException && config.downloadSubtitles && (
                msg.contains("Unable to download video subtitles", ignoreCase = true) ||
                    (msg.contains("subtitles", ignoreCase = true) && msg.contains("429", ignoreCase = true)) ||
                    msg.contains("Could not download subtitle", ignoreCase = true)
                )
            if (isSubtitleError) {
                ensureActive() // user cancelled / Wi-Fi paused while yt-dlp was blocked: don't retry
                runCatching { stagingDir.listFiles()?.forEach { f -> if (f.extension.lowercase() in setOf("srt", "vtt", "ass", "ttml")) f.delete() } }
                onProgress(5f, -1L, "حظر YouTube مؤقت للترجمة (429) — جاري المحاولة بالترجمات اليدوية فقط...")
                val manualOnlyResult = tryExecuteOnce(
                    processId = processId,
                    config = config,
                    cookiesContent = cookiesContent,
                    autoSyncBrowserCookies = autoSyncBrowserCookies,
                    stagingDir = stagingDir,
                    includeAutoSubs = false,
                    includeSubtitles = true,
                    smartOrganizer = smartOrganizer,
                    onProgress = onProgress
                )
                if (manualOnlyResult.isSuccess) {
                    shouldCleanupStaging = true
                    return@withContext manualOnlyResult
                }

                ensureActive()
                onProgress(5f, -1L, "YouTube يقيّد الترجمات الآن (429) — جاري تحميل الفيديو بدون ترجمة...")
                val videoOnlyResult = tryExecuteOnce(
                    processId = processId,
                    config = config,
                    cookiesContent = cookiesContent,
                    autoSyncBrowserCookies = autoSyncBrowserCookies,
                    stagingDir = stagingDir,
                    includeAutoSubs = false,
                    includeSubtitles = false,
                    smartOrganizer = smartOrganizer,
                    onProgress = onProgress
                )
                if (videoOnlyResult.isSuccess) {
                    shouldCleanupStaging = true
                    val exp = videoOnlyResult.getOrThrow()
                    return@withContext Result.success(
                        exp.copy(displayPath = "${exp.displayPath} (بدون ترجمة — تقييد YouTube 429)")
                    )
                }
            }
            if (e is CancellationException) {
                Result.failure(e)
            } else if (config.downloadEngine == DownloadEngine.ARIA2C) {
                // Automatic safe fallback: if aria2c fails on a specific site/stream, retry cleanly with built-in yt-dlp
                ensureActive()
                onProgress(5f, -1L, "تعذر التحميل عبر aria2c — التبديل التلقائي إلى yt-dlp المدمج...")
                val fallbackResult = tryExecuteOnce(
                    processId = processId,
                    config = config.copy(downloadEngine = DownloadEngine.YTDLP),
                    cookiesContent = cookiesContent,
                    autoSyncBrowserCookies = autoSyncBrowserCookies,
                    stagingDir = stagingDir,
                    includeAutoSubs = true,
                    includeSubtitles = config.downloadSubtitles,
                    smartOrganizer = smartOrganizer,
                    onProgress = onProgress
                )
                if (fallbackResult.isSuccess) {
                    shouldCleanupStaging = true
                    fallbackResult
                } else {
                    Result.failure(RuntimeException(formatDiagnosticError(fallbackResult.exceptionOrNull() ?: e, recentLogs), e))
                }
            } else {
                Result.failure(RuntimeException(formatDiagnosticError(e, recentLogs), e))
            }
        } finally {
            // Preserve .part files across crashes, pauses, Wi-Fi drops, and retries so downloads resume!
            if (shouldCleanupStaging) {
                runCatching { stagingDir.deleteRecursively() }
            }
        }
    }

    private suspend fun tryExecuteOnce(
        processId: String,
        config: DownloadConfig,
        cookiesContent: String,
        autoSyncBrowserCookies: Boolean,
        stagingDir: File,
        includeSubtitles: Boolean,
        includeAutoSubs: Boolean,
        smartOrganizer: (suspend (rawFileName: String, url: String) -> SmartRenamePlan?)? = null,
        onProgress: (progress: Float, etaSeconds: Long, line: String) -> Unit
    ): Result<ExportedMedia> {
        val recentLogs = ArrayDeque<String>(24)
        return try {
            val mergedCookies = BrowserCookieBridge.buildMergedCookies(
                config.url,
                cookiesContent,
                autoSyncBrowserCookies
            )
            val request = buildDownloadRequest(
                config = config,
                stagingDir = stagingDir,
                cookiesContent = mergedCookies,
                includeSubtitles = includeSubtitles,
                includeAutoSubs = includeAutoSubs
            )
            var reportedPath: String? = null
            val response = YoutubeDL.getInstance().execute(request, processId) { progress, etaInSeconds, line ->
                val cleanLine = line.trim()
                if (cleanLine.startsWith(PATH_MARKER)) {
                    reportedPath = cleanLine.removePrefix(PATH_MARKER).trim()
                }
                if (cleanLine.isNotBlank()) {
                    recordLogLine(recentLogs, cleanLine)
                }
                onProgress(progress, etaInSeconds, cleanLine)
            }
            if (reportedPath == null) {
                response.out
                    .lineSequence()
                    .map { it.trim() }
                    .lastOrNull { it.startsWith(PATH_MARKER) }
                    ?.let { reportedPath = it.removePrefix(PATH_MARKER).trim() }
            }
            val rawExportCandidateName = reportedPath?.let { File(it).name }
                ?: stagingDir.walkTopDown()
                    .filter { it.isFile && it.length() > 0L }
                    .maxByOrNull { it.length() }
                    ?.name
                ?: ""
            var aiPlan: SmartRenamePlan? = null
            if (smartOrganizer != null && rawExportCandidateName.isNotBlank() && !isArchiveSkipOutput(response.out)) {
                onProgress(99f, 0L, "✨ جاري اختيار المجلد وتسمية الملف بالذكاء الاصطناعي...")
                aiPlan = runCatching { smartOrganizer(rawExportCandidateName, config.url) }.getOrNull()
            }

            onProgress(100f, 0L, "جاري حفظ الملف في Downloads/VeloDL...")
            val exported = MediaExporter.exportFromStaging(
                context = context,
                stagingDir = stagingDir,
                reportedPath = reportedPath,
                preferredSubFolder = aiPlan?.folderName?.takeIf { it.isNotBlank() },
                preferredBaseName = aiPlan?.baseFileName?.takeIf { it.isNotBlank() }
            )
                ?: throw (if (isArchiveSkipOutput(response.out)) {
                    AlreadyDownloadedException("تم تحميل هذا الفيديو من قبل وهو موجود في Downloads/VeloDL")
                } else {
                    IllegalStateException("اكتمل التنفيذ ولكن لم يتم العثور على ملف وسائط ناتج.")
                })
            Result.success(exported)
        } catch (t: Throwable) {
            if (t is CancellationException || t is AlreadyDownloadedException) {
                Result.failure(t)
            } else {
                Result.failure(RuntimeException(formatDiagnosticError(t, recentLogs), t))
            }
        }
    }

    fun cancel(processId: String) {
        runCatching {
            YoutubeDL.getInstance().destroyProcessById(processId)
        }
    }

    fun extractReadableError(rawMessage: String?): String {
        if (rawMessage.isNullOrBlank()) return "حدث خطأ غير معروف أثناء التحميل"
        val lines = rawMessage.lines().map { it.trim() }.filter { it.isNotBlank() }
        val errorLines = lines.filter { it.startsWith("ERROR:", ignoreCase = true) }
        val candidate = when {
            errorLines.isNotEmpty() -> errorLines.last().removePrefix("ERROR:").trim()
            else -> lines.lastOrNull { !it.startsWith("WARNING:", ignoreCase = true) }
                ?: lines.last()
        }
        return when {
            candidate.contains("Unable to download video subtitles", ignoreCase = true) ->
                "قيّد YouTube تحميل الترجمة مؤقتاً (HTTP 429) — جرّب إيقاف الترجمة التلقائية أو اختيار لغة واحدة."
            candidate.contains("Sign in to confirm", ignoreCase = true) ->
                "يطلب يوتيوب التحقق — سجّل الدخول في تبويب YouTube المدمج (تُزامَن الكوكيز تلقائياً) أو أضف Cookies من الإعدادات."
            candidate.contains("HTTP Error 403", ignoreCase = true) ->
                "خطأ 403 من الخادم — قد تكون صلاحية الرابط انتهت. اضغط إعادة المحاولة للاستئناف من .part أو حدّث yt-dlp."
            candidate.contains("Read timed out", ignoreCase = true) ||
                candidate.contains("Connection reset", ignoreCase = true) ||
                candidate.contains("Connection aborted", ignoreCase = true) ||
                candidate.contains("Temporary failure", ignoreCase = true) ->
                "انقطع الاتصال بالشبكة أثناء التحميل — اضغط إعادة المحاولة للاستئناف من حيث توقف."
            candidate.contains("No space left", ignoreCase = true) ||
                candidate.contains("ENOSPC", ignoreCase = true) ->
                "المساحة غير كافية على الهاتف لإكمال هذا الملف."
            candidate.contains("Permission denied", ignoreCase = true) ->
                "تعذر الوصول للتخزين — تأكد من الصلاحيات."
            else -> candidate
        }
    }

    private fun recordLogLine(buffer: ArrayDeque<String>, line: String) {
        synchronized(buffer) {
            if (line.startsWith("[download]") && line.contains("%") && buffer.isNotEmpty() && buffer.last().startsWith("[download]") && buffer.last().contains("%")) {
                buffer.removeLast()
            }
            if (buffer.size >= 24) buffer.removeFirst()
            buffer.addLast(line.take(400))
        }
    }

    private fun formatDiagnosticError(error: Throwable, recentLogs: ArrayDeque<String>): String {
        val msg = error.message?.trim().orEmpty()
        val causeMsg = error.cause?.message?.trim().orEmpty()
        val snapshot = synchronized(recentLogs) { recentLogs.toList() }
        if (msg.isNotBlank() && msg.length > 10 && snapshot.isEmpty()) {
            return msg
        }
        return buildString {
            if (msg.isNotBlank()) {
                appendLine(msg)
            } else {
                appendLine("${error::class.java.simpleName} (بدون رسالة خطأ — غالباً انقطاع الشبكة أو إيقاف العملية من النظام في الخلفية)")
            }
            if (causeMsg.isNotBlank() && causeMsg != msg) {
                appendLine("Cause: $causeMsg")
            }
            if (snapshot.isNotEmpty()) {
                appendLine("--- آخر أسطر yt-dlp ---")
                snapshot.forEach { appendLine(it) }
            }
        }.trim()
    }

    /**
     * Persistent yt-dlp download-archive (outside any staging dir, so it survives
     * the per-download staging cleanup). yt-dlp appends one "extractor id" line
     * per completed download and skips archived videos on later runs.
     */
    private fun downloadArchiveFile(): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.cacheDir
        val dir = File(base, "VeloDL").apply { mkdirs() }
        return File(dir, "download-archive.txt")
    }

    private fun isArchiveSkipOutput(output: String?): Boolean =
        output?.contains("has already been recorded in the archive", ignoreCase = true) == true

    private fun normalizeSubtitleLangs(raw: String): String {
        // Avoid wildcard "ar.*" which matches auto-translated tracks like "ar-en" and triggers YouTube HTTP 429!
        val clean = raw.trim().ifBlank { "ar,en" }
        if (clean.equals("all", ignoreCase = true)) return "all"
        return clean
            .split(',')
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .map { it.removeSuffix(".*") }
            .distinct()
            .joinToString(",")
            .ifBlank { "ar,en" }
    }

    private fun buildDownloadRequest(
        config: DownloadConfig,
        stagingDir: File,
        cookiesContent: String,
        includeSubtitles: Boolean = config.downloadSubtitles,
        includeAutoSubs: Boolean = true
    ): YoutubeDLRequest {
        val request = YoutubeDLRequest(config.url.trim())

        // Organized layout: Downloads/VeloDL/<channel-or-playlist>/<title>
        // (exporter preserves the subfolder from staging into MediaStore).
        val template = when {
            config.downloadPlaylist && config.organizeByChannel ->
                "%(playlist_title,playlist|VeloDL).60B/%(playlist_index)02d - %(title).110B.%(ext)s"
            config.downloadPlaylist ->
                "%(playlist_index)02d - %(title).110B.%(ext)s"
            config.organizeByChannel ->
                "%(uploader,channel,creator|VeloDL).80B/%(title).110B.%(ext)s"
            else -> "%(title).140B.%(ext)s"
        }

        request.addOption("-P", stagingDir.absolutePath)
        if (config.preventRedownload) {
            request.addOption("--download-archive", downloadArchiveFile().absolutePath)
        }
        request.addOption("-o", template)
        request.addOption("--no-mtime")
        request.addOption("--no-warnings")
        request.addOption("--no-check-certificates")
        request.addOption("--no-embed-info-json")
        request.addOption("--no-overwrites")
        request.addOption("--no-simulate")
        request.addOption("--progress")
        request.addOption("--newline")
        request.addOption("--print", "after_move:${PATH_MARKER}%(filepath)s")
        request.addOption("-N", config.concurrentFragments.coerceIn(1, 8).toString())
        // Resilience for large multi-GB downloads & slow/background networks
        request.addOption("--continue")
        request.addOption("--retries", "15")
        request.addOption("--fragment-retries", "15")
        request.addOption("--file-access-retries", "5")
        request.addOption("--retry-sleep", "3")
        request.addOption("--socket-timeout", "30")
        if (config.downloadEngine == DownloadEngine.ARIA2C && isAria2cAvailable && config.trimStartSec == null) {
            request.addOption("--downloader", "libaria2c.so")
            request.addOption(
                "--downloader-args",
                "aria2c:-c -x 16 -s 16 -k 1M --file-allocation=none --max-tries=10 --retry-wait=3 --summary-interval=1"
            )
        }
        if (config.speedLimitKBps > 0) {
            request.addOption("--limit-rate", "${config.speedLimitKBps}K")
        }

        if (config.downloadPlaylist) {
            request.addOption("--yes-playlist")
        } else {
            request.addOption("--no-playlist")
        }

        applyYouTubeClient(request, config.youtubeClient)

        // Video / Audio Trimmer (--download-sections)
        if (config.trimStartSec != null && config.trimEndSec != null && config.trimEndSec > config.trimStartSec) {
            val startStr = formatSectionTime(config.trimStartSec)
            val endStr = formatSectionTime(config.trimEndSec)
            request.addOption("--download-sections", "*$startStr-$endStr")
            request.addOption("--force-keyframes-at-cuts")
        }

        if (config.mediaType == MediaType.AUDIO) {
            request.addOption("-x")
            request.addOption("--audio-format", config.audioContainer.ext)
            val audioQuality = when (config.audioBitrateKbps) {
                128 -> "128K"
                192 -> "192K"
                320 -> "320K"
                else -> "0"
            }
            request.addOption("--audio-quality", audioQuality)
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
            if (config.videoContainer == VideoContainer.MP4) {
                request.addOption("-S", "ext:mp4:m4a")
            }
            request.addOption("--merge-output-format", config.videoContainer.ext)
        }

        if (config.embedMetadata) {
            request.addOption("--embed-metadata")
        }
        if (config.embedThumbnail) {
            request.addOption("--embed-thumbnail")
            request.addOption("--convert-thumbnails", "jpg")
        }
        if (includeSubtitles) {
            val langs = normalizeSubtitleLangs(config.subtitleLangs)
            // yt-dlp: with --ignore-errors a failed subtitle download (e.g. HTTP 429)
            // is downgraded to a WARNING and the video still downloads, instead of aborting.
            request.addOption("--ignore-errors")
            request.addOption("--write-subs")
            if (includeAutoSubs) {
                request.addOption("--write-auto-subs")
            }
            request.addOption("--sub-langs", langs)
            request.addOption("--sleep-subtitles", "2")
            request.addOption("--sub-format", "srt/vtt/best")
            request.addOption("--convert-subs", "srt")
            if (config.mediaType == MediaType.VIDEO) {
                request.addOption("--embed-subs")
            }
        }
        if (config.useSponsorBlock) {
            request.addOption("--sponsorblock-remove", "sponsor,selfpromo,interaction")
        }

        applyCookies(request, cookiesContent, stagingDir, "cookies.txt")

        if (config.customArgs.isNotBlank()) {
            parseCustomArgs(config.customArgs).forEach { token ->
                request.addOption(token)
            }
        }

        return request
    }

    private fun formatSectionTime(seconds: Long): String {
        val hrs = seconds / 3600
        val mins = (seconds % 3600) / 60
        val secs = seconds % 60
        return String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
    }

    private fun applyYouTubeClient(request: YoutubeDLRequest, mode: YouTubeClientMode) {
        val client = mode.argValue ?: return
        request.addOption("--extractor-args", "youtube:player_client=$client")
    }

    private fun applyCookies(
        request: YoutubeDLRequest,
        cookiesContent: String,
        targetDir: File,
        fileName: String
    ): File? {
        if (cookiesContent.isBlank()) return null
        // Use an isolated cookies file per process to prevent race conditions during parallel downloads
        val cookiesFile = File(targetDir, fileName)
        cookiesFile.writeText(cookiesContent)
        request.addOption("--cookies", cookiesFile.absolutePath)
        return cookiesFile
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

        fun isPlaylistUrl(url: String): Boolean {
            val lower = url.lowercase()
            return lower.contains("list=") || lower.contains("/playlist")
        }
    }
}
