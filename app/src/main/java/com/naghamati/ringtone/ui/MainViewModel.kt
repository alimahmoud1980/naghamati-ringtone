package com.naghamati.ringtone.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.naghamati.ringtone.audio.AudioTrimEngine
import com.naghamati.ringtone.audio.RingtonePreviewPlayer
import com.naghamati.ringtone.audio.WaveformExtractor
import com.naghamati.ringtone.model.AudioMetadata
import com.naghamati.ringtone.model.OutputFormat
import com.naghamati.ringtone.model.RingtoneTarget
import com.naghamati.ringtone.model.SavedRingtoneResult
import com.naghamati.ringtone.model.TrimRequest
import com.naghamati.ringtone.storage.RingtoneSaver
import com.naghamati.ringtone.storage.RingtoneSetter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class MainUiState(
    val isLoadingFile: Boolean = false,
    val isExtractingWaveform: Boolean = false,
    val isExporting: Boolean = false,
    val exportProgress: Float = 0f,
    val metadata: AudioMetadata? = null,
    val waveform: FloatArray = FloatArray(0),
    val startMs: Long = 0L,
    val endMs: Long = 0L,
    val fadeInMs: Long = 0L,
    val fadeOutMs: Long = 0L,
    val loopEnabled: Boolean = true,
    val outputFormat: OutputFormat = OutputFormat.LOSSLESS_ORIGINAL,
    val ringtoneTarget: RingtoneTarget = RingtoneTarget.RINGTONE,
    val outputName: String = "",
    val errorMessage: String? = null,
    val lastResult: SavedRingtoneResult? = null,
    val needsWriteSettingsPermission: Boolean = false,
    val pendingApplyUri: Uri? = null,
    val pendingApplyTarget: RingtoneTarget? = null
) {
    val selectedDurationMs: Long
        get() = (endMs - startMs).coerceAtLeast(0L)

    val hasFade: Boolean
        get() = fadeInMs > 0L || fadeOutMs > 0L
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(MainUiState())
    val uiState: StateFlow<MainUiState> = _uiState.asStateFlow()

    val previewPlayer = RingtonePreviewPlayer(viewModelScope)

    private var stagedFile: File? = null
    private val minSelectionMs = 300L

    fun loadAudioUri(uri: Uri) {
        previewPlayer.stop()
        _uiState.update {
            it.copy(
                isLoadingFile = true,
                isExtractingWaveform = false,
                errorMessage = null,
                lastResult = null
            )
        }

        viewModelScope.launch {
            try {
                val (file, metadata) = withContext(Dispatchers.IO) {
                    AudioTrimEngine.stageInputFile(getApplication(), uri, stagedFile)
                }
                stagedFile = file

                // Default selection: first 30 seconds (or full track if shorter)
                val defaultEnd = minOf(metadata.durationMs, 30_000L).coerceAtLeast(
                    minOf(metadata.durationMs, minSelectionMs)
                )
                val suggestedName = "${metadata.baseName}_ringtone"

                _uiState.update {
                    it.copy(
                        isLoadingFile = false,
                        isExtractingWaveform = true,
                        metadata = metadata,
                        waveform = FloatArray(0),
                        startMs = 0L,
                        endMs = defaultEnd,
                        fadeInMs = 0L,
                        fadeOutMs = 0L,
                        outputFormat = OutputFormat.LOSSLESS_ORIGINAL,
                        outputName = suggestedName,
                        errorMessage = null
                    )
                }

                withContext(Dispatchers.IO) {
                    previewPlayer.load(file)
                }
                syncPlayerSelection()

                val bars = withContext(Dispatchers.IO) {
                    WaveformExtractor.extract(file, metadata.durationMs, barCount = 200)
                }
                _uiState.update {
                    it.copy(
                        waveform = bars,
                        isExtractingWaveform = false
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingFile = false,
                        isExtractingWaveform = false,
                        errorMessage = e.message ?: "تعذر قراءة الملف الصوتي"
                    )
                }
            }
        }
    }

    fun updateStartMs(rawMs: Long) {
        val meta = _uiState.value.metadata ?: return
        val maxStart = (_uiState.value.endMs - minSelectionMs).coerceAtLeast(0L)
        val clamped = rawMs.coerceIn(0L, minOf(maxStart, meta.durationMs))
        _uiState.update { it.copy(startMs = clamped, errorMessage = null) }
        syncPlayerSelection()
        if (previewPlayer.positionMs.value < clamped) {
            previewPlayer.seekTo(clamped)
        }
    }

    fun updateEndMs(rawMs: Long) {
        val meta = _uiState.value.metadata ?: return
        val minEnd = (_uiState.value.startMs + minSelectionMs).coerceAtMost(meta.durationMs)
        val clamped = rawMs.coerceIn(minEnd, meta.durationMs)
        _uiState.update { it.copy(endMs = clamped, errorMessage = null) }
        syncPlayerSelection()
        if (previewPlayer.positionMs.value > clamped) {
            previewPlayer.seekTo(_uiState.value.startMs)
        }
    }

    fun updateFadeInMs(ms: Long) {
        val maxFade = (_uiState.value.selectedDurationMs / 2L).coerceAtMost(5_000L)
        _uiState.update { it.copy(fadeInMs = ms.coerceIn(0L, maxFade)) }
        syncPlayerSelection()
    }

    fun updateFadeOutMs(ms: Long) {
        val maxFade = (_uiState.value.selectedDurationMs / 2L).coerceAtMost(5_000L)
        _uiState.update { it.copy(fadeOutMs = ms.coerceIn(0L, maxFade)) }
        syncPlayerSelection()
    }

    fun toggleLoop() {
        _uiState.update { it.copy(loopEnabled = !it.loopEnabled) }
        syncPlayerSelection()
    }

    fun selectOutputFormat(format: OutputFormat) {
        _uiState.update { it.copy(outputFormat = format) }
    }

    fun selectRingtoneTarget(target: RingtoneTarget) {
        _uiState.update { it.copy(ringtoneTarget = target) }
    }

    fun updateOutputName(name: String) {
        _uiState.update { it.copy(outputName = name) }
    }

    fun togglePlayPause() {
        syncPlayerSelection()
        previewPlayer.togglePlayPause()
    }

    fun stopPreview() {
        previewPlayer.stop()
    }

    fun seekPreview(ms: Long) {
        val meta = _uiState.value.metadata ?: return
        previewPlayer.seekTo(ms.coerceIn(0L, meta.durationMs))
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun dismissResult() {
        _uiState.update { it.copy(lastResult = null) }
    }

    fun dismissPermissionDialog() {
        _uiState.update { it.copy(needsWriteSettingsPermission = false) }
    }

    fun onPermissionCheckAfterResume() {
        val state = _uiState.value
        val uri = state.pendingApplyUri ?: return
        val target = state.pendingApplyTarget ?: return
        if (RingtoneSetter.canModifySystemSettings(getApplication())) {
            val applied = try {
                RingtoneSetter.setAsDefault(getApplication(), uri, target)
            } catch (_: Exception) {
                false
            }
            _uiState.update {
                it.copy(
                    needsWriteSettingsPermission = false,
                    pendingApplyUri = null,
                    pendingApplyTarget = null,
                    lastResult = it.lastResult?.copy(setAsDefault = applied)
                )
            }
        }
    }

    fun applyLastResultAsDefault() {
        val res = _uiState.value.lastResult ?: return
        if (res.target == RingtoneTarget.SAVE_ONLY) return
        val context = getApplication<Application>()
        if (!RingtoneSetter.canModifySystemSettings(context)) {
            _uiState.update {
                it.copy(
                    needsWriteSettingsPermission = true,
                    pendingApplyUri = res.uri,
                    pendingApplyTarget = res.target
                )
            }
            return
        }
        try {
            val ok = RingtoneSetter.setAsDefault(context, res.uri, res.target)
            _uiState.update { it.copy(lastResult = res.copy(setAsDefault = ok)) }
        } catch (e: Exception) {
            _uiState.update { it.copy(errorMessage = e.message ?: "تعذر تعيين النغمة") }
        }
    }

    fun trimSaveAndApply() {
        val state = _uiState.value
        val file = stagedFile ?: return
        val meta = state.metadata ?: return

        if (state.endMs <= state.startMs) {
            _uiState.update { it.copy(errorMessage = "وقت النهاية يجب أن يكون أكبر من وقت البداية") }
            return
        }

        previewPlayer.pause()

        val target = state.ringtoneTarget
        val wantsDefault = target != RingtoneTarget.SAVE_ONLY
        val context = getApplication<Application>()

        _uiState.update {
            it.copy(
                isExporting = true,
                exportProgress = 0f,
                errorMessage = null,
                lastResult = null
            )
        }

        viewModelScope.launch {
            try {
                val outputDir = File(context.cacheDir, "outputs")
                val request = TrimRequest(
                    startMs = state.startMs,
                    endMs = state.endMs,
                    fadeInMs = state.fadeInMs,
                    fadeOutMs = state.fadeOutMs,
                    outputFormat = state.outputFormat,
                    outputBaseName = state.outputName.ifBlank { "${meta.baseName}_ringtone" }
                )

                val trimOutput = withContext(Dispatchers.IO) {
                    AudioTrimEngine.trim(
                        stagedFile = file,
                        metadata = meta,
                        request = request,
                        outputDir = outputDir,
                        onProgress = { p ->
                            _uiState.update { s -> s.copy(exportProgress = p * 0.9f) }
                        }
                    )
                }

                _uiState.update { it.copy(exportProgress = 0.95f) }

                val saved = withContext(Dispatchers.IO) {
                    RingtoneSaver.saveToDevice(
                        context = context,
                        trimOutput = trimOutput,
                        baseName = request.outputBaseName,
                        target = target
                    )
                }

                var appliedAsDefault = false
                var askPermission = false
                if (wantsDefault) {
                    if (RingtoneSetter.canModifySystemSettings(context)) {
                        appliedAsDefault = RingtoneSetter.setAsDefault(context, saved.uri, target)
                    } else {
                        askPermission = true
                    }
                }

                _uiState.update {
                    it.copy(
                        isExporting = false,
                        exportProgress = 1f,
                        needsWriteSettingsPermission = askPermission,
                        pendingApplyUri = if (askPermission) saved.uri else null,
                        pendingApplyTarget = if (askPermission) target else null,
                        lastResult = SavedRingtoneResult(
                            uri = saved.uri,
                            displayName = saved.displayName,
                            relativeLocation = saved.relativeLocation,
                            target = target,
                            wasLosslessCopy = trimOutput.wasLosslessCopy,
                            fileSizeBytes = trimOutput.fileSizeBytes,
                            durationMs = trimOutput.durationMs,
                            setAsDefault = appliedAsDefault,
                            noteAr = trimOutput.noteAr
                        )
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        exportProgress = 0f,
                        errorMessage = e.message ?: "حدث خطأ أثناء قص وحفظ النغمة"
                    )
                }
            }
        }
    }

    private fun syncPlayerSelection() {
        val s = _uiState.value
        previewPlayer.updateSelection(
            startMs = s.startMs,
            endMs = s.endMs,
            fadeInMs = s.fadeInMs,
            fadeOutMs = s.fadeOutMs,
            loopEnabled = s.loopEnabled
        )
    }

    fun onActivityPause() {
        previewPlayer.pause()
    }

    override fun onCleared() {
        super.onCleared()
        previewPlayer.release()
        stagedFile?.delete()
    }
}
