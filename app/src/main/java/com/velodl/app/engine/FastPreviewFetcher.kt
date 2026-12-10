package com.velodl.app.engine

import android.net.Uri
import com.velodl.app.data.MediaPreview
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Ultra-fast (~250ms) lightweight metadata fetcher via oEmbed & direct thumbnail URLs.
 * Populates the quality bottom sheet instantly without waiting for Python/yt-dlp startup.
 */
object FastPreviewFetcher {

    private val YT_ID_REGEX = Regex(
        """(?:youtube\.com/(?:watch\?.*v=|shorts/|embed/|live/)|youtu\.be/)([A-Za-z0-9_-]{11})"""
    )

    fun extractYouTubeVideoId(url: String): String? {
        return YT_ID_REGEX.find(url)?.groupValues?.getOrNull(1)
    }

    fun buildInstantLocalStub(url: String, initialTitle: String?): MediaPreview? {
        val cleanTitle = initialTitle
            ?.replace(" - YouTube", "", ignoreCase = true)
            ?.trim()
            ?.takeIf { it.isNotBlank() && !it.equals("YouTube", ignoreCase = true) }
        val ytId = extractYouTubeVideoId(url)
        val thumb = ytId?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
        if (cleanTitle == null && thumb == null) return null
        return MediaPreview(
            url = url.trim(),
            title = cleanTitle ?: "جاري جلب العنوان...",
            uploader = "",
            durationSeconds = 0L,
            thumbnailUrl = thumb,
            isPlaylist = url.contains("list=", ignoreCase = true)
        )
    }

    suspend fun fetchFastOEmbed(url: String): MediaPreview? = withContext(Dispatchers.IO) {
        runCatching {
            val clean = url.trim()
            val host = Uri.parse(clean).host?.lowercase().orEmpty()
            if (host.contains("tiktok.com")) {
                TikTokNoWatermarkEngine.fetchPreview(clean)?.let { return@runCatching it }
            }
            val encoded = URLEncoder.encode(clean, "UTF-8")

            val endpoint = when {
                host.contains("youtube.com") || host.contains("youtu.be") ->
                    "https://www.youtube.com/oembed?url=$encoded&format=json"
                host.contains("tiktok.com") ->
                    "https://www.tiktok.com/oembed?url=$encoded"
                host.contains("vimeo.com") ->
                    "https://vimeo.com/api/oembed.json?url=$encoded"
                host.contains("soundcloud.com") ->
                    "https://soundcloud.com/oembed?format=json&url=$encoded"
                else -> return@runCatching null
            }

            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                connectTimeout = 3000
                readTimeout = 3500
                requestMethod = "GET"
                setRequestProperty("User-Agent", "Mozilla/5.0")
            }

            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val title = json.optString("title", "").trim()
                if (title.isBlank()) return@runCatching null
                val author = json.optString("author_name", "").trim()
                val thumb = json.optString("thumbnail_url", "").trim().ifBlank {
                    extractYouTubeVideoId(clean)?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" }
                }
                MediaPreview(
                    url = clean,
                    title = title,
                    uploader = author,
                    durationSeconds = 0L,
                    thumbnailUrl = thumb,
                    isPlaylist = clean.contains("list=", ignoreCase = true)
                )
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }
}
