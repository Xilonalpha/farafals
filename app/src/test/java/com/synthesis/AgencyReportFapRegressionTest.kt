package com.synthesis

import com.synthesis.domain.model.exoplanet.LiveObservationSession
import com.synthesis.domain.model.exoplanet.PhotometricDataPoint
import com.synthesis.engine.exoplanet.BayesianUncertaintyEngine
import com.synthesis.service.AgencyReportProtocolService
import org.junit.Assert.*
import org.junit.Test

class AgencyReportFapRegressionTest {
    @Test fun noNumericFapEvenForHighSnrProvisionalScreen() {
        val service = AgencyReportProtocolService(BayesianUncertaintyEngine())
        // Deliberately constructed assertion fixture: these are not observations.
        val points = (0 until 16).map { PhotometricDataPoint(it.toDouble(), 0.0, 0.997) }
        val s = LiveObservationSession(isRealImportedData = true, isTransitDetected = true,
            signalToNoiseRatio = 13.0, measuredDepthPpm = 3000.0,
            chiSquaredPerDof = 1.0, dataPoints = points)
        val r = service.generateNasaTfopReport(s)
        assertTrue(r.contains("CALIBRATED_BLS_FAP   : UNAVAILABLE"))
        assertTrue(r.contains("SURVEY_FAP           : UNAVAILABLE"))
        assertTrue(r.contains("PROVISIONAL_SIGNAL_REVIEW (UNCALIBRATED; REQUIRES INDEPENDENT VETTING)"))
        assertTrue(r.contains("UNKNOWN_NO_OFFICIAL_STATUS_FETCHED"))
        assertFalse(r.contains("APPROX_GAUSSIAN_FAP"))
        assertTrue(r.contains("BIC_POSTERIOR_APPROX : N/A"))
        assertTrue(r.contains("BAYES_FACTOR_B10     : N/A"))
        assertTrue(r.contains("3000.0 +/- N/A ppm"))
        assertTrue(service.generateNasaTfopReport(s.copy(signalToNoiseRatio = 7.09))
            .contains("INSUFFICIENT_OR_NEEDS_FOLLOWUP"))
        assertFalse(service.generateNasaTfopReport(s.copy(isRealImportedData = false))
            .contains("PROVISIONAL_SIGNAL_REVIEW"))
    }
}
