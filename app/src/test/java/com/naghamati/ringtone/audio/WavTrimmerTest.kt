package com.naghamati.ringtone.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import kotlin.math.abs

class WavTrimmerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun trimLossless_copiesExactPcmBytesWithoutModification() {
        val sampleRate = 8_000
        val channels = 1
        val totalFrames = sampleRate * 4 // 4 seconds
        val samples = ShortArray(totalFrames) { i -> ((i * 37) % 20000 - 10000).toShort() }

        val input = writePcm16Wav("input.wav", sampleRate, channels, samples)
        val output = tempFolder.newFile("output_lossless.wav")

        val info = WavTrimmer.trim(input, output, startMs = 1_000L, endMs = 3_000L)

        assertEquals(sampleRate, info.sampleRate)
        assertEquals(channels, info.channels)
        assertEquals(16, info.bitsPerSample)
        assertEquals(2_000L, info.durationMs)

        // Verify output header & exact byte-for-byte PCM equality with source [1s..3s]
        val parsed = WavTrimmer.parseHeader(output)
        assertEquals(16_000L, parsed.totalFrames)
        assertEquals(32_000L, parsed.dataSize)

        val expectedBytes = shortsToBytesLE(samples.copyOfRange(8_000, 24_000))
        val actualBytes = ByteArray(32_000)
        RandomAccessFile(output, "r").use { raf ->
            raf.seek(parsed.dataOffset)
            raf.readFully(actualBytes)
        }
        assertArrayEquals(expectedBytes, actualBytes)
    }

    @Test
    fun trimWithFade_appliesFadeInAndFadeOutWhilePreservingMiddle() {
        val sampleRate = 10_000
        val totalFrames = sampleRate * 2 // 2 seconds
        val constantAmp: Short = 20_000
        val samples = ShortArray(totalFrames) { constantAmp }

        val input = writePcm16Wav("fade_in.wav", sampleRate, 1, samples)
        val output = tempFolder.newFile("fade_out.wav")

        WavTrimmer.trim(
            inputFile = input,
            outputFile = output,
            startMs = 0L,
            endMs = 2_000L,
            fadeInMs = 500L,
            fadeOutMs = 500L
        )

        val outSamples = readPcm16Samples(output)
        assertEquals(20_000, outSamples.size)
        // First sample should be muted (0)
        assertEquals(0, outSamples[0].toInt())
        // Mid fade-in should be ~50%
        assertTrue("Expected ~10000 at mid fade-in, got ${outSamples[2_500]}", abs(outSamples[2_500] - 10_000) < 300)
        // Center should remain full amplitude
        assertEquals(constantAmp.toInt(), outSamples[10_000].toInt())
        // Mid fade-out should be ~50%
        assertTrue("Expected ~10000 at mid fade-out, got ${outSamples[17_500]}", abs(outSamples[17_500] - 10_000) < 300)
        // Last sample should be muted (0)
        assertEquals(0, outSamples.last().toInt())
    }

    @Test
    fun extractWaveform_returnsNormalizedBars() {
        val sampleRate = 8_000
        val samples = ShortArray(sampleRate) { i ->
            if (i < sampleRate / 2) 5_000.toShort() else 25_000.toShort()
        }
        val input = writePcm16Wav("wave.wav", sampleRate, 1, samples)
        val bars = WavTrimmer.extractWaveform(input, targetBarCount = 40)
        assertEquals(40, bars.size)
        assertTrue(bars[5] < bars[35])
        assertEquals(1f, bars.maxOrNull() ?: 0f, 0.001f)
    }

    private fun writePcm16Wav(name: String, sampleRate: Int, channels: Int, samples: ShortArray): File {
        val file = tempFolder.newFile(name)
        val pcmBytes = shortsToBytesLE(samples)
        BufferedOutputStream(FileOutputStream(file)).use { out ->
            WavTrimmer.writeHeader(
                out = out,
                audioFormat = WavTrimmer.FORMAT_PCM,
                channels = channels,
                sampleRate = sampleRate,
                bitsPerSample = 16,
                dataSize = pcmBytes.size.toLong()
            )
            out.write(pcmBytes)
        }
        return file
    }

    private fun shortsToBytesLE(samples: ShortArray): ByteArray {
        val bytes = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val s = samples[i].toInt()
            bytes[i * 2] = (s and 0xFF).toByte()
            bytes[i * 2 + 1] = ((s shr 8) and 0xFF).toByte()
        }
        return bytes
    }

    private fun readPcm16Samples(file: File): ShortArray {
        val info = WavTrimmer.parseHeader(file)
        val bytes = ByteArray(info.dataSize.toInt())
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(info.dataOffset)
            raf.readFully(bytes)
        }
        return ShortArray(bytes.size / 2) { i ->
            ((bytes[i * 2].toInt() and 0xFF) or (bytes[i * 2 + 1].toInt() shl 8)).toShort()
        }
    }
}
