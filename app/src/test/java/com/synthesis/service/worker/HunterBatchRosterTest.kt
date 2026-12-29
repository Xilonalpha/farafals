package com.synthesis.service.worker

import org.junit.Assert.*
import org.junit.Test

class HunterBatchRosterTest {
    @Test fun sortedIndexIntersectionPagesWithoutCatalogueInput() {
        // Structural pagination control only; these identifiers are not observations.
        val indexes = listOf(setOf(7L, 3L, 13L, 5L, 19L), setOf(11L, 7L, 5L, 19L), setOf(7L, 5L, 17L, 19L))
        val first = HunterBatchRoster.select(indexes, 0, 2)
        assertEquals(listOf(5L, 7L), first)
        assertEquals(listOf(19L), HunterBatchRoster.select(indexes, first.last(), 2))
        assertTrue(HunterBatchRoster.select(indexes, 19, 2).isEmpty())
    }
}
