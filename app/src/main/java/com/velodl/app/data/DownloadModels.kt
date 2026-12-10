package com.velodl.app.data

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class MediaType {
    VIDEO, AUDIO
}

@Serializable
enum class VideoContainer(val ext: String, val label: String) {
    MP4("mp4", "MP4"),
    MKV("mkv", "MKV"),
    WEBM("webm", "WEBM")
}

@Serializable
enum class AudioContainer(val ext: String, val label: String) {
    MP3("mp3", "MP3"),
    M4A("m4a", "M4A"),
    OPUS("opus", "OPUS"),
    FLAC("flac", "FLAC")
}

@Serializable
enum class QualityPreset(val label: String, val shortLabel: String, val maxHeight: Int?) {
    BEST("أفضل جودة", "Best", null),
    UHD_4K("2160p (4K)", "4K", 2160),
    QHD_2K("1440p (2K)", "2K", 1440),
    FHD_1080("1080p Full HD", "1080p", 1080),
    HD_720("720p HD", "720p", 720),
    SD_480("480p", "480p", 480),
    LOW_360("360p", "360p", 360)
}

@Serializable
enum class YouTubeClientMode(val label: String, val argValue: String?) {
    AUTO("تلقائي (موصى به)", null),
    ANDROID_VR("Android VR", "android_vr"),
    ANDROID("Android", "android"),
    TV("Smart TV", "tv_embedded")
}

@Serializable
enum class ThemeMode(val label: String) {
    SYSTEM("النظام"),
    LIGHT("فاتح"),
    DARK("داكن")
}

@Serializable
enum class DownloadStatus {
    QUEUED,
    FETCHING,
    DOWNLOADING,
    MERGING,
    COMPLETED,
    FAILED,
    CANCELED
}

data class QuickSite(
    val name: String,
    val badge: String,
    val url: String,
    val accentHex: Long
)

val DEFAULT_QUICK_SITES = listOf(
    QuickSite("YouTube", "YT", "https://m.youtube.com", 0xFFE52D27),
    QuickSite("TikTok", "TT", "https://www.tiktok.com", 0xFF111111),
    QuickSite("Instagram", "IG", "https://www.instagram.com", 0xFFE1306C),
    QuickSite("Facebook", "FB", "https://m.facebook.com", 0xFF1877F2),
    QuickSite("X / Twitter", "X", "https://x.com", 0xFF1E293B),
    QuickSite("SoundCloud", "SC", "https://m.soundcloud.com", 0xFFFF5500),
    QuickSite("Reddit", "RD", "https://www.reddit.com", 0xFFFF4500),
    QuickSite("Vimeo", "VM", "https://vimeo.com", 0xFF1AB7EA)
)

@Serializable
data class ExtractedFormat(
    val formatId: String,
    val ext: String,
    val resolution: String,
    val height: Int = 0,
    val note: String,
    val fileSizeBytes: Long,
    val isAudioOnly: Boolean,
    val vcodec: String,
    val acodec: String,
    val fps: Int? = null
)

data class MediaPreview(
    val url: String,
    val title: String,
    val uploader: String,
    val durationSeconds: Long,
    val thumbnailUrl: String?,
    val isPlaylist: Boolean = false,
    val formats: List<ExtractedFormat> = emptyList()
) {
    fun estimateVideoSizeBytes(maxHeight: Int?): Long {
        val videoFormats = formats.filter { !it.isAudioOnly }
        val audioSize = formats.filter { it.isAudioOnly }.maxOfOrNull { it.fileSizeBytes } ?: 0L
        val chosenVideo = if (maxHeight == null) {
            videoFormats.maxByOrNull { it.height }
        } else {
            videoFormats.filter { it.height in 1..maxHeight }.maxByOrNull { it.height }
        } ?: return 0L

        val vSize = chosenVideo.fileSizeBytes
        if (vSize <= 0L) return 0L
        return if (chosenVideo.acodec == "none") vSize + audioSize else vSize
    }

    fun estimateAudioSizeBytes(): Long {
        return formats.filter { it.isAudioOnly }.maxOfOrNull { it.fileSizeBytes } ?: 0L
    }
}

@Serializable
data class DownloadConfig(
    val url: String,
    val mediaType: MediaType = MediaType.VIDEO,
    val videoContainer: VideoContainer = VideoContainer.MP4,
    val audioContainer: AudioContainer = AudioContainer.MP3,
    val audioBitrateKbps: Int? = null,
    val qualityPreset: QualityPreset = QualityPreset.FHD_1080,
    val customFormatId: String? = null,
    val embedMetadata: Boolean = true,
    val embedThumbnail: Boolean = true,
    val downloadSubtitles: Boolean = false,
    val useSponsorBlock: Boolean = false,
    val downloadPlaylist: Boolean = false,
    val concurrentFragments: Int = 4,
    val youtubeClient: YouTubeClientMode = YouTubeClientMode.AUTO,
    val customArgs: String = ""
)

@Serializable
data class DownloadTask(
    val id: String = UUID.randomUUID().toString(),
    val url: String,
    val title: String,
    val uploader: String = "",
    val thumbnailUrl: String? = null,
    val formatLabel: String,
    val mediaType: MediaType = MediaType.VIDEO,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val progress: Float = 0f,
    val etaSeconds: Long = -1L,
    val statusLine: String = "",
    val outputPath: String? = null,
    val outputUri: String? = null,
    val mimeType: String? = null,
    val fileSizeBytes: Long = 0L,
    val errorMessage: String? = null,
    val fullErrorLog: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val config: DownloadConfig
)

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val defaultVideoContainer: VideoContainer = VideoContainer.MP4,
    val defaultAudioContainer: AudioContainer = AudioContainer.MP3,
    val defaultQuality: QualityPreset = QualityPreset.HD_720,
    val embedMetadata: Boolean = true,
    val embedThumbnail: Boolean = true,
    val useSponsorBlock: Boolean = false,
    val autoUpdateYtDlp: Boolean = true,
    val concurrentFragments: Int = 4,
    val youtubeClient: YouTubeClientMode = YouTubeClientMode.AUTO,
    val cookiesContent: String = ""
)
