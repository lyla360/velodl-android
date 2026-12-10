package com.velodl.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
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
        val ARIA2C = booleanPreferencesKey("aria2c")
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
            } ?: AudioContainer.M4A,
            defaultQuality = prefs[Keys.DEFAULT_QUALITY]?.let {
                runCatching { QualityPreset.valueOf(it) }.getOrNull()
            } ?: QualityPreset.FHD_1080,
            embedMetadata = prefs[Keys.EMBED_METADATA] ?: true,
            embedThumbnail = prefs[Keys.EMBED_THUMBNAIL] ?: true,
            useSponsorBlock = prefs[Keys.SPONSOR_BLOCK] ?: false,
            useAria2c = prefs[Keys.ARIA2C] ?: false,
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

    suspend fun updateAria2c(enabled: Boolean) {
        context.dataStore.edit { it[Keys.ARIA2C] = enabled }
    }

    suspend fun updateCookies(content: String) {
        context.dataStore.edit { it[Keys.COOKIES] = content }
    }
}
