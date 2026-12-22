package com.synthesis.engine.xilon
import org.junit.Assert.*
import org.junit.Test
class HunterHeldoutStackTest {
    @Test fun unequalErrorsAndUnknownSectorCovarianceAreNotCalledIndependent() {
        val x=requireNotNull(HunterHeldoutStack.combine(listOf(
            HunterHeldoutStack.Measurement(2, 1.0, 1.0),
            HunterHeldoutStack.Measurement(4, 3.0, 2.0))))
        assertEquals(1.4,x.depth,1e-14)
        assertEquals(1.2,x.covarianceAgnosticConditionalErrorUpperBound,1e-14)
        assertEquals(kotlin.math.sqrt(.8),x.independenceOnlyConditionalError,1e-14)
        assertEquals(listOf(2,4),x.sectors)
        assertEquals(1.0,x.minimumDepth,0.0)
        assertEquals(3.0,x.maximumDepth,0.0)
    }
    @Test fun duplicateSectorCannotBeCountedAsAdditionalEvidence() {
        val m=HunterHeldoutStack.Measurement(1,1.0,1.0)
        assertNull(HunterHeldoutStack.combine(listOf(m,m)))
        assertNull(HunterHeldoutStack.combine(listOf(m.copy(conditionalError=0.0))))
        assertNull(HunterHeldoutStack.combine(emptyList()))
    }
}
