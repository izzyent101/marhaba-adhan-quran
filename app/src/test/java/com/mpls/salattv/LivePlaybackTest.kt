package com.mpls.salattv

import org.junit.Assert.*
import org.junit.Test

class LivePlaybackTest {
    @Test fun missingFirstFrameTriggersStartupRecovery() {
        assertFalse(playbackStalled(12_000, null, true))
        assertTrue(playbackStalled(18_000, null, true))
    }

    @Test fun missingFramesTriggerRecoveryEvenWhenPlayerReportsReady() {
        assertFalse(playbackStalled(120_000, 40, false))
        assertTrue(playbackStalled(120_000, 7_000, false))
    }

    @Test fun briefRebufferDoesNotRestartAnEstablishedStream() {
        assertFalse(playbackStalled(120_000, 8_000, true))
        assertTrue(playbackStalled(120_000, 15_000, true))
    }
}
