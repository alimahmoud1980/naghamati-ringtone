package com.naghamati.ringtone.storage

import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.provider.Settings
import com.naghamati.ringtone.model.RingtoneTarget

/**
 * Handles WRITE_SETTINGS permission verification and applying a saved audio URI
 * as the device's actual default Ringtone, Notification sound, or Alarm sound.
 */
object RingtoneSetter {

    fun canModifySystemSettings(context: Context): Boolean {
        return Settings.System.canWrite(context)
    }

    fun buildWriteSettingsIntent(context: Context): Intent {
        return Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun setAsDefault(context: Context, uri: Uri, target: RingtoneTarget): Boolean {
        if (target == RingtoneTarget.SAVE_ONLY) return false
        if (!canModifySystemSettings(context)) return false

        val managerType = when (target) {
            RingtoneTarget.RINGTONE -> RingtoneManager.TYPE_RINGTONE
            RingtoneTarget.NOTIFICATION -> RingtoneManager.TYPE_NOTIFICATION
            RingtoneTarget.ALARM -> RingtoneManager.TYPE_ALARM
            RingtoneTarget.SAVE_ONLY -> return false
        }

        RingtoneManager.setActualDefaultRingtoneUri(context, managerType, uri)
        return true
    }
}
