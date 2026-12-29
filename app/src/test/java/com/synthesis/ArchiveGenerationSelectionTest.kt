package com.synthesis

import com.synthesis.viewmodel.exoplanet.selectArchiveGeneration
import org.junit.Assert.*
import org.junit.Test

class ArchiveGenerationSelectionTest {
    @Test fun newerUnverifiedHeaderCannotHideAnOlderVerifiedGeneration() {
        val result = selectArchiveGeneration(published = null, headerHint = 200, reopened = 100)
        assertEquals(100L, result.generation)
        assertFalse(result.localCacheUnverified)
    }

    @Test fun anUnverifiedHeaderIsNotAnImportOrASuccessTimestamp() {
        val result = selectArchiveGeneration(published = null, headerHint = 200, reopened = null)
        assertNull(result.generation)
        assertTrue(result.localCacheUnverified)
        assertFalse(selectArchiveGeneration(null, null, null).localCacheUnverified)
    }

    @Test fun alreadyVerifiedSessionGenerationRetainsPriority() {
        val result = selectArchiveGeneration(published = 150, headerHint = 200, reopened = 100)
        assertEquals(150L, result.generation)
        assertFalse(result.localCacheUnverified)
    }
}
