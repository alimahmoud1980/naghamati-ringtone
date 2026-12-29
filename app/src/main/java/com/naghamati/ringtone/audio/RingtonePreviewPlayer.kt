package com.naghamati.ringtone.audio

import android.media.AudioAttributes
import android.media.MediaPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File

/**
 * Loops playback strictly inside [startMs, endMs] and applies real-time cosine Fade In / Fade Out
 * volume envelope so the user previews the exact ringtone feel before saving.
 */
class RingtonePreviewPlayer(
    private val scope: CoroutineScope
) {
    private var mediaPlayer: MediaPlayer? = null
    private var tickerJob: Job? = null
    private var preparedPath: String? = null

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    @Volatile private var startMs: Long = 0L
    @Volatile private var endMs: Long = 0L
    @Volatile private var fadeInMs: Long = 0L
    @Volatile private var fadeOutMs: Long = 0L
    @Volatile private var loopEnabled: Boolean = true

    fun load(file: File) {
        stop()
        release()
        try {
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                setDataSource(file.absolutePath)
                prepare()
                setOnCompletionListener {
                    if (loopEnabled && _isPlaying.value) {
                        seekTo(startMs.toInt())
                        start()
                    } else {
                        _isPlaying.value = false
                        _positionMs.value = startMs
                        stopTicker()
                    }
                }
            }
            mediaPlayer = mp
            preparedPath = file.absolutePath
        } catch (_: Exception) {
            mediaPlayer = null
            preparedPath = null
        }
    }

    fun updateSelection(
        startMs: Long,
        endMs: Long,
        fadeInMs: Long,
        fadeOutMs: Long,
        loopEnabled: Boolean
    ) {
        this.startMs = startMs
        this.endMs = endMs
        this.fadeInMs = fadeInMs
        this.fadeOutMs = fadeOutMs
        this.loopEnabled = loopEnabled

        val current = _positionMs.value
        if (!_isPlaying.value && (current < startMs || current > endMs)) {
            _positionMs.value = startMs
        }
    }

    fun togglePlayPause() {
        if (_isPlaying.value) pause() else play()
    }

    fun play(fromMs: Long? = null) {
        val mp = mediaPlayer ?: return
        if (endMs <= startMs) return

        val targetStart = (fromMs ?: _positionMs.value).let {
            if (it < startMs || it >= endMs - 40L) startMs else it
        }

        try {
            mp.seekTo(targetStart.toInt())
            val initGain = TimeFormatter.computeFadeGain(
                positionMs = (targetStart - startMs).coerceAtLeast(0L),
                selectionDurationMs = (endMs - startMs).coerceAtLeast(1L),
                fadeInMs = fadeInMs,
                fadeOutMs = fadeOutMs
            )
            mp.setVolume(initGain, initGain)
            mp.start()
            _isPlaying.value = true
            _positionMs.value = targetStart
            startTicker()
        } catch (_: Exception) {
            _isPlaying.value = false
        }
    }

    fun pause() {
        stopTicker()
        try {
            mediaPlayer?.takeIf { it.isPlaying }?.pause()
        } catch (_: Exception) {
        }
        _isPlaying.value = false
    }

    fun stop() {
        pause()
        _positionMs.value = startMs
        try {
            mediaPlayer?.seekTo(startMs.toInt())
        } catch (_: Exception) {
        }
    }

    fun seekTo(ms: Long) {
        val clamped = ms.coerceIn(0L, (mediaPlayer?.duration?.toLong() ?: endMs).coerceAtLeast(0L))
        _positionMs.value = clamped
        try {
            mediaPlayer?.seekTo(clamped.toInt())
        } catch (_: Exception) {
        }
    }

    private fun startTicker() {
        stopTicker()
        tickerJob = scope.launch {
            while (isActive && _isPlaying.value) {
                val mp = mediaPlayer ?: break
                val pos = try {
                    mp.currentPosition.toLong()
                } catch (_: Exception) {
                    break
                }

                if (pos >= endMs) {
                    if (loopEnabled) {
                        try {
                            mp.seekTo(startMs.toInt())
                            _positionMs.value = startMs
                        } catch (_: Exception) {
                            break
                        }
                    } else {
                        pause()
                        _positionMs.value = startMs
                        break
                    }
                } else {
                    _positionMs.value = pos
                    val relPos = (pos - startMs).coerceAtLeast(0L)
                    val duration = (endMs - startMs).coerceAtLeast(1L)
                    val gain = TimeFormatter.computeFadeGain(relPos, duration, fadeInMs, fadeOutMs)
                    try {
                        mp.setVolume(gain, gain)
                    } catch (_: Exception) {
                    }
                }
                delay(32L)
            }
        }
    }

    private fun stopTicker() {
        tickerJob?.cancel()
        tickerJob = null
    }

    fun release() {
        stopTicker()
        _isPlaying.value = false
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        preparedPath = null
    }
}
