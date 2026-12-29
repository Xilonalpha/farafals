package com.synthesis

import com.synthesis.domain.model.exoplanet.FramePhotometrySample
import com.synthesis.domain.model.exoplanet.ImportTimeUnit
import com.synthesis.domain.model.exoplanet.PhotometricTimeScale
import com.synthesis.viewmodel.exoplanet.AdvancedDiscoveryViewModel
import org.junit.Assert.*
import org.junit.Test

class PhotometricSemanticImportTest {
    private fun parse(s: String, unit: ImportTimeUnit = ImportTimeUnit.BJD_TDB) =
        AdvancedDiscoveryViewModel.parsePhotometricImportLines(s.trimIndent(), unit)

    @Test fun exoticSelectsFluxNotPhaseOrModelAndDoesNotCorrectTwice() {
        val p = parse("""
            # FINAL TIMESERIES (synthetic fixture)
            # BJD_TDB,Orbital Phase,Flux,Uncertainty,Model,Airmass,Detrend Correction Function
            2460000.1,-0.05,1.0,0.01,0.4,1.2,0.8
            2460000.2,0.00,0.9,0.02,0.4,1.2,0.8
            2460000.3,0.05,1.0,0.03,0.4,1.2,0.8
        """)
        assertEquals(3, p.points.size)
        assertEquals(0.9,p.points[1].relativeFlux,1e-12)
        assertEquals(0.02,p.points[1].fluxError,1e-12)
        assertEquals(PhotometricTimeScale.BJD_TDB,p.timeScale)
    }

    @Test fun aavsoDeclaredCorrectionMatchesFinalizedCsv() {
        val p=parse("""
            #TYPE=EXOPLANET
            #DATE_TYPE=BJD_TDB
            #MEASUREMENT_TYPE=Rnflux
            #SOFTWARE=EXOTIC synthetic fixture
            #DELIM=,
            #DETREND_PARAMETERS=AIRMASS, AIRMASS CORRECTION FUNCTION
            2460000.1,0.8,0.008,1.1,0.8
            2460000.2,0.72,0.016,1.1,0.8
            2460000.3,0.8,0.024,1.1,0.8
        """)
        assertEquals(3,p.points.size)
        assertEquals(0.9,p.points[1].relativeFlux,1e-12)
        assertEquals(0.02,p.points[1].fluxError,1e-12)
        assertTrue(p.timeOriginNote.contains("divided"))
    }

    @Test fun reorderedQuotedColumnsNeverShiftInvalidCells() {
        val p=parse("""
            Model;Uncertainty;BJD_TDB;Flux
            0.1;;2460000.1;1.0
            0.1;0.02;2460000.2;
            0.1;0.02;bad;1.0
            "other;model";0.02;2460000.4;0.9
            0.1;-0.02;2460000.5;1.0
        """)
        assertEquals(2,p.points.size)
        assertTrue(p.points[0].fluxError.isNaN())
        assertEquals(0.9,p.points[1].relativeFlux,1e-12)
        assertEquals(1e-2*2,p.points[1].fluxError,1e-12)
    }

    @Test fun rejectsUnsupportedTimesAndMagnitudeAndAmbiguousOrUnlabeledExtraColumns() {
        assertTrue(parse("# BJD_UTC,Flux,Error\n2460000.1,1.0,0.01").points.isEmpty())
        assertTrue(parse("# BJD_TDB,Flux,Model,Relative Flux\n2460000.1,1.0,0.5,1.0").points.isEmpty())
        assertTrue(parse("2460000.1,0.1,1.0,0.01").points.isEmpty())
        assertTrue(parse("#TYPE=EXOPLANET\n#DATE_TYPE=BJD_TDB\n#MEASUREMENT_TYPE=Dmag\n2460000.1,1.0,0.01").points.isEmpty())
        assertTrue(parse("# BJD_TDB,Flux,Error\n2460000.1,1.0,0.01",ImportTimeUnit.BTJD).points.isEmpty())
    }

    @Test fun preserveLegacyRelativeMinutesAndMissingUncertaintyAndRemoveDuplicates() {
        val p=parse("""
            1200,1.0
            1201,0.9
            1201,0.91
            1202,1.01,0.01
        """, ImportTimeUnit.RELATIVE_MINUTES)
        assertEquals(2,p.points.size)
        assertTrue(p.points[0].fluxError.isNaN())
        assertEquals(2.0,p.points[1].minuteOffset,0.0)
        assertTrue(p.points.all{it.bjdTime == 0.0})
    }

    @Test fun canonicalHeaderAndAavsoMetadataOnlyWithNoCorrection() {
        val generic=parse("# BJD_TDB,Flux,Uncertainty\n2460000.1,1.0,0.01\n2460000.2,0.9,0.02")
        val typed=parse("#TYPE=EXOPLANET\n#DATE_TYPE=BJD_TDB\n#MEASUREMENT_TYPE=Rnflux\n#DELIM=,\n#DETREND_PARAMETERS=\n2460000.1,1.0,0.01\n2460000.2,0.9,0.02")
        assertEquals(generic.points,typed.points)
        assertEquals(2,typed.points.size)
        assertTrue(parse("# BJD_TDB,time,Flux,Error\n2460000.1,12,1.0,0.01").points.isEmpty())
        assertTrue(parse("# BJD_TDB,Flux,Flux,Error\n2460000.1,1.0,0.5,0.01").points.isEmpty())
    }

    @Test fun visionTimeScaleRejectsMixedOrUndeclaredAbsoluteEpochs() {
        fun sample(bjd:Double,declared:Boolean)=FramePhotometrySample(
            frameIndex=1L,timestampMs=0L,timeMinutes=0.0,bjd=bjd,targetFlux=1.0,comparisonFlux=0.0,
            relativeFlux=1.0,normalizedFlux=1.0,fluxError=0.01,targetX=0f,targetY=0f,
            driftXPix=0f,driftYPix=0f,seeingFwhmPix=0f,skyBackgroundAdu=0.0,hasAbsoluteEpoch=declared)
        assertEquals(PhotometricTimeScale.JD_TT_APPROX,AdvancedDiscoveryViewModel.calibratedVisionTimeScale(listOf(sample(2460000.1,true))))
        assertNull(AdvancedDiscoveryViewModel.calibratedVisionTimeScale(listOf(sample(2460000.1,true),sample(0.0,false))))
        assertNull(AdvancedDiscoveryViewModel.calibratedVisionTimeScale(listOf(sample(2460000.1,false))))
    }
}
