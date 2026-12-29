package com.naghamati.ringtone.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TimeFormatterTest {

    @Test
    fun formatMillis_handlesMinutesAndHours() {
        assertEquals("00:00.000", TimeFormatter.formatMillis(0L))
        assertEquals("00:45.500", TimeFormatter.formatMillis(45_500L))
        assertEquals("02:13.007", TimeFormatter.formatMillis(133_007L))
        assertEquals("01:05:09.250", TimeFormatter.formatMillis(3_909_250L))
    }

    @Test
    fun parseToMillis_supportsFlexibleFormatsAndArabicDigits() {
        assertEquals(45_000L, TimeFormatter.parseToMillis("45"))
        assertEquals(45_500L, TimeFormatter.parseToMillis("45.5"))
        assertEquals(83_450L, TimeFormatter.parseToMillis("1:23.45"))
        assertEquals(83_450L, TimeFormatter.parseToMillis("01:23.450"))
        assertEquals(3_723_500L, TimeFormatter.parseToMillis("1:02:03.5"))
        // Arabic-Indic digits + Arabic decimal separator
        assertEquals(45_500L, TimeFormatter.parseToMillis("٠٠:٤٥٫٥٠٠"))
        assertEquals(12_300L, TimeFormatter.parseToMillis("١٢,٣"))
    }

    @Test
    fun parseToMillis_rejectsInvalidInputs() {
        assertNull(TimeFormatter.parseToMillis(""))
        assertNull(TimeFormatter.parseToMillis("-5"))
        assertNull(TimeFormatter.parseToMillis("1:65"))
        assertNull(TimeFormatter.parseToMillis("abc"))
        assertNull(TimeFormatter.parseToMillis("1:2:3:4"))
    }

    @Test
    fun computeFadeGain_followsSmoothCosineEnvelope() {
        assertEquals(0f, TimeFormatter.computeFadeGain(0L, 10_000L, 1_000L, 1_000L), 0.001f)
        assertEquals(0.5f, TimeFormatter.computeFadeGain(500L, 10_000L, 1_000L, 1_000L), 0.01f)
        assertEquals(1f, TimeFormatter.computeFadeGain(5_000L, 10_000L, 1_000L, 1_000L), 0.001f)
        assertEquals(0.5f, TimeFormatter.computeFadeGain(9_500L, 10_000L, 1_000L, 1_000L), 0.01f)
        assertEquals(0f, TimeFormatter.computeFadeGain(10_000L, 10_000L, 1_000L, 1_000L), 0.001f)
        assertTrue(TimeFormatter.computeFadeGain(250L, 10_000L, 1_000L, 1_000L) in 0.05f..0.3f)
    }
}
