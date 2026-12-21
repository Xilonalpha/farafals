package com.synthesis.engine.xilon

import android.app.Application
import com.synthesis.data.remote.api.GaiaApi
import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class IndependentRealVettingTest {
    private val gaia = Proxy.newProxyInstance(GaiaApi::class.java.classLoader, arrayOf(GaiaApi::class.java)) {
            _, _, _ -> error("Local vetting test must not query a catalogue")
    } as GaiaApi

    // Synthetic policy fixture, never an astronomical observation or validation population.
    private val fixture = RealFitsBlsResult(
        ticId = "42",
        dataUri = "mast:TESS/product/test-only.fits",
        provenance = "synthetic policy test fixture",
        sectorLabel = "Sector 46",
        fluxColumnUsed = "PDCSAP_FLUX",
        totalRawRows = 3,
        validCadences = 3,
        baselineDays = 4.0,
        bestPeriodDays = 2.0,
        bestEpochBtjd = 2559.0,
        transitDepthPpm = 1000.0,
        transitDurationHours = 2.0,
        blsSde = 4.6,
        oddDepthPpm = 1000.0,
        evenDepthPpm = 100.0,
        oddEvenSigmaDiff = 4.0,
        secondaryDepthPpm = 200.0,
        secondarySnr = 1.0,
        phaseFoldedPoints = emptyList(),
        periodogramTop = emptyList(),
        cadences = List(3) { RawFitsCadence(2559.0 + 2.0 * it, 1.0, -0.001) },
        fileSizeKb = 1,
        qualityFlagStatus = "FILTERED_QUALITY_ZERO",
        detectionStatus = "SIGNIFICANT_TRANSIT",
        distinctTransitEpochsCount = 3,
        headerTicIdVerified = true,
        headerSector = 46,
        fitsSha256 = "a".repeat(64),
        timeScaleHeader = "TDB_BJDREF_2457000.0_CONVERTED_TO_BTJD",
        preserveNativeSampling = true,
        secondaryErrorPpm = 200.0,
        shape = TransitShape(0.7, 0.1, 1, 1,
            listOf(PhaseControl(25, 2, 1), PhaseControl(50, 2, 0), PhaseControl(75, 0, 0)))
    )

    @Test fun noKnownEventRequiredAndWarningsDoNotBecomeFalsePositive() = runBlocking {
        val engine = RealVettingEngine(gaia, RuntimeEnvironment.getApplication())
        // Deliberately absent coordinates: catalog/pixels/held-out sectors cannot be promoted.
        val audit = engine.runIndependentVettingAudit(fixture, null, null)
        assertEquals("VERIFIED", audit.independentFitsStatus)
        assertTrue(audit.usedRawFitsData)
        assertEquals(VettingCheckStatus.UNAVAILABLE, audit.overallStatus)
        assertEquals(VettingCheckStatus.WARN, audit.oddEvenStatus)
        val evidence = requireNotNull(audit.independentEvidence)
        assertEquals(2559.0, evidence.epochBtjd, 0.0)
        assertEquals("a".repeat(64), evidence.fitsSha256)
        assertEquals(listOf(25, 50), evidence.coveredControlPhases)
        assertEquals(listOf(25), evidence.controlPhasesWithDips)
        assertEquals("NOT_RUN", evidence.pixelStatus)
        assertTrue(audit.internationalCatalogs.isEmpty())
    }

    @Test fun digestAndChronologyCannotBeBorrowedFromAnotherSignalOrFoldedPlot() = runBlocking {
        val engine = RealVettingEngine(gaia, RuntimeEnvironment.getApplication())
        val scenarios = listOf(
            fixture.copy(fitsSha256 = null) to "MISSING_FITS_PROVENANCE",
            fixture.copy(cadences = fixture.cadences.reversed()) to "UNVERIFIED_CHRONOLOGY",
            fixture.copy(cadences = emptyList()) to "UNVERIFIED_CHRONOLOGY",
            fixture.copy(qualityFlagStatus = "UNKNOWN") to "UNVERIFIED_QUALITY",
            fixture.copy(detectionStatus = "NO_SIGNIFICANT_TRANSIT") to "NO_USABLE_PERIODIC_SIGNAL"
        )
        for ((input, expected) in scenarios) {
            // Even valid-looking coordinates must not start network calls for blocked source evidence.
            val report = engine.runIndependentVettingAudit(input, 0.0, 0.0)
            assertEquals(expected, report.independentFitsStatus)
            assertNull(report.independentEvidence)
            assertNull(report.oddDepthPpm)
            assertNull(report.secondaryDepthPpm)
            assertFalse(report.usedRawFitsData)
            assertEquals(VettingCheckStatus.UNAVAILABLE, report.overallStatus)
        }
    }
}
