package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test
import java.math.BigInteger

class HunterSurveyCoverageTest {
    @Test fun noSeedMatchIsNotAProcessedTarget() {
        val roster=HunterSurveyCoverage.roster(listOf(setOf(7L,9L,11L),setOf(7L,8L,11L),setOf(7L,12L)))
        assertEquals(5,roster.unionCount)
        assertEquals(setOf(7L),roster.matchingSeedTics)
        assertEquals(4,roster.outsideSeedIntersection)
    }

    @Test fun pairedRosterAdmitsUnequalGroupsButNeverOneSidedTargets() {
        val a = listOf(setOf(7L,9L,11L), setOf(7L,8L,11L))
        val b = listOf(setOf(7L,12L,9L), setOf(7L,8L,13L))
        assertEquals(setOf(7L), HunterSurveyCoverage.roster(a+b).matchingSeedTics)
        assertEquals(setOf(7L,8L,9L), HunterSurveyCoverage.pairedRoster(a,b))
        assertEquals(setOf(7L,9L), HunterSurveyCoverage.pairedRoster(listOf(a.first()),listOf(b.first())))
        assertEquals(emptySet<Long>(), HunterSurveyCoverage.pairedRoster(listOf(setOf(1L)),listOf(setOf(2L))))
    }

    @Test fun aPartialOrUnmappedPlanNeverConsumesCoverageAndResidualPassesDoNotMultiplyIt() {
        val many=BigInteger("6358361817903282")
        val plan=BigInteger("4503964196666")
        assertEquals(many,HunterSurveyCoverage.planGridCoverage(many,plan,0).metadataPlansWithoutFullGrid)
        assertEquals(many,HunterSurveyCoverage.planGridCoverage(many,null,3).metadataPlansWithoutFullGrid)
        val one=HunterSurveyCoverage.planGridCoverage(many,plan,3)
        assertEquals(1,one.completedMetadataPlans)
        assertEquals(many-BigInteger.ONE,one.metadataPlansWithoutFullGrid)
    }
}
