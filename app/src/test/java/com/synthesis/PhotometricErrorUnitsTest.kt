package com.synthesis
import com.synthesis.domain.model.exoplanet.DetectedStar
import com.synthesis.engine.exoplanet.PeriodicTransitAnalysisEngine
import com.synthesis.service.TelescopeVisionPhotometryEngine
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot
class PhotometricErrorUnitsTest {
    private val engine=TelescopeVisionPhotometryEngine(PeriodicTransitAnalysisEngine())
    private fun star(id:Int,flux:Double,snr:Double,calibrated:Boolean)=DetectedStar(id,10f+id*20f,20f,100f,2f,flux,0.0,flux,snr,isSnrCalibrated=calibrated)
    private fun measure(t:DetectedStar,c:DetectedStar,baseline:Double)=engine.processFramePhotometry(
        frameIndex=1,timestampMs=0,timeMinutes=0.0,bjd=2460000.1,targetStar=t,comparisonStars=listOf(c),referenceBaselineRatio=baseline,
        initialTargetX=t.x,initialTargetY=t.y,requireDifferentialMode=true)
    @Test fun relativeFluxErrorDoesNotChangeWithDisplayBaseline() {
        val t=star(1,100.0,10.0,true);val c=star(2,400.0,20.0,true)
        val a=measure(t,c,0.5);val b=measure(t,c,1.0)
        assertEquals(0.25,a.relativeFlux,0.0)
        assertEquals(0.5,a.normalizedFlux,0.0)
        assertEquals(0.25,b.normalizedFlux,0.0)
        assertEquals(0.25*hypot(0.1,0.05),a.fluxError,1e-12)
        assertEquals(a.fluxError,b.fluxError,0.0)
    }
    @Test fun uncalibratedSNRAndMissingComparisonAreNotMeasuredUncertainty() {
        val t=star(1,100.0,10.0,true);val c=star(2,400.0,20.0,true)
        for(s in listOf(measure(t.copy(isSnrCalibrated=false),c,0.5),measure(t,c.copy(isSnrCalibrated=false),0.5))) {
            assertEquals(0.25,s.relativeFlux,0.0)
            assertTrue(s.fluxError.isNaN());assertNull(s.fluxErrorNullable)
        }
        val invalid=measure(t,c.copy(isSaturated=true),0.5)
        assertTrue(invalid.relativeFlux.isNaN());assertTrue(invalid.fluxError.isNaN())
    }
}
