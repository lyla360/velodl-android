package com.velodl.app.engine

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

data class AudioPlayerState(
    val isVisible: Boolean = false,
    val title: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L
)

/**
 * Lightweight built-in audio player powered by Android MediaPlayer (0 KB APK overhead).
 */
class AudioPlayerController(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var player: MediaPlayer? = null
    private var tickerJob: Job? = null

    private val _state = MutableStateFlow(AudioPlayerState())
    val state: StateFlow<AudioPlayerState> = _state.asStateFlow()

    fun play(uriString: String?, filePath: String?, title: String): Boolean {
        stop()
        return runCatching {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .build()
                )
                if (!uriString.isNullOrBlank()) {
                    setDataSource(context, Uri.parse(uriString))
                } else if (!filePath.isNullOrBlank() && File(filePath).exists()) {
                    setDataSource(filePath)
                } else {
                    throw IllegalArgumentException("لا يوجد ملف صالح للتشغيل")
                }
                setOnPreparedListener { ready ->
                    ready.start()
                    _state.value = AudioPlayerState(
                        isVisible = true,
                        title = title,
                        isPlaying = true,
                        positionMs = 0L,
                        durationMs = ready.duration.toLong().coerceAtLeast(1L)
                    )
                    startTicker()
                }
                setOnCompletionListener {
                    _state.update { it.copy(isPlaying = false, positionMs = it.durationMs) }
                }
                prepareAsync()
            }
            player = mp
            true
        }.getOrDefault(false)
    }

    fun togglePlayPause() {
        val mp = player ?: return
        runCatching {
            if (mp.isPlaying) {
                mp.pause()
                _state.update { it.copy(isPlaying = false) }
            } else {
                mp.start()
                _state.update { it.copy(isPlaying = true) }
                startTicker()
            }
        }
    }

    fun seekTo(fraction: Float) {
        val mp = player ?: return
        val dur = _state.value.durationMs
        if (dur > 0L) {
            val target = (dur * fraction.coerceIn(0f, 1f)).toInt()
            runCatching {
                mp.seekTo(target)
                _state.update { it.copy(positionMs = target.toLong()) }
            }
        }
    }

    fun stop() {
        tickerJob?.cancel()
        tickerJob = null
        runCatching {
            player?.stop()
            player?.release()
        }
        player = null
        _state.value = AudioPlayerState()
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                val mp = player
                if (mp != null && runCatching { mp.isPlaying }.getOrDefault(false)) {
                    _state.update {
                        it.copy(
                            positionMs = runCatching { mp.currentPosition.toLong() }.getOrDefault(it.positionMs)
                        )
                    }
                }
                delay(500L)
            }
        }
    }
}
