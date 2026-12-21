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
