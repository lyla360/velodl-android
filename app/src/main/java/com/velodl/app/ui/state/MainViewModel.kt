package com.velodl.app.ui.state

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.velodl.app.BuildConfig
import com.velodl.app.VeloDLApp
import com.velodl.app.ai.AiChatIntent
import com.velodl.app.ai.AiChatMessage
import com.velodl.app.ai.AiMediaMeta
import com.velodl.app.ai.AiProvider
import com.velodl.app.ai.AiSearchResult
import com.velodl.app.ai.AiUsageStats
import com.velodl.app.ai.LibraryMoveProposal
import com.velodl.app.data.AppSettings
import com.velodl.app.data.AudioContainer
import com.velodl.app.data.DownloadConfig
import com.velodl.app.data.DownloadEngine
import com.velodl.app.data.DownloadStatus
import com.velodl.app.data.DownloadTask
import com.velodl.app.data.MediaPreview
import com.velodl.app.data.MediaType
import com.velodl.app.data.PlaylistEntry
import com.velodl.app.data.PwaApp
import com.velodl.app.data.QualityPreset
import com.velodl.app.data.StatusMediaItem
import com.velodl.app.data.ThemeMode
import com.velodl.app.data.VaultFileItem
import com.velodl.app.data.VideoContainer
import com.velodl.app.data.YouTubeClientMode
import com.velodl.app.engine.AppUpdateInfo
import com.velodl.app.engine.AppUpdater
import com.velodl.app.engine.AudioPlayerState
import com.velodl.app.engine.FastPreviewFetcher
import com.velodl.app.engine.LocalAudioConverter
import com.velodl.app.engine.LocalLibrary
import com.velodl.app.engine.LocalMediaItem
import com.velodl.app.engine.VaultManager
import com.velodl.app.engine.WhatsAppStatusManager
import com.velodl.app.engine.YtDlpEngine
import com.velodl.app.service.FloatingOverlayService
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
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class DownloadSheetState(
    val isOpen: Boolean = false,
    val url: String = "",
    val isFetching: Boolean = false,
    val preview: MediaPreview? = null,
    val fetchError: String? = null,
    val videoContainer: VideoContainer = VideoContainer.MP4,
    val trimEnabled: Boolean = false,
    val trimStartSec: Long = 0L,
    val trimEndSec: Long = 60L,
    val embedMetadata: Boolean = true,
    val embedThumbnail: Boolean = true,
    val downloadSubtitles: Boolean = false,
    val subtitleLangs: String = "ar,en",
    val useSponsorBlock: Boolean = false,
    val downloadPlaylist: Boolean = false,
    val customArgs: String = ""
)

data class PlaylistPickerState(
    val isOpen: Boolean = false,
    val urlInput: String = "",
    val playlistTitle: String = "",
    val isLoading: Boolean = false,
    val entries: List<PlaylistEntry> = emptyList(),
    val selectedQuality: QualityPreset = QualityPreset.HD_720,
    val selectedAudioContainer: AudioContainer = AudioContainer.MP3,
    val selectedAudioBitrate: Int? = 128,
    val downloadSubtitles: Boolean = false,
    val error: String? = null
)

private val SUPPORTED_VIDEO_HOSTS = listOf(
    "youtube.com", "youtu.be", "tiktok.com", "instagram.com",
    "facebook.com", "fb.watch", "x.com", "twitter.com",
    "soundcloud.com", "vimeo.com", "reddit.com", "dailymotion.com",
    "twitch.tv", "bilibili.com"
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as VeloDLApp
    private val settingsRepo = app.settingsRepository
    private val engine = app.ytDlpEngine
    private val downloadManager = app.downloadManager
    private val audioPlayer = app.audioPlayer

    val settings: StateFlow<AppSettings> = settingsRepo.settingsFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AppSettings()
    )

    val tasks: StateFlow<List<DownloadTask>> = downloadManager.tasks
    val audioPlayerState: StateFlow<AudioPlayerState> = audioPlayer.state

    private val _searchInput = MutableStateFlow("")
    val searchInput: StateFlow<String> = _searchInput.asStateFlow()

    private val _clipboardDetectedUrl = MutableStateFlow<String?>(null)
    val clipboardDetectedUrl: StateFlow<String?> = _clipboardDetectedUrl.asStateFlow()

    // Standalone YouTube PWA URL state
    private val _youtubePwaUrl = MutableStateFlow("https://m.youtube.com")
    val youtubePwaUrl: StateFlow<String> = _youtubePwaUrl.asStateFlow()

    private val _youtubeLoadTrigger = MutableStateFlow(0)
    val youtubeLoadTrigger: StateFlow<Int> = _youtubeLoadTrigger.asStateFlow()

    // Active standalone PWA app (opened from More or Music)
    private val _activeStandalonePwa = MutableStateFlow<PwaApp?>(null)
    val activeStandalonePwa: StateFlow<PwaApp?> = _activeStandalonePwa.asStateFlow()

    private val _sheetState = MutableStateFlow(DownloadSheetState())
    val sheetState: StateFlow<DownloadSheetState> = _sheetState.asStateFlow()

    private val _playlistState = MutableStateFlow(PlaylistPickerState())
    val playlistState: StateFlow<PlaylistPickerState> = _playlistState.asStateFlow()

    private val _vaultFiles = MutableStateFlow<List<VaultFileItem>>(emptyList())
    val vaultFiles: StateFlow<List<VaultFileItem>> = _vaultFiles.asStateFlow()

    private val _isVaultUnlocked = MutableStateFlow(false)
    val isVaultUnlocked: StateFlow<Boolean> = _isVaultUnlocked.asStateFlow()

    private val _statuses = MutableStateFlow<List<StatusMediaItem>>(emptyList())
    val statuses: StateFlow<List<StatusMediaItem>> = _statuses.asStateFlow()

    private val _isConvertingAudio = MutableStateFlow(false)
    val isConvertingAudio: StateFlow<Boolean> = _isConvertingAudio.asStateFlow()

    private val _ytDlpVersion = MutableStateFlow("جاري الفحص...")
    val ytDlpVersion: StateFlow<String> = _ytDlpVersion.asStateFlow()

    private val _isUpdatingEngine = MutableStateFlow(false)
    val isUpdatingEngine: StateFlow<Boolean> = _isUpdatingEngine.asStateFlow()

    private val _messages = MutableSharedFlow<String>()
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private var fetchJob: Job? = null
    private var fastFetchJob: Job? = null
    @Volatile
    private var activePreviewProcessId: String? = null
    private val previewCache = ConcurrentHashMap<String, MediaPreview>()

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
                    if (currentSettings.wifiOnly && !downloadManager.isStrictWifiConnected()) {
                        return@runCatching
                    }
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

    fun updateDetectedClipboardUrl(raw: String?) {
        if (raw.isNullOrBlank()) return
        if (!settings.value.clipboardLinkDetection) return
        val match = Regex("""https?://\S+""").find(raw)?.value
            ?.trimEnd('.', ',', ')', ']', '}', '"', '\'', '»')
            ?.takeIf { it.isNotBlank() }
            ?: return
        if (match == _clipboardDetectedUrl.value) return
        if (match == settings.value.lastDismissedClipboardUrl) return
        if (!isSupportedVideoUrl(match)) return
        _clipboardDetectedUrl.value = match
    }

    fun dismissClipboardSuggestion() {
        val url = _clipboardDetectedUrl.value
        _clipboardDetectedUrl.value = null
        if (!url.isNullOrBlank()) {
            viewModelScope.launch { settingsRepo.updateLastDismissedClipboardUrl(url) }
        }
    }

    private fun isSupportedVideoUrl(url: String): Boolean {
        val host = Uri.parse(url).host?.lowercase()?.removePrefix("www.") ?: return false
        return SUPPORTED_VIDEO_HOSTS.any { host == it || host.endsWith(".$it") }
    }

    fun looksLikeUrl(input: String): Boolean {
        val t = input.trim()
        return t.startsWith("http://", ignoreCase = true) ||
            t.startsWith("https://", ignoreCase = true) ||
            (t.contains('.') && !t.contains(' '))
    }

    fun submitSearchOrUrl(onOpenYouTubeTab: () -> Unit) {
        val raw = _searchInput.value.trim()
        if (raw.isBlank()) return
        if (looksLikeUrl(raw)) {
            val normalized = if (raw.startsWith("http", ignoreCase = true)) raw else "https://$raw"
            if (normalized.contains("list=", ignoreCase = true) || normalized.contains("/playlist", ignoreCase = true)) {
                openPlaylistPicker(normalized)
            } else {
                openDownloadSheet(normalized)
            }
        } else {
            val encoded = Uri.encode(raw)
            _youtubePwaUrl.value = "https://m.youtube.com/results?search_query=$encoded"
            _youtubeLoadTrigger.update { it + 1 }
            onOpenYouTubeTab()
        }
    }

    fun onYouTubeUrlChanged(url: String) {
        if (url.isNotBlank()) _youtubePwaUrl.value = url
    }

    fun launchStandalonePwa(pwa: PwaApp) {
        _activeStandalonePwa.value = pwa
    }

    fun closeStandalonePwa() {
        _activeStandalonePwa.value = null
    }

    fun installCustomPwa(name: String, rawUrl: String) {
        val cleanName = name.trim().ifBlank { "موقع مخصص" }
        val normalized = if (rawUrl.trim().startsWith("http", ignoreCase = true)) {
            rawUrl.trim()
        } else {
            "https://${rawUrl.trim()}"
        }
        val badge = cleanName.take(2).uppercase()
        val colors = listOf(0xFF7C3AED, 0xFF0EA5E9, 0xFF10B981, 0xFFF59E0B, 0xFFEC4899)
        val appItem = PwaApp(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            badge = badge,
            url = normalized,
            accentHex = colors.random(),
            isCustom = true
        )
        viewModelScope.launch {
            val updated = settings.value.customPwaApps + appItem
            settingsRepo.saveCustomPwaApps(updated)
            emitMessage("تم تثبيت $cleanName كتطبيق PWA داخل VeloDL")
        }
    }

    fun removeCustomPwa(id: String) {
        viewModelScope.launch {
            val updated = settings.value.customPwaApps.filterNot { it.id == id }
            settingsRepo.saveCustomPwaApps(updated)
        }
    }

    fun handleSharedText(rawText: String) {
        val urlRegex = Regex("""https?://\S+""")
        val extracted = urlRegex.find(rawText)?.value ?: rawText.trim()
        if (extracted.isNotBlank()) {
            _searchInput.value = extracted
            if (extracted.contains("/playlist", ignoreCase = true)) {
                openPlaylistPicker(extracted)
            } else {
                openDownloadSheet(extracted)
            }
        }
    }

    // Download Quality + Trimmer Bottom Sheet (Instant 2-stage preview + cancellable yt-dlp!)
    fun openDownloadSheet(url: String, initialTitle: String? = null) {
        val cleanUrl = url.trim()
        if (cleanUrl.isBlank()) {
            emitMessage("الرجاء إدخال رابط فيديو أولاً")
            return
        }
        val lower = cleanUrl.lowercase().trimEnd('/')
        if (lower == "https://www.tiktok.com/foryou" ||
            lower == "https://m.tiktok.com/foryou" ||
            lower == "https://www.tiktok.com" ||
            lower == "https://www.tiktok.com/following"
        ) {
            emitMessage("شغّل الفيديو أولاً أو اضغط «مشاركة ← نسخ الرابط» لالتقاط رابط الفيديو المحدد")
            return
        }

        val isPurePlaylist = cleanUrl.contains("/playlist", ignoreCase = true)
        if (isPurePlaylist) {
            openPlaylistPicker(cleanUrl)
            return
        }

        cancelActivePreviewProcess()

        val currentSettings = settings.value
        val cached = previewCache[cleanUrl]
        val instantStub = cached ?: FastPreviewFetcher.buildInstantLocalStub(cleanUrl, initialTitle)
        val initialDur = (cached?.durationSeconds ?: 60L).coerceAtLeast(10L)

        _sheetState.value = DownloadSheetState(
            isOpen = true,
            url = cleanUrl,
            isFetching = cached == null,
            preview = instantStub,
            fetchError = null,
            videoContainer = currentSettings.defaultVideoContainer,
            trimEnabled = false,
            trimStartSec = 0L,
            trimEndSec = initialDur,
            embedMetadata = currentSettings.embedMetadata,
            embedThumbnail = currentSettings.embedThumbnail,
            downloadSubtitles = currentSettings.defaultDownloadSubtitles,
            subtitleLangs = currentSettings.defaultSubtitleLangs,
            useSponsorBlock = currentSettings.useSponsorBlock,
            downloadPlaylist = false
        )

        if (cached != null) return

        // Stage 1 (~250ms): Lightweight HTTP oEmbed preview (zero Python startup delay!)
        fastFetchJob = viewModelScope.launch {
            val fast = FastPreviewFetcher.fetchFastOEmbed(cleanUrl)
            if (fast != null) {
                _sheetState.update { st ->
                    if (st.url != cleanUrl) st
                    else if (st.preview != null && st.preview.formats.isNotEmpty()) st
                    else st.copy(preview = fast)
                }
            }
        }

        // Stage 2 (background, instantly cancellable): Full yt-dlp duration + format size estimates
        val pid = "preview_${UUID.randomUUID()}"
        activePreviewProcessId = pid
        fetchJob = viewModelScope.launch {
            val result = engine.fetchPreview(
                url = cleanUrl,
                cookiesContent = currentSettings.cookiesContent,
                autoSyncBrowserCookies = currentSettings.autoSyncBrowserCookies,
                youtubeClient = currentSettings.youtubeClient,
                processId = pid
            )
            if (activePreviewProcessId == pid) activePreviewProcessId = null
            result.fold(
                onSuccess = { preview ->
                    previewCache[cleanUrl] = preview
                    val dur = preview.durationSeconds.coerceAtLeast(10L)
                    _sheetState.update { st ->
                        if (st.url != cleanUrl) st
                        else st.copy(
                            isFetching = false,
                            preview = preview,
                            fetchError = null,
                            trimStartSec = 0L,
                            trimEndSec = dur
                        )
                    }
                },
                onFailure = { error ->
                    _sheetState.update { st ->
                        if (st.url != cleanUrl) st
                        else st.copy(
                            isFetching = false,
                            // Don't show scary error if fast preview already succeeded or user cancelled
                            fetchError = if (st.preview != null) null else engine.extractReadableError(error.message)
                        )
                    }
                }
            )
        }
    }

    private fun cancelActivePreviewProcess() {
        fastFetchJob?.cancel()
        fetchJob?.cancel()
        activePreviewProcessId?.let { pid ->
            engine.cancel(pid)
            activePreviewProcessId = null
        }
    }

    fun dismissDownloadSheet() {
        cancelActivePreviewProcess()
        _sheetState.update { it.copy(isOpen = false) }
    }

    fun setSheetVideoContainer(c: VideoContainer) = _sheetState.update { it.copy(videoContainer = c) }
    fun toggleSheetTrim(v: Boolean) = _sheetState.update { it.copy(trimEnabled = v) }
    fun setSheetTrimRange(startSec: Long, endSec: Long) = _sheetState.update {
        it.copy(trimStartSec = startSec.coerceAtLeast(0L), trimEndSec = endSec.coerceAtLeast(startSec + 1L))
    }
    fun toggleSheetEmbedMetadata(v: Boolean) = _sheetState.update { it.copy(embedMetadata = v) }
    fun toggleSheetEmbedThumbnail(v: Boolean) = _sheetState.update { it.copy(embedThumbnail = v) }
    fun toggleSheetSubtitles(v: Boolean) = _sheetState.update { it.copy(downloadSubtitles = v) }
    fun setSheetSubtitleLangs(v: String) = _sheetState.update { it.copy(subtitleLangs = v) }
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
            trimStartSec = if (st.trimEnabled) st.trimStartSec else null,
            trimEndSec = if (st.trimEnabled) st.trimEndSec else null,
            embedMetadata = st.embedMetadata,
            embedThumbnail = st.embedThumbnail,
            useSponsorBlock = st.useSponsorBlock,
            downloadPlaylist = st.downloadPlaylist,
            concurrentFragments = appSettings.concurrentFragments,
            youtubeClient = appSettings.youtubeClient,
            customArgs = st.customArgs,
            preventRedownload = appSettings.preventRedownload,
            organizeByChannel = appSettings.organizeByChannel
        )
        cancelActivePreviewProcess()
        downloadManager.enqueueDownload(config, st.preview)
        dismissDownloadSheet()
        emitMessage("بدأ تحميل الصوت في الخلفية (${container.label})")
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
            trimStartSec = if (st.trimEnabled) st.trimStartSec else null,
            trimEndSec = if (st.trimEnabled) st.trimEndSec else null,
            embedMetadata = st.embedMetadata,
            embedThumbnail = st.embedThumbnail,
            downloadSubtitles = st.downloadSubtitles,
            subtitleLangs = st.subtitleLangs,
            useSponsorBlock = st.useSponsorBlock,
            downloadPlaylist = st.downloadPlaylist,
            concurrentFragments = appSettings.concurrentFragments,
            youtubeClient = appSettings.youtubeClient,
            customArgs = st.customArgs,
            preventRedownload = appSettings.preventRedownload,
            organizeByChannel = appSettings.organizeByChannel
        )
        cancelActivePreviewProcess()
        downloadManager.enqueueDownload(config, st.preview)
        dismissDownloadSheet()
        emitMessage("بدأ تحميل الفيديو في الخلفية (${preset.shortLabel})")
    }

    fun openPlaylistFromSheet() {
        val url = _sheetState.value.url
        dismissDownloadSheet()
        if (url.isNotBlank()) {
            openPlaylistPicker(url)
        }
    }

    // Playlist Item Picker
    fun openPlaylistPicker(initialUrl: String = "") {
        val s = settings.value
        _playlistState.value = PlaylistPickerState(
            isOpen = true,
            urlInput = initialUrl,
            playlistTitle = "",
            isLoading = false,
            entries = emptyList(),
            selectedQuality = s.defaultQuality,
            selectedAudioContainer = s.defaultAudioContainer,
            selectedAudioBitrate = 128,
            downloadSubtitles = s.defaultDownloadSubtitles,
            error = null
        )
        if (initialUrl.isNotBlank()) {
            loadPlaylistEntries(initialUrl)
        }
    }

    fun dismissPlaylistPicker() {
        _playlistState.update { it.copy(isOpen = false) }
    }

    fun onPlaylistUrlChange(v: String) = _playlistState.update { it.copy(urlInput = v, error = null) }

    fun setPlaylistQuality(q: QualityPreset) = _playlistState.update { it.copy(selectedQuality = q) }

    fun setPlaylistAudioOption(container: AudioContainer, bitrateKbps: Int?) = _playlistState.update {
        it.copy(selectedAudioContainer = container, selectedAudioBitrate = bitrateKbps)
    }

    fun togglePlaylistSubtitles() = _playlistState.update {
        it.copy(downloadSubtitles = !it.downloadSubtitles)
    }

    fun selectAllPlaylistItems(selectAll: Boolean) {
        _playlistState.update { st ->
            st.copy(entries = st.entries.map { it.copy(selected = selectAll) })
        }
    }

    fun loadPlaylistEntries(url: String = _playlistState.value.urlInput) {
        if (url.isBlank()) return
        viewModelScope.launch {
            _playlistState.update { it.copy(isLoading = true, error = null) }
            val s = settings.value
            val res = engine.fetchPlaylistEntries(
                url = url,
                cookiesContent = s.cookiesContent,
                autoSyncBrowserCookies = s.autoSyncBrowserCookies,
                youtubeClient = s.youtubeClient
            )
            res.fold(
                onSuccess = { fetched ->
                    _playlistState.update {
                        it.copy(
                            isLoading = false,
                            playlistTitle = fetched.title,
                            entries = fetched.entries
                        )
                    }
                },
                onFailure = { err ->
                    _playlistState.update {
                        it.copy(isLoading = false, error = engine.extractReadableError(err.message))
                    }
                }
            )
        }
    }

    fun togglePlaylistItem(index: Int) {
        _playlistState.update { st ->
            val mutable = st.entries.toMutableList()
            if (index in mutable.indices) {
                mutable[index] = mutable[index].copy(selected = !mutable[index].selected)
            }
            st.copy(entries = mutable)
        }
    }

    fun downloadSelectedPlaylist(audioOnly: Boolean) {
        val st = _playlistState.value
        val selected = st.entries.filter { it.selected }
        if (selected.isEmpty()) {
            emitMessage("اختر فيديو واحداً على الأقل")
            return
        }
        val s = settings.value
        val plLabel = st.playlistTitle.ifBlank { "Playlist" }
        selected.forEach { entry ->
            val cfg = DownloadConfig(
                url = entry.url,
                mediaType = if (audioOnly) MediaType.AUDIO else MediaType.VIDEO,
                videoContainer = s.defaultVideoContainer,
                audioContainer = st.selectedAudioContainer,
                audioBitrateKbps = if (audioOnly) st.selectedAudioBitrate else null,
                qualityPreset = st.selectedQuality,
                embedMetadata = s.embedMetadata,
                embedThumbnail = s.embedThumbnail,
                downloadSubtitles = st.downloadSubtitles && !audioOnly,
                subtitleLangs = s.defaultSubtitleLangs,
                useSponsorBlock = s.useSponsorBlock,
                concurrentFragments = s.concurrentFragments,
                youtubeClient = s.youtubeClient,
                preventRedownload = s.preventRedownload,
                organizeByChannel = s.organizeByChannel
            )
            downloadManager.enqueueDownload(
                cfg,
                MediaPreview(entry.url, entry.title, plLabel, entry.durationSeconds, null)
            )
        }
        dismissPlaylistPicker()
        val limitText = if (s.maxConcurrentDownloads <= 0) {
            "بلا حد متزامن"
        } else {
            "${s.maxConcurrentDownloads} في نفس الوقت"
        }
        if (s.wifiOnly && !downloadManager.isStrictWifiConnected()) {
            emitMessage("تمت إضافة ${selected.size} عناصر — بانتظار شبكة Wi-Fi للتحميل")
        } else {
            emitMessage("تمت إضافة ${selected.size} عناصر إلى طابور التحميل ($limitText)")
        }
    }

    // Local Video -> MP3 FFmpeg Converter
    fun convertLocalVideoToAudio(uri: Uri, targetFormat: AudioContainer = AudioContainer.MP3) {
        if (_isConvertingAudio.value) return
        viewModelScope.launch {
            _isConvertingAudio.value = true
            emitMessage("جاري تحويل الفيديو إلى ${targetFormat.label} عبر FFmpeg...")
            val res = LocalAudioConverter.convertVideoToAudio(app, uri, targetFormat, 320)
            _isConvertingAudio.value = false
            res.fold(
                onSuccess = { exported ->
                    downloadManager.addConvertedAudioRecord(exported, "FFmpeg • ${targetFormat.label} 320K")
                    emitMessage("تم التحويل والحفظ: ${exported.fileName}")
                },
                onFailure = { err ->
                    emitMessage(err.message ?: "فشل التحويل")
                }
            )
        }
    }

    // WhatsApp Status Saver
    fun refreshWhatsAppStatuses() {
        viewModelScope.launch {
            _statuses.value = WhatsAppStatusManager.loadStatuses(app, settings.value.whatsappTreeUri)
        }
    }

    fun saveWhatsAppTreeUri(uriString: String) {
        viewModelScope.launch {
            settingsRepo.updateWhatsappTreeUri(uriString)
            _statuses.value = WhatsAppStatusManager.loadStatuses(app, uriString)
            emitMessage("تم ربط مجلد حالات واتساب بنجاح")
        }
    }

    fun saveStatusMedia(item: StatusMediaItem) {
        viewModelScope.launch {
            val res = WhatsAppStatusManager.saveStatus(app, item)
            res.fold(
                onSuccess = { path -> emitMessage("تم حفظ الحالة في $path") },
                onFailure = { err -> emitMessage("فشل حفظ الحالة: ${err.message}") }
            )
        }
    }

    // Private Vault
    fun refreshVaultFiles() {
        viewModelScope.launch {
            _vaultFiles.value = VaultManager.listVaultFiles(app)
        }
    }

    fun verifyOrSetVaultPin(pin: String): Boolean {
        val clean = pin.trim()
        if (clean.length < 4) {
            emitMessage("يجب أن يكون الرمز 4 أرقام على الأقل")
            return false
        }
        val hashed = VaultManager.hashPin(clean)
        val savedHash = settings.value.vaultPinHash
        return if (savedHash.isBlank()) {
            viewModelScope.launch { settingsRepo.updateVaultPinHash(hashed) }
            _isVaultUnlocked.value = true
            refreshVaultFiles()
            emitMessage("تم تعيين رمز الخزنة وفتحها")
            true
        } else if (savedHash == hashed) {
            _isVaultUnlocked.value = true
            refreshVaultFiles()
            true
        } else {
            emitMessage("رمز PIN غير صحيح")
            false
        }
    }

    fun lockVault() {
        _isVaultUnlocked.value = false
    }

    fun moveTaskToVault(task: DownloadTask) {
        viewModelScope.launch {
            val res = VaultManager.moveTaskToVault(app, task)
            res.fold(
                onSuccess = {
                    downloadManager.deleteTask(task.id, deleteFile = false)
                    refreshVaultFiles()
                    emitMessage("تم نقل الملف إلى الخزنة الخاصة وإخفاؤه من المعرض 🔒")
                },
                onFailure = { err ->
                    emitMessage("تعذر النقل للخزنة: ${err.message}")
                }
            )
        }
    }

    fun restoreVaultFile(item: VaultFileItem) {
        viewModelScope.launch {
            val res = VaultManager.restoreFromVault(app, item)
            res.fold(
                onSuccess = {
                    refreshVaultFiles()
                    emitMessage("تمت استعادة الملف إلى Downloads/VeloDL")
                },
                onFailure = { err -> emitMessage("فشلت الاستعادة: ${err.message}") }
            )
        }
    }

    fun deleteVaultFile(item: VaultFileItem) {
        viewModelScope.launch {
            VaultManager.deleteVaultFile(item)
            refreshVaultFiles()
            emitMessage("تم حذف الملف من الخزنة")
        }
    }

    // Built-in Audio Mini-Player
    fun playInMiniPlayer(uriString: String?, filePath: String?, title: String) {
        val ok = audioPlayer.play(uriString, filePath, title)
        if (!ok) emitMessage("تعذر تشغيل هذا الملف الصوتي")
    }

    fun toggleAudioPlayPause() = audioPlayer.togglePlayPause()
    fun seekAudio(fraction: Float) = audioPlayer.seekTo(fraction)
    fun stopAudioPlayer() = audioPlayer.stop()

    // Display Over Other Apps (Floating Bubble)
    fun setFloatingOverlayEnabled(enable: Boolean): Boolean {
        if (enable && !Settings.canDrawOverlays(app)) {
            emitMessage("الرجاء منح صلاحية «العرض فوق التطبيقات الأخرى» أولاً")
            return false
        }
        viewModelScope.launch { settingsRepo.updateFloatingOverlay(enable) }
        val intent = Intent(app, FloatingOverlayService::class.java)
        if (enable) {
            runCatching { ContextCompat.startForegroundService(app, intent) }
            emitMessage("تم تفعيل الفقاعة العائمة فوق التطبيقات")
        } else {
            runCatching { app.stopService(intent) }
            emitMessage("تم إيقاف الفقاعة العائمة")
        }
        return true
    }

    // Local library: clips read back from the phone (Downloads/VeloDL + picked folder)
    private val _localLibrary = MutableStateFlow<List<LocalMediaItem>>(emptyList())
    val localLibrary: StateFlow<List<LocalMediaItem>> = _localLibrary.asStateFlow()

    private val _isScanningLibrary = MutableStateFlow(false)
    val isScanningLibrary: StateFlow<Boolean> = _isScanningLibrary.asStateFlow()

    /** Completed entries whose file was deleted/moved on the phone. */
    private val _missingTaskIds = MutableStateFlow<Set<String>>(emptySet())
    val missingTaskIds: StateFlow<Set<String>> = _missingTaskIds.asStateFlow()

    fun refreshLocalLibrary() {
        if (_isScanningLibrary.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isScanningLibrary.value = true
            try {
                val fromDownloads = LocalLibrary.scanDownloadFolder(app)
                val treeUri = settings.value.libraryTreeUri
                val fromPicked = if (treeUri.isNotBlank()) {
                    LocalLibrary.scanPickedFolder(app, treeUri)
                } else {
                    emptyList()
                }
                _localLibrary.value = LocalLibrary.mergeLibrary(fromDownloads, fromPicked)
                refreshMissingFiles()
            } finally {
                _isScanningLibrary.value = false
            }
        }
    }

    /** Re-checks which completed entries still have their file on the phone. */
    fun refreshMissingFiles() {
        viewModelScope.launch(Dispatchers.IO) {
            val missing = tasks.value
                .filter { it.status == DownloadStatus.COMPLETED }
                .filter { !LocalLibrary.taskFileExists(app, it) }
                .map { it.id }
                .toSet()
            _missingTaskIds.value = missing
        }
    }

    /** Saves the SAF folder the user picked (persistable permission already taken). */
    fun setLibraryTreeUri(uri: String) {
        viewModelScope.launch {
            settingsRepo.updateLibraryTreeUri(uri)
            emitMessage("تم ربط المجلد — غادي نقرا المقاطع منو مباشرة")
            // settings flow may not have emitted yet; scan with the new folder now.
            viewModelScope.launch(Dispatchers.IO) {
                val fromDownloads = LocalLibrary.scanDownloadFolder(app)
                val fromPicked = LocalLibrary.scanPickedFolder(app, uri)
                _localLibrary.value = LocalLibrary.mergeLibrary(fromDownloads, fromPicked)
            }
        }
    }

    // Downloads & Engine management
    fun cancelDownload(taskId: String) = downloadManager.cancelDownload(taskId)
    fun pauseDownload(taskId: String) = downloadManager.pauseDownload(taskId)
    fun pauseAllDownloads() = downloadManager.pauseAllActive()
    fun resumeAllDownloads() = downloadManager.resumeAllPaused()
    fun retryDownload(task: DownloadTask) = downloadManager.retryDownload(task)
    fun deleteTask(taskId: String, deleteFile: Boolean = false) = downloadManager.deleteTask(taskId, deleteFile)
    fun clearFinishedTasks() = downloadManager.clearFinished()

    // --- In-app updater (GitHub Releases; manual check from Settings + silent check on launch) ---
    private val _appUpdate = MutableStateFlow<AppUpdateInfo?>(null)
    val appUpdate: StateFlow<AppUpdateInfo?> = _appUpdate.asStateFlow()

    private val _isCheckingForUpdate = MutableStateFlow(false)
    val isCheckingForUpdate: StateFlow<Boolean> = _isCheckingForUpdate.asStateFlow()

    fun checkForAppUpdate(manual: Boolean) {
        if (_isCheckingForUpdate.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isCheckingForUpdate.value = true
            val latest = AppUpdater.fetchLatestRelease()
            _isCheckingForUpdate.value = false
            when {
                latest == null -> if (manual) emitMessage("تعذر التحقق من التحديثات — تحقق من الاتصال")
                AppUpdater.compareVersionNames(latest.latestVersion, BuildConfig.VERSION_NAME) > 0 ->
                    _appUpdate.value = latest
                manual -> emitMessage("أنت تستعمل آخر نسخة (${BuildConfig.VERSION_NAME})")
            }
        }
    }

    fun dismissAppUpdate() {
        _appUpdate.value = null
    }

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
    fun updateDefaultDownloadSubtitles(e: Boolean) = viewModelScope.launch { settingsRepo.updateDefaultDownloadSubtitles(e) }
    fun updateDefaultSubtitleLangs(langs: String) = viewModelScope.launch { settingsRepo.updateDefaultSubtitleLangs(langs) }
    fun updateDefaultSponsorBlock(e: Boolean) = viewModelScope.launch { settingsRepo.updateSponsorBlock(e) }
    fun updateAutoUpdateYtDlp(e: Boolean) = viewModelScope.launch { settingsRepo.updateAutoUpdateYtDlp(e) }
    fun updateAdBlock(e: Boolean) = viewModelScope.launch { settingsRepo.updateAdBlock(e) }
    fun updateAutoSyncBrowserCookies(e: Boolean) = viewModelScope.launch { settingsRepo.updateAutoSyncBrowserCookies(e) }
    fun updateWifiOnly(e: Boolean) = viewModelScope.launch { settingsRepo.updateWifiOnly(e) }
    fun updateMaxConcurrentDownloads(c: Int) = viewModelScope.launch { settingsRepo.updateMaxConcurrentDownloads(c) }
    fun updateConcurrentFragments(c: Int) = viewModelScope.launch { settingsRepo.updateConcurrentFragments(c) }
    fun updateYoutubeClient(m: YouTubeClientMode) = viewModelScope.launch { settingsRepo.updateYoutubeClient(m) }
    fun updateDownloadEngine(e: DownloadEngine) = viewModelScope.launch { settingsRepo.updateDownloadEngine(e) }
    fun updateClipboardLinkDetection(e: Boolean) = viewModelScope.launch { settingsRepo.updateClipboardLinkDetection(e) }
    fun updatePreventRedownload(e: Boolean) = viewModelScope.launch { settingsRepo.updatePreventRedownload(e) }
    fun updateOrganizeByChannel(e: Boolean) = viewModelScope.launch { settingsRepo.updateOrganizeByChannel(e) }
    fun updateCookies(content: String) = viewModelScope.launch {
        settingsRepo.updateCookies(content)
        emitMessage("تم حفظ ملف الـ Cookies")
    }
    fun updateSpeedLimitKBps(kbps: Int) = viewModelScope.launch { settingsRepo.updateSpeedLimitKBps(kbps) }
    fun setOnboardingSeen() = viewModelScope.launch { settingsRepo.updateOnboardingSeen(true) }

    // --- Video Player Settings ---
    fun updateAutoPlayNext(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateAutoPlayNext(enabled) }
    fun updateAutoAdvanceSeconds(seconds: Int) = viewModelScope.launch { settingsRepo.updateAutoAdvanceSeconds(seconds) }
    fun updateSeekStepSeconds(seconds: Int) = viewModelScope.launch { settingsRepo.updateSeekStepSeconds(seconds) }
    fun updateRememberPlaybackSpeed(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateRememberPlaybackSpeed(enabled) }

    // --- AI (Gemini & Groq) State & Actions ---
    val aiMetadata: StateFlow<Map<String, AiMediaMeta>> = app.aiMetadataStore.entries
    val aiUsage: StateFlow<AiUsageStats> = app.aiMetadataStore.usage

    private val _isAiBusy = MutableStateFlow(false)
    val isAiBusy: StateFlow<Boolean> = _isAiBusy.asStateFlow()

    private val _aiTestStatus = MutableStateFlow<String?>(null)
    val aiTestStatus: StateFlow<String?> = _aiTestStatus.asStateFlow()

    private val _fetchedGeminiModels = MutableStateFlow<List<String>>(emptyList())
    val fetchedGeminiModels: StateFlow<List<String>> = _fetchedGeminiModels.asStateFlow()

    private val _fetchedGroqModels = MutableStateFlow<List<String>>(emptyList())
    val fetchedGroqModels: StateFlow<List<String>> = _fetchedGroqModels.asStateFlow()

    private val _fetchedOpenCodeModels = MutableStateFlow<List<String>>(emptyList())
    val fetchedOpenCodeModels: StateFlow<List<String>> = _fetchedOpenCodeModels.asStateFlow()

    private val _chatMessages = MutableStateFlow(
        listOf(
            AiChatMessage(
                isUser = false,
                text = "أهلاً بك ✨ أنا مساعد VeloDL الذكي. قل لي مثلاً: «ابحث عن شرح Kotlin وحمّله» أو الصق رابطاً مباشراً أو اطلب «رتّب المكتبة»."
            )
        )
    )
    val chatMessages: StateFlow<List<AiChatMessage>> = _chatMessages.asStateFlow()

    private val _isChatBusy = MutableStateFlow(false)
    val isChatBusy: StateFlow<Boolean> = _isChatBusy.asStateFlow()

    private val _organizeProposals = MutableStateFlow<List<LibraryMoveProposal>>(emptyList())
    val organizeProposals: StateFlow<List<LibraryMoveProposal>> = _organizeProposals.asStateFlow()

    private val _isOrganizingLibrary = MutableStateFlow(false)
    val isOrganizingLibrary: StateFlow<Boolean> = _isOrganizingLibrary.asStateFlow()

    fun fetchAvailableModels(provider: AiProvider, keyOverride: String, baseUrlOverride: String = "") {
        if (_isAiBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isAiBusy.value = true
            _aiTestStatus.value = "جاري جلب النماذج المتاحة من ${provider.label}…"
            val res = app.aiClient.listAvailableModels(
                provider = provider,
                apiKeyOverride = keyOverride,
                baseUrlOverride = baseUrlOverride.ifBlank { settings.value.opencodeBaseUrl },
                freeOnly = settings.value.aiFreeModelsOnly
            )
            _isAiBusy.value = false
            res.fold(
                onSuccess = { models ->
                    if (models.isEmpty()) {
                        _aiTestStatus.value = "لم يتم العثور على نماذج نصية متاحة في الحساب"
                        return@fold
                    }
                    when (provider) {
                        AiProvider.GEMINI -> {
                            _fetchedGeminiModels.value = models
                            if (settings.value.geminiModel !in models) {
                                settingsRepo.updateGeminiModel(models.first())
                            }
                        }
                        AiProvider.GROQ -> {
                            _fetchedGroqModels.value = models
                            if (settings.value.groqModel !in models) {
                                settingsRepo.updateGroqModel(models.first())
                            }
                        }
                        AiProvider.OPENCODE -> {
                            _fetchedOpenCodeModels.value = models
                            if (settings.value.opencodeModel !in models) {
                                settingsRepo.updateOpenCodeModel(models.first())
                            }
                        }
                        AiProvider.AUTO -> Unit
                    }
                    val msg = "تم جلب ${models.size} نموذجاً من ${provider.label} ✅"
                    _aiTestStatus.value = msg
                    emitMessage(msg)
                },
                onFailure = { err ->
                    val m = "❌ ${err.message ?: "تعذر جلب النماذج"}"
                    _aiTestStatus.value = m
                    emitMessage(m)
                }
            )
        }
    }

    fun getSavedGeminiKey(): String = app.aiKeyStore.getGeminiKey()
    fun getSavedGroqKey(): String = app.aiKeyStore.getGroqKey()
    fun getSavedOpenCodeKey(): String = app.aiKeyStore.getOpenCodeKey()

    fun saveGeminiKey(key: String) {
        app.aiKeyStore.setGeminiKey(key)
        emitMessage(if (key.isBlank()) "تم مسح مفتاح Gemini" else "تم حفظ مفتاح Gemini مشفّراً على الجهاز")
    }

    fun saveGroqKey(key: String) {
        app.aiKeyStore.setGroqKey(key)
        emitMessage(if (key.isBlank()) "تم مسح مفتاح Groq" else "تم حفظ مفتاح Groq مشفّراً على الجهاز")
    }

    fun saveOpenCodeKey(key: String) {
        app.aiKeyStore.setOpenCodeKey(key)
        emitMessage(if (key.isBlank()) "تم مسح مفتاح OpenCode" else "تم حفظ مفتاح OpenCode مشفّراً على الجهاز")
    }

    fun updateAiProviderMode(mode: String) = viewModelScope.launch { settingsRepo.updateAiProviderMode(mode) }
    fun updateGeminiModel(model: String) = viewModelScope.launch { settingsRepo.updateGeminiModel(model) }
    fun updateGroqModel(model: String) = viewModelScope.launch { settingsRepo.updateGroqModel(model) }
    fun updateOpenCodeBaseUrl(url: String) = viewModelScope.launch { settingsRepo.updateOpenCodeBaseUrl(url) }
    fun updateOpenCodeModel(model: String) = viewModelScope.launch { settingsRepo.updateOpenCodeModel(model) }
    fun updateAiAutoTranslateTitles(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateAiAutoTranslateTitles(enabled) }
    fun updateAiAutoTranslateSrt(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateAiAutoTranslateSrt(enabled) }
    fun updateAiAutoOrganizeOnDownload(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateAiAutoOrganizeOnDownload(enabled) }
    fun updateAiChatAutoDownload(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateAiChatAutoDownload(enabled) }
    fun updateAiFreeModelsOnly(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateAiFreeModelsOnly(enabled) }
    fun updateAiWifiOnly(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateAiWifiOnly(enabled) }
    fun resetAiUsage() {
        app.aiMetadataStore.resetUsage()
        emitMessage("تم تصفير عدّاد استخدام الذكاء الاصطناعي")
    }

    fun testAiConnection(provider: AiProvider, keyOverride: String, model: String, baseUrlOverride: String = "") {
        if (_isAiBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isAiBusy.value = true
            _aiTestStatus.value = "جاري اختبار الاتصال…"
            val res = app.aiClient.testConnection(
                provider = provider,
                apiKeyOverride = keyOverride,
                model = model,
                baseUrlOverride = baseUrlOverride.ifBlank { settings.value.opencodeBaseUrl }
            )
            _isAiBusy.value = false
            res.fold(
                onSuccess = { msg ->
                    _aiTestStatus.value = "✅ $msg"
                    emitMessage(msg)
                },
                onFailure = { err ->
                    val m = err.message ?: "فشل الاتصال"
                    _aiTestStatus.value = "❌ $m"
                    emitMessage(m)
                }
            )
        }
    }

    fun clearAiChat() {
        _chatMessages.value = listOf(
            AiChatMessage(
                isUser = false,
                text = "تم مسح المحادثة. كيف أساعدك الآن؟"
            )
        )
    }

    fun sendAiChatMessage(userText: String) {
        val clean = userText.trim()
        if (clean.isBlank() || _isChatBusy.value) return
        _chatMessages.update { it + AiChatMessage(isUser = true, text = clean) }
        viewModelScope.launch(Dispatchers.IO) {
            _isChatBusy.value = true
            val fresh = settings.value
            val historySnapshot = _chatMessages.value
            val intentRes = app.aiMediaService.chatTurn(historySnapshot, clean, fresh)
            intentRes.fold(
                onSuccess = { intent ->
                    when (intent) {
                        is AiChatIntent.Search -> {
                            _chatMessages.update {
                                it + AiChatMessage(isUser = false, text = "${intent.reply}\n🔎 «${intent.query}»")
                            }
                            val searchRes = engine.searchYouTube(
                                query = intent.query,
                                limit = 5,
                                youtubeClient = fresh.youtubeClient,
                                cookiesContent = fresh.cookiesContent,
                                autoSyncBrowserCookies = fresh.autoSyncBrowserCookies
                            )
                            searchRes.fold(
                                onSuccess = { list ->
                                    if (list.isEmpty()) {
                                        _chatMessages.update {
                                            it + AiChatMessage(isUser = false, text = "لم أجد نتائج مطابقة. جرّب كلمات أوضح.")
                                        }
                                    } else {
                                        val auto = fresh.aiChatAutoDownload
                                        if (auto) {
                                            val first = list.first()
                                            enqueueFromAi(first, intent.audioOnly, intent.maxHeight, intent.withSubtitles)
                                            _chatMessages.update {
                                                it + AiChatMessage(
                                                    isUser = false,
                                                    text = "بدأ تحميل أول نتيجة تلقائياً ✅ (وإليك باقي النتائج):",
                                                    results = list
                                                )
                                            }
                                        } else {
                                            _chatMessages.update {
                                                it + AiChatMessage(
                                                    isUser = false,
                                                    text = "وجدت ${list.size} نتائج — اختر الفيديو للتحميل:",
                                                    results = list
                                                )
                                            }
                                        }
                                    }
                                },
                                onFailure = { err ->
                                    _chatMessages.update {
                                        it + AiChatMessage(isUser = false, text = "تعذر البحث عبر YouTube: ${err.message}")
                                    }
                                }
                            )
                        }
                        is AiChatIntent.DirectDownload -> {
                            val item = AiSearchResult(title = clean.take(60), url = intent.url)
                            enqueueFromAi(item, intent.audioOnly, intent.maxHeight, intent.withSubtitles)
                            _chatMessages.update {
                                it + AiChatMessage(isUser = false, text = "${intent.reply}\n⬇️ تمت إضافة الرابط إلى طابور التحميل.")
                            }
                        }
                        is AiChatIntent.OrganizeLibrary -> {
                            _chatMessages.update { it + AiChatMessage(isUser = false, text = intent.reply) }
                            requestLibraryOrganizationPreview()
                        }
                        is AiChatIntent.ReplyOnly -> {
                            _chatMessages.update { it + AiChatMessage(isUser = false, text = intent.reply) }
                        }
                    }
                },
                onFailure = { err ->
                    _chatMessages.update {
                        it + AiChatMessage(isUser = false, text = "⚠️ ${err.message ?: "تعذر الاتصال بالذكاء الاصطناعي"}")
                    }
                }
            )
            _isChatBusy.value = false
        }
    }

    fun downloadSearchResult(result: AiSearchResult) {
        enqueueFromAi(result, audioOnly = false, maxHeight = null, withSubtitles = false)
        emitMessage("تمت إضافة «${result.title.take(36)}» إلى التحميلات ⬇️")
    }

    private fun enqueueFromAi(
        result: AiSearchResult,
        audioOnly: Boolean,
        maxHeight: Int?,
        withSubtitles: Boolean
    ) {
        val s = settings.value
        val preset = when {
            maxHeight == null -> s.defaultQuality
            maxHeight >= 2160 -> QualityPreset.UHD_4K
            maxHeight >= 1440 -> QualityPreset.QHD_2K
            maxHeight >= 1080 -> QualityPreset.FHD_1080
            maxHeight >= 720 -> QualityPreset.HD_720
            maxHeight >= 480 -> QualityPreset.SD_480
            else -> QualityPreset.LOW_360
        }
        val mediaType = if (audioOnly) MediaType.AUDIO else MediaType.VIDEO
        val config = DownloadConfig(
            url = result.url,
            mediaType = mediaType,
            videoContainer = s.defaultVideoContainer,
            audioContainer = s.defaultAudioContainer,
            audioBitrateKbps = if (audioOnly) 192 else null,
            qualityPreset = preset,
            embedMetadata = s.embedMetadata,
            embedThumbnail = s.embedThumbnail,
            downloadSubtitles = withSubtitles || s.defaultDownloadSubtitles,
            subtitleLangs = s.defaultSubtitleLangs,
            useSponsorBlock = s.useSponsorBlock,
            concurrentFragments = s.concurrentFragments,
            youtubeClient = s.youtubeClient,
            preventRedownload = s.preventRedownload,
            organizeByChannel = s.organizeByChannel,
            speedLimitKBps = s.speedLimitKBps
        )
        val preview = MediaPreview(
            url = result.url,
            title = result.title,
            uploader = result.channel,
            durationSeconds = result.durationSeconds,
            thumbnailUrl = result.thumbnailUrl
        )
        downloadManager.enqueueDownload(config, preview)
    }

    fun requestLibraryOrganizationPreview() {
        if (_isOrganizingLibrary.value) return
        val items = _localLibrary.value
        if (items.isEmpty()) {
            emitMessage("المكتبة فارغة حالياً")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _isOrganizingLibrary.value = true
            emitMessage("✨ جاري تحليل الملفات واقتراح الترتيب الذكي…")
            val res = app.aiMediaService.proposeLibraryOrganization(items, settings.value)
            _isOrganizingLibrary.value = false
            res.fold(
                onSuccess = { proposals ->
                    if (proposals.isEmpty()) {
                        emitMessage("كل الملفات منظمة ومسمّاة بشكل ممتاز بالفعل ✅")
                    } else {
                        _organizeProposals.value = proposals
                    }
                },
                onFailure = { err ->
                    emitMessage(err.message ?: "تعذر تحليل المكتبة")
                }
            )
        }
    }

    fun dismissOrganizeProposals() {
        _organizeProposals.value = emptyList()
    }

    fun applyOrganizeProposals() {
        val proposals = _organizeProposals.value
        if (proposals.isEmpty()) return
        _organizeProposals.value = emptyList()
        viewModelScope.launch(Dispatchers.IO) {
            _isOrganizingLibrary.value = true
            var ok = 0
            val byUri = _localLibrary.value.associateBy { it.uriString }
            for (p in proposals) {
                val item = byUri[p.uriString] ?: continue
                if (LocalLibrary.moveAndRenameItem(app, item, p.targetFolder, p.newFileName)) {
                    ok += 1
                }
            }
            _isOrganizingLibrary.value = false
            refreshLocalLibrary()
            emitMessage("تم تنظيم وإعادة تسمية $ok / ${proposals.size} ملف بنجاح ✨")
        }
    }

    fun translateTitleWithAi(mediaKey: String, rawTitle: String) {
        if (_isAiBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isAiBusy.value = true
            emitMessage("جاري ترجمة العنوان للعربية ✨…")
            val res = app.aiMediaService.translateTitle(mediaKey, rawTitle, settings.value, force = true)
            _isAiBusy.value = false
            res.fold(
                onSuccess = { arabic -> emitMessage("تمت الترجمة: $arabic") },
                onFailure = { err -> emitMessage(err.message ?: "تعذرت ترجمة العنوان") }
            )
        }
    }

    fun translateBatchTitlesWithAi(items: List<Pair<String, String>>) {
        if (_isAiBusy.value || items.isEmpty()) return
        if (!app.aiMediaService.hasAnyConfiguredProvider(settings.value)) {
            emitMessage("أضف مفتاح Gemini أو Groq أولاً من الإعدادات")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _isAiBusy.value = true
            var okCount = 0
            val s = settings.value
            val targets = items.take(20)
            emitMessage("جاري ترجمة ${targets.size} عنواناً للعربية…")
            for ((key, rawTitle) in targets) {
                val res = app.aiMediaService.translateTitle(key, rawTitle, s, force = false)
                if (res.isSuccess) okCount += 1
            }
            _isAiBusy.value = false
            emitMessage("تمت ترجمة $okCount / ${targets.size} عنواناً بنجاح ✨")
        }
    }

    fun translateSubtitleWithAi(mediaKey: String, uriString: String?, filePath: String?, title: String) {
        if (_isAiBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isAiBusy.value = true
            emitMessage("جاري تجهيز وترجمة الترجمة للعربية…")
            val uri = uriString?.takeIf { it.isNotBlank() }?.let { runCatching { Uri.parse(it) }.getOrNull() }
            val res = app.aiMediaService.autoFindAndTranslateSubtitle(
                mediaKey = mediaKey,
                videoUri = uri,
                filePath = filePath,
                originalTitle = title,
                settings = settings.value
            )
            _isAiBusy.value = false
            res.fold(
                onSuccess = { emitMessage("تم حفظ الترجمة العربية (.ar.srt) ✨ وستعمل تلقائياً داخل المشغّل") },
                onFailure = { err -> emitMessage(err.message ?: "تعذرت ترجمة ملف الترجمة") }
            )
        }
    }

    /** Public snackbar entry point so screens don't need Toasts. */
    fun showMessage(text: String) = emitMessage(text)

    private fun emitMessage(text: String) {
        viewModelScope.launch { _messages.emit(text) }
    }
}
