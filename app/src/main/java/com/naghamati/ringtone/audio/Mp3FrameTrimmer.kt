package com.naghamati.ringtone.audio

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile

/**
 * Pure-Kotlin MPEG-1 / MPEG-2 / MPEG-2.5 Layer III lossless frame-level MP3 trimmer.
 * Copies raw compressed audio frames directly without decoding or re-encoding,
 * preserving 100% of the original audio quality (CBR and VBR supported).
 */
object Mp3FrameTrimmer {

    data class Mp3FrameHeader(
        val versionId: Int,       // 0=MPEG2.5, 2=MPEG2, 3=MPEG1
        val bitrateKbps: Int,
        val sampleRate: Int,
        val padding: Int,
        val samplesPerFrame: Int,
        val channelMode: Int,     // 3=Mono, else Stereo/Joint/Dual
        val frameLength: Int
    ) {
        val durationUs: Long
            get() = (samplesPerFrame.toLong() * 1_000_000L) / sampleRate.toLong()

        val channelCount: Int
            get() = if (channelMode == 3) 1 else 2

        val sideInfoSize: Int
            get() = when (versionId) {
                3 -> if (channelMode == 3) 17 else 32
                else -> if (channelMode == 3) 9 else 17
            }
    }

    data class TrimSummary(
        val framesCopied: Int,
        val durationMs: Long,
        val sampleRate: Int,
        val channelCount: Int,
        val averageBitrateKbps: Int,
        val isVbr: Boolean
    )

    private val BITRATES_MPEG1_L3 = intArrayOf(
        0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0
    )
    private val BITRATES_MPEG2_L3 = intArrayOf(
        0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0
    )
    private val SAMPLE_RATES_MPEG1 = intArrayOf(44100, 48000, 32000, 0)
    private val SAMPLE_RATES_MPEG2 = intArrayOf(22050, 24000, 16000, 0)
    private val SAMPLE_RATES_MPEG25 = intArrayOf(11025, 12000, 8000, 0)

    /**
     * Parses a 4-byte MPEG Layer III frame header. Returns null if not a valid frame header.
     */
    fun parseFrameHeader(b0: Int, b1: Int, b2: Int, b3: Int): Mp3FrameHeader? {
        val u0 = b0 and 0xFF
        val u1 = b1 and 0xFF
        val u2 = b2 and 0xFF
        val u3 = b3 and 0xFF

        // Syncword: 11 set bits (0xFF and top 3 bits of byte 1)
        if (u0 != 0xFF || (u1 and 0xE0) != 0xE0) return null

        val versionId = (u1 shr 3) and 0x03
        val layerId = (u1 shr 1) and 0x03
        if (versionId == 1) return null     // reserved
        if (layerId != 1) return null       // only Layer III (MP3)

        val bitrateIdx = (u2 shr 4) and 0x0F
        val sampleRateIdx = (u2 shr 2) and 0x03
        val padding = (u2 shr 1) and 0x01
        if (bitrateIdx == 0 || bitrateIdx == 15) return null
        if (sampleRateIdx == 3) return null

        val bitrateKbps = if (versionId == 3) {
            BITRATES_MPEG1_L3[bitrateIdx]
        } else {
            BITRATES_MPEG2_L3[bitrateIdx]
        }
        val sampleRate = when (versionId) {
            3 -> SAMPLE_RATES_MPEG1[sampleRateIdx]
            2 -> SAMPLE_RATES_MPEG2[sampleRateIdx]
            0 -> SAMPLE_RATES_MPEG25[sampleRateIdx]
            else -> return null
        }
        if (bitrateKbps <= 0 || sampleRate <= 0) return null

        val samplesPerFrame = if (versionId == 3) 1152 else 576
        val coefficient = if (versionId == 3) 144 else 72
        val frameLength = ((coefficient * bitrateKbps * 1000) / sampleRate) + padding
        if (frameLength < 4 || frameLength > 4096) return null

        val channelMode = (u3 shr 6) and 0x03
        return Mp3FrameHeader(
            versionId = versionId,
            bitrateKbps = bitrateKbps,
            sampleRate = sampleRate,
            padding = padding,
            samplesPerFrame = samplesPerFrame,
            channelMode = channelMode,
            frameLength = frameLength
        )
    }

    /**
     * Computes byte offset past an optional ID3v2 tag at the start of an MP3 file.
     */
    fun skipId3v2Offset(raf: RandomAccessFile): Long {
        if (raf.length() < 10L) return 0L
        raf.seek(0L)
        val header = ByteArray(10)
        raf.readFully(header)
        if (header[0] != 'I'.code.toByte() ||
            header[1] != 'D'.code.toByte() ||
            header[2] != '3'.code.toByte()
        ) {
            return 0L
        }
        val flags = header[5].toInt() and 0xFF
        val size = ((header[6].toInt() and 0x7F) shl 21) or
            ((header[7].toInt() and 0x7F) shl 14) or
            ((header[8].toInt() and 0x7F) shl 7) or
            (header[9].toInt() and 0x7F)
        val footerSize = if ((flags and 0x10) != 0) 10 else 0
        return (10L + size + footerSize).coerceAtMost(raf.length())
    }

    /**
     * Checks if a file ends with an ID3v1 tag (128 bytes starting with "TAG").
     */
    private fun audioEndOffset(raf: RandomAccessFile): Long {
        val len = raf.length()
        if (len < 128L) return len
        raf.seek(len - 128L)
        val tag = ByteArray(3)
        raf.readFully(tag)
        return if (tag[0] == 'T'.code.toByte() &&
            tag[1] == 'A'.code.toByte() &&
            tag[2] == 'G'.code.toByte()
        ) {
            len - 128L
        } else {
            len
        }
    }

    /**
     * Checks whether the given MP3 frame payload is a Xing/Info/VBRI metadata header frame
     * (which carries VBR seek info instead of audio samples).
     */
    fun isMetadataHeaderFrame(frameBytes: ByteArray, header: Mp3FrameHeader): Boolean {
        val xingPos = 4 + header.sideInfoSize
        if (xingPos + 4 <= frameBytes.size) {
            val tag = String(frameBytes, xingPos, 4, Charsets.US_ASCII)
            if (tag == "Xing" || tag == "Info") return true
        }
        val vbriPos = 4 + 32
        if (vbriPos + 4 <= frameBytes.size) {
            val tag = String(frameBytes, vbriPos, 4, Charsets.US_ASCII)
            if (tag == "VBRI") return true
        }
        return false
    }

    /**
     * Losslessly trims an MP3 file by copying raw MPEG Layer III frames within [startMs, endMs].
     * No decoding or re-encoding occurs.
     */
    fun trimLossless(
        inputFile: File,
        outputFile: File,
        startMs: Long,
        endMs: Long,
        onProgress: ((Float) -> Unit)? = null
    ): TrimSummary {
        if (endMs <= startMs) {
            throw IllegalArgumentException("وقت النهاية يجب أن يكون أكبر من وقت البداية")
        }

        val startUs = startMs.coerceAtLeast(0L) * 1000L
        val endUs = endMs * 1000L

        outputFile.parentFile?.mkdirs()

        RandomAccessFile(inputFile, "r").use { raf ->
            val endLimit = audioEndOffset(raf)
            var pos = findFirstValidFrame(raf, skipId3v2Offset(raf), endLimit)
                ?: throw IllegalArgumentException("لم يتم العثور على إطارات MP3 صالحة في الملف")

            var currentUs = 0L
            var copiedFrames = 0
            var copiedDurationUs = 0L
            var sampleRate = 44100
            var channelCount = 2
            var firstBitrate = -1
            var bitrateSum = 0L
            var isVbr = false
            var checkedMetaFrame = false

            val headerBuf = ByteArray(4)
            var frameBuf = ByteArray(2048)

            BufferedOutputStream(FileOutputStream(outputFile), 64 * 1024).use { out ->
                while (pos + 4L <= endLimit) {
                    raf.seek(pos)
                    raf.readFully(headerBuf)
                    val header = parseFrameHeader(
                        headerBuf[0].toInt(),
                        headerBuf[1].toInt(),
                        headerBuf[2].toInt(),
                        headerBuf[3].toInt()
                    )

                    if (header == null || pos + header.frameLength > endLimit) {
                        val resync = findFirstValidFrame(raf, pos + 1L, endLimit) ?: break
                        pos = resync
                        continue
                    }

                    if (frameBuf.size < header.frameLength) {
                        frameBuf = ByteArray(header.frameLength)
                    }
                    raf.seek(pos)
                    raf.readFully(frameBuf, 0, header.frameLength)

                    if (!checkedMetaFrame) {
                        checkedMetaFrame = true
                        if (isMetadataHeaderFrame(frameBuf, header)) {
                            // Skip Xing/Info/VBRI header frame so duration starts at actual audio frame 0
                            pos += header.frameLength
                            continue
                        }
                    }

                    val frameStartUs = currentUs
                    val frameEndUs = currentUs + header.durationUs

                    if (frameEndUs > startUs && frameStartUs < endUs) {
                        out.write(frameBuf, 0, header.frameLength)
                        copiedFrames++
                        copiedDurationUs += header.durationUs
                        sampleRate = header.sampleRate
                        channelCount = header.channelCount
                        bitrateSum += header.bitrateKbps
                        if (firstBitrate < 0) {
                            firstBitrate = header.bitrateKbps
                        } else if (firstBitrate != header.bitrateKbps) {
                            isVbr = true
                        }
                    }

                    currentUs = frameEndUs
                    pos += header.frameLength

                    if (onProgress != null && endUs > 0L && (copiedFrames % 50 == 0 || frameStartUs >= endUs)) {
                        onProgress((currentUs.toFloat() / endUs.toFloat()).coerceIn(0f, 1f))
                    }

                    if (frameStartUs >= endUs) {
                        break
                    }
                }
            }

            if (copiedFrames == 0) {
                outputFile.delete()
                throw IllegalArgumentException("لم يتم العثور على صوت في المدة المحددة")
            }

            onProgress?.invoke(1f)
            return TrimSummary(
                framesCopied = copiedFrames,
                durationMs = copiedDurationUs / 1000L,
                sampleRate = sampleRate,
                channelCount = channelCount,
                averageBitrateKbps = (bitrateSum / copiedFrames).toInt(),
                isVbr = isVbr
            )
        }
    }

    /**
     * Quick check to verify a file contains valid MPEG Layer III frames.
     */
    fun canTrimLossless(file: File): Boolean {
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val endLimit = audioEndOffset(raf)
                findFirstValidFrame(raf, skipId3v2Offset(raf), endLimit) != null
            }
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Finds the first position where a valid MP3 frame header is immediately followed
     * by another compatible valid MP3 frame header (minimizes false-positive sync matches).
     */
    private fun findFirstValidFrame(raf: RandomAccessFile, startOffset: Long, endLimit: Long): Long? {
        val searchBuf = ByteArray(8192)
        val nextHeader = ByteArray(4)
        var offset = startOffset

        while (offset + 4L < endLimit) {
            raf.seek(offset)
            val bytesToRead = minOf(searchBuf.size.toLong(), endLimit - offset).toInt()
            val read = raf.read(searchBuf, 0, bytesToRead)
            if (read < 4) return null

            for (i in 0..read - 4) {
                val h1 = parseFrameHeader(
                    searchBuf[i].toInt(),
                    searchBuf[i + 1].toInt(),
                    searchBuf[i + 2].toInt(),
                    searchBuf[i + 3].toInt()
                ) ?: continue

                val candidatePos = offset + i
                val nextPos = candidatePos + h1.frameLength
                if (nextPos + 4L > endLimit) {
                    // Single remaining valid frame near EOF
                    return candidatePos
                }

                raf.seek(nextPos)
                raf.readFully(nextHeader)
                val h2 = parseFrameHeader(
                    nextHeader[0].toInt(),
                    nextHeader[1].toInt(),
                    nextHeader[2].toInt(),
                    nextHeader[3].toInt()
                )
                if (h2 != null && h2.versionId == h1.versionId && h2.sampleRate == h1.sampleRate) {
                    return candidatePos
                }
            }

            // Overlap by 3 bytes in case syncword straddles chunk boundary
            if (read < searchBuf.size) break
            offset += (read - 3)
        }
        return null
    }
}
