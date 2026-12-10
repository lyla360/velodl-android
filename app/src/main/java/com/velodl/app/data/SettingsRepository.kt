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

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "velodl_settings")

class SettingsRepository(private val context: Context) {

    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val VIDEO_CONTAINER = stringPreferencesKey("video_container")
        val AUDIO_CONTAINER = stringPreferencesKey("audio_container")
        val DEFAULT_QUALITY = stringPreferencesKey("default_quality")
        val EMBED_METADATA = booleanPreferencesKey("embed_metadata")
        val EMBED_THUMBNAIL = booleanPreferencesKey("embed_thumbnail")
        val SPONSOR_BLOCK = booleanPreferencesKey("sponsor_block")
        val AUTO_UPDATE_YTDLP = booleanPreferencesKey("auto_update_ytdlp")
        val CONCURRENT_FRAGMENTS = intPreferencesKey("concurrent_fragments")
        val YOUTUBE_CLIENT = stringPreferencesKey("youtube_client")
        val COOKIES = stringPreferencesKey("cookies")
    }

    val settingsFlow: Flow<AppSettings> = context.dataStore.data.map { prefs ->
        AppSettings(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() }
                ?: ThemeMode.SYSTEM,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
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
            useSponsorBlock = prefs[Keys.SPONSOR_BLOCK] ?: false,
            autoUpdateYtDlp = prefs[Keys.AUTO_UPDATE_YTDLP] ?: true,
            concurrentFragments = (prefs[Keys.CONCURRENT_FRAGMENTS] ?: 4).coerceIn(1, 8),
            youtubeClient = prefs[Keys.YOUTUBE_CLIENT]?.let {
                runCatching { YouTubeClientMode.valueOf(it) }.getOrNull()
            } ?: YouTubeClientMode.AUTO,
            cookiesContent = prefs[Keys.COOKIES] ?: ""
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

    suspend fun updateSponsorBlock(enabled: Boolean) {
        context.dataStore.edit { it[Keys.SPONSOR_BLOCK] = enabled }
    }

    suspend fun updateAutoUpdateYtDlp(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_UPDATE_YTDLP] = enabled }
    }

    suspend fun updateConcurrentFragments(count: Int) {
        context.dataStore.edit { it[Keys.CONCURRENT_FRAGMENTS] = count.coerceIn(1, 8) }
    }

    suspend fun updateYoutubeClient(mode: YouTubeClientMode) {
        context.dataStore.edit { it[Keys.YOUTUBE_CLIENT] = mode.name }
    }

    suspend fun updateCookies(content: String) {
        context.dataStore.edit { it[Keys.COOKIES] = content }
    }
}
