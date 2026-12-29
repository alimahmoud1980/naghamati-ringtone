package com.naghamati.ringtone.storage

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.naghamati.ringtone.audio.AudioTrimEngine
import com.naghamati.ringtone.model.RingtoneTarget
import com.naghamati.ringtone.model.TrimOutput
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Persists trimmed ringtone files into Android's MediaStore under Ringtones / Notifications / Alarms
 * with the correct IS_RINGTONE / IS_NOTIFICATION / IS_ALARM metadata flags.
 */
object RingtoneSaver {

    data class SavedAudio(
        val uri: Uri,
        val displayName: String,
        val relativeLocation: String
    )

    suspend fun saveToDevice(
        context: Context,
        trimOutput: TrimOutput,
        baseName: String,
        target: RingtoneTarget
    ): SavedAudio {
        val sourceFile = File(trimOutput.filePath)
        if (!sourceFile.exists() || sourceFile.length() == 0L) {
            throw IllegalStateException("الملف المقصوص غير موجود")
        }

        val cleanBase = AudioTrimEngine.sanitizeFileName(baseName)
        val fileName = "$cleanBase.${trimOutput.extension}"
        val directoryName = when (target) {
            RingtoneTarget.RINGTONE, RingtoneTarget.SAVE_ONLY -> Environment.DIRECTORY_RINGTONES
            RingtoneTarget.NOTIFICATION -> Environment.DIRECTORY_NOTIFICATIONS
            RingtoneTarget.ALARM -> Environment.DIRECTORY_ALARMS
        }

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveWithMediaStoreQ(context, sourceFile, fileName, trimOutput, directoryName, target)
        } else {
            saveLegacy(context, sourceFile, fileName, trimOutput, directoryName, target)
        }
    }

    private fun saveWithMediaStoreQ(
        context: Context,
        sourceFile: File,
        fileName: String,
        trimOutput: TrimOutput,
        directoryName: String,
        target: RingtoneTarget
    ): SavedAudio {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.TITLE, fileName.substringBeforeLast('.'))
            put(MediaStore.MediaColumns.MIME_TYPE, trimOutput.mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, directoryName)
            put(MediaStore.Audio.Media.DURATION, trimOutput.durationMs)
            put(MediaStore.Audio.Media.IS_RINGTONE, if (target == RingtoneTarget.RINGTONE || target == RingtoneTarget.SAVE_ONLY) 1 else 0)
            put(MediaStore.Audio.Media.IS_NOTIFICATION, if (target == RingtoneTarget.NOTIFICATION) 1 else 0)
            put(MediaStore.Audio.Media.IS_ALARM, if (target == RingtoneTarget.ALARM) 1 else 0)
            put(MediaStore.Audio.Media.IS_MUSIC, 0)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val uri = resolver.insert(collection, values)
            ?: throw IllegalStateException("تعذر إنشاء ملف النغمة في ذاكرة الهاتف")

        try {
            resolver.openOutputStream(uri)?.use { out ->
                FileInputStream(sourceFile).use { input ->
                    input.copyTo(out, bufferSize = 64 * 1024)
                }
            } ?: throw IllegalStateException("تعذر الكتابة إلى ملف النغمة")

            val publishValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(uri, publishValues, null, null)

            return SavedAudio(
                uri = uri,
                displayName = fileName,
                relativeLocation = directoryName
            )
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun saveLegacy(
        context: Context,
        sourceFile: File,
        fileName: String,
        trimOutput: TrimOutput,
        directoryName: String,
        target: RingtoneTarget
    ): SavedAudio {
        val dir = Environment.getExternalStoragePublicDirectory(directoryName)
        if (!dir.exists()) dir.mkdirs()

        var outFile = File(dir, fileName)
        var counter = 1
        while (outFile.exists()) {
            val base = fileName.substringBeforeLast('.')
            val ext = fileName.substringAfterLast('.')
            outFile = File(dir, "${base}_${counter++}.$ext")
        }

        FileInputStream(sourceFile).use { input ->
            FileOutputStream(outFile).use { output ->
                input.copyTo(output, bufferSize = 64 * 1024)
            }
        }

        val scannedUri = suspendCancellableCoroutine<Uri?> { cont ->
            MediaScannerConnection.scanFile(
                context,
                arrayOf(outFile.absolutePath),
                arrayOf(trimOutput.mimeType)
            ) { _, uri ->
                if (cont.isActive) cont.resume(uri)
            }
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DATA, outFile.absolutePath)
            put(MediaStore.MediaColumns.TITLE, outFile.nameWithoutExtension)
            put(MediaStore.MediaColumns.MIME_TYPE, trimOutput.mimeType)
            put(MediaStore.MediaColumns.SIZE, outFile.length())
            put(MediaStore.Audio.Media.DURATION, trimOutput.durationMs)
            put(MediaStore.Audio.Media.IS_RINGTONE, target == RingtoneTarget.RINGTONE || target == RingtoneTarget.SAVE_ONLY)
            put(MediaStore.Audio.Media.IS_NOTIFICATION, target == RingtoneTarget.NOTIFICATION)
            put(MediaStore.Audio.Media.IS_ALARM, target == RingtoneTarget.ALARM)
            put(MediaStore.Audio.Media.IS_MUSIC, false)
        }

        val finalUri = if (scannedUri != null) {
            context.contentResolver.update(scannedUri, values, null, null)
            scannedUri
        } else {
            val table = MediaStore.Audio.Media.getContentUriForPath(outFile.absolutePath)
                ?: MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            context.contentResolver.insert(table, values)
                ?: throw IllegalStateException("تعذر تسجيل النغمة في النظام")
        }

        return SavedAudio(
            uri = finalUri,
            displayName = outFile.name,
            relativeLocation = directoryName
        )
    }
}
