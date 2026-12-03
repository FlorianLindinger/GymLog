package com.gymlog.app

import org.junit.Assert.assertEquals
import org.junit.Test

class RestTimerTest {
    @Test
    fun minutesStayWithinTheOfferedRange() {
        assertEquals(REST_MIN_MINUTES, clampRestMinutes(0))
        assertEquals(3, clampRestMinutes(3))
        assertEquals(REST_MAX_MINUTES, clampRestMinutes(99))
    }

    @Test
    fun remainingTimeRoundsUpAndNeverShowsZeroWhileRunning() {
        assertEquals("2:00", formatRestRemaining(120_000L))
        assertEquals("1:30", formatRestRemaining(89_001L))
        assertEquals("0:01", formatRestRemaining(1L))
        assertEquals("0:00", formatRestRemaining(-5L))
    }

    @Test
    fun finishedTimersAreDroppedWhenRestored() {
        assertEquals(mapOf(2L to 5_000L), activeRestTimers(mapOf(1L to 1_000L, 2L to 5_000L, 3L to 2_000L), now = 2_000L))
    }
}
