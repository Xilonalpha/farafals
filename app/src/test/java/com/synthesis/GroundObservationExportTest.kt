package com.synthesis

import com.synthesis.domain.model.exoplanet.*
import com.synthesis.engine.exoplanet.BayesianUncertaintyEngine
import com.synthesis.service.*
import org.junit.Assert.*
import org.junit.Test

class GroundObservationExportTest {
    private val data = listOf(PhotometricDataPoint(0.0,2458830.7652,1.0,0.001),
        PhotometricDataPoint(1.0,2458830.766,0.99,0.001))
    private val ground = LiveObservationSession(
        candidateName = "TEST b", hostStar = "TEST", observerName = "Test Observer",
        aavsoObserverCode = "ABCD", observatoryLocation = "Test Site", telescopeSpecs = "0.3 m",
        cameraModel = "Test CCD", isRealImportedData = true, dataPoints = data,
        timeScale = PhotometricTimeScale.BJD_TDB, photometricOrigin = PhotometricOrigin.OBSERVER_DECLARED_OWN_GROUND,
    )
    private val metadata = AavsoExoplanetMetadata("test", "CCD", "1x1", 60.0, "V", true, true)
    private val etd = AavsoEtdReportGenerator()
    private val agency = AgencyReportProtocolService(BayesianUncertaintyEngine())

    @Test fun noUriNeverEstablishesAnObservationAndAllGroundRoutesRefuseIt() {
        val prohibited = listOf(
            ground.copy(photometricOrigin = PhotometricOrigin.UNKNOWN),
            ground.copy(photometricOrigin = PhotometricOrigin.TESS_ARCHIVE), // migrated or incomplete TESS URI
            ground.copy(photometricOrigin = PhotometricOrigin.TESS_MARKED_IMPORT),
            ground.copy(archiveDataUri = "mast:TESS/product/fixture.fits"), // inconsistent declared origin
            ground.copy(timeScale = PhotometricTimeScale.BTJD_APPROX),
            ground.copy(timeOriginNote = "Arhivă MAST/TESS; TESS BTJD"),
            ground.copy(isRealImportedData = false),
            ground.copy(observatoryLocation = ""),
            ground.copy(telescopeSpecs = ""),
            ground.copy(observerName = ""),
            ground.copy(cameraModel = ""),
        )
        for (session in prohibited) {
            assertFalse(session.isGroundSubmissionEligible)
            assertThrows(IllegalArgumentException::class.java) { etd.generateEtdGroundReport(session) }
            assertThrows(IllegalArgumentException::class.java) { etd.generateAavsoGroundDiagnostic(session) }
            assertThrows(IllegalArgumentException::class.java) { etd.generateExoplanetReport(session,metadata) }
            assertThrows(IllegalArgumentException::class.java) { agency.generateGroundTfopDiagnostic(session) }
        }
        val vo = agency.generateVoTableXml(ground.copy(photometricOrigin=PhotometricOrigin.TESS_ARCHIVE))
        assertTrue(vo.contains("observation_origin") && vo.contains("TESS_ARCHIVE"))
        val contradiction = agency.generateVoTableXml(ground.copy(archiveDataUri = "mast:TESS/product/fixture.fits"))
        assertTrue(contradiction.contains("TESS_MARKED_IMPORT"))
        assertFalse(contradiction.contains("OBSERVER_DECLARED_OWN_GROUND"))
        assertFalse(contradiction.contains("Test Observer"))
    }

    @Test fun explicitOwnGroundOriginSupportsDiagnosticsAndDedicatedAavsoFormat() {
        assertTrue(ground.isGroundSubmissionEligible)
        assertTrue(etd.generateEtdGroundReport(ground).contains("NOT VALIDATED FOR SUBMISSION"))
        assertTrue(etd.generateAavsoGroundDiagnostic(ground).contains("DIAGNOSTIC_ONLY"))
        assertTrue(etd.generateExoplanetReport(ground,metadata).contains("#TYPE=EXOPLANET"))
        assertTrue(agency.generateGroundTfopDiagnostic(ground).contains("NOT VALIDATED FOR SUBMISSION"))
    }

    @Test fun simpleImportToggleCannotOverrideTessMarkers() {
        val own = "BJD_TDB,rel_flux\n2458830.7652,1.0"
        assertEquals(PhotometricOrigin.UNKNOWN, PhotometryOriginPolicy.fromTabularImport(own,ImportTimeUnit.BJD_TDB,false))
        assertEquals(PhotometricOrigin.OBSERVER_DECLARED_OWN_GROUND,PhotometryOriginPolicy.fromTabularImport(own,ImportTimeUnit.BJD_TDB,true))
        val tess = listOf("BJD_TDB,PDCSAP_FLUX", "# TELESCOP = 'TESS'", "BTJD,flux", "# mast:TESS/product/filename")
        tess.forEach {
            assertEquals(PhotometricOrigin.TESS_MARKED_IMPORT,PhotometryOriginPolicy.fromTabularImport("$it\n$own",ImportTimeUnit.BJD_TDB,true))
        }
        assertEquals(PhotometricOrigin.TESS_MARKED_IMPORT,PhotometryOriginPolicy.fromTabularImport(own,ImportTimeUnit.BTJD,true))
    }
}
