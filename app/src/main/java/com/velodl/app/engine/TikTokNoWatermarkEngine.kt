package com.velodl.app.engine

import android.content.Context
import android.net.Network
import android.net.Uri
import com.velodl.app.data.DownloadConfig
import com.velodl.app.data.MediaPreview
import com.velodl.app.data.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.coroutines.coroutineContext

data class TikTokMediaInfo(
    val title: String,
    val author: String,
    val coverUrl: String?,
    val durationSec: Long,
    val hdPlayUrl: String?,
    val sdPlayUrl: String?,
    val musicUrl: String?
)

/**
 * Dedicated fast TikTok No-Watermark engine (powered by TikWM API).
 * Acts as primary fast engine & fallback whenever yt-dlp fails on TikTok links.
 */
object TikTokNoWatermarkEngine {

    class WifiRequiredException(message: String = "متوقف — بانتظار شبكة Wi-Fi") :
        IllegalStateException(message)

    private fun openGuardedConnection(
        urlString: String,
        wifiOnly: Boolean,
        wifiNetworkProvider: (() -> Network?)?
    ): HttpURLConnection {
        val url = URL(urlString)
        return if (wifiOnly) {
            val wifiNetwork = wifiNetworkProvider?.invoke()
                ?: throw WifiRequiredException()
            // Bind the socket directly to the Wi-Fi Network so Android cannot route it over cellular data
            wifiNetwork.openConnection(url) as HttpURLConnection
        } else {
            url.openConnection() as HttpURLConnection
        }
    }

    fun isTikTokUrl(url: String): Boolean {
        val host = runCatching { Uri.parse(url.trim()).host?.lowercase().orEmpty() }.getOrDefault("")
        return host.contains("tiktok.com")
    }

    suspend fun fetchInfo(
        tiktokUrl: String,
        wifiOnly: Boolean = false,
        wifiNetworkProvider: (() -> Network?)? = null
    ): Result<TikTokMediaInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = tiktokUrl.trim()
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val endpoint = "https://www.tikwm.com/api/?url=$encoded&hd=1"
            val conn = openGuardedConnection(endpoint, wifiOnly, wifiNetworkProvider).apply {
                connectTimeout = 8000
                readTimeout = 10000
                requestMethod = "GET"
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
                setRequestProperty("Accept", "application/json")
            }

            try {
                if (conn.responseCode !in 200..299) {
                    throw IllegalStateException("TikWM HTTP ${conn.responseCode}")
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val root = JSONObject(body)
                if (root.optInt("code", -1) != 0) {
                    val msg = root.optString("msg", "تعذر استخراج فيديو تيك توك")
                    throw IllegalStateException(msg)
                }
                val data = root.optJSONObject("data")
                    ?: throw IllegalStateException("بيانات فيديو تيك توك فارغة")

                val authorObj = data.optJSONObject("author")
                val author = authorObj?.optString("nickname", "")?.ifBlank {
                    authorObj.optString("unique_id", "")
                }.orEmpty()

                TikTokMediaInfo(
                    title = data.optString("title", "").trim().ifBlank { "TikTok Video ${data.optString("id", "")}" },
                    author = author,
                    coverUrl = normalizeTikWmUrl(data.optString("cover", "")),
                    durationSec = data.optLong("duration", 0L).coerceAtLeast(0L),
                    hdPlayUrl = normalizeTikWmUrl(data.optString("hdplay", "")),
                    sdPlayUrl = normalizeTikWmUrl(data.optString("play", "")),
                    musicUrl = normalizeTikWmUrl(data.optString("music", ""))
                )
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun fetchPreview(tiktokUrl: String): MediaPreview? {
        return fetchInfo(tiktokUrl).getOrNull()?.let { info ->
            MediaPreview(
                url = tiktokUrl.trim(),
                title = info.title,
                uploader = info.author,
                durationSeconds = info.durationSec,
                thumbnailUrl = info.coverUrl,
                isPlaylist = false
            )
        }
    }

    suspend fun downloadNoWatermark(
        context: Context,
        taskId: String,
        config: DownloadConfig,
        wifiOnly: Boolean = false,
        wifiNetworkProvider: (() -> Network?)? = null,
        onProgress: (progress: Float, etaSec: Long, line: String) -> Unit
    ): Result<ExportedMedia> = withContext(Dispatchers.IO) {
        val stagingDir = MediaExporter.createStagingDir(context, "tt_$taskId")
        try {
            if (wifiOnly && wifiNetworkProvider?.invoke() == null) {
                throw WifiRequiredException()
            }
            onProgress(2f, -1L, "جاري استخراج رابط تيك توك بدون علامة مائية...")
            val info = fetchInfo(config.url, wifiOnly, wifiNetworkProvider).getOrThrow()

            val isAudio = config.mediaType == MediaType.AUDIO
            val streamUrl = if (isAudio) {
                info.musicUrl ?: throw IllegalStateException("لا يتوفر ملف صوتي منفصل لهذا المقطع")
            } else {
                info.hdPlayUrl ?: info.sdPlayUrl
                    ?: throw IllegalStateException("لم يتم العثور على رابط فيديو بدون علامة مائية")
            }

            val ext = if (isAudio) "mp3" else "mp4"
            val safeTitle = info.title
                .replace(Regex("""[\\/:*?"<>|\n\r]"""), "_")
                .trim()
                .take(100)
                .ifBlank { "tiktok_${System.currentTimeMillis()}" }
            val outFile = File(stagingDir, "$safeTitle.$ext")

            val conn = openGuardedConnection(streamUrl, wifiOnly, wifiNetworkProvider).apply {
                connectTimeout = 12000
                readTimeout = 20000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36")
            }

            try {
                if (conn.responseCode !in 200..299) {
                    throw IllegalStateException("فشل تحميل ملف تيك توك (HTTP ${conn.responseCode})")
                }
                val totalBytes = conn.contentLengthLong
                val startTime = System.currentTimeMillis()
                var downloaded = 0L
                var lastReportTime = 0L
                var lastWifiCheckTime = 0L

                conn.inputStream.use { input ->
                    outFile.outputStream().use { output ->
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            coroutineContext.ensureActive()
                            val nowCheck = System.currentTimeMillis()
                            if (wifiOnly && nowCheck - lastWifiCheckTime >= 250L) {
                                lastWifiCheckTime = nowCheck
                                if (wifiNetworkProvider?.invoke() == null) {
                                    throw WifiRequiredException()
                                }
                            }
                            val read = input.read(buffer)
                            if (read == -1) break
                            output.write(buffer, 0, read)
                            downloaded += read

                            val now = System.currentTimeMillis()
                            if (now - lastReportTime >= 250L) {
                                lastReportTime = now
                                val elapsedSec = ((now - startTime) / 1000.0).coerceAtLeast(0.1)
                                val bytesPerSec = downloaded / elapsedSec
                                val pct = if (totalBytes > 0L) {
                                    (downloaded * 100f / totalBytes).coerceIn(0f, 99f)
                                } else 50f
                                val eta = if (totalBytes > 0L && bytesPerSec > 0.0) {
                                    ((totalBytes - downloaded) / bytesPerSec).toLong().coerceAtLeast(0L)
                                } else -1L
                                val speedMb = String.format(java.util.Locale.US, "%.2f MB/s", bytesPerSec / (1024.0 * 1024.0))
                                onProgress(pct, eta, "تيك توك بدون علامة مائية • $speedMb")
                            }
                        }
                    }
                }
            } finally {
                conn.disconnect()
            }

            if (!outFile.exists() || outFile.length() == 0L) {
                throw IllegalStateException("الملف المحمّل فارغ")
            }

            onProgress(100f, 0L, "جاري حفظ الملف في Downloads/VeloDL...")
            val exported = MediaExporter.exportFromStaging(context, stagingDir, outFile.absolutePath)
                ?: throw IllegalStateException("تعذر حفظ ملف تيك توك")

            Result.success(exported)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            runCatching { stagingDir.deleteRecursively() }
        }
    }

    private fun normalizeTikWmUrl(raw: String): String? {
        val clean = raw.trim()
        if (clean.isBlank()) return null
        return if (clean.startsWith("/")) "https://www.tikwm.com$clean" else clean
    }
}
