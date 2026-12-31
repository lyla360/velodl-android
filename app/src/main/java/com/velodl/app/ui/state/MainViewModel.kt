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
import com.velodl.app.ai.AiLocalFilePreview
import com.velodl.app.ai.AiMediaMeta
import com.velodl.app.ai.AiPendingAction
import com.velodl.app.ai.AiProvider
import com.velodl.app.ai.AiSearchResult
import com.velodl.app.ai.AiUsageStats
import com.velodl.app.ai.LibraryMoveProposal
import com.velodl.app.ai.OrganizationRule
import com.velodl.app.ai.RenameUndoBatch
import com.velodl.app.ai.RenameUndoEntry
import com.velodl.app.ai.SrtProcessor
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
import com.velodl.app.engine.ChannelSubscriptionManager
import com.velodl.app.engine.FastPreviewFetcher
import com.velodl.app.engine.LocalAudioConverter
import com.velodl.app.engine.LocalLibrary
import com.velodl.app.engine.LocalMediaItem
import com.velodl.app.engine.NewEpisodeItem
import com.velodl.app.engine.SubscribedChannel
import com.velodl.app.engine.VaultManager
import com.velodl.app.engine.WebSearchClient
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
    val undoHistory: StateFlow<List<RenameUndoBatch>> = app.aiUndoAndRulesStore.undoHistory
    val orgRules: StateFlow<List<OrganizationRule>> = app.aiUndoAndRulesStore.rules
    val subscribedChannels: StateFlow<List<SubscribedChannel>> = app.channelSubscriptionManager.channels
    val newEpisodes: StateFlow<List<NewEpisodeItem>> = app.channelSubscriptionManager.newEpisodes

    private val _isCheckingChannels = MutableStateFlow(false)
    val isCheckingChannels: StateFlow<Boolean> = _isCheckingChannels.asStateFlow()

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
                text = "أهلاً بك ✨ أنا وكيل VeloDL الذكي. أقدر:\n• ترجمة العناوين الصينية/الأجنبية وتغيير أسماء الملفات فعلياً\n• البحث في مكتبتك أو YouTube أو الإنترنت\n• ترتيب ونقل الملفات وإنشاء مجلدات (مع معاينة وتراجع)\n• متابعة قنواتك وإشعارك عند نزول حلقات جديدة"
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
    fun updateAiPhysicalRenameOnDisk(enabled: Boolean) = viewModelScope.launch { settingsRepo.updateAiPhysicalRenameOnDisk(enabled) }
    fun updateChannelCheckHours(hours: Int) = viewModelScope.launch {
        settingsRepo.updateChannelCheckHours(hours)
        ChannelSubscriptionManager.schedulePeriodicCheck(app, hours, settings.value.channelCheckWifiOnly)
    }
    fun updateChannelCheckWifiOnly(enabled: Boolean) = viewModelScope.launch {
        settingsRepo.updateChannelCheckWifiOnly(enabled)
        ChannelSubscriptionManager.schedulePeriodicCheck(app, settings.value.channelCheckHours, enabled)
    }

    // --- Channel Subscriptions & New Episodes ---
    fun subscribeChannelByUrlOrName(urlOrHandle: String, fallbackName: String = "", autoDownloadOnWifi: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            emitMessage("جاري متابعة القناة…")
            val res = app.channelSubscriptionManager.subscribeByUrlOrId(urlOrHandle, fallbackName, autoDownloadOnWifi)
            res.fold(
                onSuccess = { sub -> emitMessage("تمت متابعة «${sub.name}» 🔔 ستصلك إشعارات الحلقات الجديدة") },
                onFailure = { err -> emitMessage(err.message ?: "تعذرت متابعة القناة") }
            )
        }
    }

    fun unsubscribeChannel(channelId: String) {
        app.channelSubscriptionManager.unsubscribe(channelId)
        emitMessage("تم إلغاء متابعة القناة")
    }

    fun toggleChannelAutoDownload(channelId: String, enabled: Boolean) {
        app.channelSubscriptionManager.toggleChannelAutoDownload(channelId, enabled)
    }

    fun checkNewEpisodesNow() {
        if (_isCheckingChannels.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isCheckingChannels.value = true
            val res = app.channelSubscriptionManager.checkAllChannels(notify = true)
            _isCheckingChannels.value = false
            res.fold(
                onSuccess = { list ->
                    emitMessage(
                        if (list.isEmpty()) "لا توجد حلقات جديدة حالياً"
                        else "تم العثور على ${list.size} حلقة جديدة 🔔"
                    )
                },
                onFailure = { err -> emitMessage(err.message ?: "تعذر فحص القنوات") }
            )
        }
    }

    fun markAllEpisodesRead() = app.channelSubscriptionManager.markAllEpisodesRead()
    fun dismissEpisode(videoId: String) = app.channelSubscriptionManager.removeEpisode(videoId)

    fun downloadNewEpisode(ep: NewEpisodeItem, audioOnly: Boolean = false) {
        enqueueFromAi(
            AiSearchResult(
                title = ep.arabicTitle.ifBlank { ep.title },
                url = ep.url,
                channel = ep.channelName,
                thumbnailUrl = ep.thumbnailUrl.ifBlank { null }
            ),
            audioOnly = audioOnly,
            maxHeight = null,
            withSubtitles = false
        )
        emitMessage("تمت إضافة «${ep.arabicTitle.ifBlank { ep.title }.take(34)}» إلى التحميلات ⬇️")
    }

    fun removeOrganizationRule(id: String) {
        app.aiUndoAndRulesStore.removeRule(id)
        emitMessage("تم حذف قاعدة الترتيب")
    }

    fun createLibraryFolder(folderName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = LocalLibrary.createSubFolder(folderName)
            emitMessage(if (ok) "تم إنشاء المجلد «$folderName» داخل Downloads/VeloDL" else "تعذر إنشاء المجلد")
            if (ok) refreshLocalLibrary()
        }
    }

    fun moveLibraryItemManual(item: LocalMediaItem, targetFolder: String, newName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val oldFolder = item.folderLabel.substringAfterLast('/').ifBlank { "VeloDL" }
            val oldAr = app.aiMetadataStore.getArabicTitle(item.uriString).orEmpty()
            val res = LocalLibrary.moveAndRenameItemDetailed(app, item, targetFolder, newName)
            if (res.success) {
                if (res.newUriString.isNotBlank() && res.newUriString != item.uriString) {
                    app.aiMetadataStore.migrateKey(item.uriString, res.newUriString, item.name)
                }
                app.aiUndoAndRulesStore.pushUndoBatch(
                    label = "نقل/تسمية: ${item.name.take(28)}",
                    entries = listOf(
                        RenameUndoEntry(
                            oldUriString = item.uriString,
                            newUriString = res.newUriString.ifBlank { item.uriString },
                            oldName = item.name,
                            newName = res.newFileName.ifBlank { newName },
                            oldFolder = oldFolder,
                            newFolder = res.newFolderLabel.substringAfterLast('/').ifBlank { targetFolder },
                            oldArabicTitle = oldAr,
                            srtOldPath = res.srtOldPath,
                            srtNewPath = res.srtNewPath
                        )
                    )
                )
                refreshLocalLibrary()
                emitMessage("تم تحديث موقع واسم الملف ✅")
            } else {
                emitMessage("تعذر تعديل الملف — قد يكون محمياً من النظام")
            }
        }
    }

    fun undoLastRenameBatch() {
        viewModelScope.launch(Dispatchers.IO) {
            val batch = app.aiUndoAndRulesStore.popLatestUndoBatch()
            if (batch == null) {
                emitMessage("لا توجد عمليات سابقة للتراجع عنها")
                return@launch
            }
            var reverted = 0
            val currentByUri = _localLibrary.value.associateBy { it.uriString }
            for (e in batch.entries.reversed()) {
                val targetItem = currentByUri[e.newUriString]
                    ?: currentByUri[e.oldUriString]
                    ?: LocalMediaItem(
                        uriString = e.newUriString,
                        name = e.newName,
                        mimeType = "video/mp4",
                        sizeBytes = 0L,
                        modifiedAt = System.currentTimeMillis(),
                        folderLabel = e.newFolder
                    )
                val oldFolderArg = if (e.oldFolder.equals("VeloDL", ignoreCase = true)) "" else e.oldFolder
                val r = LocalLibrary.moveAndRenameItemDetailed(app, targetItem, oldFolderArg, e.oldName)
                if (r.success) {
                    reverted += 1
                    val finalUri = r.newUriString.ifBlank { e.oldUriString }
                    if (finalUri != targetItem.uriString) {
                        app.aiMetadataStore.migrateKey(targetItem.uriString, finalUri, e.oldName)
                    }
                    if (e.oldArabicTitle.isNotBlank()) {
                        app.aiMetadataStore.saveTitle(finalUri, e.oldName, e.oldArabicTitle)
                    }
                }
            }
            refreshLocalLibrary()
            emitMessage("تم التراجع عن $reverted / ${batch.entries.size} ملف ↩️")
        }
    }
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
            val library = _localLibrary.value
            val librarySummary = buildLibrarySummaryForChat(library)
            val historySnapshot = _chatMessages.value
            val intentRes = app.aiMediaService.chatTurn(historySnapshot, clean, fresh, librarySummary)
            intentRes.fold(
                onSuccess = { intent -> handleChatIntent(intent, clean, fresh, library) },
                onFailure = { err ->
                    // Still allow deterministic local commands even if AI provider failed!
                    val fallback = com.velodl.app.ai.AiActionParser.detectDeterministicFallback(clean)
                    if (fallback != null) {
                        handleChatIntent(fallback, clean, fresh, library)
                    } else {
                        _chatMessages.update {
                            it + AiChatMessage(isUser = false, text = "⚠️ ${err.message ?: "تعذر الاتصال بالذكاء الاصطناعي"}")
                        }
                    }
                }
            )
            _isChatBusy.value = false
        }
    }

    private suspend fun handleChatIntent(
        intent: AiChatIntent,
        rawUserMessage: String,
        fresh: AppSettings,
        library: List<LocalMediaItem>
    ) {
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
                                it + AiChatMessage(isUser = false, text = "لم أجد نتائج مطابقة في YouTube. جرّب كلمات أوضح.")
                            }
                        } else if (fresh.aiChatAutoDownload) {
                            enqueueFromAi(list.first(), intent.audioOnly, intent.maxHeight, intent.withSubtitles)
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
                                    text = "وجدت ${list.size} نتائج على YouTube — اختر تحميل فيديو أو صوت:",
                                    results = list
                                )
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
            is AiChatIntent.WebSearch -> {
                _chatMessages.update {
                    it + AiChatMessage(isUser = false, text = "${intent.reply}\n🌐 «${intent.query}»")
                }
                val webRes = WebSearchClient.search(intent.query, limit = 6)
                webRes.fold(
                    onSuccess = { list ->
                        if (list.isEmpty()) {
                            _chatMessages.update {
                                it + AiChatMessage(isUser = false, text = "لم أجد نتائج في الإنترنت لهذا البحث.")
                            }
                        } else {
                            _chatMessages.update {
                                it + AiChatMessage(
                                    isUser = false,
                                    text = "وجدت ${list.size} نتائج من الإنترنت:",
                                    webResults = list
                                )
                            }
                        }
                    },
                    onFailure = { err ->
                        _chatMessages.update {
                            it + AiChatMessage(isUser = false, text = "تعذر البحث في الويب: ${err.message}")
                        }
                    }
                )
            }
            is AiChatIntent.DirectDownload -> {
                val item = AiSearchResult(title = rawUserMessage.take(60), url = intent.url)
                enqueueFromAi(item, intent.audioOnly, intent.maxHeight, intent.withSubtitles)
                _chatMessages.update {
                    it + AiChatMessage(isUser = false, text = "${intent.reply}\n⬇️ تمت إضافة الرابط إلى طابور التحميل.")
                }
            }
            is AiChatIntent.TranslateLibrary -> {
                val targets = when (intent.scope) {
                    "chinese" -> library.filter { item ->
                        val title = app.aiMetadataStore.getArabicTitle(item.uriString) ?: item.name
                        title.any { ch -> ch in '\u4E00'..'\u9FFF' }
                    }
                    "all" -> library
                    else -> library.filter { item ->
                        val ar = app.aiMetadataStore.getArabicTitle(item.uriString)
                        ar.isNullOrBlank() && SrtProcessor.hasForeignScript(item.name)
                    }
                }
                if (targets.isEmpty()) {
                    _chatMessages.update {
                        it + AiChatMessage(isUser = false, text = "كل العناوين المطلوبة مترجمة للعربية بالفعل ✅")
                    }
                    return
                }
                _chatMessages.update {
                    it + AiChatMessage(
                        isUser = false,
                        text = "${intent.reply}\nجاري ترجمة ${targets.size} عنواناً على دفعات…"
                    )
                }
                val batchRes = app.aiMediaService.translateTitlesBatch(
                    items = targets.map { it.uriString to it.name },
                    settings = fresh,
                    force = intent.scope != "foreign"
                )
                batchRes.fold(
                    onSuccess = { map ->
                        if (map.isEmpty()) {
                            _chatMessages.update {
                                it + AiChatMessage(isUser = false, text = "لم يتمكن المزوّد الحالي من إرجاع ترجمات صالحة. جرّب مزوّداً آخر (Gemini/Groq).")
                            }
                            return@fold
                        }
                        if (intent.renameFilesOnDisk && fresh.aiPhysicalRenameOnDisk) {
                            val proposals = targets.mapNotNull { item ->
                                val ar = map[item.uriString] ?: return@mapNotNull null
                                val ext = item.name.substringAfterLast('.', "")
                                val folder = item.folderLabel.substringAfterLast('/').ifBlank { "VeloDL" }
                                LibraryMoveProposal(
                                    uriString = item.uriString,
                                    currentName = item.name,
                                    currentFolder = folder,
                                    targetFolder = folder,
                                    newBaseName = com.velodl.app.ai.AiActionParser.sanitizeSegment(ar),
                                    extension = ext,
                                    mimeType = item.mimeType,
                                    sizeBytes = item.sizeBytes,
                                    arabicDisplayTitle = ar
                                )
                            }
                            _chatMessages.update {
                                it + AiChatMessage(
                                    isUser = false,
                                    text = "ترجمت ${map.size} عنواناً وحفظتها للعرض ✅\nهل تريد تغيير أسماء الملفات فعلياً على الجهاز أيضاً؟",
                                    pendingAction = AiPendingAction(
                                        title = "إعادة تسمية ${proposals.size} ملف على الجهاز",
                                        description = proposals.take(6).joinToString("\n") { "• ${it.newFileName}" } +
                                            if (proposals.size > 6) "\n… و${proposals.size - 6} ملفات أخرى" else "",
                                        proposals = proposals
                                    )
                                )
                            }
                        } else {
                            _chatMessages.update {
                                it + AiChatMessage(isUser = false, text = "تمت ترجمة وحفظ ${map.size} عنواناً داخل المكتبة ✅")
                            }
                        }
                    },
                    onFailure = { err ->
                        _chatMessages.update {
                            it + AiChatMessage(isUser = false, text = "⚠️ فشلت الترجمة: ${err.message}")
                        }
                    }
                )
            }
            is AiChatIntent.SearchLibrary -> {
                val q = intent.query.lowercase()
                val matches = library.filter { item ->
                    val ar = app.aiMetadataStore.getArabicTitle(item.uriString).orEmpty()
                    val byQuery = q.isBlank() ||
                        item.name.lowercase().contains(q) ||
                        ar.lowercase().contains(q) ||
                        item.folderLabel.lowercase().contains(q)
                    val byFilter = when (intent.filter) {
                        "foreign" -> SrtProcessor.hasForeignScript(item.name) && ar.isBlank()
                        "large" -> item.sizeBytes >= 500L * 1024L * 1024L
                        "audio" -> item.isAudio
                        "video" -> !item.isAudio
                        else -> true
                    }
                    byQuery && byFilter
                }.take(12)
                val previews = matches.map { item ->
                    val ar = app.aiMetadataStore.getArabicTitle(item.uriString)
                    AiLocalFilePreview(
                        uriString = item.uriString,
                        displayTitle = ar?.takeIf { it.isNotBlank() } ?: SrtProcessor.cleanRawTitle(item.name),
                        fileName = item.name,
                        folderName = item.folderLabel.substringAfterLast('/').ifBlank { "VeloDL" },
                        sizeBytes = item.sizeBytes,
                        isAudio = item.isAudio
                    )
                }
                _chatMessages.update {
                    it + AiChatMessage(
                        isUser = false,
                        text = if (previews.isEmpty()) "لم أجد ملفات مطابقة في مكتبتك." else "${intent.reply} (${previews.size} ملف)",
                        localFiles = previews
                    )
                }
            }
            is AiChatIntent.MoveOrRename -> {
                val q = intent.matchQuery.lowercase()
                val matches = if (q.isBlank()) emptyList() else library.filter { item ->
                    val ar = app.aiMetadataStore.getArabicTitle(item.uriString).orEmpty()
                    item.name.lowercase().contains(q) ||
                        ar.lowercase().contains(q) ||
                        item.folderLabel.lowercase().contains(q)
                }
                if (matches.isEmpty()) {
                    _chatMessages.update {
                        it + AiChatMessage(isUser = false, text = "لم أجد ملفات مطابقة لـ «${intent.matchQuery}» في المكتبة.")
                    }
                    return
                }
                val proposals = matches.map { item ->
                    val currentFolder = item.folderLabel.substringAfterLast('/').ifBlank { "VeloDL" }
                    val targetFolder = intent.targetFolder.ifBlank { currentFolder }
                    val ext = item.name.substringAfterLast('.', "")
                    val newBase = if (matches.size == 1 && intent.newName.isNotBlank()) {
                        intent.newName
                    } else {
                        item.name.substringBeforeLast('.')
                    }
                    LibraryMoveProposal(
                        uriString = item.uriString,
                        currentName = item.name,
                        currentFolder = currentFolder,
                        targetFolder = targetFolder,
                        newBaseName = newBase,
                        extension = ext,
                        mimeType = item.mimeType,
                        sizeBytes = item.sizeBytes
                    )
                }
                _chatMessages.update {
                    it + AiChatMessage(
                        isUser = false,
                        text = intent.reply,
                        pendingAction = AiPendingAction(
                            title = "نقل/تسمية ${proposals.size} ملف",
                            description = proposals.take(6).joinToString("\n") {
                                "• ${it.currentName.take(26)} → ${it.targetFolder}/${it.newFileName.take(26)}"
                            } + if (proposals.size > 6) "\n… و${proposals.size - 6} ملفات أخرى" else "",
                            proposals = proposals
                        )
                    )
                }
            }
            is AiChatIntent.DeleteFiles -> {
                val q = intent.matchQuery.lowercase()
                val matches = if (q.isBlank()) emptyList() else library.filter { item ->
                    val ar = app.aiMetadataStore.getArabicTitle(item.uriString).orEmpty()
                    item.name.lowercase().contains(q) || ar.lowercase().contains(q) || item.folderLabel.lowercase().contains(q)
                }.take(20)
                if (matches.isEmpty()) {
                    _chatMessages.update {
                        it + AiChatMessage(isUser = false, text = "لم أجد ملفات مطابقة للحذف.")
                    }
                    return
                }
                _chatMessages.update {
                    it + AiChatMessage(
                        isUser = false,
                        text = "${intent.reply}\n⚠️ الحذف نهائي من الهاتف ولا يمكن التراجع عنه.",
                        pendingAction = AiPendingAction(
                            title = "تأكيد حذف ${matches.size} ملف",
                            description = matches.take(6).joinToString("\n") { "• ${it.name}" } +
                                if (matches.size > 6) "\n… و${matches.size - 6} ملفات أخرى" else "",
                            isDestructive = true,
                            deleteUris = matches.map { it.uriString }
                        )
                    )
                }
            }
            is AiChatIntent.CreateFolder -> {
                val ok = LocalLibrary.createSubFolder(intent.folderName)
                _chatMessages.update {
                    it + AiChatMessage(
                        isUser = false,
                        text = if (ok) "تم إنشاء المجلد «${intent.folderName}» داخل Downloads/VeloDL 📁"
                        else "تعذر إنشاء المجلد «${intent.folderName}»."
                    )
                }
                if (ok) refreshLocalLibrary()
            }
            is AiChatIntent.FollowChannel -> {
                if (intent.target.isBlank()) {
                    _chatMessages.update {
                        it + AiChatMessage(isUser = false, text = "أرسل رابط القناة أو معرّفها (@handle) وسأتابعها لك فوراً.")
                    }
                    return
                }
                val res = app.channelSubscriptionManager.subscribeByUrlOrId(
                    urlOrId = intent.target,
                    fallbackName = intent.target,
                    autoDownloadOnWifi = intent.autoDownloadOnWifi
                )
                res.fold(
                    onSuccess = { sub ->
                        _chatMessages.update {
                            it + AiChatMessage(
                                isUser = false,
                                text = "تمت متابعة قناة «${sub.name}» 🔔\nسأفحصها دورياً وأرسل لك إشعاراً عند نشر أي حلقة جديدة."
                            )
                        }
                    },
                    onFailure = { err ->
                        _chatMessages.update {
                            it + AiChatMessage(isUser = false, text = "تعذرت متابعة القناة: ${err.message}")
                        }
                    }
                )
            }
            is AiChatIntent.CheckNewEpisodes -> {
                val res = app.channelSubscriptionManager.checkAllChannels(notify = true)
                res.fold(
                    onSuccess = { eps ->
                        _chatMessages.update {
                            it + AiChatMessage(
                                isUser = false,
                                text = if (eps.isEmpty()) "فحصت قنواتك المتابَعة — لا توجد حلقات جديدة حالياً ✅"
                                else "وجدت ${eps.size} حلقة جديدة 🔔:\n" + eps.take(5).joinToString("\n") {
                                    "• ${it.channelName}: ${it.arabicTitle.ifBlank { it.title }}"
                                }
                            )
                        }
                    },
                    onFailure = { err ->
                        _chatMessages.update {
                            it + AiChatMessage(isUser = false, text = "تعذر فحص القنوات: ${err.message}")
                        }
                    }
                )
            }
            is AiChatIntent.SaveRule -> {
                val added = app.aiUndoAndRulesStore.addRule(intent.ruleText)
                _chatMessages.update {
                    it + AiChatMessage(
                        isUser = false,
                        text = if (added != null) "تم حفظ القاعدة ✅:\n«${added.text}»\nسأطبقها تلقائياً عند الترتيب القادم."
                        else "تعذر حفظ القاعدة."
                    )
                }
            }
            is AiChatIntent.UndoLastAction -> {
                undoLastRenameBatch()
                _chatMessages.update {
                    it + AiChatMessage(isUser = false, text = "تم تنفيذ التراجع عن آخر تعديل أسماء/نقل ↩️")
                }
            }
            is AiChatIntent.OrganizeLibrary -> {
                _chatMessages.update { it + AiChatMessage(isUser = false, text = intent.reply) }
                val res = app.aiMediaService.proposeLibraryOrganization(library, fresh, intent.instruction)
                res.fold(
                    onSuccess = { proposals ->
                        if (proposals.isEmpty()) {
                            _chatMessages.update {
                                it + AiChatMessage(isUser = false, text = "كل ملفاتك منظمة بالفعل ✅")
                            }
                        } else {
                            _chatMessages.update {
                                it + AiChatMessage(
                                    isUser = false,
                                    text = "جهّزت لك خطة ترتيب لـ ${proposals.size} ملف — راجعها واضغط تأكيد للتطبيق على الجهاز:",
                                    pendingAction = AiPendingAction(
                                        title = "تطبيق ترتيب ${proposals.size} ملف",
                                        description = proposals.take(7).joinToString("\n") {
                                            "• ${it.targetFolder}/${it.newFileName.take(36)}"
                                        } + if (proposals.size > 7) "\n… و${proposals.size - 7} ملفات أخرى" else "",
                                        proposals = proposals
                                    )
                                )
                            }
                        }
                    },
                    onFailure = { err ->
                        _chatMessages.update {
                            it + AiChatMessage(isUser = false, text = "⚠️ ${err.message ?: "تعذر تحليل المكتبة"}")
                        }
                    }
                )
            }
            is AiChatIntent.ReplyOnly -> {
                _chatMessages.update { it + AiChatMessage(isUser = false, text = intent.reply) }
            }
        }
    }

    fun confirmPendingChatAction(messageId: String, action: AiPendingAction) {
        dismissPendingChatAction(messageId)
        viewModelScope.launch(Dispatchers.IO) {
            if (action.isDestructive && action.deleteUris.isNotEmpty()) {
                val byUri = _localLibrary.value.associateBy { it.uriString }
                var deleted = 0
                for (uriStr in action.deleteUris) {
                    val item = byUri[uriStr] ?: continue
                    if (LocalLibrary.deleteItem(app, item)) {
                        app.aiMetadataStore.removeKey(uriStr)
                        deleted += 1
                    }
                }
                refreshLocalLibrary()
                _chatMessages.update {
                    it + AiChatMessage(isUser = false, text = "تم حذف $deleted / ${action.deleteUris.size} ملف.")
                }
            } else if (action.proposals.isNotEmpty()) {
                val (ok, total) = applyMoveProposalList(action.proposals, action.title)
                _chatMessages.update {
                    it + AiChatMessage(
                        isUser = false,
                        text = "تم تنفيذ $ok / $total عملية على الجهاز بنجاح ✅ (يمكنك قول «تراجع» في أي وقت لاسترجاع الأسماء السابقة)."
                    )
                }
            }
        }
    }

    fun dismissPendingChatAction(messageId: String) {
        _chatMessages.update { list ->
            list.map { if (it.id == messageId) it.copy(pendingAction = null) else it }
        }
    }

    fun downloadSearchResult(result: AiSearchResult, audioOnly: Boolean = false) {
        enqueueFromAi(result, audioOnly = audioOnly, maxHeight = null, withSubtitles = false)
        emitMessage("تمت إضافة «${result.title.take(36)}» إلى التحميلات ⬇️")
    }

    private fun buildLibrarySummaryForChat(items: List<LocalMediaItem>): String {
        if (items.isEmpty()) return "المكتبة فارغة (0 ملف)"
        val foreignCount = items.count {
            app.aiMetadataStore.getArabicTitle(it.uriString).isNullOrBlank() && SrtProcessor.hasForeignScript(it.name)
        }
        val folders = items.groupBy { it.folderLabel.substringAfterLast('/').ifBlank { "VeloDL" } }
            .entries.take(10)
            .joinToString(", ") { "${it.key}(${it.value.size})" }
        return "الإجمالي: ${items.size} ملف | غير مترجم: $foreignCount | المجلدات: $folders"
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
            val (ok, total) = applyMoveProposalList(proposals, "ترتيب المكتبة (${proposals.size} ملف)")
            _isOrganizingLibrary.value = false
            emitMessage("تم تنظيم وإعادة تسمية $ok / $total ملف بنجاح ✨ (يمكنك التراجع)")
        }
    }

    private fun applyMoveProposalList(proposals: List<LibraryMoveProposal>, label: String): Pair<Int, Int> {
        var ok = 0
        val undoEntries = mutableListOf<RenameUndoEntry>()
        val byUri = _localLibrary.value.associateBy { it.uriString }
        for (p in proposals) {
            val item = byUri[p.uriString] ?: continue
            val oldAr = app.aiMetadataStore.getArabicTitle(item.uriString).orEmpty()
            val folderArg = if (p.targetFolder.equals("VeloDL", ignoreCase = true)) "" else p.targetFolder
            val res = LocalLibrary.moveAndRenameItemDetailed(app, item, folderArg, p.newFileName)
            if (res.success) {
                ok += 1
                val finalUri = res.newUriString.ifBlank { item.uriString }
                if (finalUri != item.uriString) {
                    app.aiMetadataStore.migrateKey(item.uriString, finalUri, item.name)
                }
                if (p.arabicDisplayTitle.isNotBlank()) {
                    app.aiMetadataStore.saveTitle(finalUri, item.name, p.arabicDisplayTitle)
                }
                undoEntries.add(
                    RenameUndoEntry(
                        oldUriString = item.uriString,
                        newUriString = finalUri,
                        oldName = item.name,
                        newName = res.newFileName.ifBlank { p.newFileName },
                        oldFolder = p.currentFolder,
                        newFolder = res.newFolderLabel.substringAfterLast('/').ifBlank { p.targetFolder },
                        oldArabicTitle = oldAr,
                        srtOldPath = res.srtOldPath,
                        srtNewPath = res.srtNewPath
                    )
                )
            }
        }
        if (undoEntries.isNotEmpty()) {
            app.aiUndoAndRulesStore.pushUndoBatch(label, undoEntries)
        }
        refreshLocalLibrary()
        return ok to proposals.size
    }

    fun translateTitleWithAi(mediaKey: String, rawTitle: String, renameOnDisk: Boolean = settings.value.aiPhysicalRenameOnDisk) {
        if (_isAiBusy.value) return
        viewModelScope.launch(Dispatchers.IO) {
            _isAiBusy.value = true
            emitMessage("جاري ترجمة العنوان للعربية ✨…")
            val res = app.aiMediaService.translateTitle(mediaKey, rawTitle, settings.value, force = true)
            _isAiBusy.value = false
            res.fold(
                onSuccess = { arabic ->
                    if (renameOnDisk) {
                        val item = _localLibrary.value.firstOrNull { it.uriString == mediaKey }
                        if (item != null) {
                            moveLibraryItemManual(
                                item,
                                item.folderLabel.substringAfterLast('/').ifBlank { "" },
                                arabic
                            )
                            return@fold
                        }
                    }
                    emitMessage("تمت الترجمة: $arabic")
                },
                onFailure = { err -> emitMessage(err.message ?: "تعذرت ترجمة العنوان") }
            )
        }
    }

    fun translateBatchTitlesWithAi(items: List<Pair<String, String>>, onlyForeign: Boolean = true) {
        if (_isAiBusy.value || items.isEmpty()) return
        val s = settings.value
        if (!app.aiMediaService.hasAnyConfiguredProvider(s)) {
            emitMessage("أضف مفتاح Gemini أو Groq أولاً من الإعدادات")
            return
        }
        val filtered = if (onlyForeign) {
            items.filter { (key, raw) ->
                app.aiMetadataStore.getArabicTitle(key).isNullOrBlank() && SrtProcessor.hasForeignScript(raw)
            }
        } else items
        if (filtered.isEmpty()) {
            emitMessage("كل العناوين الأجنبية مترجمة بالفعل ✅")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            _isAiBusy.value = true
            emitMessage("جاري ترجمة ${filtered.size} عنواناً للعربية…")
            val batchRes = app.aiMediaService.translateTitlesBatch(filtered, s, force = !onlyForeign)
            _isAiBusy.value = false
            batchRes.fold(
                onSuccess = { map ->
                    if (map.isNotEmpty() && s.aiPhysicalRenameOnDisk) {
                        val byUri = _localLibrary.value.associateBy { it.uriString }
                        val proposals = map.mapNotNull { (uri, ar) ->
                            val item = byUri[uri] ?: return@mapNotNull null
                            val folder = item.folderLabel.substringAfterLast('/').ifBlank { "VeloDL" }
                            val ext = item.name.substringAfterLast('.', "")
                            LibraryMoveProposal(
                                uriString = uri,
                                currentName = item.name,
                                currentFolder = folder,
                                targetFolder = folder,
                                newBaseName = com.velodl.app.ai.AiActionParser.sanitizeSegment(ar),
                                extension = ext,
                                mimeType = item.mimeType,
                                sizeBytes = item.sizeBytes,
                                arabicDisplayTitle = ar
                            )
                        }
                        if (proposals.isNotEmpty()) {
                            _organizeProposals.value = proposals
                            emitMessage("تمت ترجمة ${map.size} عنواناً ✨ راجع إعادة التسمية على الجهاز للتطبيق")
                            return@fold
                        }
                    }
                    emitMessage("تمت ترجمة ${map.size} / ${filtered.size} عنواناً بنجاح ✨")
                },
                onFailure = { err -> emitMessage(err.message ?: "تعذرت الترجمة") }
            )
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
