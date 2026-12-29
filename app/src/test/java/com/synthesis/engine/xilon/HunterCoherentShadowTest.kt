package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test

class HunterCoherentShadowTest {
    private val box = HunterShadowBox(.5,1000.0,.012,.001,0.0)

    @Test fun signedEvidenceIsInvariantToSectorFluxOriginAndIntegerPhaseOffsets() {
        val data = List(1024) { i ->
            val t = 1000.0+i*.003
            val d = kotlin.math.abs(Math.IEEEremainder((t-box.midTransitBtjd)/box.periodDays,1.0))
            RawFitsCadence(t,100.0,if (d<.012) -.001 else 0.0, .002)
        }
        val centered = requireNotNull(HunterCoherentShadow.signedDepth(data,box,0.0))
        val raised = requireNotNull(HunterCoherentShadow.signedDepth(data.map {
            it.copy(detrendedFlux=it.detrendedFlux+1000.0)
        },box,1e15))
        assertEquals(centered.inRows, raised.inRows)
        assertEquals(centered.outRows, raised.outRows)
        assertEquals(.001, centered.depth, 1e-15)
        assertEquals(centered.depth, raised.depth, 1e-13)
        assertEquals(centered.weightedContrast, raised.weightedContrast, 1e-10)
    }

    @Test fun singleDiscoveryUsesExactlyTheFrozenChronologicalSplit() {
        val data = List(1600) { i ->
            val t = 1000.0 + i * .004
            val phase = kotlin.math.abs(Math.IEEEremainder((t - 1000.021) / .95, 1.0))
            RawFitsCadence(t, 100.0, if (phase < .02) -.003 else 0.0, .001)
        }
        val mid = (data.first().btjd + data.last().btjd) / 2
        val expected = HunterCoherentShadow.search(data.filter { it.btjd < mid },
            data.filter { it.btjd >= mid }, .95, .6, 2.0, doubleArrayOf(.038))
        val actual = HunterCoherentShadow.searchSingleDiscovery(data, .95, .6, 2.0, .038)
        assertEquals("SHADOW_LOCAL_ONLY", actual.state)
        assertEquals(expected, actual)
        assertEquals("INVALID_DISCOVERY", HunterCoherentShadow.searchSingleDiscovery(
            data.take(59), .95, .6, 2.0, .038).state)
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            HunterCoherentShadow.searchSingleDiscovery(data, .95, .6, 2.0, .038) {
                throw java.util.concurrent.CancellationException()
            }
        }
    }

    @Test fun localDutyCycleUsesActualSeedWindowNotUnrelatedGlobalMinimum() {
        val period=7.0
        val epoch=1000.14
        val duration=.16 // 3.84 h, >20% of global 0.6 d but <20% of 7 d
        val rows=List(2500) { i ->
            val t=1000.0+i*.02
            val phase=kotlin.math.abs(Math.IEEEremainder((t-epoch)/period,1.0))
            RawFitsCadence(t,100.0,if(phase<duration/(2*period)) -.002 else 0.0,.001)
        }
        val fit=HunterCoherentShadow.searchSingleDiscovery(rows,period,.6,12.0,duration)
        assertEquals("SHADOW_LOCAL_ONLY",fit.state)
        assertNotNull(fit.best)
        assertTrue(kotlin.math.abs(requireNotNull(fit.best).periodDays-period)<period*.0031)
        assertEquals("INVALID_SEARCH",HunterCoherentShadow.searchSingleDiscovery(
            rows,period,.6,12.0,1.5).state)
    }

    @Test fun researchCoherentCaptureReturnsActualLocalSurfaceWithoutChangingResult() {
        val data = List(1600) { i ->
            val t = 1000.0 + i * .004
            val phase = kotlin.math.abs(Math.IEEEremainder((t - 1000.021) / .95, 1.0))
            RawFitsCadence(t,100.0,if(phase<.02) -.003 else 0.0,.001)
        }
        val baseline=HunterCoherentShadow.searchSingleDiscovery(data,.95,.6,2.0,.038)
        var captured:HunterCoherentGridEvidence?=null
        val observed=HunterCoherentShadow.searchSingleDiscovery(data,.95,.6,2.0,.038,
            { captured=it },{})
        assertEquals(baseline,observed)
        val grid=requireNotNull(captured)
        assertEquals(observed.trialPeriods,grid.maximumPositiveGain.size)
        assertEquals(requireNotNull(observed.evaluatedFiniteInformationTemplates),grid.finiteInformationCounts.sum())
        assertEquals(requireNotNull(observed.nonrepresentableInformationTemplates),grid.nonrepresentableInformationCounts.sum())
        assertEquals(observed.maximumConditionalWhiteGain,grid.maximumPositiveGain.maxOrNull())
        assertTrue(grid.maximumPositiveGain.all{it.isFinite()&&it>=0})
        assertEquals(1,grid.durationsDays.size)
        // Constant photometry still has valid information and a genuine zero maximum.
        captured=null
        val flat=HunterCoherentShadow.searchSingleDiscovery(data.map{it.copy(detrendedFlux=0.0)},
            .95,.6,2.0,.038,{captured=it},{})
        assertEquals("NO_POSITIVE_BOX",flat.state)
        assertEquals(0.0,requireNotNull(flat.maximumConditionalWhiteGain),0.0)
        assertTrue(requireNotNull(captured).finiteInformationCounts.sum()>0)
        captured=null
        val invalid=HunterCoherentShadow.searchSingleDiscovery(data.take(59),.95,.6,2.0,.038,
            {captured=it},{})
        assertEquals("INVALID_DISCOVERY",invalid.state)
        assertNull(captured)
    }

    @Test fun invalidScaleAndCancellationDoNotReturnEvidence() {
        val data = List(64) { i -> RawFitsCadence(1000.0+i*.003,100.0,0.0,.002) }
        assertNull(HunterCoherentShadow.signedDepth(data, box.copy(midTransitBtjd=1e20),0.0))
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            HunterCoherentShadow.signedDepth(data, box, 0.0) {
                throw java.util.concurrent.CancellationException()
            }
        }
    }
}
