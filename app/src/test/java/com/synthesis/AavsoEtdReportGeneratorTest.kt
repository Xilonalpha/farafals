package com.synthesis

import com.synthesis.domain.model.exoplanet.FramePhotometrySample
import com.synthesis.domain.model.exoplanet.LiveObservationSession
import com.synthesis.domain.model.exoplanet.PhotometricDataPoint
import com.synthesis.engine.exoplanet.PeriodicTransitAnalysisEngine
import com.synthesis.service.AavsoEtdReportGenerator
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class AavsoEtdReportGeneratorTest {

    private val generator = AavsoEtdReportGenerator()
    private val periodicEngine = PeriodicTransitAnalysisEngine()

    @Test
    fun testEtdReportGeneration() {
        val points = listOf(
            PhotometricDataPoint(0.0, 2460218.3590, 1.0002, 0.0011),
            PhotometricDataPoint(90.0, 2460218.4215, 0.9965, 0.0011),
            PhotometricDataPoint(180.0, 2460218.4840, 0.9998, 0.0011)
        )
        val session = LiveObservationSession(
            candidateName = "TOI-1895.01",
            hostStar = "TIC 384159646",
            observerName = "Zagorka Test",
            aavsoObserverCode = "ZTEST",
            isRealImportedData = true,
            timeScale = com.synthesis.domain.model.exoplanet.PhotometricTimeScale.BJD_TDB,
            dataPoints = points,
            measuredDepthPpm = 3500.0,
            measuredRadiusEarth = 6.45,
            signalToNoiseRatio = 18.5
        )

        val report = generator.generateEtdReport(session)
        assertNotNull(report)
        assertTrue("Report must contain target name", report.contains("TOI-1895.01"))
        assertTrue("Report must contain host star TIC", report.contains("TIC 384159646"))
        assertTrue("Report must contain observer name", report.contains("Zagorka Test"))
        assertTrue("Report must indicate empirical observational photometry", report.contains("EMPIRICAL OBSERVATIONAL PHOTOMETRY"))
        assertTrue("Report must contain ETD header", report.contains("ETD-STYLE DIAGNOSTIC REPORT (NOT VALIDATED FOR SUBMISSION)"))
        assertTrue("Report must contain time series table", report.contains("DIFF_FLUX"))

        val benchmarkReport = generator.generateEtdReport(session.copy(isRealImportedData = false))
        assertTrue("Benchmark session must be labeled honestly", benchmarkReport.contains("SYNTHETIC BENCHMARK MODEL (NON-OBSERVATIONAL)"))
    }

    @Test
    fun testAavsoExtendedReportGeneration() {
        val points = listOf(
            PhotometricDataPoint(0.0, 2460218.3590, 1.0000, 0.0011),
            PhotometricDataPoint(90.0, 2460218.4215, 0.9965, 0.0011)
        )
        val session = LiveObservationSession(
            candidateName = "TOI-1895.01",
            observerName = "Zagorka Lynovi",
            aavsoObserverCode = "LYNO",
            isRealImportedData = true,
            timeScale = com.synthesis.domain.model.exoplanet.PhotometricTimeScale.BJD_TDB,
            comparisonStarName = "TYC 3412-1102-1",
            comparisonStarMag = 10.450,
            checkStarName = "TYC 3412-0943-1",
            checkStarMag = 10.610,
            dataPoints = points
        )

        val uncalibratedReport = generator.generateAavsoReport(session)
        assertTrue(
            "SYN-471: Uncalibrated comparison star must emit DIF (not STD)",
            uncalibratedReport.contains(",DIF,") && !uncalibratedReport.contains(",STD,")
        )

        val calibratedSession = session.copy(isInstrumentalFluxRatioCalibrated = true)
        val report = generator.generateAavsoReport(calibratedSession)
        assertNotNull(report)
        assertTrue("Must have AAVSO type extended", report.contains("#TYPE=Extended"))
        assertTrue("Must have OBSCODE LYNO", report.contains("#OBSCODE=LYNO"))
        assertTrue("Must contain comparison star TYC", report.contains("TYC 3412-1102-1"))
        assertTrue("Must explicitly mark diagnostic time scale", report.contains("#DATE=DIAGNOSTIC_ONLY"))
        assertFalse("Must not claim WebObs JD submission readiness", report.contains("#DATE=JD\n"))
        assertTrue("Must end with #END", report.trim().endsWith("#END"))
        assertTrue("Must use STD magnitude type when comparison mag and instrumental flux ratio calibration are supplied", report.contains(",STD,"))
        val compId = "Comparison catalogue identifier 0123456789"
        val checkId = "Check catalogue identifier 9876543210"
        val diagnostic = generator.generateAavsoReport(session.copy(comparisonStarName = compId, checkStarName = checkId))
        assertTrue(diagnostic.contains(compId) && diagnostic.contains(checkId))
        assertTrue(diagnostic.contains("#DIAGNOSTIC_ONLY=TRUE"))
    }

    @Test
    fun testAavsoOfficialExportBlocksMissingErrorRelativeTimeAndSyntheticData() {
        // SYN-045: Invalid/zero fluxError must NOT be silently exported as MERR=0.0001
        val badErrorPoints = listOf(
            PhotometricDataPoint(0.0, 2460218.3590, 1.0000, 0.0),
            PhotometricDataPoint(90.0, 2460218.4215, 0.9965, Double.NaN)
        )
        val badErrorSession = LiveObservationSession(
            candidateName = "TOI-1895.01",
            observerName = "Observer",
            aavsoObserverCode = "OBSV",
            isRealImportedData = true,
            timeScale = com.synthesis.domain.model.exoplanet.PhotometricTimeScale.BJD_TDB,
            dataPoints = badErrorPoints
        )
        var threwBadError = false
        try {
            generator.generateAavsoReport(badErrorSession)
        } catch (e: IllegalArgumentException) {
            threwBadError = true
            assertTrue(e.message.orEmpty().contains("fluxError", ignoreCase = true))
        }
        assertTrue("Official AAVSO export must hard-block missing/invalid fluxError", threwBadError)

        val diagnosticBadError = generator.generateAavsoDiagnosticReport(badErrorSession)
        assertFalse("Diagnostic export must NEVER fabricate MERR=0.0001 from invalid fluxError", diagnosticBadError.contains(",0.0001,"))
        assertTrue("Diagnostic export must be labeled DIAGNOSTIC_ONLY", diagnosticBadError.contains("#DIAGNOSTIC_ONLY=TRUE"))

        // SYN-046: Relative-only timestamps (RELATIVE_MINUTES or zero JD) must be blocked from official #DATE=JD submission
        val relativeOnlyPoints = listOf(
            PhotometricDataPoint(0.0, 0.0, 1.0000, 0.0012),
            PhotometricDataPoint(15.0, 0.0, 0.9960, 0.0012)
        )
        val relativeScaleSession = LiveObservationSession(
            candidateName = "TOI-1895.01",
            observerName = "Observer",
            aavsoObserverCode = "OBSV",
            isRealImportedData = true,
            timeScale = com.synthesis.domain.model.exoplanet.PhotometricTimeScale.RELATIVE_MINUTES,
            dataPoints = relativeOnlyPoints
        )
        var threwRelativeScale = false
        try {
            generator.generateAavsoReport(relativeScaleSession)
        } catch (_: IllegalArgumentException) {
            threwRelativeScale = true
        }
        assertTrue("Official AAVSO export must hard-block RELATIVE_MINUTES time scale", threwRelativeScale)

        val zeroBjdSession = relativeScaleSession.copy(
            timeScale = com.synthesis.domain.model.exoplanet.PhotometricTimeScale.BJD_TDB
        )
        var threwZeroBjd = false
        try {
            generator.generateAavsoReport(zeroBjdSession)
        } catch (_: IllegalArgumentException) {
            threwZeroBjd = true
        }
        assertTrue("Official AAVSO export must hard-block zeroed/non-positive Julian Dates", threwZeroBjd)

        val diagnosticRelative = generator.generateAavsoDiagnosticReport(relativeScaleSession)
        assertTrue("Diagnostic relative export must mark #DIAGNOSTIC_ONLY=TRUE", diagnosticRelative.contains("#DIAGNOSTIC_ONLY=TRUE"))
        assertFalse("Diagnostic relative export must NOT emit #DATE=JD", diagnosticRelative.contains("#DATE=JD\n"))

        // SYN-290: Synthetic session must never be labeled as empirical observational submission
        val validPoints = listOf(
            PhotometricDataPoint(0.0, 2460218.3590, 1.0000, 0.0011),
            PhotometricDataPoint(90.0, 2460218.4215, 0.9965, 0.0011)
        )
        val syntheticAavso = generator.generateAavsoReport(
            LiveObservationSession(
                candidateName = "TOI-1895.01",
                observerName = "Observer",
                aavsoObserverCode = "OBSV",
                isRealImportedData = false,
                timeScale = com.synthesis.domain.model.exoplanet.PhotometricTimeScale.BJD_TDB,
                dataPoints = validPoints
            )
        )
        assertTrue("Synthetic AAVSO output must be explicitly marked non-observational", syntheticAavso.contains("SYNTHETIC", ignoreCase = true) || syntheticAavso.contains("NON-OBSERVATIONAL", ignoreCase = true))
    }

    @Test
    fun testPeriodicTransitEngineSingleNightTransitRecovery() {
        val samples = (0 until 30).map { idx ->
            val minute = idx * 5.0
            val bjd = 2460218.30 + (minute / 1440.0)
            val inTransit = idx in 12..17
            val flux = if (inTransit) 0.9860 else 1.0000 + ((idx % 3 - 1) * 0.0003)
            FramePhotometrySample(
                frameIndex = idx.toLong(),
                timestampMs = (minute * 60_000.0).toLong(),
                timeMinutes = minute,
                bjd = bjd,
                targetFlux = flux * 50_000.0,
                comparisonFlux = 100_000.0,
                relativeFlux = flux,
                normalizedFlux = flux,
                fluxError = 0.0008,
                targetX = 50f,
                targetY = 50f,
                driftXPix = 0f,
                driftYPix = 0f,
                seeingFwhmPix = 2.5f,
                skyBackgroundAdu = 100.0
            )
        }

        val result = periodicEngine.analyzeSamples(samples)
        assertTrue("Single-night transit should be detected as single event dip", result.isSingleEventDetected)
        assertFalse("Single-night dip must NOT be confirmed as periodic", result.isPeriodicCandidate)
        assertFalse("Single-night dip must NOT set isTransitConfirmed", result.isTransitConfirmed)
        assertEquals(com.synthesis.domain.model.exoplanet.TransitDetectionClass.SINGLE_EVENT_DIP, result.detectionClass)
        assertTrue("Depth should be around 14,000 ppm (got ${result.transitDepthPpm})", abs(result.transitDepthPpm - 14000.0) < 2000.0)
        assertTrue("SNR must exceed 7.1 threshold (got ${result.signalToNoiseRatio})", result.signalToNoiseRatio >= 7.1)
    }
}
