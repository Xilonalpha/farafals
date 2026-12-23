package com.synthesis

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.synthesis.domain.model.exoplanet.FramePhotometrySample
import com.synthesis.domain.model.exoplanet.ImportTimeUnit
import com.synthesis.domain.model.exoplanet.TransitDetectionClass
import com.synthesis.engine.exoplanet.PeriodicTransitAnalysisEngine
import com.synthesis.viewmodel.exoplanet.AdvancedDiscoveryViewModel
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PhotometricSemanticImportAndroidTest {
    @Test fun declaredExoticCsvUsesObservedFluxAndDeclaredTimeScaleInRealKotlinBls() {
        // Entirely synthetic fixture: nonconstant phase and model, constant observed flux.
        val csv = buildString {
            appendLine("# BJD_TDB,Orbital Phase,Flux,Uncertainty,Model,Airmass,Detrend Correction Function")
            repeat(12) { i ->
                appendLine("${2460000.1+i*0.001},${-0.1+i*0.01},1.0,0.001,${0.5+i*0.02},1.2,0.8")
            }
        }
        val parsed = AdvancedDiscoveryViewModel.parsePhotometricImportLines(csv, ImportTimeUnit.BJD_TDB)
        assertEquals(12,parsed.points.size)
        assertTrue(parsed.points.all { it.relativeFlux == 1.0 && it.fluxError == 0.001 })
        val samples = parsed.points.mapIndexed { i,p ->
            FramePhotometrySample(frameIndex=i.toLong(),timestampMs=0L,timeMinutes=p.minuteOffset,bjd=p.bjdTime,
                targetFlux=p.relativeFlux,comparisonFlux=0.0,relativeFlux=p.relativeFlux,normalizedFlux=p.relativeFlux,
                fluxError=p.fluxError,targetX=0f,targetY=0f,driftXPix=0f,driftYPix=0f,seeingFwhmPix=0f,skyBackgroundAdu=0.0)
        }
        val result = PeriodicTransitAnalysisEngine().analyzeSamples(samples,timeScale=parsed.timeScale)
        assertEquals(12,result.phaseFoldedPointsCount)
        assertEquals(TransitDetectionClass.NONE,result.detectionClass)
        assertEquals("BJD_TDB",result.timeScaleNote)
    }

    @Test fun bracketedWideSingleEventAndEdgePartialRemainDistinct() {
        fun evaluate(partial:Boolean): com.synthesis.domain.model.exoplanet.PeriodicTransitDetectionResult {
            val csv=buildString {
                appendLine("# BJD_TDB,Flux,Uncertainty")
                repeat(60) { i ->
                    val inTransit=if(partial) i<30 else i in 15..44
                    appendLine("${2460000.1+i*2.0/1440},${if(inTransit) 1.0-0.0154 else 1.0},0.007")
                }
            }
            val parsed=AdvancedDiscoveryViewModel.parsePhotometricImportLines(csv,ImportTimeUnit.BJD_TDB)
            assertEquals(60,parsed.points.size)
            val samples=parsed.points.mapIndexed { i,p ->
                FramePhotometrySample(frameIndex=i.toLong(),timestampMs=0L,timeMinutes=p.minuteOffset,bjd=p.bjdTime,
                    targetFlux=p.relativeFlux,comparisonFlux=0.0,relativeFlux=p.relativeFlux,normalizedFlux=p.relativeFlux,
                    fluxError=p.fluxError,targetX=0f,targetY=0f,driftXPix=0f,driftYPix=0f,seeingFwhmPix=0f,skyBackgroundAdu=0.0)
            }
            return PeriodicTransitAnalysisEngine().analyzeSamples(samples,timeScale=parsed.timeScale)
        }
        val wide=evaluate(false)
        assertEquals(TransitDetectionClass.SINGLE_EVENT_DIP,wide.detectionClass)
        assertNull(wide.detectedPeriodDaysNullable)
        assertEquals(58.0,wide.transitDurationHours*60,0.01)
        val partial=evaluate(true)
        assertEquals(TransitDetectionClass.NONE,partial.detectionClass)
        assertNull(partial.detectedPeriodDaysNullable)
    }
}
