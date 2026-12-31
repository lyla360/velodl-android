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
enum class DownloadEngine(val label: String, val shortLabel: String) {
    YTDLP("yt-dlp المدمج (أعلى توافق)", "yt-dlp"),
    ARIA2C("aria2c السريع (16 اتصالاً)", "aria2c")
}

@Serializable
enum class ThemeMode(val label: String) {
    DARK("زجاجي داكن"),
    LIGHT("زجاجي فاتح"),
    SYSTEM("تلقائي (النظام)")
}

@Serializable
enum class DownloadStatus {
    QUEUED,
    WAITING_WIFI,
    FETCHING,
    DOWNLOADING,
    MERGING,
    COMPLETED,
    FAILED,
    CANCELED,
    PAUSED
}

@Serializable
data class PwaApp(
    val id: String,
    val name: String,
    val badge: String,
    val url: String,
    val accentHex: Long,
    val isCustom: Boolean = false
)

val DEFAULT_PWA_APPS = listOf(
    PwaApp("yt", "YouTube", "YT", "https://m.youtube.com", 0xFFE52D27),
    PwaApp("tt", "TikTok", "TT", "https://www.tiktok.com", 0xFF18181B),
    PwaApp("ig", "Instagram", "IG", "https://www.instagram.com", 0xFFE1306C),
    PwaApp("fb", "Facebook", "FB", "https://m.facebook.com", 0xFF1877F2),
    PwaApp("x", "X / Twitter", "X", "https://x.com", 0xFF1E293B),
    PwaApp("sc", "SoundCloud", "SC", "https://m.soundcloud.com", 0xFFFF5500),
    PwaApp("rd", "Reddit", "RD", "https://www.reddit.com", 0xFFFF4500),
    PwaApp("vm", "Vimeo", "VM", "https://vimeo.com", 0xFF1AB7EA)
)

val MUSIC_PWA_APPS = listOf(
    PwaApp("ytm", "YT Music", "YM", "https://music.youtube.com", 0xFFE52D27),
    PwaApp("sc", "SoundCloud", "SC", "https://m.soundcloud.com", 0xFFFF5500),
    PwaApp("am", "Audiomack", "AM", "https://audiomack.com", 0xFFFFA200),
    PwaApp("bc", "Bandcamp", "BC", "https://bandcamp.com", 0xFF0EA5E9)
)

data class PlaylistEntry(
    val id: String,
    val title: String,
    val url: String,
    val durationSeconds: Long = 0L,
    val selected: Boolean = true
)

data class VaultFileItem(
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val isAudio: Boolean,
    val modifiedAt: Long
)

data class StatusMediaItem(
    val name: String,
    val uriString: String,
    val isVideo: Boolean,
    val sizeBytes: Long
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
    val trimStartSec: Long? = null,
    val trimEndSec: Long? = null,
    val embedMetadata: Boolean = true,
    val embedThumbnail: Boolean = true,
    val downloadSubtitles: Boolean = false,
    val subtitleLangs: String = "ar,en",
    val useSponsorBlock: Boolean = false,
    val downloadPlaylist: Boolean = false,
    val concurrentFragments: Int = 4,
    val youtubeClient: YouTubeClientMode = YouTubeClientMode.AUTO,
    val downloadEngine: DownloadEngine = DownloadEngine.ARIA2C,
    val customArgs: String = "",
    val preventRedownload: Boolean = true,
    val organizeByChannel: Boolean = true,
    /** Download speed cap in KB/s (0 = unlimited); applied as yt-dlp --limit-rate. */
    val speedLimitKBps: Int = 0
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
    /** True only for tasks interrupted by app death; cleared on manual pause. On startup these auto-resume. */
    val autoResume: Boolean = false,
    val config: DownloadConfig
)

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val dynamicColor: Boolean = false,
    val defaultVideoContainer: VideoContainer = VideoContainer.MP4,
    val defaultAudioContainer: AudioContainer = AudioContainer.MP3,
    val defaultQuality: QualityPreset = QualityPreset.HD_720,
    val embedMetadata: Boolean = true,
    val embedThumbnail: Boolean = true,
    val defaultDownloadSubtitles: Boolean = false,
    val defaultSubtitleLangs: String = "ar,en",
    val useSponsorBlock: Boolean = false,
    val autoUpdateYtDlp: Boolean = true,
    val adBlockEnabled: Boolean = true,
    val autoSyncBrowserCookies: Boolean = true,
    val wifiOnly: Boolean = false,
    val floatingOverlayEnabled: Boolean = false,
    val maxConcurrentDownloads: Int = 6,
    val concurrentFragments: Int = 4,
    val youtubeClient: YouTubeClientMode = YouTubeClientMode.AUTO,
    val downloadEngine: DownloadEngine = DownloadEngine.ARIA2C,
    val cookiesContent: String = "",
    val clipboardLinkDetection: Boolean = true,
    val preventRedownload: Boolean = true,
    val organizeByChannel: Boolean = true,
    val lastDismissedClipboardUrl: String = "",
    val vaultPinHash: String = "",
    val whatsappTreeUri: String = "",
    val libraryTreeUri: String = "",
    val customPwaApps: List<PwaApp> = emptyList(),
    /** Download speed cap in KB/s (0 = unlimited). */
    val speedLimitKBps: Int = 0,
    val onboardingSeen: Boolean = false,
    // Video player preferences
    val autoPlayNext: Boolean = true,
    val autoAdvanceSeconds: Int = 5,
    val seekStepSeconds: Int = 10,
    val rememberPlaybackSpeed: Boolean = false,
    // AI (Gemini, Groq & OpenCode/Custom) preferences — API keys are stored encrypted separately in AiKeyStore
    val aiProviderMode: String = "AUTO",
    val geminiModel: String = "gemini-flash-latest",
    val groqModel: String = "openai/gpt-oss-120b",
    val opencodeBaseUrl: String = "https://opencode.ai/zen/v1",
    val opencodeModel: String = "big-pickle",
    val aiAutoTranslateTitles: Boolean = false,
    val aiAutoTranslateSrt: Boolean = false,
    val aiPhysicalRenameOnDisk: Boolean = true,
    val aiAutoOrganizeOnDownload: Boolean = true,
    val aiChatAutoDownload: Boolean = false,
    val aiFreeModelsOnly: Boolean = true,
    val aiWifiOnly: Boolean = true,
    // Channel RSS notifications
    val channelCheckHours: Int = 6,
    val channelCheckWifiOnly: Boolean = true
)
