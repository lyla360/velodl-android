package com.velodl.app.ui.state

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.velodl.app.VeloDLApp
import com.velodl.app.data.AppSettings
import com.velodl.app.data.AudioContainer
import com.velodl.app.data.DownloadConfig
import com.velodl.app.data.DownloadTask
import com.velodl.app.data.MediaPreview
import com.velodl.app.data.MediaType
import com.velodl.app.data.QualityPreset
import com.velodl.app.data.ThemeMode
import com.velodl.app.data.VideoContainer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val urlInput: String = "",
    val isFetchingInfo: Boolean = false,
    val preview: MediaPreview? = null,
    val fetchError: String? = null,
    val mediaType: MediaType = MediaType.VIDEO,
    val videoContainer: VideoContainer = VideoContainer.MP4,
    val audioContainer: AudioContainer = AudioContainer.M4A,
    val qualityPreset: QualityPreset = QualityPreset.FHD_1080,
    val selectedFormatId: String? = null,
    val embedMetadata: Boolean = true,
    val embedThumbnail: Boolean = true,
    val downloadSubtitles: Boolean = false,
    val useSponsorBlock: Boolean = false,
    val downloadPlaylist: Boolean = false,
    val useAria2c: Boolean = false,
    val customArgs: String = ""
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as VeloDLApp
    private val settingsRepo = app.settingsRepository
    private val engine = app.ytDlpEngine
    private val downloadManager = app.downloadManager

    val settings: StateFlow<AppSettings> = settingsRepo.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppSettings()
    )

    val tasks: StateFlow<List<DownloadTask>> = downloadManager.tasks

    private val _homeState = MutableStateFlow(HomeUiState())
    val homeState: StateFlow<HomeUiState> = _homeState.asStateFlow()

    private val _ytDlpVersion = MutableStateFlow("جاري الفحص...")
    val ytDlpVersion: StateFlow<String> = _ytDlpVersion.asStateFlow()

    private val _isUpdatingEngine = MutableStateFlow(false)
    val isUpdatingEngine: StateFlow<Boolean> = _isUpdatingEngine.asStateFlow()

    private val _messages = MutableSharedFlow<String>()
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    init {
        viewModelScope.launch {
            val s = settingsRepo.settingsFlow.first()
            _homeState.update {
                it.copy(
                    videoContainer = s.defaultVideoContainer,
                    audioContainer = s.defaultAudioContainer,
                    qualityPreset = s.defaultQuality,
                    embedMetadata = s.embedMetadata,
                    embedThumbnail = s.embedThumbnail,
                    useSponsorBlock = s.useSponsorBlock,
                    useAria2c = s.useAria2c
                )
            }
        }
        refreshEngineVersion()
    }

    fun refreshEngineVersion() {
        viewModelScope.launch(Dispatchers.IO) {
            if (!engine.isInitialized) {
                engine.init()
            }
            _ytDlpVersion.value = engine.getVersion()
        }
    }

    fun onUrlChange(newUrl: String) {
        _homeState.update {
            it.copy(
                urlInput = newUrl,
                fetchError = null,
                preview = if (newUrl.trim() != it.preview?.url) null else it.preview,
                selectedFormatId = if (newUrl.trim() != it.preview?.url) null else it.selectedFormatId
            )
        }
    }

    fun handleSharedText(rawText: String) {
        val urlRegex = Regex("""https?://\S+""")
        val extracted = urlRegex.find(rawText)?.value ?: rawText.trim()
        if (extracted.isNotBlank()) {
            onUrlChange(extracted)
            fetchPreview()
        }
    }

    fun fetchPreview() {
        val url = _homeState.value.urlInput.trim()
        if (url.isBlank()) {
            emitMessage("الرجاء إدخال رابط فيديو أولاً")
            return
        }
        viewModelScope.launch {
            _homeState.update {
                it.copy(isFetchingInfo = true, fetchError = null, selectedFormatId = null)
            }
            val cookies = settings.value.cookiesContent
            val result = engine.fetchPreview(url, cookies)
            result.fold(
                onSuccess = { preview ->
                    _homeState.update {
                        it.copy(
                            isFetchingInfo = false,
                            preview = preview,
                            fetchError = null
                        )
                    }
                },
                onFailure = { error ->
                    _homeState.update {
                        it.copy(
                            isFetchingInfo = false,
                            fetchError = error.message ?: "تعذر جلب معلومات الرابط"
                        )
                    }
                }
            )
        }
    }

    fun setMediaType(type: MediaType) {
        _homeState.update { it.copy(mediaType = type, selectedFormatId = null) }
    }

    fun setVideoContainer(container: VideoContainer) {
        _homeState.update { it.copy(videoContainer = container) }
    }

    fun setAudioContainer(container: AudioContainer) {
        _homeState.update { it.copy(audioContainer = container) }
    }

    fun setQualityPreset(preset: QualityPreset) {
        _homeState.update { it.copy(qualityPreset = preset, selectedFormatId = null) }
    }

    fun setSelectedFormatId(formatId: String?) {
        _homeState.update { it.copy(selectedFormatId = formatId) }
    }

    fun toggleEmbedMetadata(enabled: Boolean) {
        _homeState.update { it.copy(embedMetadata = enabled) }
    }

    fun toggleEmbedThumbnail(enabled: Boolean) {
        _homeState.update { it.copy(embedThumbnail = enabled) }
    }

    fun toggleSubtitles(enabled: Boolean) {
        _homeState.update { it.copy(downloadSubtitles = enabled) }
    }

    fun toggleSponsorBlock(enabled: Boolean) {
        _homeState.update { it.copy(useSponsorBlock = enabled) }
    }

    fun togglePlaylist(enabled: Boolean) {
        _homeState.update { it.copy(downloadPlaylist = enabled) }
    }

    fun toggleAria2c(enabled: Boolean) {
        _homeState.update { it.copy(useAria2c = enabled) }
    }

    fun setCustomArgs(args: String) {
        _homeState.update { it.copy(customArgs = args) }
    }

    fun startDownload(): Boolean {
        val state = _homeState.value
        val url = state.urlInput.trim()
        if (url.isBlank()) {
            emitMessage("الرجاء لصق رابط الفيديو أولاً")
            return false
        }

        val config = DownloadConfig(
            url = url,
            mediaType = state.mediaType,
            videoContainer = state.videoContainer,
            audioContainer = state.audioContainer,
            qualityPreset = state.qualityPreset,
            customFormatId = state.selectedFormatId,
            embedMetadata = state.embedMetadata,
            embedThumbnail = state.embedThumbnail,
            downloadSubtitles = state.downloadSubtitles,
            useSponsorBlock = state.useSponsorBlock,
            downloadPlaylist = state.downloadPlaylist,
            useAria2c = state.useAria2c,
            customArgs = state.customArgs
        )

        downloadManager.enqueueDownload(config, state.preview)
        emitMessage("تمت إضافة التحميل إلى الطابور")
        return true
    }

    fun cancelDownload(taskId: String) = downloadManager.cancelDownload(taskId)

    fun retryDownload(task: DownloadTask) = downloadManager.retryDownload(task)

    fun deleteTask(taskId: String, deleteFile: Boolean = false) {
        downloadManager.deleteTask(taskId, deleteFile)
    }

    fun clearFinishedTasks() = downloadManager.clearFinished()

    fun updateYtDlp(nightly: Boolean) {
        if (_isUpdatingEngine.value) return
        viewModelScope.launch {
            _isUpdatingEngine.value = true
            val result = engine.updateEngine(nightly)
            _isUpdatingEngine.value = false
            result.fold(
                onSuccess = { msg ->
                    _ytDlpVersion.value = engine.getVersion()
                    emitMessage(msg)
                },
                onFailure = { err ->
                    emitMessage("فشل التحديث: ${err.message ?: "خطأ غير معروف"}")
                }
            )
        }
    }

    fun getOutputPathDisplay(): String = engine.getOutputDirectory().absolutePath

    // Settings mutations
    fun updateThemeMode(mode: ThemeMode) = viewModelScope.launch { settingsRepo.updateThemeMode(mode) }
    fun updateDynamicColor(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateDynamicColor(enabled) }
    fun updateDefaultVideoContainer(c: VideoContainer) = viewModelScope.launch { settingsRepo.updateDefaultVideoContainer(c) }
    fun updateDefaultAudioContainer(c: AudioContainer) = viewModelScope.launch { settingsRepo.updateDefaultAudioContainer(c) }
    fun updateDefaultQuality(q: QualityPreset) = viewModelScope.launch { settingsRepo.updateDefaultQuality(q) }
    fun updateDefaultEmbedMetadata(e: Boolean) = viewModelScope.launch { settingsRepo.updateEmbedMetadata(e) }
    fun updateDefaultEmbedThumbnail(e: Boolean) = viewModelScope.launch { settingsRepo.updateEmbedThumbnail(e) }
    fun updateDefaultSponsorBlock(e: Boolean) = viewModelScope.launch { settingsRepo.updateSponsorBlock(e) }
    fun updateDefaultAria2c(e: Boolean) = viewModelScope.launch { settingsRepo.updateAria2c(e) }
    fun updateCookies(content: String) = viewModelScope.launch {
        settingsRepo.updateCookies(content)
        emitMessage("تم حفظ ملف الـ Cookies")
    }

    private fun emitMessage(text: String) {
        viewModelScope.launch { _messages.emit(text) }
    }
}
