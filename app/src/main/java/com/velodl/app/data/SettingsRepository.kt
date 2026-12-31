package com.velodl.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "velodl_settings")

class SettingsRepository(private val context: Context) {

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val VIDEO_CONTAINER = stringPreferencesKey("video_container")
        val AUDIO_CONTAINER = stringPreferencesKey("audio_container")
        val DEFAULT_QUALITY = stringPreferencesKey("default_quality")
        val EMBED_METADATA = booleanPreferencesKey("embed_metadata")
        val EMBED_THUMBNAIL = booleanPreferencesKey("embed_thumbnail")
        val DOWNLOAD_SUBTITLES = booleanPreferencesKey("download_subtitles")
        val SUBTITLE_LANGS = stringPreferencesKey("subtitle_langs")
        val SPONSOR_BLOCK = booleanPreferencesKey("sponsor_block")
        val AUTO_UPDATE_YTDLP = booleanPreferencesKey("auto_update_ytdlp")
        val ADBLOCK = booleanPreferencesKey("adblock")
        val AUTO_SYNC_COOKIES = booleanPreferencesKey("auto_sync_cookies")
        val WIFI_ONLY = booleanPreferencesKey("wifi_only")
        val FLOATING_OVERLAY = booleanPreferencesKey("floating_overlay")
        val MAX_CONCURRENT_DOWNLOADS = intPreferencesKey("max_concurrent_downloads")
        val CONCURRENT_FRAGMENTS = intPreferencesKey("concurrent_fragments")
        val YOUTUBE_CLIENT = stringPreferencesKey("youtube_client")
        val DOWNLOAD_ENGINE = stringPreferencesKey("download_engine")
        val COOKIES = stringPreferencesKey("cookies")
        val CLIPBOARD_LINK_DETECTION = booleanPreferencesKey("clipboard_link_detection")
        val PREVENT_REDOWNLOAD = booleanPreferencesKey("prevent_redownload")
        val ORGANIZE_BY_CHANNEL = booleanPreferencesKey("organize_by_channel")
        val LAST_DISMISSED_CLIPBOARD_URL = stringPreferencesKey("last_dismissed_clipboard_url")
        val VAULT_PIN_HASH = stringPreferencesKey("vault_pin_hash")
        val WHATSAPP_TREE_URI = stringPreferencesKey("whatsapp_tree_uri")
        val LIBRARY_TREE_URI = stringPreferencesKey("library_tree_uri")
        val CUSTOM_PWA_APPS = stringPreferencesKey("custom_pwa_apps")
        val SPEED_LIMIT_KBPS = intPreferencesKey("speed_limit_kbps")
        val ONBOARDING_SEEN = booleanPreferencesKey("onboarding_seen")
        val AUTO_PLAY_NEXT = booleanPreferencesKey("auto_play_next")
        val AUTO_ADVANCE_SECONDS = intPreferencesKey("auto_advance_seconds")
        val SEEK_STEP_SECONDS = intPreferencesKey("seek_step_seconds")
        val REMEMBER_PLAYBACK_SPEED = booleanPreferencesKey("remember_playback_speed")
        val AI_PROVIDER_MODE = stringPreferencesKey("ai_provider_mode")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val GROQ_MODEL = stringPreferencesKey("groq_model")
        val OPENCODE_BASE_URL = stringPreferencesKey("opencode_base_url")
        val OPENCODE_MODEL = stringPreferencesKey("opencode_model")
        val AI_AUTO_TRANSLATE_TITLES = booleanPreferencesKey("ai_auto_translate_titles")
        val AI_AUTO_TRANSLATE_SRT = booleanPreferencesKey("ai_auto_translate_srt")
        val AI_PHYSICAL_RENAME_ON_DISK = booleanPreferencesKey("ai_physical_rename_on_disk")
        val AI_AUTO_ORGANIZE_ON_DOWNLOAD = booleanPreferencesKey("ai_auto_organize_on_download")
        val AI_CHAT_AUTO_DOWNLOAD = booleanPreferencesKey("ai_chat_auto_download")
        val AI_FREE_MODELS_ONLY = booleanPreferencesKey("ai_free_models_only")
        val AI_WIFI_ONLY = booleanPreferencesKey("ai_wifi_only")
        val CHANNEL_CHECK_HOURS = intPreferencesKey("channel_check_hours")
        val CHANNEL_CHECK_WIFI_ONLY = booleanPreferencesKey("channel_check_wifi_only")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        val customApps = prefs[Keys.CUSTOM_PWA_APPS]?.let { raw ->
            runCatching { json.decodeFromString<List<PwaApp>>(raw) }.getOrNull()
        } ?: emptyList()

        AppSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.DARK,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
            defaultVideoContainer = prefs[Keys.VIDEO_CONTAINER]?.let {
                runCatching { VideoContainer.valueOf(it) }.getOrNull()
            } ?: VideoContainer.MP4,
            defaultAudioContainer = prefs[Keys.AUDIO_CONTAINER]?.let {
                runCatching { AudioContainer.valueOf(it) }.getOrNull()
            } ?: AudioContainer.MP3,
            defaultQuality = prefs[Keys.DEFAULT_QUALITY]?.let {
                runCatching { QualityPreset.valueOf(it) }.getOrNull()
            } ?: QualityPreset.HD_720,
            embedMetadata = prefs[Keys.EMBED_METADATA] ?: true,
            embedThumbnail = prefs[Keys.EMBED_THUMBNAIL] ?: true,
            defaultDownloadSubtitles = prefs[Keys.DOWNLOAD_SUBTITLES] ?: false,
            defaultSubtitleLangs = prefs[Keys.SUBTITLE_LANGS]?.replace(".*", "")?.takeIf { it.isNotBlank() } ?: "ar,en",
            useSponsorBlock = prefs[Keys.SPONSOR_BLOCK] ?: false,
            autoUpdateYtDlp = prefs[Keys.AUTO_UPDATE_YTDLP] ?: true,
            adBlockEnabled = prefs[Keys.ADBLOCK] ?: true,
            autoSyncBrowserCookies = prefs[Keys.AUTO_SYNC_COOKIES] ?: true,
            wifiOnly = prefs[Keys.WIFI_ONLY] ?: false,
            floatingOverlayEnabled = prefs[Keys.FLOATING_OVERLAY] ?: false,
            maxConcurrentDownloads = (prefs[Keys.MAX_CONCURRENT_DOWNLOADS] ?: 6).let {
                if (it <= 0) 0 else it.coerceIn(1, 20)
            },
            concurrentFragments = (prefs[Keys.CONCURRENT_FRAGMENTS] ?: 4).coerceIn(1, 8),
            youtubeClient = prefs[Keys.YOUTUBE_CLIENT]?.let {
                runCatching { YouTubeClientMode.valueOf(it) }.getOrNull()
            } ?: YouTubeClientMode.AUTO,
            downloadEngine = prefs[Keys.DOWNLOAD_ENGINE]?.let {
                runCatching { DownloadEngine.valueOf(it) }.getOrNull()
            } ?: DownloadEngine.ARIA2C,
            cookiesContent = prefs[Keys.COOKIES] ?: "",
            clipboardLinkDetection = prefs[Keys.CLIPBOARD_LINK_DETECTION] ?: true,
            preventRedownload = prefs[Keys.PREVENT_REDOWNLOAD] ?: true,
            organizeByChannel = prefs[Keys.ORGANIZE_BY_CHANNEL] ?: true,
            lastDismissedClipboardUrl = prefs[Keys.LAST_DISMISSED_CLIPBOARD_URL] ?: "",
            vaultPinHash = prefs[Keys.VAULT_PIN_HASH] ?: "",
            whatsappTreeUri = prefs[Keys.WHATSAPP_TREE_URI] ?: "",
            libraryTreeUri = prefs[Keys.LIBRARY_TREE_URI] ?: "",
            customPwaApps = customApps,
            speedLimitKBps = (prefs[Keys.SPEED_LIMIT_KBPS] ?: 0).coerceAtLeast(0),
            onboardingSeen = prefs[Keys.ONBOARDING_SEEN] ?: false,
            autoPlayNext = prefs[Keys.AUTO_PLAY_NEXT] ?: true,
            autoAdvanceSeconds = (prefs[Keys.AUTO_ADVANCE_SECONDS] ?: 5).coerceIn(2, 15),
            seekStepSeconds = (prefs[Keys.SEEK_STEP_SECONDS] ?: 10).coerceIn(5, 60),
            rememberPlaybackSpeed = prefs[Keys.REMEMBER_PLAYBACK_SPEED] ?: false,
            aiProviderMode = prefs[Keys.AI_PROVIDER_MODE] ?: "AUTO",
            geminiModel = prefs[Keys.GEMINI_MODEL]
                ?.takeIf { it.isNotBlank() && it !in com.velodl.app.ai.AiClient.RETIRED_GEMINI_MODELS }
                ?: com.velodl.app.ai.AiClient.DEFAULT_GEMINI_MODEL,
            groqModel = prefs[Keys.GROQ_MODEL]
                ?.takeIf { it.isNotBlank() && it !in com.velodl.app.ai.AiClient.RETIRED_GROQ_MODELS }
                ?: com.velodl.app.ai.AiClient.DEFAULT_GROQ_MODEL,
            opencodeBaseUrl = prefs[Keys.OPENCODE_BASE_URL]
                ?.takeIf { it.isNotBlank() }
                ?: com.velodl.app.ai.AiClient.DEFAULT_OPENCODE_BASE_URL,
            opencodeModel = prefs[Keys.OPENCODE_MODEL]
                ?.takeIf { it.isNotBlank() }
                ?: com.velodl.app.ai.AiClient.DEFAULT_OPENCODE_MODEL,
            aiAutoTranslateTitles = prefs[Keys.AI_AUTO_TRANSLATE_TITLES] ?: false,
            aiAutoTranslateSrt = prefs[Keys.AI_AUTO_TRANSLATE_SRT] ?: false,
            aiPhysicalRenameOnDisk = prefs[Keys.AI_PHYSICAL_RENAME_ON_DISK] ?: true,
            aiAutoOrganizeOnDownload = prefs[Keys.AI_AUTO_ORGANIZE_ON_DOWNLOAD] ?: true,
            aiChatAutoDownload = prefs[Keys.AI_CHAT_AUTO_DOWNLOAD] ?: false,
            aiFreeModelsOnly = prefs[Keys.AI_FREE_MODELS_ONLY] ?: true,
            aiWifiOnly = prefs[Keys.AI_WIFI_ONLY] ?: true,
            channelCheckHours = (prefs[Keys.CHANNEL_CHECK_HOURS] ?: 6).let { if (it <= 0) 0 else it.coerceIn(1, 24) },
            channelCheckWifiOnly = prefs[Keys.CHANNEL_CHECK_WIFI_ONLY] ?: true
        )
    }

    suspend fun updateThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun updateDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun updateDefaultVideoContainer(container: VideoContainer) {
        context.dataStore.edit { it[Keys.VIDEO_CONTAINER] = container.name }
    }

    suspend fun updateDefaultAudioContainer(container: AudioContainer) {
        context.dataStore.edit { it[Keys.AUDIO_CONTAINER] = container.name }
    }

    suspend fun updateDefaultQuality(preset: QualityPreset) {
        context.dataStore.edit { it[Keys.DEFAULT_QUALITY] = preset.name }
    }

    suspend fun updateEmbedMetadata(enabled: Boolean) {
        context.dataStore.edit { it[Keys.EMBED_METADATA] = enabled }
    }

    suspend fun updateEmbedThumbnail(enabled: Boolean) {
        context.dataStore.edit { it[Keys.EMBED_THUMBNAIL] = enabled }
    }

    suspend fun updateDefaultDownloadSubtitles(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DOWNLOAD_SUBTITLES] = enabled }
    }

    suspend fun updateDefaultSubtitleLangs(langs: String) {
        context.dataStore.edit { it[Keys.SUBTITLE_LANGS] = langs.replace(".*", "").trim().ifBlank { "ar,en" } }
    }

    suspend fun updateSponsorBlock(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SPONSOR_BLOCK] = enabled }
    }

    suspend fun updateAutoUpdateYtDlp(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_UPDATE_YTDLP] = enabled }
    }

    suspend fun updateAdBlock(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ADBLOCK] = enabled }
    }

    suspend fun updateAutoSyncBrowserCookies(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_SYNC_COOKIES] = enabled }
    }

    suspend fun updateWifiOnly(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WIFI_ONLY] = enabled }
    }

    suspend fun updateFloatingOverlay(enabled: Boolean) {
        context.dataStore.edit { it[Keys.FLOATING_OVERLAY] = enabled }
    }

    suspend fun updateMaxConcurrentDownloads(count: Int) {
        val normalized = if (count <= 0) 0 else count.coerceIn(1, 20)
        context.dataStore.edit { it[Keys.MAX_CONCURRENT_DOWNLOADS] = normalized }
    }

    suspend fun updateConcurrentFragments(count: Int) {
        context.dataStore.edit { it[Keys.CONCURRENT_FRAGMENTS] = count.coerceIn(1, 8) }
    }

    suspend fun updateYoutubeClient(mode: YouTubeClientMode) {
        context.dataStore.edit { it[Keys.YOUTUBE_CLIENT] = mode.name }
    }

    suspend fun updateDownloadEngine(engine: DownloadEngine) {
        context.dataStore.edit { it[Keys.DOWNLOAD_ENGINE] = engine.name }
    }

    suspend fun updateCookies(content: String) {
        context.dataStore.edit { it[Keys.COOKIES] = content }
    }

    suspend fun updateClipboardLinkDetection(enabled: Boolean) {
        context.dataStore.edit { it[Keys.CLIPBOARD_LINK_DETECTION] = enabled }
    }

    suspend fun updatePreventRedownload(enabled: Boolean) {
        context.dataStore.edit { it[Keys.PREVENT_REDOWNLOAD] = enabled }
    }

    suspend fun updateOrganizeByChannel(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ORGANIZE_BY_CHANNEL] = enabled }
    }

    suspend fun updateLastDismissedClipboardUrl(url: String) {
        context.dataStore.edit { it[Keys.LAST_DISMISSED_CLIPBOARD_URL] = url }
    }

    suspend fun updateVaultPinHash(hash: String) {
        context.dataStore.edit { it[Keys.VAULT_PIN_HASH] = hash }
    }

    suspend fun updateWhatsappTreeUri(uri: String) {
        context.dataStore.edit { it[Keys.WHATSAPP_TREE_URI] = uri }
    }

    suspend fun updateLibraryTreeUri(uri: String) {
        context.dataStore.edit { it[Keys.LIBRARY_TREE_URI] = uri }
    }

    suspend fun updateSpeedLimitKBps(kbps: Int) {
        context.dataStore.edit { it[Keys.SPEED_LIMIT_KBPS] = kbps.coerceAtLeast(0) }
    }

    suspend fun updateOnboardingSeen(seen: Boolean) {
        context.dataStore.edit { it[Keys.ONBOARDING_SEEN] = seen }
    }

    suspend fun updateAutoPlayNext(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_PLAY_NEXT] = enabled }
    }

    suspend fun updateAutoAdvanceSeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.AUTO_ADVANCE_SECONDS] = seconds.coerceIn(2, 15) }
    }

    suspend fun updateSeekStepSeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.SEEK_STEP_SECONDS] = seconds.coerceIn(5, 60) }
    }

    suspend fun updateRememberPlaybackSpeed(enabled: Boolean) {
        context.dataStore.edit { it[Keys.REMEMBER_PLAYBACK_SPEED] = enabled }
    }

    suspend fun updateAiProviderMode(mode: String) {
        context.dataStore.edit { it[Keys.AI_PROVIDER_MODE] = mode }
    }

    suspend fun updateGeminiModel(model: String) {
        context.dataStore.edit { it[Keys.GEMINI_MODEL] = model.trim().ifBlank { com.velodl.app.ai.AiClient.DEFAULT_GEMINI_MODEL } }
    }

    suspend fun updateGroqModel(model: String) {
        context.dataStore.edit { it[Keys.GROQ_MODEL] = model.trim().ifBlank { com.velodl.app.ai.AiClient.DEFAULT_GROQ_MODEL } }
    }

    suspend fun updateOpenCodeBaseUrl(url: String) {
        context.dataStore.edit { it[Keys.OPENCODE_BASE_URL] = com.velodl.app.ai.AiClient.normalizeBaseUrl(url) }
    }

    suspend fun updateOpenCodeModel(model: String) {
        context.dataStore.edit { it[Keys.OPENCODE_MODEL] = model.trim().ifBlank { com.velodl.app.ai.AiClient.DEFAULT_OPENCODE_MODEL } }
    }

    suspend fun updateAiAutoOrganizeOnDownload(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AI_AUTO_ORGANIZE_ON_DOWNLOAD] = enabled }
    }

    suspend fun updateAiChatAutoDownload(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AI_CHAT_AUTO_DOWNLOAD] = enabled }
    }

    suspend fun updateAiFreeModelsOnly(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AI_FREE_MODELS_ONLY] = enabled }
    }

    suspend fun updateAiAutoTranslateTitles(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AI_AUTO_TRANSLATE_TITLES] = enabled }
    }

    suspend fun updateAiAutoTranslateSrt(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AI_AUTO_TRANSLATE_SRT] = enabled }
    }

    suspend fun updateAiWifiOnly(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AI_WIFI_ONLY] = enabled }
    }

    suspend fun updateAiPhysicalRenameOnDisk(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AI_PHYSICAL_RENAME_ON_DISK] = enabled }
    }

    suspend fun updateChannelCheckHours(hours: Int) {
        val normalized = if (hours <= 0) 0 else hours.coerceIn(1, 24)
        context.dataStore.edit { it[Keys.CHANNEL_CHECK_HOURS] = normalized }
    }

    suspend fun updateChannelCheckWifiOnly(enabled: Boolean) {
        context.dataStore.edit { it[Keys.CHANNEL_CHECK_WIFI_ONLY] = enabled }
    }

    suspend fun saveCustomPwaApps(apps: List<PwaApp>) {
        context.dataStore.edit { it[Keys.CUSTOM_PWA_APPS] = json.encodeToString(apps) }
    }
}
