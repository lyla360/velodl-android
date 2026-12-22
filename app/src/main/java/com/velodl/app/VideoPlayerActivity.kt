package com.velodl.app

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.media.AudioManager
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Rational
import android.util.TypedValue
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.text.CueGroup
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.velodl.app.ui.components.AppIcons
import com.velodl.app.ui.components.formatDuration
import com.velodl.app.ui.player.AudioTracksSheet
import com.velodl.app.ui.player.PlayerResizePreset
import com.velodl.app.ui.player.ProToolsSheet
import com.velodl.app.ui.player.SpeedSheet
import com.velodl.app.ui.player.SubtitleAppearance
import com.velodl.app.ui.player.SubtitleBackground
import com.velodl.app.ui.player.SubtitleFont
import com.velodl.app.ui.player.SubtitleGradient
import com.velodl.app.ui.player.SubtitleOverlayText
import com.velodl.app.ui.player.SubtitlesSheet
import com.velodl.app.ui.player.TrackOption
import com.velodl.app.ui.theme.VeloDLTheme
import com.velodl.app.ui.theme.VeloGold
import com.velodl.app.ui.theme.VeloGoldOn
import kotlinx.coroutines.delay
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(UnstableApi::class)
class VideoPlayerActivity : ComponentActivity() {

    private var exoPlayer: ExoPlayer? = null
    private var trackSelector: DefaultTrackSelector? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var audioManager: AudioManager? = null

    private var currentMediaUri: Uri? = null
    private var currentMediaKey: String = ""
    private var currentExternalSubs = mutableListOf<MediaItem.SubtitleConfiguration>()

    private var inPipMode by mutableStateOf(false)
    private var isLandscape by mutableStateOf(false)
    private var videoWidth by mutableIntStateOf(16)
    private var videoHeight by mutableIntStateOf(9)

    private var subtitleTracksState by mutableStateOf<List<TrackOption>>(emptyList())
    private var audioTracksState by mutableStateOf<List<TrackOption>>(emptyList())
    private var subtitlesDisabledState by mutableStateOf(false)
    private var externalSubNameState by mutableStateOf<String?>(null)
    private var videoInfoState by mutableStateOf("")

    private var subtitleAppearanceState by mutableStateOf(SubtitleAppearance())
    private var volumePercentState by mutableIntStateOf(100)
    private var brightnessPercentState by mutableFloatStateOf(0.5f)
    private var resizePresetState by mutableStateOf(PlayerResizePreset.FIT)

    private val subtitlePickerLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            attachExternalSubtitle(uri)
        }
    }

    private val prefs by lazy { getSharedPreferences("velodl_player_prefs", Context.MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()

        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        loadPlayerPreferences()

        val uriStr = intent.getStringExtra(EXTRA_MEDIA_URI)
        val filePath = intent.getStringExtra(EXTRA_FILE_PATH)
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "مشغّل VeloDL"

        val mediaUri: Uri? = when {
            !uriStr.isNullOrBlank() -> Uri.parse(uriStr)
            !filePath.isNullOrBlank() && File(filePath).exists() -> Uri.fromFile(File(filePath))
            else -> null
        }

        if (mediaUri == null) {
            finish()
            return
        }

        currentMediaUri = mediaUri
        currentMediaKey = uriStr?.takeIf { it.isNotBlank() } ?: filePath.orEmpty()

        // Auto-discover sidecar subtitle files (.srt / .vtt / .ass) sitting beside file:// videos
        if (!filePath.isNullOrBlank()) {
            discoverSidecarSubtitles(filePath)
        }

        val selector = DefaultTrackSelector(this).apply {
            parameters = buildUponParameters()
                .setPreferredTextLanguages("ar", "ara", "en", "eng")
                .build()
        }
        trackSelector = selector

        val renderersFactory = DefaultRenderersFactory(this)
            .setEnableDecoderFallback(true)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val savedPos = prefs.getLong(positionKey(currentMediaKey), 0L).coerceAtLeast(0L)

        val player = ExoPlayer.Builder(this, renderersFactory)
            .setTrackSelector(selector)
            .setAudioAttributes(audioAttrs, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                setMediaItem(buildMediaItem(mediaUri, currentExternalSubs), savedPos)
                prepare()
                playWhenReady = true
            }
        exoPlayer = player

        // Sync initial system volume %
        volumePercentState = readSystemVolumePercent()

        // Sync initial window brightness
        val sysAttr = window.attributes.screenBrightness
        brightnessPercentState = if (sysAttr >= 0f) sysAttr.coerceIn(0.01f, 1f) else 0.5f

        player.addListener(object : Player.Listener {
            override fun onTracksChanged(tracks: Tracks) {
                refreshTracks(tracks)
            }

            override fun onVideoSizeChanged(size: VideoSize) {
                if (size.width > 0 && size.height > 0) {
                    videoWidth = size.width
                    videoHeight = size.height
                    refreshVideoInfo()
                }
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                setupLoudnessEnhancer(audioSessionId)
                applyVolumeBoost(volumePercentState)
            }
        })

        setupLoudnessEnhancer(player.audioSessionId)

        setContent {
            VeloDLTheme {
                ProVideoPlayerScreen(
                    player = player,
                    title = title,
                    inPipMode = inPipMode,
                    subtitleTracks = subtitleTracksState,
                    audioTracks = audioTracksState,
                    subtitlesDisabled = subtitlesDisabledState,
                    externalSubtitleName = externalSubNameState,
                    subtitleAppearance = subtitleAppearanceState,
                    volumePercent = volumePercentState,
                    brightness = brightnessPercentState,
                    resizePreset = resizePresetState,
                    videoInfoSummary = videoInfoState,
                    onBack = { finish() },
                    onToggleRotate = { toggleOrientation() },
                    onEnterPip = { enterPipIfSupported() },
                    onPickExternalSubtitle = {
                        subtitlePickerLauncher.launch(arrayOf("*/*"))
                    },
                    onDisableSubtitles = { disableSubtitles() },
                    onSelectSubtitleTrack = { selectTrack(C.TRACK_TYPE_TEXT, it) },
                    onSelectAudioTrack = { selectTrack(C.TRACK_TYPE_AUDIO, it) },
                    onChangeSubtitleAppearance = { appearance ->
                        subtitleAppearanceState = appearance
                        saveSubtitleAppearance(appearance)
                    },
                    onVolumePercentChange = { pct ->
                        volumePercentState = pct
                        applyVolumeBoost(pct)
                    },
                    onBrightnessChange = { level ->
                        brightnessPercentState = level.coerceIn(0.01f, 1f)
                        val lp = window.attributes
                        lp.screenBrightness = brightnessPercentState
                        window.attributes = lp
                    },
                    onChangeResize = {
                        resizePresetState = it
                        prefs.edit().putString("resize_mode", it.name).apply()
                    }
                )
            }
        }
    }

    private fun loadPlayerPreferences() {
        fun <T : Enum<T>> enumPref(key: String, values: Array<T>, fallback: T): T =
            prefs.getString(key, null)?.let { name ->
                values.firstOrNull { it.name == name }
            } ?: fallback
        subtitleAppearanceState = SubtitleAppearance(
            sizeSp = prefs.getFloat("sub_size_sp", 20f).coerceIn(12f, 38f),
            bottomMarginFraction = prefs.getFloat("sub_margin", 0.08f).coerceIn(0.01f, 0.45f),
            font = enumPref("sub_font", SubtitleFont.entries.toTypedArray(), SubtitleFont.BOLD),
            gradient = enumPref(
                "sub_gradient", SubtitleGradient.entries.toTypedArray(), SubtitleGradient.NONE
            ),
            textOpacity = prefs.getFloat("sub_text_opacity", 1f).coerceIn(0.15f, 1f),
            background = enumPref(
                "sub_bg", SubtitleBackground.entries.toTypedArray(), SubtitleBackground.NONE
            ),
            backgroundOpacity = prefs.getFloat("sub_bg_opacity", 0.65f).coerceIn(0f, 1f)
        )
        resizePresetState = prefs.getString("resize_mode", null)
            ?.let { runCatching { PlayerResizePreset.valueOf(it) }.getOrNull() }
            ?: PlayerResizePreset.FIT
    }

    private fun saveSubtitleAppearance(appearance: SubtitleAppearance) {
        prefs.edit()
            .putFloat("sub_size_sp", appearance.sizeSp)
            .putFloat("sub_margin", appearance.bottomMarginFraction)
            .putString("sub_font", appearance.font.name)
            .putString("sub_gradient", appearance.gradient.name)
            .putFloat("sub_text_opacity", appearance.textOpacity)
            .putString("sub_bg", appearance.background.name)
            .putFloat("sub_bg_opacity", appearance.backgroundOpacity)
            .apply()
    }

    private fun buildMediaItem(
        uri: Uri,
        subs: List<MediaItem.SubtitleConfiguration>
    ): MediaItem {
        return MediaItem.Builder()
            .setUri(uri)
            .setSubtitleConfigurations(subs)
            .build()
    }

    private fun discoverSidecarSubtitles(videoFilePath: String) {
        runCatching {
            val videoFile = File(videoFilePath)
            val parent = videoFile.parentFile ?: return
            val baseName = videoFile.nameWithoutExtension
            val subExts = setOf("srt", "vtt", "ass", "ssa", "ttml")
            val matches = parent.listFiles()?.filter { f ->
                f.isFile &&
                    f.extension.lowercase() in subExts &&
                    f.nameWithoutExtension.startsWith(baseName, ignoreCase = true)
            }.orEmpty()

            matches.forEach { file ->
                val mime = mimeForSubtitleName(file.name)
                val lang = file.nameWithoutExtension
                    .removePrefix(baseName)
                    .trim('.', '-', '_', ' ')
                    .ifBlank { "und" }
                currentExternalSubs.add(
                    MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(file))
                        .setMimeType(mime)
                        .setLanguage(lang)
                        .setLabel(file.name)
                        .setSelectionFlags(if (currentExternalSubs.isEmpty()) C.SELECTION_FLAG_DEFAULT else 0)
                        .build()
                )
            }
            if (matches.isNotEmpty()) {
                externalSubNameState = matches.first().name
            }
        }
    }

    private fun attachExternalSubtitle(uri: Uri) {
        val player = exoPlayer ?: return
        val mediaUri = currentMediaUri ?: return
        val displayName = resolveDisplayName(uri) ?: "ترجمة خارجية"
        val mime = mimeForSubtitleName(displayName)

        val config = MediaItem.SubtitleConfiguration.Builder(uri)
            .setMimeType(mime)
            .setLabel(displayName)
            .setLanguage("ar")
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()

        currentExternalSubs.add(config)
        externalSubNameState = displayName
        subtitlesDisabledState = false

        val pos = player.currentPosition
        val wasPlaying = player.isPlaying
        player.setMediaItem(buildMediaItem(mediaUri, currentExternalSubs), pos)
        player.prepare()
        player.playWhenReady = wasPlaying

        trackSelector?.let { selector ->
            selector.parameters = selector.buildUponParameters()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                .build()
        }

        Toast.makeText(this, "تم تحميل الترجمة: $displayName", Toast.LENGTH_SHORT).show()
    }

    private fun mimeForSubtitleName(name: String): String {
        return when (name.substringAfterLast('.', "").lowercase()) {
            "vtt" -> MimeTypes.TEXT_VTT
            "ass", "ssa" -> MimeTypes.TEXT_SSA
            "ttml", "xml" -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: uri.lastPathSegment
        }.getOrNull()
    }

    private fun refreshTracks(tracks: Tracks) {
        val subs = mutableListOf<TrackOption>()
        val audios = mutableListOf<TrackOption>()

        tracks.groups.forEachIndexed { gIdx, group ->
            val type = group.type
            if (type != C.TRACK_TYPE_TEXT && type != C.TRACK_TYPE_AUDIO) return@forEachIndexed
            for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                val fmt = group.getTrackFormat(i)
                val langName = formatLanguageLabel(fmt.language)
                val rawLabel = fmt.label?.takeIf { it.isNotBlank() }
                val title = when {
                    rawLabel != null -> rawLabel
                    langName.isNotBlank() -> langName
                    type == C.TRACK_TYPE_TEXT -> "ترجمة #${subs.size + 1}"
                    else -> "مسار صوت #${audios.size + 1}"
                }
                val subParts = mutableListOf<String>()
                if (langName.isNotBlank() && rawLabel != null) subParts.add(langName)
                fmt.sampleMimeType?.substringAfter('/')?.uppercase()?.let { subParts.add(it) }
                if (type == C.TRACK_TYPE_AUDIO && fmt.channelCount > 0) subParts.add("${fmt.channelCount}ch")
                if (type == C.TRACK_TYPE_AUDIO && fmt.bitrate > 0) subParts.add("${fmt.bitrate / 1000} kbps")

                val option = TrackOption(
                    id = "${type}_${gIdx}_$i",
                    label = title,
                    subLabel = subParts.joinToString(" • "),
                    trackGroup = group.mediaTrackGroup,
                    trackIndex = i,
                    isSelected = group.isTrackSelected(i)
                )
                if (type == C.TRACK_TYPE_TEXT) subs.add(option) else audios.add(option)
            }
        }

        subtitleTracksState = subs
        audioTracksState = audios
        refreshVideoInfo()
    }

    private fun formatLanguageLabel(code: String?): String {
        if (code.isNullOrBlank() || code == "und") return ""
        val clean = code.substringBefore('-').substringBefore('_').lowercase()
        return when (clean) {
            "ar", "ara" -> "العربية"
            "en", "eng" -> "English"
            "fr", "fra", "fre" -> "Français"
            "es", "spa" -> "Español"
            "de", "deu", "ger" -> "Deutsch"
            "tr", "tur" -> "Türkçe"
            else -> runCatching { Locale(clean).getDisplayLanguage(Locale("ar")) }.getOrDefault(code)
        }
    }

    private fun refreshVideoInfo() {
        val player = exoPlayer ?: return
        val vf = player.videoFormat
        val af = player.audioFormat
        val lines = mutableListOf<String>()
        if (videoWidth > 0 && videoHeight > 0) {
            val fps = vf?.frameRate?.takeIf { it > 0f }?.let { " • ${it.roundToInt()}fps" }.orEmpty()
            lines.add("الدقة: ${videoWidth}×${videoHeight}$fps")
        }
        vf?.sampleMimeType?.let { lines.add("ترميز الفيديو: $it") }
        af?.let {
            val ch = if (it.channelCount > 0) " • ${it.channelCount}ch" else ""
            lines.add("ترميز الصوت: ${it.sampleMimeType ?: "unknown"}$ch")
        }
        if (subtitleTracksState.isNotEmpty()) {
            lines.add("مسارات الترجمة المتاحة: ${subtitleTracksState.size}")
        }
        videoInfoState = lines.joinToString("\n")
    }

    private fun disableSubtitles() {
        val selector = trackSelector ?: return
        subtitlesDisabledState = true
        selector.parameters = selector.buildUponParameters()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
    }

    private fun selectTrack(trackType: Int, option: TrackOption) {
        val selector = trackSelector ?: return
        if (trackType == C.TRACK_TYPE_TEXT) {
            subtitlesDisabledState = false
        }
        val override = TrackSelectionOverride(option.trackGroup, option.trackIndex)
        selector.parameters = selector.buildUponParameters()
            .setTrackTypeDisabled(trackType, false)
            .clearOverridesOfType(trackType)
            .addOverride(override)
            .build()
    }

    private fun setupLoudnessEnhancer(audioSessionId: Int) {
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId <= 0) return
        runCatching {
            loudnessEnhancer = LoudnessEnhancer(audioSessionId).apply {
                enabled = false
            }
        }
    }

    private fun readSystemVolumePercent(): Int {
        val am = audioManager ?: return 100
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        return ((cur * 100f) / max).roundToInt().coerceIn(0, 100)
    }

    private fun applyVolumeBoost(percent: Int) {
        val am = audioManager ?: return
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val sysPct = percent.coerceIn(0, 100)
        val targetStreamVol = ((sysPct / 100f) * max).roundToInt().coerceIn(0, max)
        runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, targetStreamVol, 0) }

        val enhancer = loudnessEnhancer
        if (enhancer != null) {
            runCatching {
                if (percent > 100) {
                    val gainMb = (((percent - 100) / 100f) * 1500f).toInt().coerceIn(0, 1500)
                    enhancer.setTargetGain(gainMb)
                    enhancer.enabled = true
                } else {
                    enhancer.setTargetGain(0)
                    enhancer.enabled = false
                }
            }
        }
    }

    private fun positionKey(key: String): String = "pos_${key.hashCode()}"

    private fun savePlaybackPosition() {
        val player = exoPlayer ?: return
        if (currentMediaKey.isBlank()) return
        val dur = player.duration
        val pos = player.currentPosition
        if (dur > 5_000L) {
            val saved = if (pos >= (dur * 0.95f).toLong()) 0L else pos.coerceAtLeast(0L)
            prefs.edit().putLong(positionKey(currentMediaKey), saved).apply()
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (exoPlayer?.isPlaying == true) {
            enterPipIfSupported()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPipMode = isInPictureInPictureMode
    }

    override fun onStop() {
        super.onStop()
        savePlaybackPosition()
        if (!inPipMode) {
            exoPlayer?.pause()
        }
    }

    override fun onDestroy() {
        savePlaybackPosition()
        runCatching { loudnessEnhancer?.release() }
        loudnessEnhancer = null
        exoPlayer?.release()
        exoPlayer = null
        super.onDestroy()
    }

    private fun toggleOrientation() {
        isLandscape = !isLandscape
        requestedOrientation = if (isLandscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    private fun enterPipIfSupported() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val rawRatio = videoWidth.toFloat() / videoHeight.coerceAtLeast(1).toFloat()
                val clamped = rawRatio.coerceIn(0.42f, 2.38f)
                val rational = Rational((clamped * 1000).toInt(), 1000)
                val params = PictureInPictureParams.Builder()
                    .setAspectRatio(rational)
                    .build()
                enterPictureInPictureMode(params)
            }
        }
    }

    private fun hideSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    companion object {
        private const val EXTRA_MEDIA_URI = "extra_media_uri"
        private const val EXTRA_FILE_PATH = "extra_file_path"
        private const val EXTRA_TITLE = "extra_title"

        fun launch(context: Context, uriString: String?, filePath: String?, title: String) {
            val intent = Intent(context, VideoPlayerActivity::class.java).apply {
                putExtra(EXTRA_MEDIA_URI, uriString)
                putExtra(EXTRA_FILE_PATH, filePath)
                putExtra(EXTRA_TITLE, title)
            }
            context.startActivity(intent)
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun ProVideoPlayerScreen(
    player: ExoPlayer,
    title: String,
    inPipMode: Boolean,
    subtitleTracks: List<TrackOption>,
    audioTracks: List<TrackOption>,
    subtitlesDisabled: Boolean,
    externalSubtitleName: String?,
    subtitleAppearance: SubtitleAppearance,
    volumePercent: Int,
    brightness: Float,
    resizePreset: PlayerResizePreset,
    videoInfoSummary: String,
    onBack: () -> Unit,
    onToggleRotate: () -> Unit,
    onEnterPip: () -> Unit,
    onPickExternalSubtitle: () -> Unit,
    onDisableSubtitles: () -> Unit,
    onSelectSubtitleTrack: (TrackOption) -> Unit,
    onSelectAudioTrack: (TrackOption) -> Unit,
    onChangeSubtitleAppearance: (SubtitleAppearance) -> Unit,
    onVolumePercentChange: (Int) -> Unit,
    onBrightnessChange: (Float) -> Unit,
    onChangeResize: (PlayerResizePreset) -> Unit
) {
    var showControls by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(player.isPlaying) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(1L) }
    var speed by remember { mutableFloatStateOf(1f) }
    var isTurboHolding by remember { mutableStateOf(false) }
    var speedBeforeTurbo by remember { mutableFloatStateOf(1f) }
    var repeatOne by remember { mutableStateOf(false) }

    // A-B Loop
    var loopStartMs by remember { mutableStateOf<Long?>(null) }
    var loopEndMs by remember { mutableStateOf<Long?>(null) }

    // Sleep timer
    var sleepEndWallMs by remember { mutableStateOf<Long?>(null) }
    var sleepRemainingMinutes by remember { mutableStateOf<Int?>(null) }

    // Sheets
    var showSubtitlesSheet by remember { mutableStateOf(false) }
    var showAudioSheet by remember { mutableStateOf(false) }
    var showSpeedSheet by remember { mutableStateOf(false) }
    var showToolsSheet by remember { mutableStateOf(false) }

    // Gesture HUD state
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    var hudLabel by remember { mutableStateOf<String?>(null) }
    var hudFraction by remember { mutableStateOf<Float?>(null) }
    var doubleTapHint by remember { mutableStateOf<String?>(null) }
    var currentCueText by remember { mutableStateOf("") }
    var dragMode by remember { mutableStateOf("") } // "brightness" | "volume" | "seek"
    var dragStartValue by remember { mutableFloatStateOf(0f) }
    var seekPreviewTargetMs by remember { mutableLongStateOf(0L) }
    // Latest values for gesture callbacks WITHOUT restarting the gesture
    // detectors: keying pointerInput on brightness/volume rebuilt the
    // detector on every change, which made drags feel one-step and slow.
    val brightnessNow by rememberUpdatedState(brightness)
    val volumeNow by rememberUpdatedState(volumePercent)
    val durationNow by rememberUpdatedState(durationMs)
    val lockedNow by rememberUpdatedState(isLocked)

    LaunchedEffect(player, loopStartMs, loopEndMs, sleepEndWallMs) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onCues(cueGroup: CueGroup) {
                currentCueText = cueGroup.cues
                    .mapNotNull { it.text?.toString()?.trim() }
                    .filter { it.isNotEmpty() }
                    .joinToString("\n")
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                val dur = player.duration
                if (dur > 0L) durationMs = dur
            }
        }
        player.addListener(listener)
        try {
            while (true) {
                isPlaying = player.isPlaying
                val cur = player.currentPosition.coerceAtLeast(0L)
                positionMs = cur
                val dur = player.duration
                if (dur > 0L) durationMs = dur

                // Enforce A-B Loop
                val a = loopStartMs
                val b = loopEndMs
                if (a != null && b != null && b > a && cur >= b) {
                    player.seekTo(a)
                }

                // Enforce Sleep Timer
                val endWall = sleepEndWallMs
                if (endWall != null) {
                    val remMs = endWall - System.currentTimeMillis()
                    if (remMs <= 0L) {
                        player.pause()
                        sleepEndWallMs = null
                        sleepRemainingMinutes = null
                    } else {
                        sleepRemainingMinutes = ((remMs + 59_999L) / 60_000L).toInt()
                    }
                } else {
                    sleepRemainingMinutes = null
                }

                delay(250L)
            }
        } finally {
            player.removeListener(listener)
        }
    }

    LaunchedEffect(showControls, isPlaying, showSubtitlesSheet, showAudioSheet, showSpeedSheet, showToolsSheet) {
        val anySheetOpen = showSubtitlesSheet || showAudioSheet || showSpeedSheet || showToolsSheet
        if (showControls && isPlaying && !anySheetOpen) {
            delay(3500L)
            showControls = false
        }
    }

    LaunchedEffect(doubleTapHint) {
        if (doubleTapHint != null) {
            delay(650L)
            doubleTapHint = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .onSizeChanged { containerSize = it }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        showControls = !showControls
                    },
                    onDoubleTap = { offset ->
                        if (lockedNow) return@detectTapGestures
                        val half = containerSize.width / 2f
                        if (offset.x < half) {
                            player.seekTo((player.currentPosition - 10_000L).coerceAtLeast(0L))
                            doubleTapHint = "« -10 ث"
                        } else {
                            player.seekTo((player.currentPosition + 10_000L).coerceAtMost(durationNow))
                            doubleTapHint = "+10 ث »"
                        }
                    },
                    onLongPress = {
                        if (lockedNow) return@detectTapGestures
                        speedBeforeTurbo = speed
                        isTurboHolding = true
                        player.playbackParameters = PlaybackParameters(2f)
                        hudLabel = "⚡ سرعة 2x"
                        hudFraction = null
                    },
                    onPress = {
                        tryAwaitRelease()
                        if (isTurboHolding) {
                            isTurboHolding = false
                            player.playbackParameters = PlaybackParameters(speedBeforeTurbo)
                            hudLabel = null
                            hudFraction = null
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                if (lockedNow) return@pointerInput
                detectDragGestures(
                    onDragStart = { startOffset ->
                        dragMode = ""
                        dragStartValue = 0f
                        seekPreviewTargetMs = player.currentPosition
                        if (startOffset.x < containerSize.width * 0.42f) {
                            dragStartValue = brightnessNow
                        } else if (startOffset.x > containerSize.width * 0.58f) {
                            dragStartValue = volumeNow.toFloat()
                        }
                    },
                    onDragEnd = {
                        if (dragMode == "seek") {
                            player.seekTo(seekPreviewTargetMs)
                        }
                        dragMode = ""
                        hudLabel = null
                        hudFraction = null
                    },
                    onDragCancel = {
                        dragMode = ""
                        hudLabel = null
                        hudFraction = null
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val w = containerSize.width.coerceAtLeast(1).toFloat()
                        val h = containerSize.height.coerceAtLeast(1).toFloat()
                        if (dragMode.isEmpty()) {
                            dragMode = if (abs(dragAmount.x) > abs(dragAmount.y) * 1.3f) {
                                "seek"
                            } else if (change.position.x < w / 2f) {
                                dragStartValue = brightnessNow
                                "brightness"
                            } else {
                                dragStartValue = volumeNow.toFloat()
                                "volume"
                            }
                        }

                        when (dragMode) {
                            "brightness" -> {
                                val delta = -dragAmount.y / (h * 0.55f)
                                dragStartValue = (dragStartValue + delta).coerceIn(0.01f, 1f)
                                onBrightnessChange(dragStartValue)
                                hudLabel = "☀️ السطوع ${(dragStartValue * 100).roundToInt()}%"
                                hudFraction = dragStartValue
                            }

                            "volume" -> {
                                val delta = (-dragAmount.y / (h * 0.55f)) * 200f
                                dragStartValue = (dragStartValue + delta).coerceIn(0f, 200f)
                                val pct = dragStartValue.roundToInt()
                                onVolumePercentChange(pct)
                                hudLabel = if (pct > 100) "🔊 تضخيم الصوت $pct%" else "🔊 الصوت $pct%"
                                hudFraction = (pct / 200f).coerceIn(0f, 1f)
                            }

                            "seek" -> {
                                val deltaMs = ((dragAmount.x / w) * 90_000f).toLong()
                                seekPreviewTargetMs = (seekPreviewTargetMs + deltaMs).coerceIn(0L, durationNow)
                                val diffSec = (seekPreviewTargetMs - player.currentPosition) / 1000L
                                val sign = if (diffSec >= 0) "+" else ""
                                hudLabel = "${formatDuration(seekPreviewTargetMs / 1000L)}  ($sign${diffSec}s)"
                                hudFraction = (seekPreviewTargetMs.toFloat() / durationNow.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
                            }
                        }
                    }
                )
            }
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = false
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view ->
                view.resizeMode = when (resizePreset) {
                    PlayerResizePreset.FIT -> AspectRatioFrameLayout.RESIZE_MODE_FIT
                    PlayerResizePreset.FILL -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                    PlayerResizePreset.ZOOM -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                }
                // Subtitles are rendered by our Compose overlay (gradient,
                // transparency, typeface); hide Media3's own subtitle view.
                view.subtitleView?.visibility = android.view.View.GONE
            }
        )

        // Subtitle overlay (own rendering: gradient / font / transparency)
        if (currentCueText.isNotBlank() && !subtitlesDisabled) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.BottomCenter
            ) {
                val bottomPad = (containerSize.height *
                    subtitleAppearance.bottomMarginFraction /
                    androidx.compose.ui.platform.LocalDensity.current.density).dp
                SubtitleOverlayText(
                    text = currentCueText,
                    appearance = subtitleAppearance,
                    modifier = Modifier.padding(bottom = bottomPad.coerceAtLeast(8.dp))
                )
            }
        }

        // Gesture HUD Pill (Brightness / Volume+Boost / Seek Preview / 2x Turbo)
        AnimatedVisibility(
            visible = hudLabel != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 64.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color.Black.copy(alpha = 0.78f),
                border = BorderStroke(1.dp, VeloGold.copy(alpha = 0.5f))
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = hudLabel.orEmpty(),
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold
                    )
                    val frac = hudFraction
                    if (frac != null) {
                        LinearProgressIndicator(
                            progress = { frac.coerceIn(0f, 1f) },
                            color = VeloGold,
                            trackColor = Color.White.copy(alpha = 0.2f),
                            modifier = Modifier.size(width = 140.dp, height = 4.dp)
                        )
                    }
                }
            }
        }

        // Side level bar while dragging brightness (left) / volume (right)
        val sideFraction = hudFraction
        if ((dragMode == "brightness" || dragMode == "volume") && sideFraction != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 18.dp),
                contentAlignment = if (dragMode == "brightness") {
                    Alignment.CenterStart
                } else {
                    Alignment.CenterEnd
                }
            ) {
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .fillMaxHeight(0.42f)
                        .background(Color.White.copy(alpha = 0.22f), RoundedCornerShape(3.dp)),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(sideFraction.coerceIn(0.02f, 1f))
                            .background(VeloGold, RoundedCornerShape(3.dp))
                    )
                }
            }
        }

        // Double-tap Seek Hint
        AnimatedVisibility(
            visible = doubleTapHint != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = Color.Black.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, VeloGold.copy(alpha = 0.6f))
            ) {
                Text(
                    text = doubleTapHint.orEmpty(),
                    color = VeloGold,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 10.dp)
                )
            }
        }

        // Locked overlay (only Unlock button shown)
        AnimatedVisibility(
            visible = showControls && isLocked && !inPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 18.dp)
        ) {
            Surface(
                onClick = { isLocked = false },
                shape = RoundedCornerShape(999.dp),
                color = Color.Black.copy(alpha = 0.72f),
                border = BorderStroke(1.dp, VeloGold)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(AppIcons.Lock, contentDescription = "فك القفل", tint = VeloGold, modifier = Modifier.size(18.dp))
                    Text("مقفل — اضغط للفتح", color = VeloGold, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Full Controls Overlay
        AnimatedVisibility(
            visible = showControls && !isLocked && !inPipMode,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Black.copy(alpha = 0.76f),
                            0.32f to Color.Black.copy(alpha = 0.14f),
                            0.65f to Color.Black.copy(alpha = 0.14f),
                            1f to Color.Black.copy(alpha = 0.84f)
                        )
                    )
            ) {
                // Top Glass Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .align(Alignment.TopCenter),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "رجوع",
                            tint = Color.White
                        )
                    }
                    Text(
                        text = title,
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    // CC Subtitles Button
                    Surface(
                        onClick = { showSubtitlesSheet = true },
                        shape = RoundedCornerShape(8.dp),
                        color = if (!subtitlesDisabled && subtitleTracks.isNotEmpty()) VeloGold.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.12f),
                        border = BorderStroke(
                            1.dp,
                            if (!subtitlesDisabled && subtitleTracks.isNotEmpty()) VeloGold else Color.White.copy(alpha = 0.25f)
                        )
                    ) {
                        Text(
                            text = "CC",
                            color = if (!subtitlesDisabled && subtitleTracks.isNotEmpty()) VeloGold else Color.White,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }

                    // Lock Button
                    IconButton(onClick = { isLocked = true }) {
                        Icon(AppIcons.Lock, contentDescription = "قفل الشاشة", tint = Color.White, modifier = Modifier.size(20.dp))
                    }

                    // PiP Button
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        IconButton(onClick = onEnterPip) {
                            Icon(AppIcons.Overlay, contentDescription = "PiP", tint = Color.White, modifier = Modifier.size(20.dp))
                        }
                    }

                    // Rotate Button
                    IconButton(onClick = onToggleRotate) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "تدوير", tint = Color.White, modifier = Modifier.size(21.dp))
                    }
                }

                // Center Play / Rewind / Forward Controls
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(28.dp)
                ) {
                    Surface(
                        onClick = { player.seekTo((player.currentPosition - 10_000L).coerceAtLeast(0L)) },
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                        modifier = Modifier.size(52.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("-10", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                        }
                    }

                    Surface(
                        onClick = {
                            if (player.isPlaying) player.pause() else player.play()
                        },
                        shape = CircleShape,
                        color = VeloGold,
                        shadowElevation = 8.dp,
                        modifier = Modifier.size(68.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlaying) AppIcons.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = "تشغيل/إيقاف",
                                tint = VeloGoldOn,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }

                    Surface(
                        onClick = { player.seekTo((player.currentPosition + 10_000L).coerceAtMost(durationNow)) },
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)),
                        modifier = Modifier.size(52.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text("+10", color = Color.White, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }

                // Bottom Progress + Pro Quick Action Pills
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                        .align(Alignment.BottomCenter),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = formatDuration(positionMs / 1000L),
                            color = VeloGold,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (loopStartMs != null && loopEndMs != null) {
                            Text(
                                text = "A–B Loop نشط",
                                color = VeloGold,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = formatDuration(durationMs / 1000L),
                            color = Color.White.copy(alpha = 0.85f),
                            style = MaterialTheme.typography.labelMedium
                        )
                    }

                    Slider(
                        value = positionMs.toFloat().coerceIn(0f, durationMs.toFloat().coerceAtLeast(1f)),
                        onValueChange = { target ->
                            positionMs = target.toLong()
                            player.seekTo(target.toLong())
                        },
                        valueRange = 0f..durationMs.toFloat().coerceAtLeast(1f),
                        colors = SliderDefaults.colors(
                            thumbColor = VeloGold,
                            activeTrackColor = VeloGold,
                            inactiveTrackColor = Color.White.copy(alpha = 0.28f)
                        )
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PlayerPill(
                            label = if (speed == 1f) "السرعة 1x" else "${speed}x",
                            highlighted = speed != 1f,
                            onClick = { showSpeedSheet = true }
                        )
                        PlayerPill(
                            label = "الترجمات (CC)",
                            highlighted = !subtitlesDisabled && subtitleTracks.isNotEmpty(),
                            onClick = { showSubtitlesSheet = true }
                        )
                        PlayerPill(
                            label = if (volumePercent > 100) "الصوت $volumePercent% 🔥" else "الصوت والمضخّم",
                            highlighted = volumePercent > 100,
                            onClick = { showAudioSheet = true }
                        )
                        PlayerPill(
                            label = resizePreset.label,
                            highlighted = resizePreset != PlayerResizePreset.FIT,
                            onClick = {
                                val next = PlayerResizePreset.entries[(resizePreset.ordinal + 1) % PlayerResizePreset.entries.size]
                                onChangeResize(next)
                            }
                        )
                        PlayerPill(
                            label = "أدوات",
                            highlighted = repeatOne || loopStartMs != null || sleepRemainingMinutes != null,
                            onClick = { showToolsSheet = true }
                        )
                    }
                }
            }
        }
    }

    if (showSubtitlesSheet) {
        SubtitlesSheet(
            tracks = subtitleTracks,
            subtitlesDisabled = subtitlesDisabled,
            externalSubtitleName = externalSubtitleName,
            appearance = subtitleAppearance,
            onDisableSubtitles = onDisableSubtitles,
            onSelectTrack = onSelectSubtitleTrack,
            onPickExternalFile = onPickExternalSubtitle,
            onChangeAppearance = onChangeSubtitleAppearance,
            onDismiss = { showSubtitlesSheet = false }
        )
    }

    if (showAudioSheet) {
        AudioTracksSheet(
            tracks = audioTracks,
            volumePercent = volumePercent,
            onVolumePercentChange = onVolumePercentChange,
            onSelectTrack = onSelectAudioTrack,
            onDismiss = { showAudioSheet = false }
        )
    }

    if (showSpeedSheet) {
        SpeedSheet(
            currentSpeed = speed,
            onSelectSpeed = { sp ->
                speed = sp
                player.playbackParameters = PlaybackParameters(sp)
            },
            onDismiss = { showSpeedSheet = false }
        )
    }

    if (showToolsSheet) {
        ProToolsSheet(
            resizePreset = resizePreset,
            repeatOne = repeatOne,
            loopStartMs = loopStartMs,
            loopEndMs = loopEndMs,
            sleepMinutesRemaining = sleepRemainingMinutes,
            videoInfoSummary = videoInfoSummary,
            onChangeResize = onChangeResize,
            onToggleRepeatOne = {
                repeatOne = !repeatOne
                player.repeatMode = if (repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
            },
            onSetLoopA = {
                loopStartMs = player.currentPosition
                if (loopEndMs != null && loopEndMs!! <= player.currentPosition) {
                    loopEndMs = null
                }
            },
            onSetLoopB = {
                val cur = player.currentPosition
                val start = loopStartMs
                if (start == null || cur > start) {
                    if (start == null) loopStartMs = 0L
                    loopEndMs = cur
                }
            },
            onClearLoop = {
                loopStartMs = null
                loopEndMs = null
            },
            onSelectSleepMinutes = { mins ->
                if (mins == null) {
                    sleepEndWallMs = null
                    sleepRemainingMinutes = null
                } else {
                    sleepEndWallMs = System.currentTimeMillis() + mins * 60_000L
                    sleepRemainingMinutes = mins
                }
            },
            onDismiss = { showToolsSheet = false }
        )
    }
}

@Composable
private fun PlayerPill(
    label: String,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        color = if (highlighted) VeloGold.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.14f),
        border = BorderStroke(
            1.dp,
            if (highlighted) VeloGold.copy(alpha = 0.7f) else Color.White.copy(alpha = 0.22f)
        )
    ) {
        Text(
            text = label,
            color = if (highlighted) VeloGold else Color.White,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp)
        )
    }
}
