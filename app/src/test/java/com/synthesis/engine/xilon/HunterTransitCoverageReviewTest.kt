package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class HunterTransitCoverageReviewTest {
    @Test fun equivalentPreEpochPhaseAndRubble() {
        val times = (-63..63).map { 10.0 + it / 128.0 }
        fun review(epoch: Double) = checkNotNull(HunterTransitCoverageReview.evaluate(
            times.asSequence(), 1.0, epoch, 3.0))
        val r = review(11.0)
        assertEquals(review(10.0).toString(), r.toString())
        assertEquals(1.0,r.getDouble("phaseCoverage"),0.0)
        val bins=r.getJSONArray("phaseBinCounts")
        assertEquals(listOf(3,3,3,3,3,4,3,3,3,4), (0..9).map(bins::getInt))
        val e = r.getJSONArray("sampledEventsRubble")
        assertEquals(1,e.length())
        assertEquals(63,e.getJSONObject(0).getInt("sampledCadenceCentersWithinTwoDurations"))
        assertEquals(63.0/64,e.getJSONObject(0).getDouble("observedToExpectedCadenceRatio"),0.0)
    }
    @Test fun gapsCannotBeSilentlyCalledFullCoverage() {
        val r=checkNotNull(HunterTransitCoverageReview.evaluate(sequenceOf(9.99,10.01),1.0,10.0,3.0))
        assertTrue(r.getDouble("phaseCoverage")<1.0)
        assertNull(HunterTransitCoverageReview.evaluate(sequenceOf(10.0,10.0),1.0,10.0,3.0))
        assertTrue(checkNotNull(HunterTransitCoverageReview.evaluate(sequenceOf(10.0),1.0,10.0,3.0))
            .getJSONArray("sampledEventsRubble").getJSONObject(0).isNull("observedToExpectedCadenceRatio"))
    }
}
