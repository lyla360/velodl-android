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
enum class QualityPreset(val label: String, val maxHeight: Int?) {
    BEST("أفضل جودة", null),
    UHD_4K("2160p (4K)", 2160),
    QHD_2K("1440p (2K)", 1440),
    FHD_1080("1080p Full HD", 1080),
    HD_720("720p HD", 720),
    SD_480("480p", 480),
    LOW_360("360p", 360)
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

@Serializable
data class ExtractedFormat(
    val formatId: String,
    val ext: String,
    val resolution: String,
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
)

@Serializable
data class DownloadConfig(
    val url: String,
    val mediaType: MediaType = MediaType.VIDEO,
    val videoContainer: VideoContainer = VideoContainer.MP4,
    val audioContainer: AudioContainer = AudioContainer.M4A,
    val qualityPreset: QualityPreset = QualityPreset.FHD_1080,
    val customFormatId: String? = null,
    val embedMetadata: Boolean = true,
    val embedThumbnail: Boolean = true,
    val downloadSubtitles: Boolean = false,
    val useSponsorBlock: Boolean = false,
    val downloadPlaylist: Boolean = false,
    val useAria2c: Boolean = false,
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
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val progress: Float = 0f,
    val etaSeconds: Long = -1L,
    val statusLine: String = "",
    val outputPath: String? = null,
    val fileSizeBytes: Long = 0L,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val config: DownloadConfig
)

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val defaultVideoContainer: VideoContainer = VideoContainer.MP4,
    val defaultAudioContainer: AudioContainer = AudioContainer.M4A,
    val defaultQuality: QualityPreset = QualityPreset.FHD_1080,
    val embedMetadata: Boolean = true,
    val embedThumbnail: Boolean = true,
    val useSponsorBlock: Boolean = false,
    val useAria2c: Boolean = false,
    val cookiesContent: String = ""
)
