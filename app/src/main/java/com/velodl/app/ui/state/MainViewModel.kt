package com.velodl.app.ui.state

import android.app.Application
import android.net.Uri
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
import com.velodl.app.data.YouTubeClientMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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

data class DownloadSheetState(
    val isOpen: Boolean = false,
    val url: String = "",
    val isFetching: Boolean = false,
    val preview: MediaPreview? = null,
    val fetchError: String? = null,
    val videoContainer: VideoContainer = VideoContainer.MP4,
    val embedMetadata: Boolean = true,
    val embedThumbnail: Boolean = true,
    val downloadSubtitles: Boolean = false,
    val useSponsorBlock: Boolean = false,
    val downloadPlaylist: Boolean = false,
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

    private val _searchInput = MutableStateFlow("")
    val searchInput: StateFlow<String> = _searchInput.asStateFlow()

    private val _browserUrl = MutableStateFlow("https://m.youtube.com")
    val browserUrl: StateFlow<String> = _browserUrl.asStateFlow()

    private val _browserLoadTrigger = MutableStateFlow(0)
    val browserLoadTrigger: StateFlow<Int> = _browserLoadTrigger.asStateFlow()

    private val _sheetState = MutableStateFlow(DownloadSheetState())
    val sheetState: StateFlow<DownloadSheetState> = _sheetState.asStateFlow()

    private val _ytDlpVersion = MutableStateFlow("جاري الفحص...")
    val ytDlpVersion: StateFlow<String> = _ytDlpVersion.asStateFlow()

    private val _isUpdatingEngine = MutableStateFlow(false)
    val isUpdatingEngine: StateFlow<Boolean> = _isUpdatingEngine.asStateFlow()

    private val _messages = MutableSharedFlow<String>()
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var fetchJob: Job? = null

    init {
        initializeAndAutoUpdateEngine()
    }

    private fun initializeAndAutoUpdateEngine() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                if (!engine.isInitialized) {
                    engine.init()
                }
                val currentVersion = engine.getVersion()
                _ytDlpVersion.value = currentVersion

                val currentSettings = settingsRepo.settingsFlow.first()
                if (currentSettings.autoUpdateYtDlp && engine.isVersionOutdated(currentVersion)) {
                    _isUpdatingEngine.value = true
                    val res = engine.updateEngine(nightly = false)
                    _isUpdatingEngine.value = false
                    res.onSuccess { msg ->
                        _ytDlpVersion.value = engine.getVersion()
                        emitMessage(msg)
                    }
                }
            }.onFailure {
                _isUpdatingEngine.value = false
                _ytDlpVersion.value = engine.getVersion()
            }
        }
    }

    fun onSearchInputChange(value: String) {
        _searchInput.value = value
    }

    fun looksLikeUrl(input: String): Boolean {
        val t = input.trim()
        return t.startsWith("http://", ignoreCase = true) ||
            t.startsWith("https://", ignoreCase = true) ||
            (t.contains('.') && !t.contains(' '))
    }

    fun submitSearchOrUrl(onOpenBrowser: () -> Unit) {
        val raw = _searchInput.value.trim()
        if (raw.isBlank()) return
        if (looksLikeUrl(raw)) {
            val normalized = if (raw.startsWith("http", ignoreCase = true)) raw else "https://$raw"
            openDownloadSheet(normalized)
        } else {
            val encoded = Uri.encode(raw)
            navigateBrowser("https://m.youtube.com/results?search_query=$encoded")
            onOpenBrowser()
        }
    }

    fun navigateBrowser(url: String) {
        _browserUrl.value = url
        _browserLoadTrigger.update { it + 1 }
    }

    fun onBrowserCurrentUrlChanged(url: String) {
        if (url.isNotBlank()) {
            _browserUrl.value = url
        }
    }

    fun handleSharedText(rawText: String) {
        val urlRegex = Regex("""https?://\S+""")
        val extracted = urlRegex.find(rawText)?.value ?: rawText.trim()
        if (extracted.isNotBlank()) {
            _searchInput.value = extracted
            openDownloadSheet(extracted)
        }
    }

    fun openDownloadSheet(url: String) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) {
            emitMessage("الرجاء إدخال رابط فيديو أولاً")
            return
        }
        val currentSettings = settings.value
        _sheetState.value = DownloadSheetState(
            isOpen = true,
            url = cleanUrl,
            isFetching = true,
            preview = null,
            fetchError = null,
            videoContainer = currentSettings.defaultVideoContainer,
            embedMetadata = currentSettings.embedMetadata,
            embedThumbnail = currentSettings.embedThumbnail,
            useSponsorBlock = currentSettings.useSponsorBlock,
            downloadPlaylist = cleanUrl.contains("list=", ignoreCase = true)
        )

        fetchJob?.cancel()
        fetchJob = viewModelScope.launch {
            val result = engine.fetchPreview(
                url = cleanUrl,
                cookiesContent = currentSettings.cookiesContent,
                youtubeClient = currentSettings.youtubeClient
            )
            result.fold(
                onSuccess = { preview ->
                    _sheetState.update {
                        it.copy(isFetching = false, preview = preview, fetchError = null)
                    }
                },
                onFailure = { error ->
                    _sheetState.update {
                        it.copy(
                            isFetching = false,
                            fetchError = engine.extractReadableError(error.message)
                        )
                    }
                }
            )
        }
    }

    fun dismissDownloadSheet() {
        fetchJob?.cancel()
        _sheetState.update { it.copy(isOpen = false) }
    }

    fun setSheetVideoContainer(c: VideoContainer) = _sheetState.update { it.copy(videoContainer = c) }
    fun toggleSheetEmbedMetadata(v: Boolean) = _sheetState.update { it.copy(embedMetadata = v) }
    fun toggleSheetEmbedThumbnail(v: Boolean) = _sheetState.update { it.copy(embedThumbnail = v) }
    fun toggleSheetSubtitles(v: Boolean) = _sheetState.update { it.copy(downloadSubtitles = v) }
    fun toggleSheetSponsorBlock(v: Boolean) = _sheetState.update { it.copy(useSponsorBlock = v) }
    fun toggleSheetPlaylist(v: Boolean) = _sheetState.update { it.copy(downloadPlaylist = v) }
    fun setSheetCustomArgs(v: String) = _sheetState.update { it.copy(customArgs = v) }

    fun startQuickAudioDownload(container: AudioContainer, bitrateKbps: Int? = null) {
        val st = _sheetState.value
        val appSettings = settings.value
        val config = DownloadConfig(
            url = st.url,
            mediaType = MediaType.AUDIO,
            audioContainer = container,
            audioBitrateKbps = bitrateKbps,
            embedMetadata = st.embedMetadata,
            embedThumbnail = st.embedThumbnail,
            useSponsorBlock = st.useSponsorBlock,
            downloadPlaylist = st.downloadPlaylist,
            concurrentFragments = appSettings.concurrentFragments,
            youtubeClient = appSettings.youtubeClient,
            customArgs = st.customArgs
        )
        downloadManager.enqueueDownload(config, st.preview)
        dismissDownloadSheet()
        emitMessage("بدأ تحميل الصوت (${container.label})")
    }

    fun startQuickVideoDownload(preset: QualityPreset, customFormatId: String? = null) {
        val st = _sheetState.value
        val appSettings = settings.value
        val config = DownloadConfig(
            url = st.url,
            mediaType = MediaType.VIDEO,
            videoContainer = st.videoContainer,
            qualityPreset = preset,
            customFormatId = customFormatId,
            embedMetadata = st.embedMetadata,
            embedThumbnail = st.embedThumbnail,
            downloadSubtitles = st.downloadSubtitles,
            useSponsorBlock = st.useSponsorBlock,
            downloadPlaylist = st.downloadPlaylist,
            concurrentFragments = appSettings.concurrentFragments,
            youtubeClient = appSettings.youtubeClient,
            customArgs = st.customArgs
        )
        downloadManager.enqueueDownload(config, st.preview)
        dismissDownloadSheet()
        emitMessage("بدأ تحميل الفيديو (${preset.shortLabel})")
    }

    fun cancelDownload(taskId: String) = downloadManager.cancelDownload(taskId)
    fun retryDownload(task: DownloadTask) = downloadManager.retryDownload(task)
    fun deleteTask(taskId: String, deleteFile: Boolean = false) = downloadManager.deleteTask(taskId, deleteFile)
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

    fun getOutputPathDisplay(): String = engine.getDisplaySaveFolder()

    // Settings mutations
    fun updateThemeMode(mode: ThemeMode) = viewModelScope.launch { settingsRepo.updateThemeMode(mode) }
    fun updateDynamicColor(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateDynamicColor(enabled) }
    fun updateDefaultVideoContainer(c: VideoContainer) = viewModelScope.launch { settingsRepo.updateDefaultVideoContainer(c) }
    fun updateDefaultAudioContainer(c: AudioContainer) = viewModelScope.launch { settingsRepo.updateDefaultAudioContainer(c) }
    fun updateDefaultQuality(q: QualityPreset) = viewModelScope.launch { settingsRepo.updateDefaultQuality(q) }
    fun updateDefaultEmbedMetadata(e: Boolean) = viewModelScope.launch { settingsRepo.updateEmbedMetadata(e) }
    fun updateDefaultEmbedThumbnail(e: Boolean) = viewModelScope.launch { settingsRepo.updateEmbedThumbnail(e) }
    fun updateDefaultSponsorBlock(e: Boolean) = viewModelScope.launch { settingsRepo.updateSponsorBlock(e) }
    fun updateAutoUpdateYtDlp(e: Boolean) = viewModelScope.launch { settingsRepo.updateAutoUpdateYtDlp(e) }
    fun updateConcurrentFragments(c: Int) = viewModelScope.launch { settingsRepo.updateConcurrentFragments(c) }
    fun updateYoutubeClient(m: YouTubeClientMode) = viewModelScope.launch { settingsRepo.updateYoutubeClient(m) }
    fun updateCookies(content: String) = viewModelScope.launch {
        settingsRepo.updateCookies(content)
        emitMessage("تم حفظ ملف الـ Cookies")
    }

    private fun emitMessage(text: String) {
        viewModelScope.launch { _messages.emit(text) }
    }
}
