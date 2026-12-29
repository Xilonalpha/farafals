package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test

class HunterThirdAliasTest {
    // Unit fixture only. Observational comparisons use unaltered MAST products.
    private fun rows(start:Int, phases:Set<Int>) = (0 until 3600).map { i ->
        val inDip = (i % 360 / 120) in phases && (i % 120) in 55..65
        val flux = if (inDip) -.01 else 0.0
        RawFitsCadence(start + i/120.0,1.0+flux,flux,.0001)
    }
    @Test fun requiresBothOffsetsInBothDisjointGroups() {
        val all = setOf(0,1,2)
        val a = rows(0,all)
        val b = rows(30,all)
        assertTrue(thirdAliasConflict(a,b,.5,3.0,2.4,.01,1))
        assertFalse(thirdAliasConflict(a,a,.5,3.0,2.4,.01,1))
        for (missing in 1..2) {
            assertFalse(thirdAliasConflict(a,rows(30,all - missing),.5,3.0,2.4,.01,1))
            assertFalse(thirdAliasConflict(rows(0,all - missing),b,.5,3.0,2.4,.01,1))
        }
        assertFalse(thirdAliasConflict(a,b,.5,3.0,12.0,.01,1))
    }
}
