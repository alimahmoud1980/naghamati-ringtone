package com.naghamati.ringtone.audio

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Decodes the selected audio segment [startMs, endMs] using Android's MediaExtractor + MediaCodec,
 * applies sample-accurate cosine Fade In / Fade Out envelopes in PCM, and writes either:
 * - Lossless 16-bit PCM WAV (zero compression loss)
 * - High-quality M4A (AAC-LC up to 320 kbps, preserving original sample rate & channels)
 */
object PcmFadeTranscoder {

    private const val TIMEOUT_US = 10_000L

    fun exportToWav(
        inputFile: File,
        outputFile: File,
        startMs: Long,
        endMs: Long,
        fadeInMs: Long,
        fadeOutMs: Long,
        onProgress: ((Float) -> Unit)? = null
    ): Long {
        if (endMs <= startMs) {
            throw IllegalArgumentException("وقت النهاية يجب أن يكون أكبر من وقت البداية")
        }

        outputFile.parentFile?.mkdirs()

        val startUs = startMs.coerceAtLeast(0L) * 1000L
        val endUs = endMs * 1000L
        val targetDurationMs = (endMs - startMs).coerceAtLeast(1L)

        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var pcmOut: BufferedOutputStream? = null

        var sampleRate = 44100
        var channels = 2
        var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT
        var totalFramesWritten = 0L
        var totalBytesWritten = 0L

        try {
            extractor.setDataSource(inputFile.absolutePath)
            val trackIndex = findAudioTrackIndex(extractor)
            if (trackIndex < 0) throw IllegalArgumentException("لا يوجد مسار صوتي في الملف")

            val inputFormat = extractor.getTrackFormat(trackIndex)
            val mime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalArgumentException("تعذر معرفة ترميز الملف الصوتي")

            sampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else 44100
            channels = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceIn(1, 2)
            } else 2

            extractor.selectTrack(trackIndex)
            // Seek slightly before startUs to ensure decoder warm-up frames are accurate
            extractor.seekTo((startUs - 200_000L).coerceAtLeast(0L), MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            decoder = MediaCodec.createDecoderByType(mime)
            decoder.configure(inputFormat, null, null, 0)
            decoder.start()

            pcmOut = BufferedOutputStream(FileOutputStream(outputFile), 64 * 1024)
            // Write placeholder 44-byte WAV header; patched after decoding completes
            WavTrimmer.writeHeader(
                out = pcmOut,
                audioFormat = WavTrimmer.FORMAT_PCM,
                channels = channels,
                sampleRate = sampleRate,
                bitsPerSample = 16,
                dataSize = 0L
            )

            val expectedTotalFrames = ((targetDurationMs * sampleRate) / 1000L).coerceAtLeast(1L)
            val fadeInFrames = ((fadeInMs.coerceAtLeast(0L) * sampleRate) / 1000L).coerceIn(0L, expectedTotalFrames)
            val fadeOutFrames = ((fadeOutMs.coerceAtLeast(0L) * sampleRate) / 1000L).coerceIn(0L, expectedTotalFrames)

            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var headerChannels = channels
            var headerSampleRate = sampleRate
            var headerUpdated = false

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(TIMEOUT_US)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(inBuf, 0)
                        val sampleTimeUs = extractor.sampleTime
                        if (sampleSize < 0 || sampleTimeUs > endUs + 50_000L) {
                            decoder.queueInputBuffer(
                                inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, sampleTimeUs, 0)
                            extractor.advance()
                        }
                    }
                }

                val outIdx = decoder.dequeueOutputBuffer(info, TIMEOUT_US)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val fmt = decoder.outputFormat
                        if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        if (fmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEncoding = fmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                        headerChannels = channels.coerceIn(1, 2)
                        headerSampleRate = sampleRate
                        headerUpdated = true
                    }
                    outIdx >= 0 -> {
                        val outBuf = decoder.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            val bufStartUs = info.presentationTimeUs
                            val isFloat = pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT
                            val bytesPerSample = if (isFloat) 4 else 2
                            val frameBytes = bytesPerSample * channels
                            val frameCount = info.size / frameBytes
                            val bufDurationUs = if (sampleRate > 0) {
                                (frameCount.toLong() * 1_000_000L) / sampleRate.toLong()
                            } else 0L
                            val bufEndUs = bufStartUs + bufDurationUs

                            if (bufEndUs > startUs && bufStartUs < endUs) {
                                val skipFrames = if (bufStartUs < startUs) {
                                    (((startUs - bufStartUs) * sampleRate) / 1_000_000L)
                                        .toInt().coerceIn(0, frameCount)
                                } else 0
                                val remainingNeeded = (expectedTotalFrames - totalFramesWritten).coerceAtLeast(0L)
                                val takeFrames = min(
                                    (frameCount - skipFrames).toLong(),
                                    remainingNeeded
                                ).toInt()

                                if (takeFrames > 0) {
                                    outBuf.position(info.offset + skipFrames * frameBytes)
                                    outBuf.order(ByteOrder.LITTLE_ENDIAN)

                                    val outChannels = channels.coerceIn(1, 2)
                                    val chunk = ByteArray(takeFrames * outChannels * 2)
                                    var chunkOffset = 0

                                    for (f in 0 until takeFrames) {
                                        val gain = computeFrameGain(
                                            frameIdx = totalFramesWritten + f,
                                            totalFrames = expectedTotalFrames,
                                            fadeInFrames = fadeInFrames,
                                            fadeOutFrames = fadeOutFrames
                                        )
                                        for (ch in 0 until outChannels) {
                                            val rawSample = if (isFloat) {
                                                outBuf.float.coerceIn(-1f, 1f).toDouble()
                                            } else {
                                                outBuf.short / 32768.0
                                            }
                                            val scaled = (rawSample * gain * 32767.0)
                                                .roundToInt()
                                                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                                            chunk[chunkOffset++] = (scaled and 0xFF).toByte()
                                            chunk[chunkOffset++] = ((scaled shr 8) and 0xFF).toByte()
                                        }
                                        // Skip extra channels if source had > 2 channels
                                        if (channels > outChannels) {
                                            outBuf.position(outBuf.position() + (channels - outChannels) * bytesPerSample)
                                        }
                                    }

                                    pcmOut.write(chunk, 0, chunkOffset)
                                    totalFramesWritten += takeFrames
                                    totalBytesWritten += chunkOffset

                                    onProgress?.invoke(
                                        (totalFramesWritten.toFloat() / expectedTotalFrames.toFloat())
                                            .coerceIn(0f, 1f)
                                    )
                                }
                            }

                            if (bufStartUs >= endUs || totalFramesWritten >= expectedTotalFrames) {
                                outputDone = true
                            }
                        }
                        decoder.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            pcmOut.flush()
            pcmOut.close()
            pcmOut = null

            if (totalFramesWritten == 0L) {
                outputFile.delete()
                throw IllegalArgumentException("تعذر فك ترميز المقطع الصوتي المحدد")
            }

            if (headerUpdated) {
                // Rewrite full header if decoder changed sample rate or channel count
                java.io.RandomAccessFile(outputFile, "rw").use { raf ->
                    val baos = java.io.ByteArrayOutputStream(44)
                    val bos = BufferedOutputStream(baos)
                    WavTrimmer.writeHeader(
                        out = bos,
                        audioFormat = WavTrimmer.FORMAT_PCM,
                        channels = headerChannels,
                        sampleRate = headerSampleRate,
                        bitsPerSample = 16,
                        dataSize = totalBytesWritten
                    )
                    bos.flush()
                    raf.seek(0L)
                    raf.write(baos.toByteArray())
                }
            } else {
                WavTrimmer.patchHeaderSizes(outputFile, totalBytesWritten)
            }

            onProgress?.invoke(1f)
            return (totalFramesWritten * 1000L) / headerSampleRate.coerceAtLeast(1)
        } catch (e: Exception) {
            try { pcmOut?.close() } catch (_: Exception) {}
            if (outputFile.exists()) outputFile.delete()
            throw e
        } finally {
            try { pcmOut?.close() } catch (_: Exception) {}
            try { decoder?.stop() } catch (_: Exception) {}
            try { decoder?.release() } catch (_: Exception) {}
            extractor.release()
        }
    }

    /**
     * Decodes [startMs, endMs] with smooth cosine fade into a high-quality M4A (AAC-LC) file.
     */
    fun exportToM4aAac(
        inputFile: File,
        outputFile: File,
        startMs: Long,
        endMs: Long,
        fadeInMs: Long,
        fadeOutMs: Long,
        bitrateBps: Int = 256_000,
        onProgress: ((Float) -> Unit)? = null
    ): Long {
        // Stage through a temporary lossless WAV for glitch-free, sample-accurate fade & timing
        val tempWav = File(outputFile.parentFile, ".tmp_${System.nanoTime()}.wav")
        return try {
            val wavDurationMs = exportToWav(
                inputFile = inputFile,
                outputFile = tempWav,
                startMs = startMs,
                endMs = endMs,
                fadeInMs = fadeInMs,
                fadeOutMs = fadeOutMs,
                onProgress = { p -> onProgress?.invoke(p * 0.55f) }
            )
            encodeWavToM4a(
                wavFile = tempWav,
                m4aFile = outputFile,
                bitrateBps = bitrateBps,
                onProgress = { p -> onProgress?.invoke(0.55f + p * 0.45f) }
            )
            wavDurationMs
        } finally {
            tempWav.delete()
        }
    }

    private fun encodeWavToM4a(
        wavFile: File,
        m4aFile: File,
        bitrateBps: Int,
        onProgress: ((Float) -> Unit)? = null
    ) {
        val wavInfo = WavTrimmer.parseHeader(wavFile)
        val outSampleRate = wavInfo.sampleRate.coerceIn(8000, 48000)
        val outChannels = wavInfo.channels.coerceIn(1, 2)
        val targetBitrate = bitrateBps.coerceIn(128_000, 320_000)

        m4aFile.parentFile?.mkdirs()

        val format = MediaFormat.createAudioFormat(
            MediaFormat.MIMETYPE_AUDIO_AAC,
            outSampleRate,
            outChannels
        ).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, targetBitrate)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32 * 1024)
        }

        val encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var trackIndex = -1

        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()

            muxer = MediaMuxer(m4aFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val bufferInfo = MediaCodec.BufferInfo()
            val frameSizeBytes = outChannels * 2
            var inputDone = false
            var outputDone = false
            var framesFed = 0L
            val totalFrames = wavInfo.totalFrames.coerceAtLeast(1L)

            java.io.RandomAccessFile(wavFile, "r").use { raf ->
                raf.seek(wavInfo.dataOffset)
                var remainingBytes = wavInfo.dataSize
                val tempChunk = ByteArray(8192)

                while (!outputDone) {
                    if (!inputDone) {
                        val inIdx = encoder.dequeueInputBuffer(TIMEOUT_US)
                        if (inIdx >= 0) {
                            val inBuf = encoder.getInputBuffer(inIdx)!!
                            inBuf.clear()
                            val maxRead = minOf(
                                inBuf.remaining().toLong(),
                                tempChunk.size.toLong(),
                                remainingBytes
                            ).toInt()
                            // Align to full PCM frame
                            val alignedRead = (maxRead / frameSizeBytes) * frameSizeBytes

                            if (alignedRead <= 0) {
                                val ptsUs = (framesFed * 1_000_000L) / outSampleRate.toLong()
                                encoder.queueInputBuffer(
                                    inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                val read = raf.read(tempChunk, 0, alignedRead)
                                if (read <= 0) {
                                    val ptsUs = (framesFed * 1_000_000L) / outSampleRate.toLong()
                                    encoder.queueInputBuffer(
                                        inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                    )
                                    inputDone = true
                                } else {
                                    inBuf.put(tempChunk, 0, read)
                                    val ptsUs = (framesFed * 1_000_000L) / outSampleRate.toLong()
                                    encoder.queueInputBuffer(inIdx, 0, read, ptsUs, 0)
                                    framesFed += read / frameSizeBytes
                                    remainingBytes -= read
                                    onProgress?.invoke((framesFed.toFloat() / totalFrames.toFloat()).coerceIn(0f, 1f))
                                }
                            }
                        }
                    }

                    val outIdx = encoder.dequeueOutputBuffer(bufferInfo, TIMEOUT_US)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (muxerStarted) throw IllegalStateException("تغير تنسيق الإخراج بشكل غير متوقع")
                            trackIndex = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        outIdx >= 0 -> {
                            val outBuf = encoder.getOutputBuffer(outIdx)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                                bufferInfo.size = 0
                            }
                            if (outBuf != null && bufferInfo.size > 0 && muxerStarted) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                muxer.writeSampleData(trackIndex, outBuf, bufferInfo)
                            }
                            encoder.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                            }
                        }
                    }
                }
            }
            onProgress?.invoke(1f)
        } catch (e: Exception) {
            if (m4aFile.exists()) m4aFile.delete()
            throw e
        } finally {
            try { if (muxerStarted) muxer?.stop() } catch (_: Exception) {}
            try { muxer?.release() } catch (_: Exception) {}
            try { encoder.stop() } catch (_: Exception) {}
            try { encoder.release() } catch (_: Exception) {}
        }
    }

    private fun computeFrameGain(
        frameIdx: Long,
        totalFrames: Long,
        fadeInFrames: Long,
        fadeOutFrames: Long
    ): Double {
        var gain = 1.0
        if (fadeInFrames > 0L && frameIdx < fadeInFrames) {
            val t = frameIdx.toDouble() / fadeInFrames.toDouble()
            gain *= 0.5 * (1.0 - cos(Math.PI * t))
        }
        if (fadeOutFrames > 0L && frameIdx >= totalFrames - fadeOutFrames) {
            val remaining = (totalFrames - 1L - frameIdx).coerceAtLeast(0L)
            val t = remaining.toDouble() / fadeOutFrames.toDouble()
            gain *= 0.5 * (1.0 - cos(Math.PI * t))
        }
        return gain.coerceIn(0.0, 1.0)
    }

    private fun findAudioTrackIndex(extractor: MediaExtractor): Int {
        for (i in 0 until extractor.trackCount) {
            val format = extractor.getTrackFormat(i)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
            if (mime.startsWith("audio/")) return i
        }
        return -1
    }
}
