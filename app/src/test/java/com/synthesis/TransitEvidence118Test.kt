package com.synthesis

import com.synthesis.engine.xilon.*
import org.junit.Assert.*
import org.junit.Test
import com.synthesis.service.metricText
import com.synthesis.service.evidenceLines
import com.synthesis.service.controlSummary

class TransitEvidence118Test {
    private val good = RealFitsBlsResult(
        ticId="123", dataUri="mast:TESS/product/test", provenance="fixture",
        sectorLabel="3", fluxColumnUsed="PDCSAP_FLUX", totalRawRows=900,
        validCadences=800, baselineDays=20.0, bestPeriodDays=2.0, bestEpochBtjd=1388.0,
        transitDepthPpm=1000.0, transitDurationHours=2.0, blsSde=3.0,
        oddDepthPpm=null, evenDepthPpm=null, oddEvenSigmaDiff=null, secondaryDepthPpm=null,
        secondarySnr=null, phaseFoldedPoints=emptyList(), periodogramTop=emptyList(),
        cadences=emptyList(), fileSizeKb=1, qualityFlagStatus="FILTERED_QUALITY_ZERO",
        detectionStatus="SIGNIFICANT_TRANSIT", distinctTransitEpochsCount=2, headerTicIdVerified=true
    )

    @Test fun rejectInvalidMeasurements() {
        assertTrue(good.hasUsableTransit)
        assertTrue(good.belowReferenceSde)
        assertFalse(good.copy(blsSde=4.0560455766475).belowReferenceSde)
        assertFalse(good.copy(headerTicIdVerified=false).belowReferenceSde)
        listOf(good.copy(headerTicIdVerified=false), good.copy(qualityFlagStatus="UNKNOWN"),
            good.copy(distinctTransitEpochsCount=1), good.copy(detectionStatus="SINGLE_EVENT_ONLY"),
            good.copy(bestPeriodDays=Double.POSITIVE_INFINITY), good.copy(bestEpochBtjd=Double.NaN),
            good.copy(transitDepthPpm=1e6), good.copy(transitDepthPpm=0.0),
            good.copy(transitDurationHours=48.0), good.copy(blsSde=2.999),
            good.copy(blsSde=Double.NaN)).forEach { assertFalse(it.hasUsableTransit) }
    }

    @Test fun primaryAndFollowUpAgreeOnControlWindows() {
        for (off in listOf(0,25,50,75)) {
            val rows = (0 until 500).map { i ->
                val phase=i%100
                val y=if (phase in 9..11 || phase in (9+off)..(11+off)) -0.02 else 0.0
                RawFitsCadence(i/100.0,1.0+y,y,0.0001)
            }
            val shape=requireNotNull(compareTransitShape(rows,1.0,0.1,0.96,0.02))
            val check=predictSector(rows,0.1,1.0,0.96,0.02)
            assertEquals(if (off==0) 0 else 5,shape.controlEvents)
            assertEquals(shape.controlEvents,check.control)
        }
    }

    @Test fun exportPreservesMeasurementsAndMissingWindows() {
        for (x in listOf(1325.6543771460456,0.5637318064386578,4.0560455766475,9.9e-10)) {
            assertEquals(x.toBits(),metricText(x).toDouble().toBits())
        }
        assertEquals("",metricText(Double.NaN))
        assertEquals("",metricText(Double.POSITIVE_INFINITY))
        val text = controlSummary(listOf(PhaseControl(25,4,0),PhaseControl(50,0,0)))
        assertTrue(text.contains("25%  0/4"))
        assertTrue(text.contains("50%  N/A"))
        assertTrue(text.contains("75%  N/A"))
        val invalid = evidenceLines(good.copy(headerTicIdVerified=false))
        assertFalse(invalid.any { it.contains("Epoch (BTJD)") })
        val valid = evidenceLines(good)
        assertTrue(valid.any { it.contains("Below exploratory reference: true") })
        assertTrue(valid.any { it.contains("Epoch (BTJD)") })
    }
}
