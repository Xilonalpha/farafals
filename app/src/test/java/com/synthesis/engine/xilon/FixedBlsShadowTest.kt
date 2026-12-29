package com.synthesis.engine.xilon

import com.synthesis.data.remote.api.MastPortalApi
import java.lang.reflect.Proxy
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

class FixedBlsShadowTest {
    private val engine = TessFitsLightCurveEngine(
        Proxy.newProxyInstance(javaClass.classLoader,arrayOf(MastPortalApi::class.java)) { _, _, _ ->
            error("Unused network")
        } as MastPortalApi, OkHttpClient())

    @Test fun mayRefitAtFixedPeriodButCannotClaimDetectionFromSingleTrial() {
        // Algorithm test fixture; these are synthetic box deficits only.
        val rows = (0 until 500).map { i ->
            val t = i*.02
            val f = if (kotlin.math.abs(Math.IEEEremainder(t-.2,1.0)) < .04) -.004 else 0.0
            RawFitsCadence(2500.0+t,1.0+f,f,0.001)
        }
        val fit = engine.scanBoxLeastSquares(rows,1.0,1.0,fixedTrialOnly=true)!!
        assertFalse(fit.isSignificant)
        assertEquals(0.0,fit.sde,0.0)
        val box = requireNotNull(fit.diagnosticBox)
        assertEquals(1.0,box.periodDays,0.0)
        assertTrue(box.depthPpm > 3000.0)
        assertTrue(kotlin.math.abs(Math.IEEEremainder(box.epochBtjd-2500.2,1.0)) < .04)
        assertNull(engine.refitFixedBoxForReview(rows.map { it.copy(detrendedFlux=0.0) },1.0) {})
    }

    @Test fun unpromotedBlindWinnerKeepsItsMeasurementsWithoutAPlanetClaim() {
        // Deliberately sub-ppm synthetic deficits: enough to exercise storage, not a sensitivity claim.
        val synthetic = (0 until 500).map { i ->
            val t = i*.02
            val f = if (kotlin.math.abs(Math.IEEEremainder(t-.2,1.0)) < .04) -5e-7 else 0.0
            RawFitsCadence(2500.0+t,1.0+f,f,0.001)
        }
        val fit = engine.runBoxLeastSquares(synthetic, .95, 1.05, 401)
        assertFalse(fit.isSignificant)
        assertEquals(0.0, fit.bestPeriodDays, 0.0) // Existing promotion contract.
        val trial = requireNotNull(fit.diagnosticBox)
        assertEquals(1.0, trial.periodDays, 0.02)
        assertTrue(trial.depthPpm in 0.1..0.75)
        assertTrue(trial.epochBtjd in 2500.0..2501.1)
        assertTrue(trial.durationHours > 0.0)
        val flat = synthetic.map { it.copy(detrendedFlux = 0.0) }
        assertNull(engine.runBoxLeastSquares(flat, .95, 1.05, 401).diagnosticBox)
    }

    @Test fun completeSpectrumFindsDifferentRegionsHiddenFromTheTwelveDisplayCells() {
        val points = (0 until 12).map { BlsPeriodogramPoint(2.0 + it * .001, 10.0 - it * .1) } +
            listOf(BlsPeriodogramPoint(4.0, 7.0), BlsPeriodogramPoint(4.01, 7.0),
                BlsPeriodogramPoint(6.0, 6.0), BlsPeriodogramPoint(9.0, 3.0))
        assertTrue(engine.shadowTrialPeriods(points.take(12),30.0).isEmpty())
        var passes = 0
        val alternate = engine.fullSpectrumShadowTrials(points.size,30.0,2.0,{ points[it].periodDays }) { accept ->
            passes++
            points.forEach { accept(it.signalResidue) }
        }
        assertEquals(listOf(4.0,6.0,9.0),alternate)
        assertEquals(3,passes)
    }

    @Test fun neighboringGridCellsDoNotFillTheShadowRoster() {
        val peaks = listOf(2.0,2.01,2.7,2.72,4.0,7.0,8.0).map { BlsPeriodogramPoint(it,1.0) }
        assertEquals(listOf(2.7,4.0,7.0),engine.shadowTrialPeriods(peaks,30.0))
        assertTrue(engine.shadowTrialPeriods(peaks,0.0).isEmpty())
    }

    @Test fun reviewExtendsBeyondThreeWithoutReorderingOrDuplicatingRegions() {
        val p = listOf(1.0,2.0,3.0,4.0,5.0,5.001,9.0,12.0)
        val power = listOf(10.0,9.0,8.0,7.0,6.0,6.0,5.0,Double.NaN)
        val picks = engine.adaptiveShadowTrials(p.size,30.0,1.0,{p[it]}) { power.forEach(it) }
        assertEquals(listOf(2.0,3.0,4.0,5.0,9.0), picks)
    }

    @Test fun ultraGridTracksSpanAndResidualCoverageWithoutChangingOtherBands() {
        val w = requireNotNull(HunterResiduals.ultraWindow(27.0,26.0,1))
        assertEquals(.2,w.minimum,0.0)
        assertEquals(.35,w.maximum,0.0)
        assertTrue(w.gridDriftDays <= .0050000001)
        val residual = requireNotNull(HunterResiduals.ultraWindow(54.0,26.0,2))
        assertEquals(4,residual.events)
        assertTrue(residual.gridPoints > w.gridPoints)
        assertNull(HunterResiduals.ultraWindow(27.0,.5,2))
        assertNull(HunterResiduals.ultraWindow(Double.NaN,26.0,1))
        assertEquals(w.maximum,HunterResiduals.periodWindow(27.0,26.0,1,true)!!.minimum,0.0)
    }
}
