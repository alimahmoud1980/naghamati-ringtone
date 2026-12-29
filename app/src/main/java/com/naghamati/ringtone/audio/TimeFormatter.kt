package com.naghamati.ringtone.audio

import java.util.Locale
import kotlin.math.roundToLong

object TimeFormatter {

    /**
     * Converts Arabic-Indic digits (٠-٩) and Persian digits (۰-۹) to Western ASCII digits
     * and normalizes decimal separator.
     */
    fun normalizeDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                in '٠'..'٩' -> sb.append(('0' + (ch - '٠')))
                in '۰'..'۹' -> sb.append(('0' + (ch - '۰')))
                '٫', ',' -> sb.append('.')
                '：' -> sb.append(':')
                else -> sb.append(ch)
            }
        }
        return sb.toString().trim()
    }

    /**
     * Formats milliseconds as MM:SS.mmm (or HH:MM:SS.mmm when >= 1 hour).
     */
    fun formatMillis(ms: Long, forceHours: Boolean = false): String {
        val safe = ms.coerceAtLeast(0L)
        val hours = safe / 3_600_000L
        val minutes = (safe % 3_600_000L) / 60_000L
        val seconds = (safe % 60_000L) / 1_000L
        val millis = safe % 1_000L

        return if (forceHours || hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d.%03d", hours, minutes, seconds, millis)
        } else {
            String.format(Locale.US, "%02d:%02d.%03d", minutes, seconds, millis)
        }
    }

    /**
     * Formats milliseconds compactly as MM:SS.d for tooltips/labels.
     */
    fun formatCompact(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val hours = safe / 3_600_000L
        val minutes = (safe % 3_600_000L) / 60_000L
        val seconds = (safe % 60_000L) / 1_000L
        val tenths = (safe % 1_000L) / 100L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d.%d", hours, minutes, seconds, tenths)
        } else {
            String.format(Locale.US, "%02d:%02d.%d", minutes, seconds, tenths)
        }
    }

    /**
     * Parses user-entered time strings into milliseconds.
     * Supports:
     * - "45" or "45.5" or "45.250" (seconds)
     * - "1:23" or "01:23.450" (MM:SS.mmm)
     * - "1:02:03.5" (HH:MM:SS.mmm)
     * Returns null if invalid.
     */
    fun parseToMillis(raw: String): Long? {
        val clean = normalizeDigits(raw)
        if (clean.isEmpty()) return null
        if (clean.startsWith("-")) return null

        val parts = clean.split(":")
        if (parts.size > 3 || parts.any { it.isEmpty() }) return null

        return try {
            when (parts.size) {
                1 -> {
                    val sec = parts[0].toDoubleOrNull() ?: return null
                    if (!sec.isFinite() || sec < 0.0) return null
                    (sec * 1000.0).roundToLong()
                }
                2 -> {
                    val min = parts[0].toLongOrNull() ?: return null
                    val sec = parts[1].toDoubleOrNull() ?: return null
                    if (min < 0L || !sec.isFinite() || sec < 0.0 || sec >= 60.0) return null
                    min * 60_000L + (sec * 1000.0).roundToLong()
                }
                3 -> {
                    val hr = parts[0].toLongOrNull() ?: return null
                    val min = parts[1].toLongOrNull() ?: return null
                    val sec = parts[2].toDoubleOrNull() ?: return null
                    if (hr < 0L || min < 0L || min >= 60L || !sec.isFinite() || sec < 0.0 || sec >= 60.0) {
                        return null
                    }
                    hr * 3_600_000L + min * 60_000L + (sec * 1000.0).roundToLong()
                }
                else -> null
            }
        } catch (_: NumberFormatException) {
            null
        }
    }

    /**
     * Computes smooth cosine (S-curve) fade multiplier in [0f, 1f].
     */
    fun computeFadeGain(
        positionMs: Long,
        selectionDurationMs: Long,
        fadeInMs: Long,
        fadeOutMs: Long
    ): Float {
        if (selectionDurationMs <= 0L) return 1f
        val pos = positionMs.coerceIn(0L, selectionDurationMs).toDouble()
        var gain = 1.0

        val effectiveIn = fadeInMs.coerceIn(0L, selectionDurationMs).toDouble()
        val effectiveOut = fadeOutMs.coerceIn(0L, selectionDurationMs).toDouble()

        if (effectiveIn > 0.0 && pos < effectiveIn) {
            val t = (pos / effectiveIn).coerceIn(0.0, 1.0)
            gain *= 0.5 * (1.0 - kotlin.math.cos(Math.PI * t))
        }

        if (effectiveOut > 0.0 && pos > selectionDurationMs - effectiveOut) {
            val remaining = (selectionDurationMs - pos).coerceAtLeast(0.0)
            val t = (remaining / effectiveOut).coerceIn(0.0, 1.0)
            gain *= 0.5 * (1.0 - kotlin.math.cos(Math.PI * t))
        }

        return gain.toFloat().coerceIn(0f, 1f)
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format(Locale.US, "%.2f MB", mb)
    }
}
