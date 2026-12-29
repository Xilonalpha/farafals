package com.synthesis.engine.xilon

import kotlin.math.abs

// Synthetic unit/source tests only. Unchanged pre-existing regression fixtures.
// Local assertions preserve historical test predicates; no scientific gates changed.
private fun assertTrue(value:Boolean)=check(value)
private fun assertFalse(value:Boolean)=check(!value)
private fun assertNotNull(value:Any?)=check(value!=null)
private fun assertEquals(expected:Any?,actual:Any?)=check(expected==actual)
private fun assertEquals(expected:Double,actual:Double,delta:Double)=check(expected==actual || abs(expected-actual)<=delta)

private fun injectedControls(engine: Engine, log: (String) -> Unit) {
        val dominant = HunterEphemeris(1, 2.43, 0.6, 2.4)
        val weaker = HunterEphemeris(1, 4.12, 0.94, 2.0)
        fun segment(start: Double, includeWeak: Boolean, epochShift: Double = 0.0): List<RawFitsCadence> =
            (0 until 3100).map { i ->
                val t = start + i / 120.0
                fun inTransit(e: HunterEphemeris, shift: Double): Boolean =
                    abs(Math.IEEEremainder(t - e.epochBtjd - shift, e.periodDays)) < e.durationHours / 48
                val flux = .00008 * kotlin.math.sin(i * 2.72) -
                    (if (inTransit(dominant, 0.0)) .014 else 0.0) -
                    (if (includeWeak && inTransit(weaker, epochShift)) .006 else 0.0)
                RawFitsCadence(t, flux + 1, flux, .0003)
            }
        fun mask(rows: List<RawFitsCadence>) = HunterResiduals.apply(rows, listOf(dominant))
        val discovery = mask(segment(0.0, true))
        val fit = engine.runBoxLeastSquares(discovery, .6, 8.0)
        check(fit == requireNotNull(Engine().scanBoxLeastSquares(discovery, .6, 8.0,
            exactGridPoints=null,prefix=null,stopExclusive=null,savePrefix={},spectrum=null,onCommit={},fixedTrialOnly=false,
            collectShadowRegions=false,adaptiveRegions=false,resolution=HunterBlsResolution.STANDARD,checkActive={})))
        check(fit.isSignificant && fit.sde >= HunterResiduals.minimumSde(2) &&
            abs(fit.bestPeriodDays - weaker.periodDays) < .04)
        fun predict(rows: List<RawFitsCadence>) = predictSector(mask(rows), fit.bestEpochBtjd, fit.bestPeriodDays,
            fit.transitDurationHours, fit.transitDepthPpm / 1e6)
        val positive = predict(segment(29.0, true))
        val nullCase = predict(segment(29.0, false))
        val offPhase = predict(segment(29.0, true, weaker.periodDays / 4))
        log("SYNTHETIC positive=${positive.status} ${positive.supported}/${positive.covered} null=${nullCase.status} offPhase=${offPhase.status}")
        check(HunterResiduals.passesRepeat(2, positive))
        val e = HunterEphemeris(1, fit.bestPeriodDays, fit.bestEpochBtjd, fit.transitDurationHours)
        val split = HunterResiduals.splitHoldout(mask(segment(29.0, true)), e, fit.transitDepthPpm / 1e6)
        check(HunterResiduals.passesSplit(split)) { "Synthetic split: $split" }
        check(!HunterResiduals.passesRepeat(2, nullCase))
        check(!HunterResiduals.passesRepeat(2, offPhase))
    }

private fun jointReviewStacksAllSectorsWithoutMovingFixedATiming() {
        val period=1.0;val epoch=.3;val duration=.09;val dt=120.0/86400
        val transit=HunterJointTransitDiagnostic.FixedTransit(period,epoch,duration)
        fun sector(id:Int,start:Double,depth:Double)=HunterHeldoutStack.SectorInput(id,
            (0..1000).map{i->val t=start+i*.013
                RawFitsCadence(t,1.0,.1+.001*(t-start)-depth*transit.exposureProfile(t,dt),.0008)})
        val discovery=listOf(HunterHeldoutStack.SectorInterval(1,-15.0,-1.0))
        val b=listOf(sector(2,1.0,.0001),sector(3,15.0,.0002))
        val noise=HunterCorrelatedTransitDiagnostic.Noise(.0004,.02)
        val r=HunterHeldoutStack.coherentReview(discovery,b,period,epoch,duration,dt,noise)
        check(r == HunterHeldoutStack.coherentReview(discovery,b,period,epoch,duration,dt,noise,{}))
        assertTrue(r.allSelectedSectorsFit)
        assertEquals(2,r.sectors.size)
        val cumulative=requireNotNull(r.pooledCycles)
        assertEquals(r.phases.first().signedDepth!!.depth,cumulative.sumObservedDepthContribution,1e-10)
        assertEquals(1.0,cumulative.cycles.sumOf{it.informationFraction},1e-10)
        assertTrue(cumulative.cycles.all{it.excludeInnovationBlock!=null})
        val primary=requireNotNull(r.phases.first().signedDepth)
        assertTrue(primary.depth in .0001.. .0002)
        assertEquals(2,r.phases.first().leaveOneSectorOut.size)
        assertEquals(.0002,r.phases.first().leaveOneSectorOut[0].depth,1e-10)
        assertEquals(.0001,r.phases.first().leaveOneSectorOut[1].depth,1e-10)
        assertTrue(r.phases.drop(1).all { kotlin.math.abs(it.signedDepth!!.depth)<1e-10 &&
            it.primaryMinusControl!!.depth in .0001.. .0002 })
        assertFalse(HunterHeldoutStack.coherentReview(discovery,listOf(b[0],b[0]),period,epoch,duration,dt,noise).allSelectedSectorsFit)
        assertEquals("OVERLAPPING_A_B_OR_SECTOR_EXPOSURES",
            HunterHeldoutStack.coherentReview(discovery,listOf(sector(5,-3.0,.0001)),period,epoch,duration,dt,noise).status)
        val bad=b[1].copy(rows=b[1].rows.take(4))
        val partial=HunterHeldoutStack.coherentReview(discovery,listOf(b[0],bad),period,epoch,duration,dt,noise)
        assertFalse(partial.allSelectedSectorsFit)
        assertEquals(2,partial.sectors.size)
        assertNotNull(partial.sectors[0].fit)
        assertTrue(partial.phases.isEmpty())
    }

fun main(args:Array<String>){
    check(args.contentEquals(arrayOf("synthetic-unit")))
    injectedControls(Engine(),{})
    println("PREEXISTING_MASKED_RESIDUAL_UNIT_SOURCE_PARITY_PASS")
    jointReviewStacksAllSectorsWithoutMovingFixedATiming()
    println("PREEXISTING_FIXED_EPHEMERIS_COHERENT_UNIT_SOURCE_PARITY_PASS")
    println("SYNTHETIC_UNITS_ONLY_NOT_BLIND_A_GATE_NOT_REAL_PILOT_NOT_FAP")
}
