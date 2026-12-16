package com.zxhhyj.music.ui.format

import kotlin.test.Test
import kotlin.test.assertEquals

class PlaybackTimeFormatTest {
    @Test
    fun alwaysPadsSecondsToTwoDigits() {
        assertEquals("0:00", 0.toTimeString())
        assertEquals("0:01", 1000.toTimeString())
        assertEquals("0:59", 59999.toTimeString())
        assertEquals("1:00", 60000.toTimeString())
        assertEquals("1:30", 90000.toTimeString())
    }

    @Test
    fun intAndLongFormatsAgree() {
        for (value in listOf(0, 1000, 59999, 60000, 90000, Int.MAX_VALUE)) {
            assertEquals(value.toTimeString(), value.toLong().toTimeString())
        }
    }

    @Test
    fun negativeUnknownDurationsHaveNoNegativeClock() {
        assertEquals("0:00", (-1).toTimeString())
        assertEquals("0:00", Int.MIN_VALUE.toTimeString())
        assertEquals("0:00", Long.MIN_VALUE.toTimeString())
    }

    @Test
    fun longAudioKeepsAllMinutesWithoutOverflow() {
        assertEquals("60:00", 3600000L.toTimeString())
        assertEquals("60000:00", 3600000000L.toTimeString())
    }
}
