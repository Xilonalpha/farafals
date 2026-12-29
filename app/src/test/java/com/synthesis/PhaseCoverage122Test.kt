package com.synthesis

import com.synthesis.engine.xilon.*
import org.junit.Assert.*
import org.junit.Test

class PhaseCoverage122Test {
    private val rows = (0 until 500).map {
        val y = if (it % 100 in 9..11) -0.02 else 0.0
        RawFitsCadence(it / 100.0, 1+y, y, 0.0001)
    }
    private fun checkRows(input: List<RawFitsCadence>) = predictSector(input,0.1,1.0,0.96,0.02)

    @Test fun missingControlIsNotZeroEvidence() {
        val a = checkRows(rows)
        assertTrue(a.hasControlCoverage)
        assertEquals("REPEATED",a.status)
        assertEquals(listOf(25,50,75),a.controls.map { it.percent })
        assertEquals(listOf(5,5,5),a.controls.map { it.covered })
        for (center in listOf(35,60,85)) {
            val partial = rows.filterIndexed { i,_ -> i%100 !in (center-3)..(center+3) }
            val result = checkRows(partial)
            assertFalse(result.hasControlCoverage)
            assertEquals("CONTROL_UNCOVERED",result.status)
            assertEquals(1,result.controls.count { it.covered==0 })
            assertTrue(requireNotNull(compareTransitShape(partial,1.0,0.1,0.96,0.02)).needsReview)
            val summary = summarizeSectors(listOf(a.copy(sector=1,uri="a"), result.copy(sector=2,uri="b")))
            assertFalse(summary.hasControlCoverage)
            assertEquals("INCOMPLETE",summary.status)
        }
    }

    @Test fun repeatedTimestampsDoNotCreateCoverage() {
        val sparse = rows.filterIndexed { i,_ -> i%100 !in 32..38 || i%100==35 }
        assertEquals(0,checkRows(sparse+sparse).controls.first().covered)
    }
}
