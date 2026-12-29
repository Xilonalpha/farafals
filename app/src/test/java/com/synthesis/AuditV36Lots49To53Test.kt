package com.synthesis

import com.synthesis.data.local.dao.formatCachedCatalogSubsetLabel
import com.synthesis.domain.model.ExoplanetCandidate
import com.synthesis.domain.model.ExoplanetCatalogSource
import com.synthesis.domain.model.RelationshipType
import com.synthesis.domain.model.TfopwgDisposition
import com.synthesis.domain.model.exoplanet.PeriodicTransitDetectionResult
import com.synthesis.domain.model.exoplanet.PhotometricDataPoint
import com.synthesis.domain.model.exoplanet.SmartTelescopeTelemetry
import com.synthesis.domain.model.exoplanet.TransitDetectionClass
import com.synthesis.engine.exoplanet.AtmosphericTsmEngine
import com.synthesis.engine.exoplanet.ExoplanetCandidateFinder
import com.synthesis.ui.components.exoplanet.formatPeriodicTransitSummary
import com.synthesis.ui.components.exoplanet.formatSmartScopeCoordinates
import com.synthesis.ui.screens.BoundedFitsReadResult
import com.synthesis.ui.screens.RechartsDashboardHtmlBuilder
import com.synthesis.ui.screens.isValidParsedFitsSummary
import com.synthesis.ui.screens.readBoundedFitsStream
import com.synthesis.ui.screens.resolveEvidenceEdgeColor
import com.synthesis.ui.screens.resolveEvidenceEdgeLabel
import com.synthesis.ui.screens.xilon.parseStrictTicId
import com.synthesis.viewmodel.xilon.computeProcessingThroughputPtsPerSec
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream

/**
 * Regression suite for Audit v36 Lots 49–53 (SYN-487..SYN-520, non-Room unit checks).
 * Covers Recharts log-log payload validation & XSS safety, SmartScope coordinate separation,
 * strict TIC parsing, PhotometricDataPoint uncertainty honesty, PeriodicTransit summary gating,
 * bounded FITS streaming & export gating, subset labels, TSM mass provenance, processing throughput,
 * and EvidenceGraph semantic edge colors.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuditV36Lots49To53Test {

    // =========================================================================
    // Lots 49–50 (SYN-487..492, SYN-498): Recharts HTML builder & SmartScope telemetry
    // =========================================================================

    @Test
    fun syn487_syn488_syn489_syn492_rechartsPayloadRejectsInvalidPeriodsAndEscapesDom() {
        val validConfirmedHz = ExoplanetCandidate(
            toiId = "TOI-700 d",
            ticId = "150428135",
            disposition = TfopwgDisposition.CONFIRMED,
            catalogSource = ExoplanetCatalogSource.CONFIRMED_BENCHMARK,
            orbitalPeriodDays = 0.924,
            transitDurationHours = 3.2,
            transitDepthPpm = 620.0,
            planetRadiusEarth = 1.073,
            planetMassEarth = 1.25,
            insolationEarthFlux = 0.86,
            equilibriumTempK = 269.0,
            stellarTessMagnitude = 11.2,
            stellarDistancePc = 31.1,
            stellarEffTempK = 3480.0,
            stellarRadiusSun = 0.42,
            createdDate = null,
            lastUpdated = null,
            worthInvestigatingScore = 92.0f,
            earthSimilarityIndex = 0.93f,
            isInHabitableZone = true,
            isUnvettedCandidate = false,
            anomalyType = "HZ_EARTH_ANALOG",
            discoveryMethod = "Transit"
        )
        val zeroPeriod = validConfirmedHz.copy(toiId = "BAD-ZERO", orbitalPeriodDays = 0.0)
        val nanPeriod = validConfirmedHz.copy(toiId = "BAD-NAN", orbitalPeriodDays = Double.NaN)
        val extremePeriod = validConfirmedHz.copy(toiId = "LONG-P", orbitalPeriodDays = 4500.0)

        val arr = RechartsDashboardHtmlBuilder.buildPlottableJsonArray(
            listOf(validConfirmedHz, zeroPeriod, nanPeriod, extremePeriod)
        )
        assertEquals("SYN-487/488: Only valid finite positive-period candidates may be plotted", 2, arr.length())

        val first = arr.getJSONObject(0)
        assertTrue("SYN-489: Confirmed HZ anomaly planet must retain orthogonal isConfirmed=true", first.getBoolean("isConfirmed"))
        assertTrue("SYN-489: Confirmed HZ anomaly planet must retain orthogonal inHz=true", first.getBoolean("inHz"))
        assertTrue("SYN-489: A confirmed HZ fixture can independently match the sub-day screening criterion", first.getBoolean("hasScreeningFlag"))
        assertFalse("Generic catalog notes must not become physical screening flags", arr.getJSONObject(1).getBoolean("hasScreeningFlag"))

        val html = RechartsDashboardHtmlBuilder.buildHtml(listOf(validConfirmedHz, zeroPeriod, extremePeriod))
        assertTrue("SYN-492: Detail panel must use safe textContent DOM construction", html.contains("textContent"))
        assertFalse("SYN-492: Detail panel must not interpolate raw fields into innerHTML", html.contains("detailPanel.innerHTML ="))
        assertTrue("SYN-491: Must explicitly disclose total vs plottable subset", html.contains("2 / 3") || html.contains("plottable", ignoreCase = true) || html.contains("Eligibile pentru grafic", ignoreCase = true))
    }

    @Test
    fun syn498_smartScopeSeparatesCommandedTargetFromUnreadMountPosition() {
        val telemetry = SmartTelescopeTelemetry(
            targetName = "TOI-700",
            targetRa = "06:28:23",
            targetDec = "-65:34:45",
            currentRaHours = null,
            currentDecDegrees = null
        )
        val (commanded, measured) = formatSmartScopeCoordinates(telemetry)
        assertTrue(commanded.contains("TOI-700"))
        assertTrue("SYN-498: Unread mount RA/Dec must display N/A (necitit)", measured.contains("N/A (necitit)"))
        assertFalse("SYN-498: Measured mount line must NOT copy commanded target coords", measured.contains("06:28:23"))
    }

    // =========================================================================
    // Lots 51–52 (SYN-500..508): Strict TIC ID, PhotometricDataPoint, PeriodicTransit, FITS bounds
    // =========================================================================

    @Test
    fun syn500_strictTicIdRejectsMalformedStringsInsteadOfStrippingLetters() {
        assertEquals("150428135", parseStrictTicId("TIC 150428135"))
        assertEquals("150428135", parseStrictTicId("150428135"))
        assertNull("SYN-500: Malformed ID like 'HD 12345' must NOT become TIC 12345", parseStrictTicId("HD 12345"))
        assertNull("SYN-500: Alphanumeric garbage must return null", parseStrictTicId("TIC 12A34"))
        assertNull("SYN-500: Blank string must return null", parseStrictTicId("   "))
    }

    @Test
    fun syn502_syn503_syn504_photometricUncertaintyAndPeriodicTransitConsistency() {
        val point = PhotometricDataPoint(
            minuteOffset = 10.0,
            bjdTime = 2460218.5,
            relativeFlux = 0.9985
        )
        assertTrue("SYN-502: Default fluxError must be NaN (never fabricated 0.001)", point.fluxError.isNaN())

        val singleDip = PeriodicTransitDetectionResult(
            detectionClass = TransitDetectionClass.SINGLE_EVENT_DIP,
            detectedPeriodDays = 12.34,
            detectedPeriodDaysNullable = null,
            transitDepthPpm = 850.0,
            distinctTransitEpochsCount = 1
        )
        assertFalse("SYN-503: isPeriodicCandidate must be derived strictly from detectionClass", singleDip.isPeriodicCandidate)
        val summarySingle = formatPeriodicTransitSummary(singleDip)
        assertFalse("SYN-504: SINGLE_EVENT_DIP summary must suppress legacy 12.34d period", summarySingle.contains("12.34"))
        assertTrue("SYN-504: SINGLE_EVENT_DIP summary must show N/A for period", summarySingle.contains("N/A"))

        // SYN-503: Divergent detectionClass vs isPeriodicCandidate must fail loudly
        var rejectedDivergence = false
        try {
            singleDip.copy(detectionClass = TransitDetectionClass.PERIODIC_CANDIDATE)
        } catch (e: IllegalArgumentException) {
            rejectedDivergence = true
        }
        assertTrue("SYN-503: Divergent detectionClass vs isPeriodicCandidate must throw", rejectedDivergence)

        val periodic = PeriodicTransitDetectionResult(
            detectionClass = TransitDetectionClass.PERIODIC_CANDIDATE,
            detectedPeriodDays = 12.34,
            detectedPeriodDaysNullable = 12.34,
            transitDepthPpm = 850.0,
            distinctTransitEpochsCount = 4
        )
        assertTrue(periodic.isPeriodicCandidate)
        assertTrue(formatPeriodicTransitSummary(periodic).contains("12.3400 d"))
    }

    @Test
    fun syn506_syn507_syn508_boundedFitsStreamAndSummaryExportGate() {
        val tooBig = readBoundedFitsStream(ByteArrayInputStream(ByteArray(2048)), maxBytes = 1024)
        assertTrue("SYN-506: Oversized FITS stream must return TooLarge", tooBig is BoundedFitsReadResult.TooLarge)

        val plainText = readBoundedFitsStream(ByteArrayInputStream("NOT A FITS FILE".repeat(250).toByteArray()))
        assertTrue("SYN-507: Non-FITS file must return InvalidFormat", plainText is BoundedFitsReadResult.InvalidFormat)

        val validHeader = ByteArray(2880) { ' '.code.toByte() }
        val card = "SIMPLE  =                    T / standard FITS".toByteArray(Charsets.US_ASCII)
        System.arraycopy(card, 0, validHeader, 0, card.size)
        val validResult = readBoundedFitsStream(ByteArrayInputStream(validHeader))
        assertTrue("SYN-507: Valid FITS header block must succeed", validResult is BoundedFitsReadResult.ValidFits)

        assertFalse(isValidParsedFitsSummary("Eroare la citirea fișierului FITS"))
        assertFalse(isValidParsedFitsSummary("Error: invalid FITS header"))
        assertFalse(isValidParsedFitsSummary(""))
        assertTrue(isValidParsedFitsSummary("OBJECT = TOI-700\nBITPIX = -32\nNAXIS = 2"))
    }

    // =========================================================================
    // Lot 53 (SYN-510, SYN-515..518): Subset label, TSM mass provenance, throughput, EvidenceGraph
    // =========================================================================

    @Test
    fun syn510_syn515_syn517_syn518_catalogSubsetMassProvenanceThroughputAndEvidenceEdges() {
        val subsetLabel = formatCachedCatalogSubsetLabel(displayedCount = 500, totalStoredCount = 1240)
        assertTrue("SYN-510: Must disclose 500 / 1240 subset", subsetLabel.contains("500") && subsetLabel.contains("1240"))

        // SYN-515 & SYN-516: TSM engine distinguishes measured Mass vs Msini vs M-R relationship & preserves rankingScopeNote
        val tsmEngine = AtmosphericTsmEngine(ExoplanetCandidateFinder())
        val estRes = tsmEngine.calculateAtmosphericScore(
            candidateName = "K2-18 b (M-R)",
            ticId = "123",
            planetRadiusEarth = 2.6,
            measuredMassEarth = 8.6,
            equilibriumTempK = 284.0,
            stellarRadiusSun = 0.44,
            jMagnitude = 9.76,
            kMagnitude = 8.9,
            stellarTeffK = 3457.0,
            massProvenance = "M-R relationship",
            rankingScopeNote = "Subset top-250 stele luminoase (J < 12)"
        )
        val measRes = tsmEngine.calculateAtmosphericScore(
            candidateName = "K2-18 b (RV)",
            ticId = "123",
            planetRadiusEarth = 2.6,
            measuredMassEarth = 8.63,
            equilibriumTempK = 284.0,
            stellarRadiusSun = 0.44,
            jMagnitude = 9.76,
            kMagnitude = 8.9,
            stellarTeffK = 3457.0,
            massProvenance = "Mass",
            massUncertaintyUpperEarth = 1.35,
            massUncertaintyLowerEarth = -1.35
        )
        assertTrue("SYN-515: M-R relationship mass must stay marked estimated", estRes.isMassEstimated)
        assertTrue(estRes.massProvenance.orEmpty().contains("ESTIMAT_M_R"))
        assertEquals("Subset top-250 stele luminoase (J < 12)", estRes.rankingScopeNote)
        assertFalse("SYN-515: Directly measured Mass must not be marked estimated", measRes.isMassEstimated)
        assertTrue(measRes.massProvenance.orEmpty().contains("MASURATA"))

        // SYN-517: Processing throughput computation
        assertEquals(2000L, computeProcessingThroughputPtsPerSec(pointsProcessed = 1000, elapsedNs = 500_000_000L))
        assertEquals(0L, computeProcessingThroughputPtsPerSec(pointsProcessed = 0, elapsedNs = 1_000_000L))

        // SYN-518: EvidenceGraph never conflates CORRELATED_WITH or DERIVED_FROM with CONFIRMED green
        val confirmedColor = resolveEvidenceEdgeColor(RelationshipType.CONFIRMED)
        val correlatedColor = resolveEvidenceEdgeColor(RelationshipType.CORRELATED_WITH)
        val derivedColor = resolveEvidenceEdgeColor(RelationshipType.DERIVED_FROM)
        assertNotEquals("SYN-518: CORRELATED_WITH must not use CONFIRMED color", confirmedColor, correlatedColor)
        assertNotEquals("SYN-518: DERIVED_FROM must not use CONFIRMED color", confirmedColor, derivedColor)
        assertTrue(resolveEvidenceEdgeLabel(RelationshipType.CORRELATED_WITH).contains("neconfirmat", ignoreCase = true))
        assertTrue(resolveEvidenceEdgeLabel(RelationshipType.DERIVED_FROM).contains("euristic", ignoreCase = true))
    }
}
