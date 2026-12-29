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

    /** Header OBJECT can name an intended exoplanet even if that source is outside the actual frame.
     * This is a deliberately constructed regression fixture, not an observed light curve. */
    @Test fun mispointedVisionObjectRemainsIntendedMetadataAndCannotIdentifyMeasuredHost() {
        val cards = listOf("SIMPLE  = T", "BITPIX  = 16", "NAXIS   = 2", "NAXIS1  = 2", "NAXIS2  = 2",
            "OBJECT  = 'WASP-104'", "END")
        val header = cards.joinToString("") { it.padEnd(80) }.padEnd(2880).toByteArray(Charsets.US_ASCII)
        // Four artificial pixels, no WCS or measured association to the intended catalog target.
        val rawFits = header + java.nio.ByteBuffer.allocate(8).putShort(10).putShort(20).putShort(30).putShort(40).array()
        val parsed = FitsImageParser().parseFitsImage(rawFits)
        assertEquals("WASP-104",parsed.metadata.targetObject)
        val identity = PhotometricSourceIdentity.fromVision(null, parsed.metadata.targetObject)
        assertEquals(PhotometricSourceIdentityStatus.VISION_SOURCE_UNVERIFIED, identity.effectiveStatus)
        assertEquals("WASP-104", identity.intendedFitsObject)
        // Defensive check even if a future caller copies the header into target/host and
        // declares ownership: the explicit identity marker must still gate ground export.
        val session = ground.copy(candidateName = "WASP-104", hostStar = "WASP-104", sourceIdentity = identity)
        assertEquals(data,session.dataPoints)
        // Local backup serializes this data class unchanged; preserve provenance in the JSON roundtrip.
        val gson = com.google.gson.Gson()
        val restored = gson.fromJson(gson.toJson(session), LiveObservationSession::class.java)
        assertEquals(identity,restored.sourceIdentity)
        assertEquals("",restored.reportedHostStar)
        val oldJson = """{"candidateName":"prior import","hostStar":"prior host"}"""
        val previous = gson.fromJson(oldJson,LiveObservationSession::class.java)
        assertEquals(PhotometricSourceIdentityStatus.NOT_ASSESSED,previous.sourceIdentity.effectiveStatus)
        assertEquals("prior host",previous.reportedHostStar)
        assertEquals("",session.reportedCandidateName)
        assertEquals("",session.reportedHostStar)
        assertFalse(session.isGroundSubmissionEligible)
        assertThrows(IllegalArgumentException::class.java) { etd.generateEtdGroundReport(session) }
        assertThrows(IllegalArgumentException::class.java) { etd.generateAavsoGroundDiagnostic(session) }
        assertThrows(IllegalArgumentException::class.java) { etd.generateExoplanetReport(session,metadata) }
        assertThrows(IllegalArgumentException::class.java) { agency.generateGroundTfopDiagnostic(session) }

        val xml = agency.generateVoTableXml(session)
        val doc = javax.xml.parsers.DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(java.io.ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
        val nodes = doc.getElementsByTagName("PARAM")
        val params = (0 until nodes.length).associate { i ->
            val p = nodes.item(i) as org.w3c.dom.Element
            p.getAttribute("name") to p.getAttribute("value")
        }
        assertEquals("",params["target"])
        assertEquals("",params["host_star"])
        assertEquals("VISION_SOURCE_UNVERIFIED",params["source_identity_status"])
        assertEquals("WASP-104",params["fits_object_intended_target"])
        assertEquals(data.size,doc.getElementsByTagName("TR").length)
        assertEquals("UNVERIFIED_VISION_SOURCE",(doc.getElementsByTagName("RESOURCE").item(0) as org.w3c.dom.Element).getAttribute("name"))

        val etdText = etd.generateEtdReport(session)
        assertTrue(etdText.contains("TARGET_NAME            : N/A"))
        assertTrue(etdText.contains("HOST_STAR_TIC          : N/A"))
        assertTrue(etdText.contains("FITS_OBJECT_INTENDED   : WASP-104 (metadata only, not measured source)"))
        val tfopText = agency.generateNasaTfopReport(session)
        assertTrue(tfopText.contains("# TARGET_IDENTIFIER    : N/A"))
        assertTrue(tfopText.contains("# HOST_STAR_TIC_ID     : N/A"))
        assertTrue(tfopText.contains("# FITS_OBJECT_INTENDED  : WASP-104 (metadata only, not measured source)"))
        val aavsoText = etd.generateAavsoDiagnosticReport(session)
        assertTrue(aavsoText.contains("#FITS_OBJECT_INTENDED_TARGET=WASP-104"))
        assertTrue(aavsoText.lines().filter { it.isNotBlank() && !it.startsWith("#") }.all {
            it.startsWith("UNVERIFIED_VISION_SOURCE,")
        })
    }

    @Test fun visionWithoutHeaderStillUnverifiedAndNormalImportDoesNotInheritVisionIdentity() {
        val absent = PhotometricSourceIdentity.fromVision(null, "  ")
        assertTrue(absent.isUnverifiedVision)
        assertNull(absent.intendedFitsObject)
        val vision = ground.copy(sourceIdentity = absent, photometricOrigin = PhotometricOrigin.UNKNOWN)
        assertFalse(vision.isGroundSubmissionEligible)
        val newImport = vision.copy(sourceIdentity = PhotometricSourceIdentity(), photometricOrigin = PhotometricOrigin.OBSERVER_DECLARED_OWN_GROUND)
        assertEquals(PhotometricSourceIdentityStatus.NOT_ASSESSED,newImport.sourceIdentity.effectiveStatus)
        assertEquals("TEST b",newImport.reportedCandidateName)
        assertEquals("TEST",newImport.reportedHostStar)
        assertTrue(newImport.isGroundSubmissionEligible)
        val xml = agency.generateVoTableXml(newImport)
        assertTrue(xml.contains("value=\"TEST b\""))
        assertFalse(xml.contains("fits_object_intended_target"))
    }

}
