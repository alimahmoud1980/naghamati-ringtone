package com.naghamati.ringtone.audio

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import java.io.File
import java.nio.ByteBuffer

/**
 * Lossless compressed-sample copy trimmer using Android's MediaExtractor + MediaMuxer.
 * Copies encoded audio samples verbatim (no decoding or re-encoding) for containers/codecs
 * supported by MediaMuxer (e.g., AAC in M4A/MP4, Opus in OGG on API 29+).
 */
object MediaMuxerTrimmer {

    data class MuxerPlan(
        val muxerFormat: Int,
        val extension: String,
        val mimeType: String
    )

    fun planForMime(trackMime: String?): MuxerPlan? {
        if (trackMime == null) return null
        return when (trackMime.lowercase()) {
            MediaFormat.MIMETYPE_AUDIO_AAC -> MuxerPlan(
                muxerFormat = MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4,
                extension = "m4a",
                mimeType = "audio/mp4"
            )
            MediaFormat.MIMETYPE_AUDIO_OPUS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    MuxerPlan(
                        muxerFormat = MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG,
                        extension = "ogg",
                        mimeType = "audio/ogg"
                    )
                } else {
                    null
                }
            }
            else -> null
        }
    }

    fun canTrimLossless(inputFile: File): MuxerPlan? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(inputFile.absolutePath)
            val audioIndex = findAudioTrackIndex(extractor)
            if (audioIndex < 0) return null
            val format = extractor.getTrackFormat(audioIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)
            planForMime(mime)
        } catch (_: Exception) {
            null
        } finally {
            extractor.release()
        }
    }

    fun trimLossless(
        inputFile: File,
        outputFile: File,
        startMs: Long,
        endMs: Long,
        onProgress: ((Float) -> Unit)? = null
    ): MuxerPlan {
        if (endMs <= startMs) {
            throw IllegalArgumentException("وقت النهاية يجب أن يكون أكبر من وقت البداية")
        }

        val startUs = startMs.coerceAtLeast(0L) * 1000L
        val endUs = endMs * 1000L
        val spanUs = (endUs - startUs).coerceAtLeast(1L)

        outputFile.parentFile?.mkdirs()

        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            extractor.setDataSource(inputFile.absolutePath)
            val audioTrackIndex = findAudioTrackIndex(extractor)
            if (audioTrackIndex < 0) {
                throw IllegalArgumentException("لا يوجد مسار صوتي صالح داخل الملف")
            }

            val format = extractor.getTrackFormat(audioTrackIndex)
            val trackMime = format.getString(MediaFormat.KEY_MIME)
            val plan = planForMime(trackMime)
                ?: throw IllegalArgumentException("هذه الصيغة لا تدعم القص المباشر عبر MediaMuxer")

            extractor.selectTrack(audioTrackIndex)

            muxer = MediaMuxer(outputFile.absolutePath, plan.muxerFormat)
            val muxerTrackIndex = muxer.addTrack(format)
            muxer.start()
            muxerStarted = true

            val maxInputSize = if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE).coerceAtLeast(64 * 1024)
            } else {
                256 * 1024
            }
            val buffer = ByteBuffer.allocate(maxInputSize)
            val bufferInfo = MediaCodec.BufferInfo()

            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            var firstSampleTimeUs = -1L
            var lastWrittenPtsUs = -1L
            var samplesWritten = 0

            while (true) {
                buffer.clear()
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break

                val sampleTimeUs = extractor.sampleTime
                if (sampleTimeUs < 0L) {
                    extractor.advance()
                    continue
                }

                if (sampleTimeUs > endUs) break

                if (sampleTimeUs >= startUs) {
                    if (firstSampleTimeUs < 0L) {
                        firstSampleTimeUs = sampleTimeUs
                    }
                    var pts = (sampleTimeUs - firstSampleTimeUs).coerceAtLeast(0L)
                    if (pts <= lastWrittenPtsUs) {
                        pts = lastWrittenPtsUs + 1L
                    }
                    lastWrittenPtsUs = pts

                    val flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                        MediaCodec.BUFFER_FLAG_KEY_FRAME
                    } else {
                        0
                    }

                    bufferInfo.offset = 0
                    bufferInfo.size = sampleSize
                    bufferInfo.presentationTimeUs = pts
                    bufferInfo.flags = flags

                    muxer.writeSampleData(muxerTrackIndex, buffer, bufferInfo)
                    samplesWritten++

                    if (samplesWritten % 20 == 0) {
                        onProgress?.invoke(((sampleTimeUs - startUs).toFloat() / spanUs.toFloat()).coerceIn(0f, 1f))
                    }
                }

                extractor.advance()
            }

            if (samplesWritten == 0) {
                throw IllegalArgumentException("لم يتم العثور على عينات صوتية في المدة المحددة")
            }

            onProgress?.invoke(1f)
            return plan
        } catch (e: Exception) {
            if (outputFile.exists()) outputFile.delete()
            throw e
        } finally {
            try {
                if (muxerStarted) muxer?.stop()
            } catch (_: Exception) {
            }
            try {
                muxer?.release()
            } catch (_: Exception) {
            }
            extractor.release()
        }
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
