package com.synthesis.engine.xilon

import com.synthesis.domain.model.exoplanet.LiveObservationSession
import com.synthesis.domain.model.exoplanet.PhotometricOrigin
import org.junit.Assert.*
import org.junit.Test

class TessArchivePhotometryTest {
    @Test fun normalizesVerifiedCadencesWithoutInventingErrorsOrDuplicateTimes() {
        val points = normalizeTessArchivePhotometry(
            doubleArrayOf(1801.25, 1801.0, 1801.125, 1801.125, Double.NaN, 1801.5),
            doubleArrayOf(90.0, 110.0, 100.0, 102.0, 100.0, -1.0),
            doubleArrayOf(Double.NaN, 5.0, 1.0, 2.0, 2.0, 3.0)
        )
        assertEquals(2, points.size)
        assertEquals(2458801.0, points[0].bjdTime, 1e-10)
        assertEquals(360.0, points[1].minuteOffset, 1e-10)
        assertEquals(1.1, points[0].relativeFlux, 1e-12)
        assertEquals(0.9, points[1].relativeFlux, 1e-12)
        assertEquals(0.05, points[0].fluxError, 1e-12)
        assertTrue(points[1].fluxError.isNaN())
    }

    @Test fun archivalCurvesCannotBeExportedAsNewGroundObservations() {
        val points = normalizeTessArchivePhotometry(doubleArrayOf(1801.0), doubleArrayOf(100.0), null)
        val session = LiveObservationSession(isRealImportedData = true, dataPoints = points)
        assertFalse(session.isGroundSubmissionEligible)
        assertFalse(session.copy(photometricOrigin = PhotometricOrigin.TESS_ARCHIVE).isGroundSubmissionEligible)
        assertFalse(session.copy(archiveDataUri = "mast:TESS/product/reference-lc.fits").isGroundSubmissionEligible)
        assertFalse(session.copy(isRealImportedData = false).isGroundSubmissionEligible)
    }
}
