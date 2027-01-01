package com.example

import com.example.data.MultiRoomAudioManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiRoomAudioSyncTest {

    @Test
    fun clockOffset_symmetricLan_computesZeroOffsetAndAccurateRtt() {
        // Primary sends at t0 = 1000, receiver gets at t1 = 1003, replies at t2 = 1005, primary receives at t3 = 1008
        val (rtt, offset) = MultiRoomAudioManager.computeClockOffset(
            t0 = 1000L,
            t1 = 1003L,
            t2 = 1005L,
            t3 = 1008L
        )
        assertEquals(6L, rtt)
        assertEquals(0L, offset)
    }

    @Test
    fun clockOffset_receiverAheadBy500ms_detectsPositiveOffset() {
        // True network one-way delay = 4ms, receiver clock = primary clock + 500ms
        val (rtt, offset) = MultiRoomAudioManager.computeClockOffset(
            t0 = 10_000L,
            t1 = 10_504L,
            t2 = 10_506L,
            t3 = 10_010L
        )
        assertEquals(8L, rtt)
        assertEquals(500L, offset)
    }

    @Test
    fun clockOffset_receiverBehindBy250ms_detectsNegativeOffset() {
        // True one-way delay = 5ms, receiver clock = primary clock - 250ms
        val (rtt, offset) = MultiRoomAudioManager.computeClockOffset(
            t0 = 20_000L,
            t1 = 19_755L,
            t2 = 19_757L,
            t3 = 20_012L
        )
        assertEquals(10L, rtt)
        assertEquals(-250L, offset)
    }

    @Test
    fun leadTime_lanIsTightAndInternetHasBufferSafety() {
        val lanLead = MultiRoomAudioManager.computeScheduledLeadTimeMs(maxRttMs = 4L, hasInternetOnly = false)
        val internetLead = MultiRoomAudioManager.computeScheduledLeadTimeMs(maxRttMs = 120L, hasInternetOnly = true)
        val extremeLead = MultiRoomAudioManager.computeScheduledLeadTimeMs(maxRttMs = 2000L, hasInternetOnly = true)

        assertTrue("LAN lead should be responsive (< 800ms), got $lanLead", lanLead in 550L..800L)
        assertTrue("Internet lead should be >= 1250ms, got $internetLead", internetLead >= 1250L)
        assertEquals(2600L, extremeLead)
    }
}
