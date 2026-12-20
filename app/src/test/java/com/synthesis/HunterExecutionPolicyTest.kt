package com.synthesis

import com.synthesis.service.worker.HunterExecutionPolicy as Policy
import org.junit.Assert.*
import org.junit.Test

class HunterExecutionPolicyTest {
    @Test fun reservationRejectsLateCommitsFromOldOrStoppedManualSessions() {
        assertTrue(Policy.isCurrent("new", "new", false))
        assertFalse(Policy.isCurrent("new", "old", true))
        assertFalse(Policy.isCurrent(null, "old", true))
    }

    @Test fun manualClaimsPriorityWithoutDisablingPeriodicOptIn() {
        assertFalse(Policy.isCurrent("manual", null, true))
        assertTrue(Policy.isCurrent(null, null, true))
        assertFalse(Policy.isCurrent(null, null, false))
    }

    @Test fun workerSliceBudgetNeverAppliesToImmediateForegroundSession() {
        assertFalse(Policy.sliceExpired(15_000, 1_000, 15_000))
        assertTrue(Policy.sliceExpired(16_000, 1_000, 15_000))
        assertFalse(Policy.sliceExpired(21_600_000, 0, null))
    }
}
