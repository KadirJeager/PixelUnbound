package com.kadirjeager.pixelunbound.xposed

import com.kadirjeager.pixelunbound.xposed.DirectBootRecovery.Action
import org.junit.Assert.assertEquals
import org.junit.Test

class DirectBootRecoveryTest {

    @Test
    fun `evaluateRestart exits when user is unlocked and Dialer is idle`() {
        assertEquals(
            Action.EXIT_NOW,
            DirectBootRecovery.evaluateRestart(
                userUnlocked = true,
                foregroundActivities = 0,
                callActive = false,
                attempt = 0
            )
        )
    }

    @Test
    fun `evaluateRestart defers while user is still locked`() {
        assertEquals(
            Action.DEFER,
            DirectBootRecovery.evaluateRestart(
                userUnlocked = false,
                foregroundActivities = 0,
                callActive = false,
                attempt = 0
            )
        )
    }

    @Test
    fun `evaluateRestart defers when an activity is visible or a call is active`() {
        assertEquals(
            Action.DEFER,
            DirectBootRecovery.evaluateRestart(
                userUnlocked = true,
                foregroundActivities = 1,
                callActive = false,
                attempt = 0
            )
        )
        assertEquals(
            Action.DEFER,
            DirectBootRecovery.evaluateRestart(
                userUnlocked = true,
                foregroundActivities = 0,
                callActive = true,
                attempt = 5
            )
        )
    }

    @Test
    fun `evaluateRestart gives up after reaching max deferred attempts`() {
        assertEquals(
            Action.GIVE_UP,
            DirectBootRecovery.evaluateRestart(
                userUnlocked = true,
                foregroundActivities = 0,
                callActive = true,
                attempt = 20,
                maxAttempts = 20
            )
        )
    }

}
