package com.naghamati.ringtone.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.FileOutputStream

class Mp3FrameTrimmerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun parseFrameHeader_validatesMpeg1Layer3_128kbps_44100Hz() {
        // MPEG1 (11), Layer III (01), no CRC (1) -> 0xFB
        // Bitrate idx 9 (128kbps -> 1001), sampleRate idx 0 (44100Hz -> 00), padding 0 -> 0x90
        // Joint stereo (01) -> 0x40
        val header = Mp3FrameTrimmer.parseFrameHeader(0xFF, 0xFB, 0x90, 0x40)
        assertNotNull(header)
        header!!
        assertEquals(128, header.bitrateKbps)
        assertEquals(44100, header.sampleRate)
        assertEquals(1152, header.samplesPerFrame)
        assertEquals(417, header.frameLength)
        assertEquals(2, header.channelCount)
    }

    @Test
    fun trimLossless_skipsId3v2AndXingAndCopiesExactFrames() {
        val frameLength = 417 // MPEG1 L3 128kbps @ 44100Hz, padding=0 (~26.122ms per frame)
        val totalAudioFrames = 100 // ~2.612 seconds

        val inputFile = tempFolder.newFile("synthetic.mp3")
        val audioFrames = ArrayList<ByteArray>(totalAudioFrames)

        FileOutputStream(inputFile).use { out ->
            // Write a synthetic 20-byte ID3v2.3 tag header + payload
            val id3Payload = ByteArray(20) { 0x42 }
            val id3Header = byteArrayOf(
                'I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(),
                3, 0, 0,
                0, 0, 0, 20 // synchsafe size = 20
            )
            out.write(id3Header)
            out.write(id3Payload)

            // Write a Xing VBR metadata header frame (should be skipped!)
            val xingFrame = ByteArray(frameLength) { 0 }
            xingFrame[0] = 0xFF.toByte()
            xingFrame[1] = 0xFB.toByte()
            xingFrame[2] = 0x90.toByte()
            xingFrame[3] = 0x40.toByte() // stereo -> sideInfo = 32, Xing at offset 36
            val xingTag = "Xing".toByteArray(Charsets.US_ASCII)
            System.arraycopy(xingTag, 0, xingFrame, 36, 4)
            out.write(xingFrame)

            // Write 100 uniquely stamped audio frames
            for (i in 0 until totalAudioFrames) {
                val frame = ByteArray(frameLength) { ((i + it) and 0x7F).toByte() }
                frame[0] = 0xFF.toByte()
                frame[1] = 0xFB.toByte()
                frame[2] = 0x90.toByte()
                frame[3] = 0x40.toByte()
                // Stamp frame index cleanly into bytes 4..5
                frame[4] = (i and 0xFF).toByte()
                audioFrames.add(frame)
                out.write(frame)
            }
        }

        assertTrue(Mp3FrameTrimmer.canTrimLossless(inputFile))

        val outputFile = tempFolder.newFile("trimmed.mp3")
        // Trim roughly [500ms, 1500ms]
        val summary = Mp3FrameTrimmer.trimLossless(inputFile, outputFile, startMs = 500L, endMs = 1_500L)

        assertEquals(44100, summary.sampleRate)
        assertEquals(128, summary.averageBitrateKbps)
        assertTrue(summary.durationMs in 980L..1060L)

        // Verify output consists of verbatim concatenated source frames (zero re-encode!)
        val frameDurationUs = (1152L * 1_000_000L) / 44100L
        val expectedBytes = ByteArrayOutputStream()
        var currentUs = 0L
        for (i in 0 until totalAudioFrames) {
            val fStart = currentUs
            val fEnd = currentUs + frameDurationUs
            if (fEnd > 500_000L && fStart < 1_500_000L) {
                expectedBytes.write(audioFrames[i])
            }
            currentUs = fEnd
        }

        assertArrayEquals(expectedBytes.toByteArray(), outputFile.readBytes())
    }
}
