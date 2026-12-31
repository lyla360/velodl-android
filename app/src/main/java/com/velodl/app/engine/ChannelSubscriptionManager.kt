package com.velodl.app.engine

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.velodl.app.MainActivity
import com.velodl.app.R
import com.velodl.app.VeloDLApp
import com.velodl.app.ai.SrtProcessor
import com.velodl.app.data.DownloadConfig
import com.velodl.app.data.MediaPreview
import com.velodl.app.data.MediaType
import com.velodl.app.data.QualityPreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

@Serializable
data class SubscribedChannel(
    val channelId: String,
    val name: String,
    val url: String = "https://www.youtube.com/channel/$channelId",
    val autoDownloadOnWifi: Boolean = false,
    val audioOnly: Boolean = false,
    val lastSeenVideoId: String = "",
    val lastCheckedAt: Long = 0L,
    val addedAt: Long = System.currentTimeMillis()
)

@Serializable
data class NewEpisodeItem(
    val videoId: String,
    val channelId: String,
    val channelName: String,
    val title: String,
    val arabicTitle: String = "",
    val url: String,
    val thumbnailUrl: String = "",
    val publishedAt: String = "",
    val discoveredAt: Long = System.currentTimeMillis(),
    val isRead: Boolean = false
)

data class RssVideoEntry(
    val videoId: String,
    val title: String,
    val url: String,
    val channelName: String,
    val publishedAt: String,
    val thumbnailUrl: String
)

/**
 * Pure Kotlin YouTube Atom RSS parser + channelId extractor (tested on JVM without org.json).
 */
object YouTubeRssParser {

    fun extractChannelIdFromHtmlOrUrl(input: String): String? {
        val raw = input.trim()
        Regex("""(UC[0-9A-Za-z_-]{20,26})""").find(raw)?.let { return it.groupValues[1] }
        Regex(""""channelId"\s*:\s*"(UC[0-9A-Za-z_-]{20,26})"""").find(raw)?.let { return it.groupValues[1] }
        Regex("""meta\s+itemprop="identifier"\s+content="(UC[0-9A-Za-z_-]{20,26})"""").find(raw)?.let { return it.groupValues[1] }
        Regex("""externalId"\s*:\s*"(UC[0-9A-Za-z_-]{20,26})"""").find(raw)?.let { return it.groupValues[1] }
        return null
    }

    fun parseAtomFeed(xml: String, fallbackChannelName: String = ""): List<RssVideoEntry> {
        if (xml.isBlank()) return emptyList()
        val feedAuthor = Regex("""<author>\s*<name>(.*?)</name>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .find(xml)?.groupValues?.get(1)?.let { decodeXml(it).trim() }.orEmpty()
        val entryRegex = Regex("""<entry>(.*?)</entry>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val out = mutableListOf<RssVideoEntry>()
        for (match in entryRegex.findAll(xml)) {
            val block = match.groupValues[1]
            val videoId = tagValue(block, "yt:videoId")
                .ifBlank { tagValue(block, "id").substringAfterLast(':') }
                .trim()
            if (videoId.isBlank()) continue
            val title = tagValue(block, "title").ifBlank { tagValue(block, "media:title") }.trim()
            if (title.isBlank()) continue
            val published = tagValue(block, "published").ifBlank { tagValue(block, "updated") }.trim()
            val href = Regex("""<link[^>]+href="([^"]+)"""").find(block)?.groupValues?.get(1)
                ?.let { decodeXml(it) }
                ?: "https://www.youtube.com/watch?v=$videoId"
            val thumb = Regex("""<media:thumbnail[^>]+url="([^"]+)"""").find(block)?.groupValues?.get(1)
                ?.let { decodeXml(it) }
                ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
            val author = tagValue(block, "name").ifBlank { feedAuthor }.ifBlank { fallbackChannelName }
            out.add(
                RssVideoEntry(
                    videoId = videoId,
                    title = title,
                    url = href,
                    channelName = author,
                    publishedAt = published,
                    thumbnailUrl = thumb
                )
            )
        }
        return out
    }

    private fun tagValue(block: String, tag: String): String {
        val escaped = Regex.escape(tag)
        val m = Regex("""<$escaped[^>]*>(.*?)</$escaped>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            .find(block) ?: return ""
        return decodeXml(m.groupValues[1].removePrefix("<![CDATA[").removeSuffix("]]>")).trim()
    }

    private fun decodeXml(s: String): String = s
        .replace("&amp;", "&")
        .replace("&lt;", "<")
        .replace("&gt;", ">")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&apos;", "'")
}

/**
 * Lightweight YouTube channel subscriptions manager using official Atom RSS feeds.
 * Consumes minimal battery/data and avoids running heavy yt-dlp during background polling.
 */
class ChannelSubscriptionManager(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val subsFile = File(context.filesDir, "subscribed_channels.json")
    private val episodesFile = File(context.filesDir, "new_episodes.json")

    private val _channels = MutableStateFlow(loadChannels())
    val channels: StateFlow<List<SubscribedChannel>> = _channels.asStateFlow()

    private val _newEpisodes = MutableStateFlow(loadEpisodes())
    val newEpisodes: StateFlow<List<NewEpisodeItem>> = _newEpisodes.asStateFlow()

    init {
        ensureNotificationChannel()
    }

    /** Resolves a YouTube channel URL / handle / video URL / channel ID into a SubscribedChannel. */
    suspend fun subscribeByUrlOrId(
        urlOrId: String,
        fallbackName: String = "",
        autoDownloadOnWifi: Boolean = false
    ): Result<SubscribedChannel> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = urlOrId.trim()
            if (trimmed.isBlank()) throw IllegalArgumentException("أدخل رابط القناة أو الفيديو")
            val channelId = resolveChannelId(trimmed)
                ?: throw IllegalStateException("تعذر استخراج معرّف القناة (Channel ID) — تأكد أن الرابط من YouTube")

            val feedEntries = fetchFeed(channelId, fallbackName).getOrDefault(emptyList())
            val resolvedName = feedEntries.firstOrNull()?.channelName?.takeIf { it.isNotBlank() }
                ?: fallbackName.ifBlank { channelId }
            val latestId = feedEntries.firstOrNull()?.videoId.orEmpty()

            val existing = _channels.value.firstOrNull { it.channelId == channelId }
            val updated = (existing ?: SubscribedChannel(channelId = channelId, name = resolvedName)).copy(
                name = resolvedName,
                autoDownloadOnWifi = existing?.autoDownloadOnWifi ?: autoDownloadOnWifi,
                lastSeenVideoId = existing?.lastSeenVideoId?.ifBlank { latestId } ?: latestId,
                lastCheckedAt = System.currentTimeMillis()
            )
            saveChannels(listOf(updated) + _channels.value.filterNot { it.channelId == channelId })
            updated
        }
    }

    @Synchronized
    fun unsubscribe(channelId: String) {
        saveChannels(_channels.value.filterNot { it.channelId == channelId })
    }

    @Synchronized
    fun toggleChannelAutoDownload(channelId: String, enabled: Boolean) {
        saveChannels(_channels.value.map {
            if (it.channelId == channelId) it.copy(autoDownloadOnWifi = enabled) else it
        })
    }

    @Synchronized
    fun markAllEpisodesRead() {
        saveEpisodes(_newEpisodes.value.map { it.copy(isRead = true) })
    }

    @Synchronized
    fun removeEpisode(videoId: String) {
        saveEpisodes(_newEpisodes.value.filterNot { it.videoId == videoId })
    }

    suspend fun checkAllChannels(
        notify: Boolean = true
    ): Result<List<NewEpisodeItem>> = withContext(Dispatchers.IO) {
        val currentSubs = _channels.value
        if (currentSubs.isEmpty()) return@withContext Result.success(emptyList())
        val app = context.applicationContext as? VeloDLApp
        val settings = runCatching { app?.settingsRepository?.settingsFlow?.first() }.getOrNull()
        val isWifi = app?.aiMediaService?.isWifiConnected() ?: false

        val discovered = mutableListOf<NewEpisodeItem>()
        val updatedSubs = mutableListOf<SubscribedChannel>()

        for (sub in currentSubs) {
            val entries = fetchFeed(sub.channelId, sub.name).getOrNull()
            if (entries.isNullOrEmpty()) {
                updatedSubs.add(sub.copy(lastCheckedAt = System.currentTimeMillis()))
                continue
            }
            val latest = entries.first()
            if (sub.lastSeenVideoId.isBlank()) {
                // First baseline sync: remember current latest without spamming old episodes.
                updatedSubs.add(
                    sub.copy(
                        name = latest.channelName.ifBlank { sub.name },
                        lastSeenVideoId = latest.videoId,
                        lastCheckedAt = System.currentTimeMillis()
                    )
                )
                continue
            }
            val freshEntries = entries.takeWhile { it.videoId != sub.lastSeenVideoId }.take(5)
            for (entry in freshEntries) {
                var arTitle = ""
                if (app != null &&
                    settings != null &&
                    settings.aiAutoTranslateTitles &&
                    app.aiMediaService.hasAnyConfiguredProvider(settings) &&
                    (!settings.aiWifiOnly || isWifi) &&
                    !SrtProcessor.looksArabic(entry.title)
                ) {
                    arTitle = app.aiMediaService.translateTitle(
                        mediaKey = entry.url,
                        rawTitle = entry.title,
                        settings = settings,
                        force = false
                    ).getOrDefault("")
                }
                val item = NewEpisodeItem(
                    videoId = entry.videoId,
                    channelId = sub.channelId,
                    channelName = entry.channelName.ifBlank { sub.name },
                    title = entry.title,
                    arabicTitle = arTitle,
                    url = entry.url,
                    thumbnailUrl = entry.thumbnailUrl,
                    publishedAt = entry.publishedAt
                )
                discovered.add(item)

                if (sub.autoDownloadOnWifi && isWifi && app != null && settings != null) {
                    val cfg = DownloadConfig(
                        url = item.url,
                        mediaType = if (sub.audioOnly) MediaType.AUDIO else MediaType.VIDEO,
                        videoContainer = settings.defaultVideoContainer,
                        audioContainer = settings.defaultAudioContainer,
                        qualityPreset = settings.defaultQuality,
                        embedMetadata = settings.embedMetadata,
                        embedThumbnail = settings.embedThumbnail,
                        downloadSubtitles = settings.defaultDownloadSubtitles,
                        subtitleLangs = settings.defaultSubtitleLangs,
                        useSponsorBlock = settings.useSponsorBlock,
                        concurrentFragments = settings.concurrentFragments,
                        youtubeClient = settings.youtubeClient,
                        downloadEngine = settings.downloadEngine,
                        preventRedownload = settings.preventRedownload,
                        organizeByChannel = settings.organizeByChannel,
                        speedLimitKBps = settings.speedLimitKBps
                    )
                    app.downloadManager.enqueueDownload(
                        cfg,
                        MediaPreview(
                            url = item.url,
                            title = item.arabicTitle.ifBlank { item.title },
                            uploader = item.channelName,
                            durationSeconds = 0L,
                            thumbnailUrl = item.thumbnailUrl
                        )
                    )
                }
            }
            updatedSubs.add(
                sub.copy(
                    name = latest.channelName.ifBlank { sub.name },
                    lastSeenVideoId = latest.videoId,
                    lastCheckedAt = System.currentTimeMillis()
                )
            )
        }

        saveChannels(updatedSubs)
        if (discovered.isNotEmpty()) {
            val merged = (discovered + _newEpisodes.value)
                .distinctBy { it.videoId }
                .take(80)
            saveEpisodes(merged)
            if (notify) {
                discovered.take(3).forEach { postNewEpisodeNotification(it) }
            }
        }
        Result.success(discovered)
    }

    private fun resolveChannelId(input: String): String? {
        YouTubeRssParser.extractChannelIdFromHtmlOrUrl(input)?.let { return it }
        if (!input.startsWith("http", ignoreCase = true)) {
            val handleUrl = if (input.startsWith("@")) "https://www.youtube.com/$input" else return null
            return fetchHtmlForChannelId(handleUrl)
        }
        return fetchHtmlForChannelId(input)
    }

    private fun fetchHtmlForChannelId(urlStr: String): String? = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 12_000
            instanceFollowRedirects = true
            setRequestProperty(
                "User-Agent",
                "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/126.0.0.0 Mobile Safari/537.36"
            )
            setRequestProperty("Accept-Language", "en-US,en;q=0.9")
        }
        try {
            val finalUrl = conn.url?.toString().orEmpty()
            YouTubeRssParser.extractChannelIdFromHtmlOrUrl(finalUrl)?.let { return@runCatching it }
            val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val sb = StringBuilder()
                val buf = CharArray(8192)
                var total = 0
                while (total < 280_000) {
                    val read = reader.read(buf)
                    if (read <= 0) break
                    sb.append(buf, 0, read)
                    total += read
                }
                sb.toString()
            }
            YouTubeRssParser.extractChannelIdFromHtmlOrUrl(html)
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun fetchFeed(channelId: String, fallbackName: String): Result<List<RssVideoEntry>> = runCatching {
        val feedUrl = "https://www.youtube.com/feeds/videos.xml?channel_id=$channelId"
        val conn = (URL(feedUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", "VeloDL/4.0 RSS-Checker")
        }
        try {
            val xml = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (conn.responseCode !in 200..299) {
                throw IllegalStateException("RSS HTTP ${conn.responseCode}")
            }
            YouTubeRssParser.parseAtomFeed(xml, fallbackName)
        } finally {
            conn.disconnect()
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "حلقات القنوات الجديدة",
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = "إشعارات عند نشر حلقات جديدة في القنوات المتابَعة"
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun postNewEpisodeNotification(item: NewEpisodeItem) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val displayTitle = item.arabicTitle.ifBlank { item.title }
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_EPISODES, true)
        }
        val openPending = PendingIntent.getActivity(
            context,
            item.videoId.hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dlVideoIntent = Intent(context, ChannelActionReceiver::class.java).apply {
            action = ACTION_DOWNLOAD_VIDEO
            putExtra(EXTRA_VIDEO_URL, item.url)
            putExtra(EXTRA_VIDEO_TITLE, displayTitle)
            putExtra(EXTRA_CHANNEL_NAME, item.channelName)
            putExtra(EXTRA_THUMB_URL, item.thumbnailUrl)
            putExtra(EXTRA_NOTIF_ID, item.videoId.hashCode())
        }
        val dlVideoPending = PendingIntent.getBroadcast(
            context,
            (item.videoId + "_v").hashCode(),
            dlVideoIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val dlAudioIntent = Intent(context, ChannelActionReceiver::class.java).apply {
            action = ACTION_DOWNLOAD_AUDIO
            putExtra(EXTRA_VIDEO_URL, item.url)
            putExtra(EXTRA_VIDEO_TITLE, displayTitle)
            putExtra(EXTRA_CHANNEL_NAME, item.channelName)
            putExtra(EXTRA_THUMB_URL, item.thumbnailUrl)
            putExtra(EXTRA_NOTIF_ID, item.videoId.hashCode())
        }
        val dlAudioPending = PendingIntent.getBroadcast(
            context,
            (item.videoId + "_a").hashCode(),
            dlAudioIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("حلقة جديدة • ${item.channelName}")
            .setContentText(displayTitle)
            .setStyle(NotificationCompat.BigTextStyle().bigText(displayTitle))
            .setContentIntent(openPending)
            .setAutoCancel(true)
            .addAction(0, "تحميل فيديو", dlVideoPending)
            .addAction(0, "تحميل صوت", dlAudioPending)
            .build()

        runCatching {
            NotificationManagerCompat.from(context).notify(item.videoId.hashCode(), notif)
        }
    }

    private fun saveChannels(list: List<SubscribedChannel>) {
        _channels.value = list
        runCatching { subsFile.writeText(json.encodeToString(list)) }
    }

    private fun saveEpisodes(list: List<NewEpisodeItem>) {
        _newEpisodes.value = list
        runCatching { episodesFile.writeText(json.encodeToString(list)) }
    }

    private fun loadChannels(): List<SubscribedChannel> {
        if (!subsFile.exists()) return emptyList()
        return runCatching { json.decodeFromString<List<SubscribedChannel>>(subsFile.readText()) }
            .getOrDefault(emptyList())
    }

    private fun loadEpisodes(): List<NewEpisodeItem> {
        if (!episodesFile.exists()) return emptyList()
        return runCatching { json.decodeFromString<List<NewEpisodeItem>>(episodesFile.readText()) }
            .getOrDefault(emptyList())
    }

    companion object {
        const val CHANNEL_ID = "velodl_channel_updates"
        const val JOB_ID = 4401
        const val EXTRA_OPEN_EPISODES = "extra_open_episodes"
        const val ACTION_DOWNLOAD_VIDEO = "com.velodl.app.ACTION_EPISODE_DOWNLOAD_VIDEO"
        const val ACTION_DOWNLOAD_AUDIO = "com.velodl.app.ACTION_EPISODE_DOWNLOAD_AUDIO"
        const val EXTRA_VIDEO_URL = "extra_video_url"
        const val EXTRA_VIDEO_TITLE = "extra_video_title"
        const val EXTRA_CHANNEL_NAME = "extra_channel_name"
        const val EXTRA_THUMB_URL = "extra_thumb_url"
        const val EXTRA_NOTIF_ID = "extra_notif_id"

        fun schedulePeriodicCheck(context: Context, intervalHours: Int, wifiOnly: Boolean) {
            val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
            if (intervalHours <= 0) {
                scheduler.cancel(JOB_ID)
                return
            }
            val periodMs = intervalHours.coerceIn(1, 24) * 3_600_000L
            val networkType = if (wifiOnly) JobInfo.NETWORK_TYPE_UNMETERED else JobInfo.NETWORK_TYPE_ANY
            val job = JobInfo.Builder(JOB_ID, ComponentName(context, ChannelCheckJobService::class.java))
                .setRequiredNetworkType(networkType)
                .setPeriodic(periodMs)
                .setPersisted(false)
                .build()
            runCatching { scheduler.schedule(job) }
        }
    }
}

class ChannelCheckJobService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartJob(params: JobParameters?): Boolean {
        val app = applicationContext as? VeloDLApp ?: return false
        scope.launch {
            runCatching { app.channelSubscriptionManager.checkAllChannels(notify = true) }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = false
}

class ChannelActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val url = intent.getStringExtra(ChannelSubscriptionManager.EXTRA_VIDEO_URL) ?: return
        val title = intent.getStringExtra(ChannelSubscriptionManager.EXTRA_VIDEO_TITLE).orEmpty().ifBlank { "حلقة جديدة" }
        val channel = intent.getStringExtra(ChannelSubscriptionManager.EXTRA_CHANNEL_NAME).orEmpty()
        val thumb = intent.getStringExtra(ChannelSubscriptionManager.EXTRA_THUMB_URL)
        val notifId = intent.getIntExtra(ChannelSubscriptionManager.EXTRA_NOTIF_ID, 0)
        val audioOnly = intent.action == ChannelSubscriptionManager.ACTION_DOWNLOAD_AUDIO
        if (notifId != 0) {
            runCatching { NotificationManagerCompat.from(context).cancel(notifId) }
        }
        val app = context.applicationContext as? VeloDLApp ?: return
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val s = app.settingsRepository.settingsFlow.first()
                val cfg = DownloadConfig(
                    url = url,
                    mediaType = if (audioOnly) MediaType.AUDIO else MediaType.VIDEO,
                    videoContainer = s.defaultVideoContainer,
                    audioContainer = s.defaultAudioContainer,
                    qualityPreset = if (audioOnly) QualityPreset.BEST else s.defaultQuality,
                    embedMetadata = s.embedMetadata,
                    embedThumbnail = s.embedThumbnail,
                    downloadSubtitles = s.defaultDownloadSubtitles,
                    subtitleLangs = s.defaultSubtitleLangs,
                    useSponsorBlock = s.useSponsorBlock,
                    concurrentFragments = s.concurrentFragments,
                    youtubeClient = s.youtubeClient,
                    downloadEngine = s.downloadEngine,
                    preventRedownload = s.preventRedownload,
                    organizeByChannel = s.organizeByChannel,
                    speedLimitKBps = s.speedLimitKBps
                )
                app.downloadManager.enqueueDownload(
                    cfg,
                    MediaPreview(url = url, title = title, uploader = channel, durationSeconds = 0L, thumbnailUrl = thumb)
                )
            } finally {
                pending.finish()
            }
        }
    }
}
