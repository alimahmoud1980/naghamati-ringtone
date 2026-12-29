package com.naghamati.ringtone.audio

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.File
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Extracts normalized waveform peak amplitudes (0f..1f) for rendering the interactive editor.
 * Uses a fast pure-PCM path for WAV files and a sampled MediaCodec path for compressed formats
 * (MP3, M4A/AAC, OGG/Opus, FLAC) so even long tracks extract quickly and smoothly.
 */
object WaveformExtractor {

    private const val TIMEOUT_US = 8_000L

    fun extract(file: File, totalDurationMs: Long, barCount: Int = 180): FloatArray {
        if (barCount <= 0 || !file.exists()) return FloatArray(0)

        // Fast path for WAV files
        try {
            val wavBars = WavTrimmer.extractWaveform(file, barCount)
            if (wavBars.isNotEmpty()) return wavBars
        } catch (_: Exception) {
            // Fall through to MediaCodec extractor
        }

        return extractViaMediaCodec(file, totalDurationMs, barCount)
    }

    private fun extractViaMediaCodec(file: File, totalDurationMs: Long, barCount: Int): FloatArray {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        val bars = FloatArray(barCount)

        try {
            extractor.setDataSource(file.absolutePath)
            val audioIndex = (0 until extractor.trackCount).firstOrNull { idx ->
                extractor.getTrackFormat(idx).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return FloatArray(barCount) { 0.35f }

            val format = extractor.getTrackFormat(audioIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return FloatArray(barCount) { 0.35f }
            val durationUs = when {
                totalDurationMs > 0L -> totalDurationMs * 1000L
                format.containsKey(MediaFormat.KEY_DURATION) -> format.getLong(MediaFormat.KEY_DURATION)
                else -> 0L
            }
            if (durationUs <= 0L) return FloatArray(barCount) { 0.35f }

            var channelCount = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            } else 2
            var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

            extractor.selectTrack(audioIndex)
            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(format, null, null, 0)
            decoder.start()

            val info = MediaCodec.BufferInfo()
            val windowCount = minOf(barCount, 120)
            val windowSpanUs = durationUs / windowCount.toDouble()

            // For short files (< 90s), do one smooth pass; for longer files, jump across windows
            val useWindowSeek = durationUs > 90_000_000L

            if (useWindowSeek) {
                for (w in 0 until windowCount) {
                    val seekUs = (w * windowSpanUs).toLong().coerceIn(0L, durationUs)
                    extractor.seekTo(seekUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                    decoder.flush()

                    var peak = 0f
                    var framesFed = 0
                    var buffersDecoded = 0

                    while (buffersDecoded < 3 && framesFed < 5) {
                        val inIdx = decoder.dequeueInputBuffer(TIMEOUT_US)
                        if (inIdx >= 0) {
                            val inBuf = decoder.getInputBuffer(inIdx)!!
                            val size = extractor.readSampleData(inBuf, 0)
                            if (size < 0) {
                                decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                break
                            }
                            decoder.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                            framesFed++
                        }

                        val outIdx = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
                        when {
                            outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                                val fmt = decoder.outputFormat
                                if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                    channelCount = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                                }
                                if (fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                    pcmEncoding = fmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                                }
                            }
                            outIdx >= 0 -> {
                                val outBuf = decoder.getOutputBuffer(outIdx)
                                if (outBuf != null && info.size > 0) {
                                    val p = computeBufferPeak(outBuf, info.offset, info.size, channelCount, pcmEncoding)
                                    if (p > peak) peak = p
                                    buffersDecoded++
                                }
                                decoder.releaseOutputBuffer(outIdx, false)
                            }
                        }
                    }

                    val startBar = (w * barCount) / windowCount
                    val endBar = (((w + 1) * barCount) / windowCount).coerceAtLeast(startBar + 1).coerceAtMost(barCount)
                    for (b in startBar until endBar) {
                        if (peak > bars[b]) bars[b] = peak
                    }
                }
            } else {
                var inputDone = false
                var outputDone = false
                while (!outputDone) {
                    if (!inputDone) {
                        val inIdx = decoder.dequeueInputBuffer(TIMEOUT_US)
                        if (inIdx >= 0) {
                            val inBuf = decoder.getInputBuffer(inIdx)!!
                            val size = extractor.readSampleData(inBuf, 0)
                            if (size < 0) {
                                decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(inIdx, 0, size, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }

                    val outIdx = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val fmt = decoder.outputFormat
                            if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                channelCount = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                            }
                            if (fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                                pcmEncoding = fmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                            }
                        }
                        outIdx >= 0 -> {
                            val outBuf = decoder.getOutputBuffer(outIdx)
                            if (outBuf != null && info.size > 0) {
                                val barIdx = ((info.presentationTimeUs.toDouble() / durationUs.toDouble()) * barCount)
                                    .toInt()
                                    .coerceIn(0, barCount - 1)
                                val p = computeBufferPeak(outBuf, info.offset, info.size, channelCount, pcmEncoding)
                                if (p > bars[barIdx]) bars[barIdx] = p
                            }
                            decoder.releaseOutputBuffer(outIdx, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                            }
                        }
                    }
                }
            }
        } catch (_: Exception) {
            return FloatArray(barCount) { 0.35f }
        } finally {
            try { decoder?.stop() } catch (_: Exception) {}
            try { decoder?.release() } catch (_: Exception) {}
            extractor.release()
        }

        // Fill any zero-gap bars by neighbor interpolation for a clean visual waveform
        val maxPeak = bars.maxOrNull() ?: 0f
        if (maxPeak <= 0f) {
            return FloatArray(barCount) { 0.35f }
        }
        for (i in bars.indices) {
            if (bars[i] == 0f) {
                val prev = if (i > 0) bars[i - 1] else 0f
                val next = if (i < bars.lastIndex) bars[i + 1] else prev
                bars[i] = (prev + next) * 0.5f
            }
            bars[i] = (bars[i] / maxPeak).coerceIn(0.05f, 1f)
        }
        return bars
    }

    private fun computeBufferPeak(
        buffer: java.nio.ByteBuffer,
        offset: Int,
        size: Int,
        channelCount: Int,
        pcmEncoding: Int
    ): Float {
        buffer.order(ByteOrder.LITTLE_ENDIAN)
        val isFloat = pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT
        val bytesPerSample = if (isFloat) 4 else 2
        val sampleCount = size / bytesPerSample
        if (sampleCount <= 0) return 0f

        val stride = (sampleCount / 128).coerceAtLeast(1) * channelCount.coerceAtLeast(1)
        var maxAmp = 0f
        var pos = offset
        val limit = offset + size - bytesPerSample

        while (pos <= limit) {
            val amp = if (isFloat) {
                abs(buffer.getFloat(pos)).coerceIn(0f, 1f)
            } else {
                abs(buffer.getShort(pos).toInt()) / 32768f
            }
            if (amp > maxAmp) maxAmp = amp
            pos += stride * bytesPerSample
        }
        return maxAmp
    }
}
