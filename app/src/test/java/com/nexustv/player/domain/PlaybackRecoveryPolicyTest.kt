package com.nexustv.player.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRecoveryPolicyTest {
    private val policy = PlaybackRecoveryPolicy(maxRetriesPerStream = 1)

    @Test fun offlineWaitsForNetwork() {
        assertEquals(RecoveryAction.WaitForNetwork, policy.decide(ErrorKind.NETWORK, 0, 3, 0, false, online = false))
    }

    @Test fun networkErrorRetriesOnceThenMovesOn() {
        assertEquals(RecoveryAction.RetrySame(), policy.decide(ErrorKind.NETWORK, 0, 2, 0, false, true))
        assertEquals(RecoveryAction.NextStream(1), policy.decide(ErrorKind.NETWORK, 0, 2, 1, false, true))
        assertEquals(RecoveryAction.GiveUp, policy.decide(ErrorKind.NETWORK, 1, 2, 1, false, true))
    }

    @Test fun unsupportedFormatTriesHlsFirst() {
        assertEquals(RecoveryAction.RetrySame(forceHls = true), policy.decide(ErrorKind.UNSUPPORTED_FORMAT, 0, 1, 0, false, true))
        assertEquals(RecoveryAction.GiveUp, policy.decide(ErrorKind.UNSUPPORTED_FORMAT, 0, 1, 0, true, true))
    }

    @Test fun behindLiveWindowJumpsToLive() {
        assertEquals(RecoveryAction.RetrySame(jumpToLive = true), policy.decide(ErrorKind.BEHIND_LIVE_WINDOW, 0, 1, 0, false, true))
    }

    @Test fun httpErrorsSkipToBackup() {
        assertEquals(RecoveryAction.NextStream(1), policy.decide(ErrorKind.HTTP_REFUSED, 0, 3, 0, false, true))
    }

    @Test fun neverLoopsForever() {
        var index = 0; var retries = 0; var forced = false; var steps = 0
        while (steps < 100) {
            steps++
            when (val a = policy.decide(ErrorKind.TIMEOUT, index, 4, retries, forced, true)) {
                is RecoveryAction.RetrySame -> { retries++; if (a.forceHls) forced = true }
                is RecoveryAction.NextStream -> { index = a.index; retries = 0; forced = false }
                RecoveryAction.GiveUp -> break
                RecoveryAction.WaitForNetwork -> error("unexpected")
            }
        }
        assertTrue(steps < 20)
    }

    @Test fun viewerNetworkProblemsDoNotMarkStreamBroken() {
        assertFalse(policy.shouldMarkBroken(ErrorKind.NETWORK, true))
        assertFalse(policy.shouldMarkBroken(ErrorKind.TIMEOUT, false))
        assertTrue(policy.shouldMarkBroken(ErrorKind.HTTP_REFUSED, true))
    }
}
