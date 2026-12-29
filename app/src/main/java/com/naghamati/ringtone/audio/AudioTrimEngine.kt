package com.naghamati.ringtone.audio

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.naghamati.ringtone.model.AudioContainer
import com.naghamati.ringtone.model.AudioMetadata
import com.naghamati.ringtone.model.OutputFormat
import com.naghamati.ringtone.model.TrimOutput
import com.naghamati.ringtone.model.TrimRequest
import java.io.File
import java.io.FileOutputStream

/**
 * Orchestrates metadata extraction, safe caching of picked audio URIs,
 * and smart routing between lossless direct trimming and high-quality fade export.
 */
object AudioTrimEngine {

    /**
     * Copies the picked document URI into the app cache directory so pure-Kotlin
     * random-access trimmers (MP3/WAV) and MediaCodec work reliably across all providers.
     */
    fun stageInputFile(context: Context, uri: Uri, existingCacheFile: File? = null): Pair<File, AudioMetadata> {
        existingCacheFile?.delete()

        val (displayName, reportedSize) = queryDisplayNameAndSize(context, uri)
        val rawMime = context.contentResolver.getType(uri) ?: "audio/mpeg"
        val ext = guessExtension(displayName, rawMime)

        val cacheDir = File(context.cacheDir, "inputs").apply { mkdirs() }
        // Clean older staged inputs
        cacheDir.listFiles()?.forEach { it.delete() }

        val stagedFile = File(cacheDir, "source_${System.currentTimeMillis()}.$ext")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(stagedFile).use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
            }
        } ?: throw IllegalStateException("تعذر فتح الملف الصوتي المحدد")

        if (!stagedFile.exists() || stagedFile.length() == 0L) {
            throw IllegalStateException("الملف الصوتي فارغ أو غير قابل للقراءة")
        }

        val metadata = probeMetadata(
            uri = uri,
            stagedFile = stagedFile,
            displayName = displayName,
            reportedMime = rawMime,
            reportedSize = if (reportedSize > 0L) reportedSize else stagedFile.length()
        )
        return stagedFile to metadata
    }

    fun probeMetadata(
        uri: Uri,
        stagedFile: File,
        displayName: String,
        reportedMime: String,
        reportedSize: Long
    ): AudioMetadata {
        val baseName = displayName.substringBeforeLast('.').ifBlank { "ringtone" }
        var durationMs = 0L
        var sampleRate = 44100
        var channelCount = 2
        var bitrateBps = 0
        var detectedMime = reportedMime

        // Fast-path exact header info for WAV
        val wavInfo = try {
            WavTrimmer.parseHeader(stagedFile)
        } catch (_: Exception) {
            null
        }

        if (wavInfo != null) {
            durationMs = wavInfo.durationMs
            sampleRate = wavInfo.sampleRate
            channelCount = wavInfo.channels
            bitrateBps = wavInfo.byteRate * 8
            detectedMime = "audio/wav"
        } else {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(stagedFile.absolutePath)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                bitrateBps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
                val retMime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                if (!retMime.isNullOrBlank()) detectedMime = retMime
            } catch (_: Exception) {
            } finally {
                try { retriever.release() } catch (_: Exception) {}
            }

            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(stagedFile.absolutePath)
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                    if (mime.startsWith("audio/")) {
                        if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channelCount = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        if (durationMs <= 0L && fmt.containsKey(MediaFormat.KEY_DURATION)) {
                            durationMs = fmt.getLong(MediaFormat.KEY_DURATION) / 1000L
                        }
                        if (bitrateBps <= 0 && fmt.containsKey(MediaFormat.KEY_BIT_RATE)) {
                            bitrateBps = fmt.getInteger(MediaFormat.KEY_BIT_RATE)
                        }
                        if (detectedMime.isBlank() || detectedMime == "application/octet-stream") {
                            detectedMime = mime
                        }
                        break
                    }
                }
            } catch (_: Exception) {
            } finally {
                extractor.release()
            }
        }

        val container = detectContainer(displayName, detectedMime, wavInfo != null)
        val canMp3Lossless = container == AudioContainer.MP3 && Mp3FrameTrimmer.canTrimLossless(stagedFile)
        val muxerPlan = MediaMuxerTrimmer.canTrimLossless(stagedFile)

        val (supportsDirectLossless, directNote) = when {
            wavInfo != null -> true to "يدعم القص المباشر المتطابق 100% (PCM) + Fade In/Out بدون فقدان"
            canMp3Lossless -> true to "يدعم القص المباشر لإطارات MP3 بدون إعادة ترميز (جودة أصلية 100%)"
            muxerPlan != null -> true to "يدعم القص المباشر للحزم المضغوطة (${muxerPlan.extension.uppercase()}) بدون إعادة ترميز"
            else -> false to "سيتم التصدير إلى WAV غير مضغوط للحفاظ على الجودة الكاملة"
        }

        return AudioMetadata(
            uri = uri,
            displayName = displayName,
            baseName = baseName,
            mimeType = detectedMime,
            container = container,
            durationMs = durationMs.coerceAtLeast(0L),
            sampleRate = sampleRate,
            channelCount = channelCount,
            bitrateBps = bitrateBps,
            fileSizeBytes = reportedSize,
            supportsDirectLossless = supportsDirectLossless,
            directLosslessNoteAr = directNote
        )
    }

    /**
     * Trims the staged file according to [request], writing the result into [outputDir].
     */
    fun trim(
        stagedFile: File,
        metadata: AudioMetadata,
        request: TrimRequest,
        outputDir: File,
        onProgress: ((Float) -> Unit)? = null
    ): TrimOutput {
        outputDir.mkdirs()
        outputDir.listFiles()?.forEach { if (it.name.startsWith("trim_")) it.delete() }

        val wantsFade = request.fadeInMs > 0L || request.fadeOutMs > 0L
        val safeBase = sanitizeFileName(request.outputBaseName.ifBlank { "${metadata.baseName}_ringtone" })

        // Case 1: WAV input -> WavTrimmer preserves original bit depth & sample rate (both with and without fade!)
        if (metadata.container == AudioContainer.WAV &&
            (request.outputFormat == OutputFormat.LOSSLESS_ORIGINAL || request.outputFormat == OutputFormat.WAV_PCM)
        ) {
            val outFile = File(outputDir, "trim_${safeBase}.wav")
            val trimmedInfo = WavTrimmer.trim(
                inputFile = stagedFile,
                outputFile = outFile,
                startMs = request.startMs,
                endMs = request.endMs,
                fadeInMs = request.fadeInMs,
                fadeOutMs = request.fadeOutMs,
                onProgress = onProgress
            )
            return TrimOutput(
                filePath = outFile.absolutePath,
                mimeType = "audio/wav",
                extension = "wav",
                actualFormat = if (request.outputFormat == OutputFormat.WAV_PCM) OutputFormat.WAV_PCM else OutputFormat.LOSSLESS_ORIGINAL,
                wasLosslessCopy = !wantsFade,
                durationMs = trimmedInfo.durationMs,
                fileSizeBytes = outFile.length(),
                noteAr = if (wantsFade) {
                    "تم القص مع تطبيق Fade مباشرة على PCM بنفس الدقة الأصلية (${trimmedInfo.bitsPerSample}-bit)"
                } else {
                    "تم القص المباشر المطابق 100% بدون أي إعادة ترميز"
                }
            )
        }

        // Case 2: Lossless direct copy (no fade requested)
        if (request.outputFormat == OutputFormat.LOSSLESS_ORIGINAL && !wantsFade) {
            // 2a: MP3 frame-level copy
            if (metadata.container == AudioContainer.MP3 && Mp3FrameTrimmer.canTrimLossless(stagedFile)) {
                val outFile = File(outputDir, "trim_${safeBase}.mp3")
                val summary = Mp3FrameTrimmer.trimLossless(
                    inputFile = stagedFile,
                    outputFile = outFile,
                    startMs = request.startMs,
                    endMs = request.endMs,
                    onProgress = onProgress
                )
                return TrimOutput(
                    filePath = outFile.absolutePath,
                    mimeType = "audio/mpeg",
                    extension = "mp3",
                    actualFormat = OutputFormat.LOSSLESS_ORIGINAL,
                    wasLosslessCopy = true,
                    durationMs = summary.durationMs,
                    fileSizeBytes = outFile.length(),
                    noteAr = "تم نسخ ${summary.framesCopied} إطار MP3 مباشرة بدون إعادة ترميز (جودة أصلية 100%)"
                )
            }

            // 2b: MediaExtractor + MediaMuxer stream copy (M4A/AAC, OGG/Opus)
            val muxerPlan = MediaMuxerTrimmer.canTrimLossless(stagedFile)
            if (muxerPlan != null) {
                val outFile = File(outputDir, "trim_${safeBase}.${muxerPlan.extension}")
                MediaMuxerTrimmer.trimLossless(
                    inputFile = stagedFile,
                    outputFile = outFile,
                    startMs = request.startMs,
                    endMs = request.endMs,
                    onProgress = onProgress
                )
                return TrimOutput(
                    filePath = outFile.absolutePath,
                    mimeType = muxerPlan.mimeType,
                    extension = muxerPlan.extension,
                    actualFormat = OutputFormat.LOSSLESS_ORIGINAL,
                    wasLosslessCopy = true,
                    durationMs = (request.endMs - request.startMs).coerceAtLeast(0L),
                    fileSizeBytes = outFile.length(),
                    noteAr = "تم القص المباشر للحزم المضغوطة (${muxerPlan.extension.uppercase()}) بدون إعادة ترميز"
                )
            }

            // 2c: Unsupported direct container (e.g., FLAC on standard MediaMuxer) -> lossless uncompressed WAV
            val outFile = File(outputDir, "trim_${safeBase}.wav")
            val durationMs = PcmFadeTranscoder.exportToWav(
                inputFile = stagedFile,
                outputFile = outFile,
                startMs = request.startMs,
                endMs = request.endMs,
                fadeInMs = 0L,
                fadeOutMs = 0L,
                onProgress = onProgress
            )
            return TrimOutput(
                filePath = outFile.absolutePath,
                mimeType = "audio/wav",
                extension = "wav",
                actualFormat = OutputFormat.WAV_PCM,
                wasLosslessCopy = false,
                durationMs = durationMs,
                fileSizeBytes = outFile.length(),
                noteAr = "هذه الصيغة لا تدعم النسخ المباشر في أندرويد، لذا تم الحفظ بصيغة WAV غير مضغوطة بدون فقدان جودة"
            )
        }

        // Case 3: Explicit WAV or Fade requested on Lossless mode -> Lossless WAV PCM
        if (request.outputFormat == OutputFormat.WAV_PCM ||
            (request.outputFormat == OutputFormat.LOSSLESS_ORIGINAL && wantsFade)
        ) {
            val outFile = File(outputDir, "trim_${safeBase}.wav")
            val durationMs = PcmFadeTranscoder.exportToWav(
                inputFile = stagedFile,
                outputFile = outFile,
                startMs = request.startMs,
                endMs = request.endMs,
                fadeInMs = request.fadeInMs,
                fadeOutMs = request.fadeOutMs,
                onProgress = onProgress
            )
            val note = if (request.outputFormat == OutputFormat.LOSSLESS_ORIGINAL && wantsFade) {
                "لتطبيق تأثير Fade مع الحفاظ على أعلى جودة تم الحفظ بصيغة WAV بدون ضغط"
            } else {
                "تم الحفظ بصيغة WAV (PCM 16-bit) بدون ضغط"
            }
            return TrimOutput(
                filePath = outFile.absolutePath,
                mimeType = "audio/wav",
                extension = "wav",
                actualFormat = OutputFormat.WAV_PCM,
                wasLosslessCopy = false,
                durationMs = durationMs,
                fileSizeBytes = outFile.length(),
                noteAr = note
            )
        }

        // Case 4: High-quality M4A / AAC-LC (default 256 kbps)
        val outFile = File(outputDir, "trim_${safeBase}.m4a")
        val durationMs = PcmFadeTranscoder.exportToM4aAac(
            inputFile = stagedFile,
            outputFile = outFile,
            startMs = request.startMs,
            endMs = request.endMs,
            fadeInMs = request.fadeInMs,
            fadeOutMs = request.fadeOutMs,
            bitrateBps = request.aacBitrateBps,
            onProgress = onProgress
        )
        return TrimOutput(
            filePath = outFile.absolutePath,
            mimeType = "audio/mp4",
            extension = "m4a",
            actualFormat = OutputFormat.M4A_AAC,
            wasLosslessCopy = false,
            durationMs = durationMs,
            fileSizeBytes = outFile.length(),
            noteAr = "تم التصدير بصيغة M4A/AAC (${request.aacBitrateBps / 1000} kbps) المتوافقة مع أندرويد"
        )
    }

    private fun queryDisplayNameAndSize(context: Context, uri: Uri): Pair<String, Long> {
        var name = "audio_track"
        var size = 0L
        context.contentResolver.query(
            uri,
            arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
            null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) cursor.getString(nameIdx)?.let { name = it }
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
            }
        }
        return name to size
    }

    private fun detectContainer(displayName: String, mime: String, isWavHeader: Boolean): AudioContainer {
        if (isWavHeader) return AudioContainer.WAV
        val lowerName = displayName.lowercase()
        val lowerMime = mime.lowercase()
        return when {
            lowerName.endsWith(".mp3") || lowerMime == "audio/mpeg" || lowerMime == "audio/mp3" -> AudioContainer.MP3
            lowerName.endsWith(".wav") || lowerMime.contains("wav") -> AudioContainer.WAV
            lowerName.endsWith(".m4a") || lowerName.endsWith(".aac") || lowerMime.contains("mp4") || lowerMime.contains("aac") -> AudioContainer.M4A
            lowerName.endsWith(".ogg") || lowerName.endsWith(".opus") || lowerMime.contains("ogg") || lowerMime.contains("opus") -> AudioContainer.OGG
            lowerName.endsWith(".flac") || lowerMime.contains("flac") -> AudioContainer.FLAC
            else -> AudioContainer.OTHER
        }
    }

    private fun guessExtension(displayName: String, mime: String): String {
        val fromName = displayName.substringAfterLast('.', "").lowercase()
        if (fromName in listOf("mp3", "wav", "m4a", "aac", "ogg", "opus", "flac", "mp4", "3gp", "amr")) {
            return fromName
        }
        return when {
            mime.contains("mpeg") || mime.contains("mp3") -> "mp3"
            mime.contains("wav") -> "wav"
            mime.contains("mp4") || mime.contains("aac") -> "m4a"
            mime.contains("ogg") || mime.contains("opus") -> "ogg"
            mime.contains("flac") -> "flac"
            else -> "audio"
        }
    }

    fun sanitizeFileName(raw: String): String {
        val cleaned = raw
            .replace(Regex("[\\\\/:*?\"<>|]"), "_")
            .trim()
            .trim('.')
        return cleaned.ifBlank { "ringtone" }.take(60)
    }
}
