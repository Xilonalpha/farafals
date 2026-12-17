package com.synthesis

import com.synthesis.data.repository.exoplanet.PublicSpectralDatasetRegistry
import com.synthesis.domain.model.xilon.Tic141913165ReportData
import com.synthesis.engine.astrometry.AstrometryEngine
import com.synthesis.engine.exoplanet.ExoplanetCandidateFinder
import com.synthesis.engine.flight.ProtocolSchemaValidator
import org.junit.Assert.*
import org.junit.Test

/**
 * Pure JVM regression suite covering the catalog, literature, spectral provenance, and
 * structural protocol schema items from the 17 partial SYN remediations:
 * - SYN-032: AstrometryEngine local TIC snapshot metadata & external verification flags
 * - SYN-047: ExoplanetCandidateFinder PHL & CHEOPS/Gaia snapshots (dynamic 255K ESI, RV vs transit provenance, literature fixes)
 * - SYN-321: Tic141913165ReportData static provenance + live archive reconciliation
 * - SYN-331, SYN-332: PublicSpectralDatasetRegistry JWST transmission spectroscopy provenance & 1-sigma metadata
 * - SYN-399: ProtocolSchemaValidator structural validation (positive + negative rejection cases)
 */
class PartialAuditResolutionTest {

    // =========================================================================
    // SYN-032: AstrometryEngine local TIC coordinate snapshot metadata
    // =========================================================================

    @Test
    fun syn032_localTicSnapshotHasCompleteMetadataAndHonestVerificationFlags() {
        val snapshot = AstrometryEngine.LOCAL_TIC_COORDINATE_SNAPSHOT
        assertEquals(17, snapshot.size)

        snapshot.values.forEach { entry ->
            assertFalse("Local snapshot entry ${entry.ticId} must never claim isLiveQuery=true", entry.isLiveQuery)
            assertTrue(entry.epoch.isNotBlank())
            assertTrue("Missing source on TIC ${entry.ticId}", entry.source.isNotBlank())
            assertTrue("Invalid RA on TIC ${entry.ticId}", entry.raDeg in 0.0..360.0)
            assertTrue("Invalid Dec on TIC ${entry.ticId}", entry.decDeg in -90.0..90.0)
        }

        assertTrue(snapshot.values.all { it.isExternallyVerified })
        val exofop = snapshot.values.filter { it.source.startsWith("ExoFOP") }
        assertEquals(setOf("141913165", "167418703"), exofop.map { it.ticId }.toSet())
        for (entry in exofop) {
            val g = AstrometryEngine().equatorialToGalactic(entry.raDeg, entry.decDeg)
            val first = entry.ticId == "141913165"
            assertEquals(if (first) 283.7328 else 278.2719, g.lDeg, 0.0002)
            assertEquals(if (first) -28.21337 else -26.15082, g.bDeg, 0.0002)
        }

        val engine = AstrometryEngine()
        val toi700 = engine.getLocalTicSnapshotEntry("TIC 150428135")
        assertNotNull(toi700)
        assertEquals(97.0957, toi700!!.raDeg, 1e-4)
        assertEquals(-65.5786, toi700.decDeg, 1e-4)
        assertTrue(toi700.isExternallyVerified)
    }

    // =========================================================================
    // SYN-047: PHL & CHEOPS/Gaia snapshots literature consistency & dynamic ESI
    // =========================================================================

    @Test
    fun syn047_phlAndCheopsSnapshotsComputeDynamic255kEsiAndPreserveProvenance() {
        val finder = ExoplanetCandidateFinder()
        val phl = finder.getPhlHabitableCatalog()
        val cheops = finder.getCheopsAndGaiaCatalog()

        assertTrue(phl.size >= 8)
        assertEquals(5, cheops.size)

        (phl + cheops).forEach { c ->
            assertTrue("${c.toiId} must be marked isLocalSnapshot=true", c.isLocalSnapshot)
            val expectedEsi = finder.calculateEarthSimilarityIndex(c.planetRadiusEarth, c.equilibriumTempK)
            assertNotNull("${c.toiId} must have computable ESI", expectedEsi)
            assertEquals(
                "${c.toiId} ESI must match dynamic 255K formula",
                expectedEsi!!,
                c.earthSimilarityIndex!!,
                1e-4f
            )
            val expectedHz = finder.isHabitableZone(c.equilibriumTempK, c.insolationEarthFlux, c.stellarEffTempK)
            assertEquals("${c.toiId} HZ flag must match Kopparapu Teff-dependent HZ", expectedHz, c.isInHabitableZone)
        }

        // RV non-transiting worlds must carry ESTIMATED_MR_RELATION provenance
        val teegarden = phl.first { it.toiId == "Teegarden's Star b" }
        assertEquals("ESTIMATED_MR_RELATION", teegarden.radiusProvenance)
        val proxima = phl.first { it.toiId == "Proxima Centauri b" }
        assertEquals("ESTIMATED_MR_RELATION", proxima.radiusProvenance)

        // Transiting worlds must carry LITERATURE_TRANSIT_MEASURED
        val toi700d = phl.first { it.toiId == "TOI-700 d" }
        assertEquals("LITERATURE_TRANSIT_MEASURED", toi700d.radiusProvenance)

        // Literature-corrected Nu2 Lupi d (Delrez et al. 2021 / Ehrenreich et al. 2023) & Gaia-1 b (Panahi et al. 2022)
        val nu2LupiD = cheops.first { it.toiId == "Nu2 Lupi d" }
        assertEquals(107.1361, nu2LupiD.orbitalPeriodDays!!, 1e-4)
        assertEquals(394.0, nu2LupiD.equilibriumTempK!!, 1e-2)
        assertEquals(5.70, nu2LupiD.insolationEarthFlux!!, 1e-2)

        val gaia1b = cheops.first { it.toiId == "Gaia-1 b" }
        assertEquals(3.052524, gaia1b.orbitalPeriodDays!!, 1e-6)
        assertEquals(1201.0, gaia1b.equilibriumTempK!!, 1e-2)
    }

    // =========================================================================
    // SYN-321: TIC 141913165 static snapshot + live archive reconciliation
    // =========================================================================

    @Test
    fun syn321_tic141913165DefaultMarksStaticSnapshotAndReconcilesLiveQueries() {
        val base = Tic141913165ReportData.DEFAULT
        assertTrue(base.vettingAndArchivalCrossMatch.isStaticSnapshot)
        assertTrue(base.vettingAndArchivalCrossMatch.requiresLiveVerification)

        // Live query confirms no TOI and no confirmed planet
        val noToi = base.withLiveArchiveVerification(
            nasaToiExists = false,
            nasaPsExists = false,
            verifiedAtIso = "2026-12-16T10:00:00Z"
        )
        assertFalse(noToi.vettingAndArchivalCrossMatch.isStaticSnapshot)
        assertFalse(noToi.vettingAndArchivalCrossMatch.requiresLiveVerification)
        assertEquals("LIVE_VERIFIED_NO_TOI", noToi.targetIdentifiers.status)

        // Live query finds a new TOI candidate -> updates status & disposition
        val withToi = base.withLiveArchiveVerification(
            nasaToiExists = true,
            nasaPsExists = false,
            verifiedAtIso = "2026-12-16T10:05:00Z"
        )
        assertEquals("LIVE_NASA_TOI_PRESENT", withToi.targetIdentifiers.status)
        assertTrue(withToi.vettingAndArchivalCrossMatch.nasaToiMatch)
        assertFalse(withToi.vettingAndArchivalCrossMatch.nasaPscompparsMatch)

        // Offline failure (both null) -> keeps static snapshot & requiresLiveVerification=true
        val offline = base.withLiveArchiveVerification(
            nasaToiExists = null,
            nasaPsExists = null,
            verifiedAtIso = "2026-12-16T10:10:00Z"
        )
        assertTrue(offline.vettingAndArchivalCrossMatch.isStaticSnapshot)
        assertTrue(offline.vettingAndArchivalCrossMatch.requiresLiveVerification)
    }

    // =========================================================================
    // SYN-331, SYN-332: PublicSpectralDatasetRegistry JWST benchmark provenance
    // =========================================================================

    @Test
    fun syn331_syn332_jwstBenchmarksDeclareObservableDoiAndOneSigmaUncertaintyNotes() {
        val registry = PublicSpectralDatasetRegistry()
        val all = registry.getAllBenchmarks()
        assertEquals(4, all.size)

        all.forEach { b ->
            assertTrue("Missing DOI for ${b.targetName}", b.publicationDoi?.contains("10.") == true)
            assertFalse("Local numerical reference must not be marked primary-verified", b.primaryTableVerified)
            assertTrue(b.digitizationMethodNote.contains("nu au proveniență primară verificată"))
            assertTrue(b.uncertaintyMethodNote.contains("nu au proveniență primară verificată"))
            assertTrue("Expected spectral points for ${b.targetName}", b.spectrumPoints.size >= 6)
            b.spectrumPoints.forEach { pt ->
                assertTrue(pt.wavelengthMicrons.isFinite() && pt.wavelengthMicrons > 0.0)
                assertTrue(pt.fluxOrDepthPpm.isFinite() && pt.fluxOrDepthPpm > 0.0)
                assertTrue(pt.uncertaintyPpm.isFinite() && pt.uncertaintyPpm > 0.0)
            }
        }
    }

    // =========================================================================
    // SYN-399: ProtocolSchemaValidator positive & negative regression tests
    // =========================================================================

    @Test
    fun syn399_localProtocolSchemaSuiteValidatesAllFiveExporters() {
        val compliance = ProtocolSchemaValidator.validateLocalProtocolSuite()

        assertTrue("NASA TFOPWG SG1 failed: ${compliance.schemaValidationDetails["NASA_TFOP_SG1"]}", compliance.nasaTfopSg1Compliant)
        assertTrue("IVOA VOTable failed: ${compliance.schemaValidationDetails["IVOA_VOTABLE"]}", compliance.ivoaVoTableCompliant)
        assertTrue("IVOA VOEvent failed: ${compliance.schemaValidationDetails["IVOA_VOEVENT"]}", compliance.ivoaVoEventCompliant)
        assertFalse("Diagnostic reports must not be marked submission-compliant", compliance.aavsoEtdCompliant)
        assertTrue("NASA ExoFOP CTOI failed: ${compliance.schemaValidationDetails["NASA_EXOFOP_CTOI"]}", compliance.nasaExoFopCtoiCompliant)

        assertTrue(compliance.schemasImplementedLocally)
        assertTrue(compliance.schemasValidatedLocally)
        assertFalse("Must honestly keep schemasExternallyValidated=false offline", compliance.schemasExternallyValidated)
        assertEquals(6, compliance.schemaValidationDetails.size)
    }

    @Test
    fun syn399_schemaValidatorsRejectMalformedPayloads() {
        // 1. AAVSO: reject missing #END, diagnostic-only flag, and wrong column count
        assertFalse(ProtocolSchemaValidator.validateAavsoExtendedReport("#TYPE=Extended\n#DIAGNOSTIC_ONLY=TRUE\n#END").valid)
        assertFalse(ProtocolSchemaValidator.validateAavsoExtendedReport("#TYPE=Extended\n#OBSCODE=ABC\n#DELIM=,\n#DATE=JD\n#OBSTYPE=CCD\nSTAR,2460000.5,11.0,0.01").valid)
        assertFalse(ProtocolSchemaValidator.validateAavsoExtendedReport("#TYPE=Extended\n#OBSCODE=ABC\n#DELIM=,\n#DATE=JD\n#OBSTYPE=CCD\nBAD_COLS,1,2\n#END").valid)

        // 2. ETD: reject missing footer
        assertFalse(ProtocolSchemaValidator.validateEtdReport("EXOPLANET TRANSIT DATABASE (ETD)\nTARGET_NAME : X").valid)

        // 3. IVOA VOTable: reject broken XML and missing FIELD definitions
        assertFalse(ProtocolSchemaValidator.validateIvoaVoTableXml("<VOTABLE><UNCLOSED>").valid)
        assertFalse(ProtocolSchemaValidator.validateIvoaVoTableXml("<VOTABLE><RESOURCE><TABLE><FIELD name='t' datatype='double'/></TABLE></RESOURCE></VOTABLE>").valid)

        // 4. IVOA VOEvent: reject invalid ivorn, wrong version, and invalid role
        val badVoEvent = """
            <voe:VOEvent xmlns:voe="http://www.ivoa.net/xml/VOEvent/v2.0" version="1.1" role="bogus" ivorn="http://not-ivo">
              <Who/><What/><WhereWhen/><Why/>
            </voe:VOEvent>
        """.trimIndent()
        assertFalse(ProtocolSchemaValidator.validateIvoaVoEventXml(badVoEvent).valid)

        // 5. NASA ExoFOP CTOI JSON: reject NaN literal and ticId <= 0
        val nanJson = """{"mission":"TESS","discoveries":[{"ticId":150428135,"orbitalPeriodDays": NaN,"depthPpm":600.0}]}"""
        assertFalse(ProtocolSchemaValidator.validateNasaExoFopCtoiJson(nanJson).valid)
        val zeroTicJson = """{"mission":"TESS","discoveries":[{"ticId":0,"orbitalPeriodDays":10.0,"depthPpm":600.0}]}"""
        assertFalse(ProtocolSchemaValidator.validateNasaExoFopCtoiJson(zeroTicJson).valid)

        // 6. NASA TFOPWG SG1: reject incomplete report
        assertFalse(ProtocolSchemaValidator.validateNasaTfopSg1Report("# NASA EXOPLANET ARCHIVE").valid)
    }
}
