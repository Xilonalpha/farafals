package com.synthesis

import com.synthesis.domain.model.validation.ValidationStatus
import com.synthesis.domain.model.xilon.*
import com.synthesis.engine.astrometry.AstrometryEngine
import com.synthesis.engine.validation.TessHeasarcValidationEngine
import org.junit.Assert.*
import org.junit.Test

class TessHeasarcValidationEngineTest {

    private val astrometryEngine = AstrometryEngine()
    private val validationEngine = TessHeasarcValidationEngine(astrometryEngine)

    @Test
    fun testSector75PointingErrorDetectionForTic123891044() {
        // Coordinates of TIC 123891044 in Monoceros (Southern Ecliptic Hemisphere)
        val raDeg = 103.5412
        val decDeg = -8.8524

        // Claimed (erroneous) Northern Sector 75
        val audit = validationEngine.auditTessPointing(
            ticId = "123891044",
            raDeg = raDeg,
            decDeg = decDeg,
            claimedSectorStr = "Sector 75 (s0075)"
        )

        assertTrue("Star must be in Southern Ecliptic Hemisphere (beta < -20)", audit.eclipticCoords.betaDeg < -20.0)
        assertTrue("Sector 75 pointing mismatch must be flagged", audit.pointingMismatchFlag)
        assertFalse("Sector 75 was NOT observed by TESS for this southern target", audit.isClaimedSectorObserved)
        assertTrue("Real southern sectors must be populated", audit.actualObservedSectors.isNotEmpty())
        assertTrue("Suggested sector must be non-blank", audit.suggestedCorrectSector.startsWith("Sector "))
        assertTrue("Explanation must mention TESS FOV", audit.pointingExplanation.contains("TESS FOV"))
    }

    @Test
    fun testValidPointingForContinuousViewingZoneTarget() {
        // TOI-700 (TIC 150428135) is in the Southern CVZ; observed in Sectors 1, 3-11, 13, etc. (gap in 2 & 12)
        val raDeg = 97.0957
        val decDeg = -65.5786

        val audit11 = validationEngine.auditTessPointing(
            ticId = "150428135",
            raDeg = raDeg,
            decDeg = decDeg,
            claimedSectorStr = "Sector 11"
        )

        assertFalse("Pointing should have NO mismatch for TOI-700 in Sector 11", audit11.pointingMismatchFlag)
        assertTrue("Sector 11 must be confirmed as observed", audit11.isClaimedSectorObserved)
        assertTrue("Observed sectors must include Sector 11", audit11.actualObservedSectors.contains(11))
        assertFalse("TOI-700 fell in camera gap in Sector 12", audit11.actualObservedSectors.contains(12))
    }

    @Test
    fun testPreReportValidationCandidateDossier() {
        val sampleStar = MastStarProperties(
            ticId = "123891044",
            tMag = 12.10,
            teff = 3700.0,
            radiusSun = 0.48,
            massSun = 0.50,
            distancePc = 42.0,
            ra = 103.5412,
            dec = -8.8524,
            luminosity = 0.04
        )

        val sampleDetection = XilonDetectionResult(
            star = sampleStar,
            sector = "Sector 75 (s0075)",
            tceName = "TCE_1",
            photometricCadencesAnalyzed = 18500,
            orbitalPeriodDays = 7.15,
            transitDurationHours = 2.8,
            transitDepthPpm = 1100.0,
            signalToNoiseRatio = 10.1,
            oddEvenTransitDeltaSigma = 0.4,
            secondaryEclipseDepthPpm = 0.0,
            derivedPlanetRadiusEarth = 1.62,
            derivedSemiMajorAxisAu = 0.058,
            derivedPlanetMassEarth = 3.2,
            surfaceGravityEarthG = 1.22,
            planetDensityGcm3 = 4.1,
            derivedEquilibriumTempK = 278.0,
            isHabitableZone = true,
            compositionClass = PlanetaryCompositionClass.ROCKY_TERRESTRIAL,
            verdict = XilonDiscoveryVerdict.HABITABLE_ZONE_CANDIDATE,
            verdictTitle = "HABITABLE ZONE CANDIDATE",
            verdictSummary = "Candidate transit detected in resonance",
            astrometry = AstrometryEngine.AstrometricTargetDossier(
                raDeg = 103.5412,
                decDeg = -8.8524,
                formattedRaSexagesimal = "06h 54m 09.89s",
                formattedDecSexagesimal = "-08° 51' 08.6\"",
                galactic = AstrometryEngine.GalacticCoordinates(218.4, -6.2, "218.40°", "-06.20°"),
                bjdTdbCurrent = 2460100.5,
                btjdCurrent = 3100.5,
                nasaAdsUrl = "https://ads.harvard.edu",
                arxivUrl = "https://arxiv.org",
                simbadUrl = "https://simbad.u-strasbg.fr"
            ),
            archivalCrossMatch = ArchivalCrossMatch(
                status = ArchivalCatalogStatus.POTENTIAL_NEW_SIGNAL,
                canonicalName = "TIC 123891044 (Resonant Pair)",
                officialDisposition = "UNRECORDED",
                discoveryYear = null,
                discoveryFacility = "Planet Hunters TTV Hunt",
                literaturePeriodDays = null,
                literatureDurationHours = null,
                literatureDepthPpm = null,
                literatureRadiusEarth = null,
                isBenchmarkTarget = false
            ),
            lightCurveSample = emptyList(),
            analysisLog = emptyList()
        )

        val dossier = validationEngine.validateCandidate(sampleDetection)

        assertEquals("Geometry alone requires follow-up", ValidationStatus.NEEDS_FOLLOW_UP, dossier.overallStatus)
        assertFalse(dossier.readyForExoFopSubmission)
        assertTrue("Validation score should remain high for genuine transit", dossier.validationScore >= 0.7)
        assertTrue("Original claimed sector must be preserved verbatim until archive-verified", dossier.sanitizedSectorLabel.contains("75"))
        assertTrue("Geometric estimate must be provided separately", dossier.heasarcAudit.suggestedCorrectSector.startsWith("Sector "))
        assertTrue("Must contain sector discrepancy warning", dossier.warnings.isNotEmpty())
        assertFalse("Must confirm no eclipsing binary features", dossier.heasarcAudit.isKnownEclipsingBinary)
    }

    @Test
    fun testEclipsingBinaryFlagging() {
        val binaryStar = MastStarProperties(
            ticId = "99999999",
            tMag = 10.0,
            teff = 5800.0,
            radiusSun = 1.0,
            massSun = 1.0,
            distancePc = 150.0,
            ra = 120.0,
            dec = 30.0,
            luminosity = 1.0
        )

        val binaryDetection = XilonDetectionResult(
            star = binaryStar,
            sector = "Sector 20",
            tceName = "TCE_EB",
            photometricCadencesAnalyzed = 18500,
            orbitalPeriodDays = 1.85,
            transitDurationHours = 2.1,
            transitDepthPpm = 45000.0,
            signalToNoiseRatio = 35.0,
            oddEvenTransitDeltaSigma = 4.5,
            secondaryEclipseDepthPpm = 18000.0,
            secondaryEclipseTested = true,
            derivedPlanetRadiusEarth = 8.5,
            derivedSemiMajorAxisAu = 0.03,
            derivedPlanetMassEarth = 80.0,
            surfaceGravityEarthG = 2.5,
            planetDensityGcm3 = 1.2,
            derivedEquilibriumTempK = 1400.0,
            isHabitableZone = false,
            compositionClass = PlanetaryCompositionClass.JOVIAN_GAS_GIANT,
            verdict = XilonDiscoveryVerdict.ECLIPSING_BINARY_FALSE_POSITIVE,
            verdictTitle = "ECLIPSING BINARY",
            verdictSummary = "Deep alternating eclipses",
            astrometry = null,
            archivalCrossMatch = ArchivalCrossMatch(
                status = ArchivalCatalogStatus.POTENTIAL_NEW_SIGNAL,
                canonicalName = "TIC 99999999",
                officialDisposition = "UNRECORDED",
                discoveryYear = null,
                discoveryFacility = "TESS",
                literaturePeriodDays = null,
                literatureDurationHours = null,
                literatureDepthPpm = null,
                literatureRadiusEarth = null,
                isBenchmarkTarget = false
            ),
            lightCurveSample = emptyList(),
            analysisLog = emptyList()
        )

        val dossier = validationEngine.validateCandidate(binaryDetection)

        assertEquals("Status must flag binary", ValidationStatus.SUSPECTED_ECLIPSING_BINARY, dossier.overallStatus)
        assertFalse("A screening flag alone does not establish a known binary", dossier.heasarcAudit.isKnownEclipsingBinary)
        assertTrue("Validation score must be penalized heavily", dossier.validationScore < 0.5)
    }

    @Test
    fun testTic167418703AndCycle8To9SouthernSectorAlignment() {
        val resolved = astrometryEngine.resolveCanonicalIcrsCoordinatesOrNull("167418703")
        assertNotNull("TIC 167418703 must resolve canonical coordinates", resolved)
        assertEquals(99.761469, resolved!!.first, 0.0001)
        assertEquals(-67.971250, resolved.second, 0.0001)

        val defaultReport = Tic167418703ReportData.DEFAULT
        assertEquals("167418703", defaultReport.ticId)

        // Verify Sectors 1..112 including 2025-2026 TESS Cycle 8/9 Southern Sectors 97..112
        for (sectorNum in listOf(1, 6, 14, 19, 39, 58, 75, 97, 105, 112)) {
            val (ra, dec) = validationEngine.computeCoordinatesForSector(sectorNum, "TEST_TIC_$sectorNum")
            val ecliptic = astrometryEngine.equatorialToEcliptic(ra, dec)
            if (sectorNum in 97..112) {
                assertTrue("TESS Cycle 8/9 Sector $sectorNum must point to Southern Ecliptic Hemisphere (beta=${ecliptic.betaDeg})", ecliptic.betaDeg < 0.0)
            }
            val audit = validationEngine.auditTessPointing(
                ticId = "TEST_TIC_$sectorNum",
                raDeg = ra,
                decDeg = dec,
                claimedSectorStr = "Sector $sectorNum"
            )
            assertFalse("Generated coordinates for Sector $sectorNum must not trigger pointing mismatch", audit.pointingMismatchFlag)
            assertTrue("Sector $sectorNum must be in actualObservedSectors", audit.actualObservedSectors.contains(sectorNum))
        }
    }

    @Test
    fun testPlanetMassContinuityAndUnverifiedTargetsHaveZeroFabricatedTransit() {
        val earthMass = com.synthesis.engine.xilon.XilonTransitDetector.estimateContinuousMassFromRadius(1.0)
        assertEquals(1.0, earthMass, 0.01)

        val jupiterEstimate = com.synthesis.engine.physics.AstrophysicsConstants.estimateMassEarthWithUncertainty(11.209)
        assertTrue("Jupiter-sized planet must be flagged as degenerate Jovian regime", jupiterEstimate.isDegenerateJovian)
        assertTrue(jupiterEstimate.estimatedMassEarth.isNaN())
        assertTrue(jupiterEstimate.lower1SigmaMassEarth.isNaN() && jupiterEstimate.upper1SigmaMassEarth.isNaN())

        val mBelow111 = com.synthesis.engine.xilon.XilonTransitDetector.estimateContinuousMassFromRadius(11.099)
        val mAt111 = com.synthesis.engine.xilon.XilonTransitDetector.estimateContinuousMassFromRadius(11.100)
        assertTrue(mBelow111.isFinite() && mBelow111 > 0.0)
        assertTrue(mAt111.isNaN())

        val mBelow123 = com.synthesis.engine.xilon.XilonTransitDetector.estimateContinuousMassFromRadius(1.229)
        val mAbove123 = com.synthesis.engine.xilon.XilonTransitDetector.estimateContinuousMassFromRadius(1.231)
        assertTrue("Mass must increase smoothly across R = 1.23 R_Earth", mAbove123 > mBelow123 && kotlin.math.abs(mAbove123 - mBelow123) < 0.05)

        val mBelow4 = com.synthesis.engine.xilon.XilonTransitDetector.estimateContinuousMassFromRadius(3.99)
        val mAbove4 = com.synthesis.engine.xilon.XilonTransitDetector.estimateContinuousMassFromRadius(4.01)
        assertTrue("Mass must NEVER drop across R = 4.0 R_Earth", mAbove4 > mBelow4)

        val mBelow8 = com.synthesis.engine.xilon.XilonTransitDetector.estimateContinuousMassFromRadius(7.99)
        val mAbove8 = com.synthesis.engine.xilon.XilonTransitDetector.estimateContinuousMassFromRadius(8.01)
        assertTrue("Mass must increase smoothly across R = 8.0 R_Earth", mAbove8 > mBelow8 && kotlin.math.abs(mAbove8 - mBelow8) < 1.0)

        // Faint unverified stars without SPOC TCEs must NOT contain fabricated transit parameters
        val r167 = Tic167418703ReportData.DEFAULT
        assertEquals(0.0, r167.transitObservationalParameters.depthPpm, 1e-9)
        assertEquals(0.0, r167.derivedPlanetaryCharacteristics.planetRadiusEarth, 1e-9)
        assertEquals(0.0, r167.derivedPlanetaryCharacteristics.estimatedMassEarth, 1e-9)

        val r141 = Tic141913165ReportData.DEFAULT
        assertNull("Unmeasured depthPpm must be null, not zero (SYN-320)", r141.transitObservationalParameters.depthPpm)
        assertNull("Unmeasured planetRadiusEarth must be null, not zero (SYN-320)", r141.derivedPlanetaryCharacteristics.planetRadiusEarth)
        assertNull("Unmeasured estimatedMassEarth must be null, not zero (SYN-320)", r141.derivedPlanetaryCharacteristics.estimatedMassEarth)
    }

    @Test
    fun testGeometricPointingAloneDoesNotAuthorizeExoFopSubmissionWithoutArchiveHeader() {
        // SYN-003 / SYN-292: Geometric sector overlap is NOT equivalent to verified MAST/FITS header proof
        val star = MastStarProperties(
            ticId = "150428135",
            tMag = 10.9,
            teff = 3480.0,
            radiusSun = 0.42,
            massSun = 0.415,
            distancePc = 31.1,
            ra = 97.0957,
            dec = -65.5786,
            luminosity = 0.023
        )
        val detection = XilonDetectionResult(
            star = star,
            sector = "Sector 11",
            tceName = "TCE_1",
            photometricCadencesAnalyzed = 18500,
            orbitalPeriodDays = 16.05,
            transitDurationHours = 3.2,
            transitDepthPpm = 620.0,
            signalToNoiseRatio = 14.0,
            oddEvenTransitDeltaSigma = 0.3,
            secondaryEclipseDepthPpm = 0.0,
            derivedPlanetRadiusEarth = 1.19,
            derivedSemiMajorAxisAu = 0.09,
            derivedPlanetMassEarth = 1.7,
            surfaceGravityEarthG = 1.2,
            planetDensityGcm3 = 5.4,
            derivedEquilibriumTempK = 269.0,
            isHabitableZone = true,
            compositionClass = PlanetaryCompositionClass.ROCKY_TERRESTRIAL,
            verdict = XilonDiscoveryVerdict.HABITABLE_ZONE_CANDIDATE,
            verdictTitle = "HABITABLE ZONE CANDIDATE",
            verdictSummary = "Candidate transit",
            astrometry = null,
            archivalCrossMatch = ArchivalCrossMatch(
                status = ArchivalCatalogStatus.POTENTIAL_NEW_SIGNAL,
                canonicalName = "TOI-700 d",
                officialDisposition = "PC",
                discoveryYear = 2020,
                discoveryFacility = "TESS",
                literaturePeriodDays = 37.42,
                literatureDurationHours = 3.2,
                literatureDepthPpm = 620.0,
                literatureRadiusEarth = 1.19,
                isBenchmarkTarget = true
            ),
            lightCurveSample = emptyList(),
            analysisLog = emptyList()
        )

        val dossierUnverifiedHeader = validationEngine.validateCandidate(detection, archiveHeaderVerified = false)
        assertFalse(
            "Geometric pointing alone must NOT mark dossier readyForExoFopSubmission without archive header proof",
            dossierUnverifiedHeader.readyForExoFopSubmission
        )
        assertNotEquals(
            "Must not reach VALIDATED_HIGH_CONFIDENCE without verified archive header",
            ValidationStatus.VALIDATED_HIGH_CONFIDENCE,
            dossierUnverifiedHeader.overallStatus
        )

        val dossierVerifiedHeader = validationEngine.validateCandidate(
            detection.copy(secondaryEclipseTested = true),
            archiveHeaderVerified = true,
            archiveProductId = "tess2019112060037-s0011-0000000150428135-0143-s_lc.fits"
        )
        assertTrue(
            "Verified archive header + consistent pointing + clean vetting may mark dossier ready",
            dossierVerifiedHeader.readyForExoFopSubmission
        )
        val verifiedCandidate = detection.copy(secondaryEclipseTested = true)
        val correct = "tess2019112060037-s0011-0000000150428135-0143-s_lc.fits"
        for (invalid in listOf(null, "unrelated.fits", correct.replace("s0011", "s0013"),
            correct.replace("150428135", "150428136"))) {
            assertFalse(validationEngine.validateCandidate(verifiedCandidate, true, invalid).readyForExoFopSubmission)
        }
        assertFalse(validationEngine.validateCandidate(
            verifiedCandidate.copy(sector = "Sector 11 / 13 (s0011, s0013)"), true, correct
        ).readyForExoFopSubmission)
    }
    @Test
    fun pointingClaimRequiresEveryExplicitSectorAndDoesNotTreatProvenanceTextAsSector() {
        fun audit(label: String) = validationEngine.auditTessPointing(
            "150428135", 97.0957, -65.5786, label
        )
        assertTrue(audit("Sector 11 / 12 (s0011, s0012)").pointingMismatchFlag)
        assertFalse(audit("Sector 11 / 12 (s0011, s0012)").isClaimedSectorObserved)
        assertFalse(audit("s0011-s0013").pointingMismatchFlag)
        assertFalse(audit("s0011-s0013").isClaimedSectorObserved)
        assertTrue(audit("s0100-s0102").pointingMismatchFlag)
        assertTrue(audit("Sector 11 / 13 (s0011, s0013)").isClaimedSectorObserved)
        assertFalse(audit("Sector 11 (s0012)").isClaimedSectorObserved)
        assertFalse(audit("TCE_11").isClaimedSectorObserved)
        assertFalse(audit("Sector 11 (s0011) (est. geometric)").isClaimedSectorObserved)
        assertFalse(audit("s0001-s2147483647").isClaimedSectorObserved)
        assertTrue(validationEngine.calculateObservedSectors("150428135", Double.NaN, 0.0).isEmpty())
    }

}
