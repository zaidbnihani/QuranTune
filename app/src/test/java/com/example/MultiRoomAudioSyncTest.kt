package com.example

import com.example.data.DriftAction
import com.example.data.MultiRoomAudioManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun leadTime_lanAllowsBufferHeadroomAndInternetHasSafety() {
        val lanLead = MultiRoomAudioManager.computeScheduledLeadTimeMs(maxRttMs = 4L, hasInternetOnly = false)
        val internetLead = MultiRoomAudioManager.computeScheduledLeadTimeMs(maxRttMs = 120L, hasInternetOnly = true)
        val extremeLead = MultiRoomAudioManager.computeScheduledLeadTimeMs(maxRttMs = 2000L, hasInternetOnly = true)

        assertTrue("LAN lead should be 900..1200ms, got $lanLead", lanLead in 900L..1200L)
        assertTrue("Internet lead should be >= 1500ms, got $internetLead", internetLead >= 1500L)
        assertEquals(2800L, extremeLead)
    }

    @Test
    fun driftCorrection_locksSmallDriftSteersMediumAndSeeksLarge() {
        assertEquals(DriftAction.LOCKED to 1.0f, MultiRoomAudioManager.computeDriftCorrection(0L))
        assertEquals(DriftAction.LOCKED to 1.0f, MultiRoomAudioManager.computeDriftCorrection(20L))
        assertEquals(DriftAction.LOCKED to 1.0f, MultiRoomAudioManager.computeDriftCorrection(-25L))
        assertEquals(DriftAction.SPEED_UP to 1.04f, MultiRoomAudioManager.computeDriftCorrection(80L))
        assertEquals(DriftAction.SLOW_DOWN to 0.96f, MultiRoomAudioManager.computeDriftCorrection(-95L))
        assertEquals(DriftAction.HARD_SEEK to 1.0f, MultiRoomAudioManager.computeDriftCorrection(250L))
        assertEquals(DriftAction.HARD_SEEK to 1.0f, MultiRoomAudioManager.computeDriftCorrection(-300L))
    }

    @Test
    fun receiverStreamVolume_appliesTrimAndClampsSafely() {
        assertEquals(0, MultiRoomAudioManager.computeReceiverStreamVolume(0f, 1.5f, 15))
        assertEquals(8, MultiRoomAudioManager.computeReceiverStreamVolume(0.5f, 1.0f, 15))
        assertEquals(12, MultiRoomAudioManager.computeReceiverStreamVolume(0.5f, 1.6f, 15))
        assertEquals(4, MultiRoomAudioManager.computeReceiverStreamVolume(0.5f, 0.5f, 15))
        assertEquals(15, MultiRoomAudioManager.computeReceiverStreamVolume(1.0f, 1.8f, 15))
    }

    @Test
    fun controlOrdering_dropsStalePauseAndBufferingTickButAllowsNewerPause() {
        val resumeSeq = 2000L
        val resumeTime = 10_000L

        // Delayed PAUSE_SYNC from before RESUME_SYNC must be dropped
        assertFalse(
            MultiRoomAudioManager.shouldAcceptControlMessage(
                msgType = "PAUSE_SYNC",
                incomingSeq = 1999L,
                lastControlSeq = resumeSeq,
                lastPlayOrResumeAtMs = resumeTime,
                isTickPlaying = false,
                nowMs = resumeTime + 400L
            )
        )

        // Same-sequence non-playing SYNC_TICK within grace window (e.g. Primary buffering) must be dropped
        assertFalse(
            MultiRoomAudioManager.shouldAcceptControlMessage(
                msgType = "SYNC_TICK",
                incomingSeq = resumeSeq,
                lastControlSeq = resumeSeq,
                lastPlayOrResumeAtMs = resumeTime,
                isTickPlaying = false,
                nowMs = resumeTime + 900L
            )
        )

        // Genuine newer PAUSE_SYNC immediately after resume must be accepted
        assertTrue(
            MultiRoomAudioManager.shouldAcceptControlMessage(
                msgType = "PAUSE_SYNC",
                incomingSeq = 2001L,
                lastControlSeq = resumeSeq,
                lastPlayOrResumeAtMs = resumeTime,
                isTickPlaying = false,
                nowMs = resumeTime + 200L
            )
        )

        // Genuine newer non-playing SYNC_TICK (even within grace window) recovers a dropped pause packet
        assertTrue(
            MultiRoomAudioManager.shouldAcceptControlMessage(
                msgType = "SYNC_TICK",
                incomingSeq = 2002L,
                lastControlSeq = resumeSeq,
                lastPlayOrResumeAtMs = resumeTime,
                isTickPlaying = false,
                nowMs = resumeTime + 500L
            )
        )

        // Playing SYNC_TICK matching current seq is accepted for drift correction
        assertTrue(
            MultiRoomAudioManager.shouldAcceptControlMessage(
                msgType = "SYNC_TICK",
                incomingSeq = resumeSeq,
                lastControlSeq = resumeSeq,
                lastPlayOrResumeAtMs = resumeTime,
                isTickPlaying = true,
                nowMs = resumeTime + 1200L
            )
        )
    }

    @Test
    fun slowInternetLeadTime_covers3to4SecondArrivalAndPrebuffering() {
        val internetSlowLead = MultiRoomAudioManager.computeSlowInternetScheduledLeadTimeMs(
            maxReceiverRttMs = 220L,
            hasInternetOnly = true,
            internetRttMs = 950L,
            isAudioCached = false
        )
        assertTrue("Slow internet lead should allow 3800..6000ms, got $internetSlowLead", internetSlowLead in 3800L..6000L)

        val lanCachedLead = MultiRoomAudioManager.computeSlowInternetScheduledLeadTimeMs(
            maxReceiverRttMs = 8L,
            hasInternetOnly = false,
            internetRttMs = 90L,
            isAudioCached = true
        )
        assertTrue("Cached LAN lead should be 1400..2200ms, got $lanCachedLead", lanCachedLead in 1400L..2200L)

        val extremeSlowLead = MultiRoomAudioManager.computeSlowInternetScheduledLeadTimeMs(
            maxReceiverRttMs = 1500L,
            hasInternetOnly = true,
            internetRttMs = 2500L,
            isAudioCached = false
        )
        assertEquals(6000L, extremeSlowLead)
    }

    @Test
    fun bluetoothAcousticLag_compensatesBluetoothVsPhoneSpeaker() {
        assertEquals(0L, MultiRoomAudioManager.estimateBluetoothAcousticLagMs(false))
        assertEquals(MultiRoomAudioManager.DEFAULT_BT_ACOUSTIC_LAG_MS, MultiRoomAudioManager.estimateBluetoothAcousticLagMs(true))
    }
}
