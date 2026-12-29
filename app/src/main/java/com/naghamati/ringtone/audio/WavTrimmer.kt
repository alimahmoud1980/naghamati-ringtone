package com.naghamati.ringtone.audio

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin RIFF/WAVE parser, bit-exact lossless trimmer, PCM fade processor, and WAV writer.
 * Supports PCM integer (8, 16, 24, 32-bit) and IEEE float (32-bit).
 */
object WavTrimmer {

    const val FORMAT_PCM = 1
    const val FORMAT_IEEE_FLOAT = 3
    private const val FORMAT_EXTENSIBLE = 0xFFFE

    data class WavInfo(
        val audioFormat: Int,
        val channels: Int,
        val sampleRate: Int,
        val byteRate: Int,
        val blockAlign: Int,
        val bitsPerSample: Int,
        val dataOffset: Long,
        val dataSize: Long
    ) {
        val totalFrames: Long
            get() = if (blockAlign > 0) dataSize / blockAlign else 0L

        val durationMs: Long
            get() = if (sampleRate > 0) (totalFrames * 1000L) / sampleRate else 0L
    }

    fun parseHeader(file: File): WavInfo {
        RandomAccessFile(file, "r").use { raf ->
            if (raf.length() < 44L) {
                throw IllegalArgumentException("ملف WAV غير صالح أو قصير جداً")
            }
            val riff = readFourCc(raf)
            if (riff != "RIFF" && riff != "RF64") {
                throw IllegalArgumentException("ترويسة ملف WAV غير صالحة")
            }
            raf.skipBytes(4) // file size
            val wave = readFourCc(raf)
            if (wave != "WAVE") {
                throw IllegalArgumentException("الملف ليس بصيغة WAVE")
            }

            var audioFormat = -1
            var channels = -1
            var sampleRate = -1
            var byteRate = -1
            var blockAlign = -1
            var bitsPerSample = -1
            var dataOffset = -1L
            var dataSize = -1L

            val fileLength = raf.length()
            while (raf.filePointer + 8L <= fileLength) {
                val chunkId = readFourCc(raf)
                val chunkSize = readUInt32LE(raf)
                val chunkDataPos = raf.filePointer

                when (chunkId) {
                    "fmt " -> {
                        if (chunkSize < 16L) {
                            throw IllegalArgumentException("مقطع fmt غير مكتمل في ملف WAV")
                        }
                        audioFormat = readUInt16LE(raf)
                        channels = readUInt16LE(raf)
                        sampleRate = readUInt32LE(raf).toInt()
                        byteRate = readUInt32LE(raf).toInt()
                        blockAlign = readUInt16LE(raf)
                        bitsPerSample = readUInt16LE(raf)

                        if (audioFormat == FORMAT_EXTENSIBLE && chunkSize >= 40L) {
                            // cbSize(2) + validBits(2) + channelMask(4) = 8 bytes
                            raf.seek(chunkDataPos + 24L)
                            audioFormat = readUInt16LE(raf)
                        }
                    }
                    "data" -> {
                        dataOffset = chunkDataPos
                        val available = (fileLength - chunkDataPos).coerceAtLeast(0L)
                        dataSize = min(chunkSize, available)
                    }
                }

                // RIFF chunks are word-aligned (even byte boundaries)
                val paddedSize = chunkSize + (chunkSize and 1L)
                val nextPos = chunkDataPos + paddedSize
                if (nextPos <= chunkDataPos || nextPos > fileLength) break
                raf.seek(nextPos)
            }

            if (audioFormat !in listOf(FORMAT_PCM, FORMAT_IEEE_FLOAT)) {
                throw IllegalArgumentException("ترميز WAV غير مدعوم (يدعم PCM و IEEE Float فقط)")
            }
            if (channels <= 0 || sampleRate <= 0 || blockAlign <= 0 || bitsPerSample <= 0) {
                throw IllegalArgumentException("بيانات الصوت في ملف WAV غير صالحة")
            }
            if (dataOffset < 0L || dataSize <= 0L) {
                throw IllegalArgumentException("ملف WAV لا يحتوي على بيانات صوتية")
            }

            return WavInfo(
                audioFormat = audioFormat,
                channels = channels,
                sampleRate = sampleRate,
                byteRate = if (byteRate > 0) byteRate else sampleRate * blockAlign,
                blockAlign = blockAlign,
                bitsPerSample = bitsPerSample,
                dataOffset = dataOffset,
                dataSize = dataSize
            )
        }
    }

    /**
     * Trims a WAV file between [startMs, endMs].
     * When fadeInMs == 0 and fadeOutMs == 0, performs bit-exact lossless byte copy.
     * When fade is requested, applies smooth cosine fade envelope directly at original bit depth.
     */
    fun trim(
        inputFile: File,
        outputFile: File,
        startMs: Long,
        endMs: Long,
        fadeInMs: Long = 0L,
        fadeOutMs: Long = 0L,
        onProgress: ((Float) -> Unit)? = null
    ): WavInfo {
        val info = parseHeader(inputFile)
        val totalFrames = info.totalFrames
        val startFrame = ((startMs.coerceAtLeast(0L) * info.sampleRate) / 1000L)
            .coerceIn(0L, totalFrames)
        val endFrame = ((endMs.coerceAtLeast(0L) * info.sampleRate) / 1000L)
            .coerceIn(startFrame, totalFrames)
        val outputFrames = endFrame - startFrame
        if (outputFrames <= 0L) {
            throw IllegalArgumentException("مدة المقطع المحدد قصيرة جداً")
        }

        val outputDataSize = outputFrames * info.blockAlign
        val fadeInFrames = ((fadeInMs.coerceAtLeast(0L) * info.sampleRate) / 1000L)
            .coerceIn(0L, outputFrames)
        val fadeOutFrames = ((fadeOutMs.coerceAtLeast(0L) * info.sampleRate) / 1000L)
            .coerceIn(0L, outputFrames)
        val applyFade = (fadeInFrames > 0L || fadeOutFrames > 0L)

        outputFile.parentFile?.mkdirs()

        RandomAccessFile(inputFile, "r").use { raf ->
            raf.seek(info.dataOffset + startFrame * info.blockAlign)
            BufferedOutputStream(FileOutputStream(outputFile), 64 * 1024).use { out ->
                writeHeader(
                    out = out,
                    audioFormat = info.audioFormat,
                    channels = info.channels,
                    sampleRate = info.sampleRate,
                    bitsPerSample = info.bitsPerSample,
                    dataSize = outputDataSize
                )

                val chunkFrames = 4096
                val buffer = ByteArray(chunkFrames * info.blockAlign)
                var remainingFrames = outputFrames
                var processedFrames = 0L

                while (remainingFrames > 0L) {
                    val framesToRead = min(chunkFrames.toLong(), remainingFrames).toInt()
                    val bytesToRead = framesToRead * info.blockAlign
                    val bytesRead = raf.read(buffer, 0, bytesToRead)
                    if (bytesRead <= 0) break

                    val actualFrames = bytesRead / info.blockAlign
                    val actualBytes = actualFrames * info.blockAlign

                    if (applyFade) {
                        applyFadeToPcmBuffer(
                            buffer = buffer,
                            frameCount = actualFrames,
                            frameStartIndex = processedFrames,
                            totalFrames = outputFrames,
                            fadeInFrames = fadeInFrames,
                            fadeOutFrames = fadeOutFrames,
                            info = info
                        )
                    }

                    out.write(buffer, 0, actualBytes)
                    processedFrames += actualFrames
                    remainingFrames -= actualFrames
                    onProgress?.invoke((processedFrames.toFloat() / outputFrames.toFloat()).coerceIn(0f, 1f))
                }
            }
        }

        return info.copy(dataOffset = 44L, dataSize = outputDataSize)
    }

    /**
     * Extracts normalized peak amplitude bars (0f..1f) directly from WAV PCM data.
     */
    fun extractWaveform(file: File, targetBarCount: Int = 200): FloatArray {
        val info = parseHeader(file)
        val totalFrames = info.totalFrames
        if (totalFrames <= 0L || targetBarCount <= 0) return FloatArray(0)

        val bars = FloatArray(targetBarCount)
        val framesPerBar = (totalFrames.toDouble() / targetBarCount.toDouble()).coerceAtLeast(1.0)
        val sampleStride = (framesPerBar / 64.0).toInt().coerceAtLeast(1)

        RandomAccessFile(file, "r").use { raf ->
            val chunkFrames = 4096
            val buffer = ByteArray(chunkFrames * info.blockAlign)
            raf.seek(info.dataOffset)

            var globalFrame = 0L
            while (globalFrame < totalFrames) {
                val toReadFrames = min(chunkFrames.toLong(), totalFrames - globalFrame).toInt()
                val bytesRead = raf.read(buffer, 0, toReadFrames * info.blockAlign)
                if (bytesRead <= 0) break

                val readFrames = bytesRead / info.blockAlign
                var f = 0
                while (f < readFrames) {
                    val barIdx = ((globalFrame + f) / framesPerBar).toInt()
                        .coerceIn(0, targetBarCount - 1)
                    val peak = readFramePeak(buffer, f * info.blockAlign, info)
                    if (peak > bars[barIdx]) {
                        bars[barIdx] = peak
                    }
                    f += sampleStride
                }
                globalFrame += readFrames
            }
        }

        val maxPeak = bars.maxOrNull() ?: 0f
        if (maxPeak > 0f) {
            for (i in bars.indices) {
                bars[i] = (bars[i] / maxPeak).coerceIn(0.03f, 1f)
            }
        }
        return bars
    }

    /**
     * Writes a standard 44-byte RIFF/WAVE header (PCM or IEEE float).
     */
    fun writeHeader(
        out: BufferedOutputStream,
        audioFormat: Int,
        channels: Int,
        sampleRate: Int,
        bitsPerSample: Int,
        dataSize: Long
    ) {
        val blockAlign = channels * (bitsPerSample / 8)
        val byteRate = sampleRate * blockAlign
        val riffSize = (36L + dataSize).coerceAtMost(0xFFFFFFFFL)
        val safeDataSize = dataSize.coerceAtMost(0xFFFFFFFFL)

        val header = ByteArray(44)
        // "RIFF"
        header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte()
        header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
        writeUInt32LE(header, 4, riffSize)
        // "WAVE"
        header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte()
        header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
        // "fmt "
        header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte()
        header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
        writeUInt32LE(header, 16, 16L)
        writeUInt16LE(header, 20, audioFormat)
        writeUInt16LE(header, 22, channels)
        writeUInt32LE(header, 24, sampleRate.toLong())
        writeUInt32LE(header, 28, byteRate.toLong())
        writeUInt16LE(header, 32, blockAlign)
        writeUInt16LE(header, 34, bitsPerSample)
        // "data"
        header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte()
        header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
        writeUInt32LE(header, 40, safeDataSize)

        out.write(header, 0, 44)
    }

    /**
     * Patches the RIFF and data chunk sizes inside an already-written 44-byte WAV header.
     */
    fun patchHeaderSizes(file: File, dataSize: Long) {
        RandomAccessFile(file, "rw").use { raf ->
            val buf = ByteArray(4)
            writeUInt32LE(buf, 0, (36L + dataSize).coerceAtMost(0xFFFFFFFFL))
            raf.seek(4L)
            raf.write(buf)
            writeUInt32LE(buf, 0, dataSize.coerceAtMost(0xFFFFFFFFL))
            raf.seek(40L)
            raf.write(buf)
        }
    }

    private fun applyFadeToPcmBuffer(
        buffer: ByteArray,
        frameCount: Int,
        frameStartIndex: Long,
        totalFrames: Long,
        fadeInFrames: Long,
        fadeOutFrames: Long,
        info: WavInfo
    ) {
        val bytesPerSample = info.bitsPerSample / 8
        for (f in 0 until frameCount) {
            val frameIdx = frameStartIndex + f
            val gain = frameGain(frameIdx, totalFrames, fadeInFrames, fadeOutFrames)
            if (gain >= 0.99999) continue

            val frameByteOffset = f * info.blockAlign
            for (ch in 0 until info.channels) {
                val off = frameByteOffset + ch * bytesPerSample
                when {
                    info.audioFormat == FORMAT_PCM && info.bitsPerSample == 16 -> {
                        val s = ((buffer[off].toInt() and 0xFF) or (buffer[off + 1].toInt() shl 8)).toShort()
                        val scaled = (s * gain).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        buffer[off] = (scaled and 0xFF).toByte()
                        buffer[off + 1] = ((scaled shr 8) and 0xFF).toByte()
                    }
                    info.audioFormat == FORMAT_PCM && info.bitsPerSample == 24 -> {
                        var s = (buffer[off].toInt() and 0xFF) or
                            ((buffer[off + 1].toInt() and 0xFF) shl 8) or
                            (buffer[off + 2].toInt() shl 16)
                        if (s and 0x800000 != 0) s = s or -0x1000000
                        val scaled = (s * gain).roundToInt().coerceIn(-8_388_608, 8_388_607)
                        buffer[off] = (scaled and 0xFF).toByte()
                        buffer[off + 1] = ((scaled shr 8) and 0xFF).toByte()
                        buffer[off + 2] = ((scaled shr 16) and 0xFF).toByte()
                    }
                    info.audioFormat == FORMAT_PCM && info.bitsPerSample == 32 -> {
                        val s = (buffer[off].toInt() and 0xFF) or
                            ((buffer[off + 1].toInt() and 0xFF) shl 8) or
                            ((buffer[off + 2].toInt() and 0xFF) shl 16) or
                            (buffer[off + 3].toInt() shl 24)
                        val scaled = (s.toDouble() * gain).coerceIn(Int.MIN_VALUE.toDouble(), Int.MAX_VALUE.toDouble()).toInt()
                        buffer[off] = (scaled and 0xFF).toByte()
                        buffer[off + 1] = ((scaled shr 8) and 0xFF).toByte()
                        buffer[off + 2] = ((scaled shr 16) and 0xFF).toByte()
                        buffer[off + 3] = ((scaled shr 24) and 0xFF).toByte()
                    }
                    info.audioFormat == FORMAT_PCM && info.bitsPerSample == 8 -> {
                        val centered = (buffer[off].toInt() and 0xFF) - 128
                        val scaled = ((centered * gain).roundToInt() + 128).coerceIn(0, 255)
                        buffer[off] = scaled.toByte()
                    }
                    info.audioFormat == FORMAT_IEEE_FLOAT && info.bitsPerSample == 32 -> {
                        val bits = (buffer[off].toInt() and 0xFF) or
                            ((buffer[off + 1].toInt() and 0xFF) shl 8) or
                            ((buffer[off + 2].toInt() and 0xFF) shl 16) or
                            (buffer[off + 3].toInt() shl 24)
                        val sample = Float.fromBits(bits)
                        val scaledBits = (sample * gain.toFloat()).toBits()
                        buffer[off] = (scaledBits and 0xFF).toByte()
                        buffer[off + 1] = ((scaledBits shr 8) and 0xFF).toByte()
                        buffer[off + 2] = ((scaledBits shr 16) and 0xFF).toByte()
                        buffer[off + 3] = ((scaledBits shr 24) and 0xFF).toByte()
                    }
                }
            }
        }
    }

    private fun readFramePeak(buffer: ByteArray, offset: Int, info: WavInfo): Float {
        val bytesPerSample = info.bitsPerSample / 8
        var maxAmp = 0f
        for (ch in 0 until info.channels) {
            val off = offset + ch * bytesPerSample
            val norm = when {
                info.audioFormat == FORMAT_PCM && info.bitsPerSample == 16 -> {
                    val s = ((buffer[off].toInt() and 0xFF) or (buffer[off + 1].toInt() shl 8)).toShort()
                    kotlin.math.abs(s.toInt()) / 32768f
                }
                info.audioFormat == FORMAT_PCM && info.bitsPerSample == 24 -> {
                    var s = (buffer[off].toInt() and 0xFF) or
                        ((buffer[off + 1].toInt() and 0xFF) shl 8) or
                        (buffer[off + 2].toInt() shl 16)
                    if (s and 0x800000 != 0) s = s or -0x1000000
                    kotlin.math.abs(s) / 8_388_608f
                }
                info.audioFormat == FORMAT_PCM && info.bitsPerSample == 32 -> {
                    val s = (buffer[off].toInt() and 0xFF) or
                        ((buffer[off + 1].toInt() and 0xFF) shl 8) or
                        ((buffer[off + 2].toInt() and 0xFF) shl 16) or
                        (buffer[off + 3].toInt() shl 24)
                    kotlin.math.abs(s.toLong()) / 2_147_483_648f
                }
                info.audioFormat == FORMAT_PCM && info.bitsPerSample == 8 -> {
                    kotlin.math.abs((buffer[off].toInt() and 0xFF) - 128) / 128f
                }
                info.audioFormat == FORMAT_IEEE_FLOAT && info.bitsPerSample == 32 -> {
                    val bits = (buffer[off].toInt() and 0xFF) or
                        ((buffer[off + 1].toInt() and 0xFF) shl 8) or
                        ((buffer[off + 2].toInt() and 0xFF) shl 16) or
                        (buffer[off + 3].toInt() shl 24)
                    kotlin.math.abs(Float.fromBits(bits)).coerceIn(0f, 1f)
                }
                else -> 0f
            }
            if (norm > maxAmp) maxAmp = norm
        }
        return maxAmp
    }

    private fun frameGain(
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

    private fun readFourCc(raf: RandomAccessFile): String {
        val bytes = ByteArray(4)
        raf.readFully(bytes)
        return String(bytes, Charsets.US_ASCII)
    }

    private fun readUInt16LE(raf: RandomAccessFile): Int {
        val b0 = raf.readUnsignedByte()
        val b1 = raf.readUnsignedByte()
        return b0 or (b1 shl 8)
    }

    private fun readUInt32LE(raf: RandomAccessFile): Long {
        val b0 = raf.readUnsignedByte().toLong()
        val b1 = raf.readUnsignedByte().toLong()
        val b2 = raf.readUnsignedByte().toLong()
        val b3 = raf.readUnsignedByte().toLong()
        return b0 or (b1 shl 8) or (b2 shl 16) or (b3 shl 24)
    }

    private fun writeUInt16LE(arr: ByteArray, offset: Int, value: Int) {
        arr[offset] = (value and 0xFF).toByte()
        arr[offset + 1] = ((value shr 8) and 0xFF).toByte()
    }

    private fun writeUInt32LE(arr: ByteArray, offset: Int, value: Long) {
        arr[offset] = (value and 0xFFL).toByte()
        arr[offset + 1] = ((value shr 8) and 0xFFL).toByte()
        arr[offset + 2] = ((value shr 16) and 0xFFL).toByte()
        arr[offset + 3] = ((value shr 24) and 0xFFL).toByte()
    }
}
