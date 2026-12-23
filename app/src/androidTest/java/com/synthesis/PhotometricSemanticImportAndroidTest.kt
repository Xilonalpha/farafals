package com.synthesis

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.synthesis.domain.model.exoplanet.FramePhotometrySample
import com.synthesis.domain.model.exoplanet.ExpectedTransitWindow
import com.synthesis.domain.model.exoplanet.PhotometricTimeScale
import com.synthesis.domain.model.exoplanet.TransitContactCoverage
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
    @Test fun physicalContactsRemainUnverifiedUnlessAnIndependentWindowIsSupplied() {
        // Entirely synthetic ingress already underway at first exposure.
        val csv=buildString {
            appendLine("# BJD_TDB,Flux,Uncertainty")
            repeat(60) { i -> appendLine("${2460000.1+i*2.0/1440},${if(i<=2) .991 else if(i<=29) .974 else 1.0},0.007") }
        }
        val parsed=AdvancedDiscoveryViewModel.parsePhotometricImportLines(csv,ImportTimeUnit.BJD_TDB)
        val samples=parsed.points.mapIndexed { i,p ->
            FramePhotometrySample(frameIndex=i.toLong(),timestampMs=0L,timeMinutes=p.minuteOffset,bjd=p.bjdTime,
                targetFlux=p.relativeFlux,comparisonFlux=0.0,relativeFlux=p.relativeFlux,normalizedFlux=p.relativeFlux,
                fluxError=p.fluxError,targetX=0f,targetY=0f,driftXPix=0f,driftYPix=0f,seeingFwhmPix=0f,skyBackgroundAdu=0.0)
        }
        val engine=PeriodicTransitAnalysisEngine()
        val blind=engine.analyzeSamples(samples,timeScale=parsed.timeScale)
        assertEquals(TransitDetectionClass.SINGLE_EVENT_DIP,blind.detectionClass)
        assertEquals(TransitContactCoverage.UNVERIFIED,blind.contactCoverage)
        val expected=ExpectedTransitWindow(2460000.1-3.0/1440,2460000.1+58.0/1440,
            PhotometricTimeScale.BJD_TDB,4.0/1440)
        val targeted=engine.analyzeSamplesWithExpectedWindow(samples,expected,parsed.timeScale)
        assertEquals(TransitContactCoverage.PARTIAL_EXPECTED_WINDOW,targeted.contactCoverage)
        assertEquals(blind,targeted.copy(contactCoverage=TransitContactCoverage.UNVERIFIED))
        assertNull(targeted.detectedPeriodDaysNullable)
    }


    @Test fun cameraLocalOffsetsAndDeclaredFitsTimeArePreserved() {
        val utc = AdvancedDiscoveryViewModel.parseIsoDateObsToJdTt("2024-01-02T03:04:05.125Z",60.0)
        assertNotNull(utc)
        assertEquals(utc!!,AdvancedDiscoveryViewModel.parseIsoDateObsToJdTt("2024-01-01T20:04:05.125-0700",60.0)!!,0.0)
        val cards=listOf("SIMPLE  =                    T","BITPIX  =                   16","NAXIS   =                    2",
            "NAXIS1  =                    1","NAXIS2  =                    1","DATE-OBS= '2024-01-01T00:00:00'",
            "TIMESYS = 'TT'","EXPTIME =                   60","END")
        val bytes=cards.joinToString(""){it.padEnd(80)}.padEnd(2880).toByteArray(Charsets.US_ASCII)+ByteArray(2880)
        val metadata=com.synthesis.service.FitsImageParser().parseFitsHeader(bytes)
        assertEquals("TT",metadata.timeSystem)
        assertEquals(2460310.5+30.0/86400,
            AdvancedDiscoveryViewModel.parseFitsMidExposureJdTt(metadata)!!,1e-9)
        assertNull(AdvancedDiscoveryViewModel.parseIsoDateObsToJdTt("2024-02-30T00:00:00Z",60.0))
        assertEquals(2454832.5+66.184/86400,
            AdvancedDiscoveryViewModel.parseIsoDateObsToJdTt("2009-01-01T00:00:00Z")!!,1e-9)
        val numeric=metadata.copy(dateObs="",timeSystem="UTC",mjdObsText="60310.0")
        assertEquals(2460310.5+(30+69.184)/86400,AdvancedDiscoveryViewModel.parseFitsMidExposureJdTt(numeric)!!,1e-9)
        assertNull(AdvancedDiscoveryViewModel.parseFitsMidExposureJdTt(numeric.copy(mjdObsText="",bjdTdbText="2460310.5",timeSystem="TDB")))
        val bjd=AdvancedDiscoveryViewModel.parsePhotometricImportLines("# BJD_TDB,Flux,Error\n2460310.5,1.0,0.01",ImportTimeUnit.BJD_TDB)
        val btjd=AdvancedDiscoveryViewModel.parsePhotometricImportLines("# BTJD,Flux,Error\n3310.5,1.0,0.01",ImportTimeUnit.BTJD)
        assertEquals(2460310.5,bjd.points.single().bjdTime,0.0)
        assertEquals(bjd.points.single().bjdTime,btjd.points.single().bjdTime,0.0)
    }

    @Test fun exoplanetWatchJsonUsesObservedColumnsAndCannotDeclareArchiveAsOwnGround() {
        val raw="""[["Model","ERROR","JD_UTC","RNFLUX","BJD_TDB","AIRMASS CORR"],["0.4","0.01",2460000.0,1.0,2460000.1,0.5],["0.4","0.02",2460000.1,0.9,2460000.2,0.7],["0.4","0.02",2460000.1,0.9,2460000.2,0.7]]"""
        val parsed=AdvancedDiscoveryViewModel.parsePhotometricImportLines(raw,ImportTimeUnit.BJD_TDB)
        assertEquals(2,parsed.points.size)
        assertEquals(0.9,parsed.points.last().relativeFlux,1e-12)
        assertEquals(2460000.2,parsed.points.last().bjdTime,0.0)
        assertEquals(com.synthesis.domain.model.exoplanet.PhotometricOrigin.UNKNOWN,
            com.synthesis.domain.model.exoplanet.PhotometryOriginPolicy.fromTabularImport(raw,ImportTimeUnit.BJD_TDB,true))
        assertTrue(AdvancedDiscoveryViewModel.parsePhotometricImportLines(raw,ImportTimeUnit.BTJD).points.isEmpty())
    }

    @Test fun visionDifferentialErrorIsInObservedRatioUnitsAndRequiresCalibratedNoise() {
        val engine=com.synthesis.service.TelescopeVisionPhotometryEngine(PeriodicTransitAnalysisEngine())
        fun star(id:Int,flux:Double,snr:Double,calibrated:Boolean)=com.synthesis.domain.model.exoplanet.DetectedStar(
            id,10f+id*20f,20f,100f,2f,flux,0.0,flux,snr,isSnrCalibrated=calibrated)
        val t=star(1,100.0,10.0,true)
        val c=star(2,400.0,20.0,true)
        fun measure(tgt:com.synthesis.domain.model.exoplanet.DetectedStar,cmp:com.synthesis.domain.model.exoplanet.DetectedStar,baseline:Double)=
            engine.processFramePhotometry(1,0,0.0,2460000.1,tgt,listOf(cmp),baseline,tgt.x,tgt.y,true)
        val a=measure(t,c,0.5)
        val b=measure(t,c,1.0)
        assertEquals(0.25,a.relativeFlux,0.0)
        assertEquals(0.5,a.normalizedFlux,0.0)
        assertEquals(0.25*kotlin.math.hypot(0.1,0.05),a.fluxError,1e-12)
        assertEquals(a.fluxError,b.fluxError,0.0)
        assertTrue(measure(t,c.copy(isSnrCalibrated=false),1.0).fluxError.isNaN())
    }
}
