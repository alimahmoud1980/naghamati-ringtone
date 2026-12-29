package com.naghamati.ringtone.model

import android.net.Uri

enum class AudioContainer(val displayNameAr: String, val extension: String) {
    MP3("MP3", "mp3"),
    WAV("WAV", "wav"),
    M4A("M4A / AAC", "m4a"),
    OGG("OGG / Opus", "ogg"),
    FLAC("FLAC", "flac"),
    OTHER("صوت", "m4a")
}

enum class OutputFormat(
    val labelAr: String,
    val descriptionAr: String,
    val extension: String?,
    val mimeType: String?
) {
    LOSSLESS_ORIGINAL(
        labelAr = "أصلي (Lossless)",
        descriptionAr = "قص مباشر بدون إعادة ترميز للحفاظ على الجودة 100%",
        extension = null,
        mimeType = null
    ),
    WAV_PCM(
        labelAr = "WAV (بدون فقدان)",
        descriptionAr = "جودة PCM خام غير مضغوطة — يدعم Fade In/Out",
        extension = "wav",
        mimeType = "audio/wav"
    ),
    M4A_AAC(
        labelAr = "M4A / AAC (256 kbps)",
        descriptionAr = "حجم صغير وجودة عالية متوافقة تماماً مع أندرويد — يدعم Fade In/Out",
        extension = "m4a",
        mimeType = "audio/mp4"
    )
}

enum class RingtoneTarget(
    val labelAr: String,
    val shortLabelAr: String
) {
    RINGTONE("نغمة الرنين", "رنين"),
    NOTIFICATION("نغمة الإشعارات", "إشعار"),
    ALARM("نغمة المنبه", "منبه"),
    SAVE_ONLY("حفظ فقط", "حفظ فقط")
}

data class AudioMetadata(
    val uri: Uri,
    val displayName: String,
    val baseName: String,
    val mimeType: String,
    val container: AudioContainer,
    val durationMs: Long,
    val sampleRate: Int,
    val channelCount: Int,
    val bitrateBps: Int,
    val fileSizeBytes: Long,
    val supportsDirectLossless: Boolean,
    val directLosslessNoteAr: String
) {
    val bitrateKbps: Int
        get() = if (bitrateBps > 0) bitrateBps / 1000 else 0
}

data class TrimRequest(
    val startMs: Long,
    val endMs: Long,
    val fadeInMs: Long,
    val fadeOutMs: Long,
    val outputFormat: OutputFormat,
    val aacBitrateBps: Int = 256_000,
    val outputBaseName: String
)

data class TrimOutput(
    val filePath: String,
    val mimeType: String,
    val extension: String,
    val actualFormat: OutputFormat,
    val wasLosslessCopy: Boolean,
    val durationMs: Long,
    val fileSizeBytes: Long,
    val noteAr: String? = null
)

data class SavedRingtoneResult(
    val uri: Uri,
    val displayName: String,
    val relativeLocation: String,
    val target: RingtoneTarget,
    val wasLosslessCopy: Boolean,
    val fileSizeBytes: Long,
    val durationMs: Long,
    val setAsDefault: Boolean,
    val noteAr: String? = null
)
