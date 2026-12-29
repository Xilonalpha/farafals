package com.synthesis

import com.synthesis.service.worker.HunterExecutionPolicy as Policy
import org.junit.Assert.*
import org.junit.Test

class HunterExecutionPolicyTest {
    @Test fun renewCommittedComputeChunksUntilRealWallSliceExpires() {
        val budget=Policy.GridWorkChunks(100)
        assertEquals(3,budget.nextStop(0,10,30,false))
        budget.committed(0,3,30)
        assertEquals(90L,budget.chunkSpent)
        assertEquals(6,budget.nextStop(3,10,30,false))
        assertEquals(1L,budget.renewals)
        budget.committed(3,6,30)
        assertEquals(180L,budget.attemptSpent)
        // Deadline wins over renewal even with an incomplete grid.
        assertNull(budget.nextStop(6,10,30,true))
        assertEquals(1L,budget.renewals)
        assertEquals(90L,budget.chunkSpent)
        // New WorkManager attempt sees exactly the committed prefix, not 0.
        val next=Policy.GridWorkChunks(100)
        assertEquals(9,next.nextStop(6,10,30,false))
        next.committed(6,9,30)
        assertEquals(10,next.nextStop(9,10,30,false))
        next.committed(9,10,30)
        assertEquals(120L,next.attemptSpent)
        // The real wall deadline also defers replay of an already complete
        // spectrum; an open attempt can replay without charging new work.
        assertNull(next.nextStop(10,10,30,true))
        assertEquals(10,next.nextStop(10,10,30,false))
        assertEquals(1L,next.renewals)
    }

    @Test fun workChunkCanSpanGridsButCannotOverspendOrChargeNoProgress() {
        val budget=Policy.GridWorkChunks(100)
        assertEquals(2,budget.nextStop(0,2,30,false))
        budget.committed(0,2,30)
        // A new grid can use the unused remainder, without a separate job.
        assertEquals(2,budget.nextStop(0,6,20,false))
        budget.committed(0,2,20)
        assertEquals(100L,budget.chunkSpent)
        assertThrows(IllegalArgumentException::class.java){budget.committed(2,2,20)}
        assertThrows(IllegalArgumentException::class.java){budget.committed(2,3,20)}
        assertEquals(6,budget.nextStop(2,6,20,false))
        budget.committed(2,6,20)
        assertEquals(180L,budget.attemptSpent)
        assertEquals(1L,budget.renewals)
    }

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
