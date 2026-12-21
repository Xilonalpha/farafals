package com.synthesis

import com.synthesis.data.local.dao.CachedExoplanetDao
import com.synthesis.data.local.dao.PureTicDao
import com.synthesis.data.remote.api.ExoplanetArchiveApi
import com.synthesis.data.remote.api.SimbadTapApi
import com.synthesis.data.remote.api.VizieRTapApi
import com.synthesis.data.repository.exoplanet.AdvancedDiscoveryRepository
import com.synthesis.data.repository.exoplanet.ExoplanetCatalogRepository
import com.synthesis.data.repository.exoplanet.PublicSpectralDatasetRegistry
import com.synthesis.data.repository.exoplanet.UnvettedHuntRepository
import com.synthesis.data.repository.xilon.PureTicCatalogRepository
import com.synthesis.domain.model.exoplanet.PhotometricDataPoint
import com.synthesis.domain.model.exoplanet.RetrievedPlanetarySpectrum
import com.synthesis.domain.model.exoplanet.SpectralDataPoint
import com.synthesis.domain.model.xilon.*
import com.synthesis.engine.astrometry.AstrometryEngine
import com.synthesis.engine.cosmology.BigBangCosmologyEngine
import com.synthesis.engine.exoplanet.*
import com.synthesis.engine.flight.MissionFlightBenchmarkEngine
import com.synthesis.engine.validation.TessHeasarcValidationEngine
import com.synthesis.service.PlanetarySpectralAnomalyService
import com.synthesis.service.StellarTemplateLibraryService
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test
import java.lang.reflect.Proxy
import kotlin.math.abs

class ScientificIntegrityAuditTest {

    @Test
    fun testTessCycle7EclipticSectors91And92ExcludedFromSouthernCvz() {
        val astrometry = AstrometryEngine()
        val validation = TessHeasarcValidationEngine(astrometry)

        val southCvzSectors = validation.calculateObservedSectors("150428999", lambdaDeg = 90.0, betaDeg = -85.0)
        assertFalse("Sector 91 was an ecliptic pointing, not Southern CVZ", southCvzSectors.contains(91))
        assertFalse("Sector 92 was an ecliptic pointing, not Southern CVZ", southCvzSectors.contains(92))
        assertTrue("Sector 90 was Southern CVZ", southCvzSectors.contains(90))
        assertTrue("Sector 93 was Southern CVZ", southCvzSectors.contains(93))

        for (eclipticSec in listOf(91, 92)) {
            val (ra, dec) = validation.computeCoordinatesForSector(eclipticSec, "TEST_ECL_$eclipticSec")
            val ecliptic = astrometry.equatorialToEcliptic(ra, dec)
            assertTrue("Sector $eclipticSec must point near ecliptic plane (|beta|<6, got ${ecliptic.betaDeg})", abs(ecliptic.betaDeg) < 6.0)
        }
    }

    @Test
    fun testBayesianFapNoCatastrophicCancellationAndSingleTransitPeriodScaling() {
        val bayes = BayesianUncertaintyEngine()

        val lowCadence = bayes.estimatePosteriorUncertainty(
            integratedWhiteNoiseQ = 7.5,
            dataPointsCount = 5000,
            inTransitPointsCount = 10,
            transitDepthPpm = 2000.0,
            transitDurationHours = 3.0,
            numTransitsObserved = 1,
            independentTrialsCount = 5000,
            standardNormalNullStatistic = 7.5,
            ingressFractionMeasured = 0.15
        )
        val highCadence = bayes.estimatePosteriorUncertainty(
            integratedWhiteNoiseQ = 7.5,
            dataPointsCount = 5000,
            inTransitPointsCount = 400,
            transitDepthPpm = 2000.0,
            transitDurationHours = 3.0,
            numTransitsObserved = 1,
            independentTrialsCount = 5000,
            standardNormalNullStatistic = 7.5,
            ingressFractionMeasured = 0.15
        )

        assertTrue(
            "FAP at SNR=7.5 over 5000 trials must be finite and > 1e-12 (got ${lowCadence.falseAlarmProbabilityFap})",
            lowCadence.falseAlarmProbabilityFap > 1e-12 && lowCadence.falseAlarmProbabilityFap < 1e-8
        )
        assertTrue(lowCadence.periodErrorDays.isNaN() && highCadence.periodErrorDays.isNaN())
        assertTrue(lowCadence.timingErrorDays.isFinite())
        assertEquals(lowCadence.timingErrorDays, highCadence.timingErrorDays, 1e-9)
    }

    @Test
    fun testHabitableZoneInsolationPrecedenceAndSchulzeMakuchEsi() {
        val finder = ExoplanetCandidateFinder()

        // High-albedo planet receiving 5x Earth insolation is NOT in the Habitable Zone even if Teq=310 K
        assertFalse(
            "Insolation 5.0 S_Earth must override Teq=310 K in isHabitableZone",
            finder.isHabitableZone(tempK = 310.0, insolationEarthFlux = 5.0, starTeffK = 5772.0)
        )
        assertTrue(
            "Insolation 1.0 S_Earth is in the Habitable Zone",
            finder.isHabitableZone(tempK = 255.0, insolationEarthFlux = 1.0, starTeffK = 5772.0)
        )

        // SYN-052: Radiative equilibrium temperature ESI uses Earth T_eq = 255 K (not greenhouse surface 288 K)
        assertEquals(1.0f, finder.calculateEarthSimilarityIndex(1.0, 255.0)!!, 0.001f)
        val warmEqEsi = finder.calculateEarthSimilarityIndex(1.0, 288.0)!!
        assertTrue("288 K equilibrium temperature is warmer than Earth T_eq=255 K so ESI < 1.0 (got $warmEqEsi)", warmEqEsi < 1.0f && warmEqEsi > 0.7f)
        val hotJupiterEsi = finder.calculateEarthSimilarityIndex(10.76, 1480.0)!!
        assertTrue("Hot Jupiter ESI must be < 0.05 (got $hotJupiterEsi)", hotJupiterEsi < 0.05f)
    }

    @Test
    fun testStellarTemplateLibraryDoesNotHallucinateOnFlatCurve() {
        val service = StellarTemplateLibraryService()
        val flatPoints = (0 until 40).map { i ->
            PhotometricDataPoint(
                minuteOffset = i * 14.4,
                bjdTime = 2460500.0 + i * 0.01,
                relativeFlux = 1.0,
                fluxError = 0.001
            )
        }

        val matches = service.matchObservedLightCurve(flatPoints, periodDays = 3.0)
        // SYN-291: Explicitly assert non-empty cardinality so all/none checks cannot pass vacuously
        assertTrue("Template matching must return all evaluated templates (got ${matches.size})", matches.isNotEmpty())
        assertTrue("Flat curve must have 0% confidence on all templates", matches.all { it.confidencePercent == 0.0 })
        assertTrue("Flat curve must mark no template as best match", matches.none { it.isBestMatch })
    }

    @Test
    fun testSpectralAnomalyServiceDoesNotInflateNoveltyWithZeroDeviation() {
        val registry = PublicSpectralDatasetRegistry()
        val noopApi = Proxy.newProxyInstance(
            ExoplanetArchiveApi::class.java.classLoader,
            arrayOf(ExoplanetArchiveApi::class.java)
        ) { _, _, _ -> emptyList<Any>() } as ExoplanetArchiveApi
        val service = PlanetarySpectralAnomalyService(registry, noopApi)

        // Copying local benchmark points under another name does not establish observational provenance.
        val ref = registry.findBenchmarkById("wasp39b_jwst_ers")!!
        val unknownZeroDiff = RetrievedPlanetarySpectrum(
            id = "test_zero_diff",
            targetName = "Unregistered Target X",
            hostStar = "Test Star",
            spectralPoints = ref.spectrumPoints.map {
                SpectralDataPoint(it.wavelengthMicrons, it.fluxOrDepthPpm, it.uncertaintyPpm)
            }
        )

        val report = service.compareAgainstPublicRegistry(
            retrievedSpectrum = unknownZeroDiff,
            requestedBenchmarkId = "wasp39b_jwst_ers"
        )
        assertFalse("Unverified reference and input provenance must block quantitative comparison", report.comparisonPerformed)
        assertTrue(report.noveltyIndexPercent.isNaN())
        assertTrue(report.identifiedAnomalies.isEmpty())
    }

    @Test
    fun testMissionFlightBenchmarkRefusesRawTmagWithoutTeff() {
        val engine = MissionFlightBenchmarkEngine()
        val dummyResult = XilonDetectionResult(
            star = MastStarProperties(
                ticId = "12345",
                tMag = 11.0,
                teff = null, // Missing Teff => cannot convert Tmag to 2MASS J-band
                radiusSun = 0.5,
                massSun = 0.5,
                distancePc = 30.0,
                ra = 100.0,
                dec = -60.0,
                luminosity = null
            ),
            sector = "Sector 1",
            tceName = "TCE_1",
            photometricCadencesAnalyzed = 500,
            orbitalPeriodDays = 5.0,
            transitDurationHours = 2.0,
            transitDepthPpm = 1000.0,
            signalToNoiseRatio = 12.0,
            oddEvenTransitDeltaSigma = 0.5,
            secondaryEclipseDepthPpm = 0.0,
            derivedPlanetRadiusEarth = 1.7,
            derivedSemiMajorAxisAu = 0.045,
            derivedPlanetMassEarth = 3.5,
            surfaceGravityEarthG = 1.2,
            planetDensityGcm3 = 5.0,
            derivedEquilibriumTempK = 400.0,
            isHabitableZone = false,
            compositionClass = PlanetaryCompositionClass.ROCKY_TERRESTRIAL,
            verdict = XilonDiscoveryVerdict.HABITABLE_ZONE_CANDIDATE,
            verdictTitle = "Candidate",
            verdictSummary = "Summary",
            astrometry = null,
            archivalCrossMatch = ArchivalCrossMatch(
                status = ArchivalCatalogStatus.POTENTIAL_NEW_SIGNAL,
                canonicalName = "TIC 12345",
                officialDisposition = "UNRECORDED",
                discoveryYear = null,
                discoveryFacility = null,
                literaturePeriodDays = null,
                literatureDurationHours = null,
                literatureDepthPpm = null,
                literatureRadiusEarth = null,
                isBenchmarkTarget = false
            ),
            lightCurveSample = emptyList(),
            analysisLog = emptyList()
        )

        val report = engine.evaluateFlightReadiness(dummyResult)
        assertEquals(
            "Must not plug raw Tmag into Kempton J-band TSM when stellar Teff is absent",
            0.0,
            report.jwstFlightHoursRequired,
            1e-9
        )
    }

    @Test
    fun testCanonicalIcrsCoordinatesAreAccurateAndDisambiguated() {
        val astrometry = AstrometryEngine()

        // Verified J2000 ICRS coordinates (SIMBAD / TIC v8.2)
        val expectedCoords = mapOf(
            "260128333" to Pair(92.1332, -59.5411),   // TOI-1338 / BEBOP-1 (NOT 410214986!)
            "410214986" to Pair(354.9145, -69.1958),  // DS Tuc A / TOI-200
            "103633434" to Pair(152.2183, 69.2766),   // TOI-1235 (Northern hemisphere)
            "166184428" to Pair(206.1070, -40.3374),  // TOI-4336 A
            "110996418" to Pair(188.6968, -10.3197),  // TOI-5171
            "192790476" to Pair(82.1428, -39.3731),   // TOI-2459
            "27491137" to Pair(217.3920, 39.7904),    // TOI-2076
            "384159646" to Pair(243.7142, -81.6805),  // TOI-1895
            "283722336" to Pair(348.3207, 57.1684),   // HD 219134
            "25155310" to Pair(63.3747, -69.2266),    // WASP-126
            "388104525" to Pair(55.9417, -65.1939)    // WASP-119
        )

        assertNull(astrometry.resolveCanonicalIcrsCoordinatesOrNull("159159904"))
        expectedCoords.forEach { (ticId, expected) ->
            val resolved = astrometry.resolveCanonicalIcrsCoordinatesOrNull(ticId)
            assertNotNull("TIC $ticId must resolve canonical coordinates", resolved)
            assertEquals("RA mismatch for TIC $ticId", expected.first, resolved!!.first, 0.05)
            assertEquals("Dec mismatch for TIC $ticId", expected.second, resolved.second, 0.05)
        }
    }

    @Test
    fun testTtvOrbitBuilderDoesNotFabricateSolarHzWhenTeqUnknown() {
        val analysis = com.synthesis.domain.model.exoplanet.TtvCompanionAnalysis(
            primaryCandidateName = "Test-1 b",
            primaryPeriodDays = 5.0,
            primaryRadiusEarth = 2.0,
            ttvAmplitudeMinutes = 12.0,
            superPeriodDays = 180.0,
            estimatedCompanionPeriodDays = 10.0,
            estimatedCompanionMassEarth = 4.5,
            resonanceRatio = "2:1 MMR",
            companionSemiMajorAxisAu = 0.09,
            companionEquilibriumTempK = 0.0, // Unknown Teq => must NOT assume Sun-like 0.75..1.77 AU HZ
            isCompanionInHabitableZone = false,
            confidenceSigma = 0.0,
            observedTransits = emptyList()
        )
        val html = com.synthesis.ui.components.exoplanet.TtvOrbitD3HtmlBuilder.buildHtml(analysis)
        assertTrue("Unknown Teq must yield zero HZ bounds instead of solar 0.75..1.77 AU", html.contains("hz: { inner: 0.0, outer: 0.0 }"))
    }

    @Test
    fun testPhlAndCheopsCatalogIdsAreVerified() {
        val finder = ExoplanetCandidateFinder()
        val phlByName = finder.getPhlHabitableCatalog().associateBy { it.toiId }
        val cheopsByName = finder.getCheopsAndGaiaCatalog().associateBy { it.toiId }

        assertEquals("KIC 8311864", phlByName["Kepler-452 b"]?.ticId)
        assertEquals("TIC 352617553", phlByName["Wolf 1069 b"]?.ticId)
        assertEquals("TIC 183985250", cheopsByName["LTT 9779 b"]?.ticId)
    }

    @Test
    fun testExoplanetCatalogRepositoryToi1895TmagAndTicIds() = runBlocking {
        val noopPureDao = Proxy.newProxyInstance(
            PureTicDao::class.java.classLoader,
            arrayOf(PureTicDao::class.java)
        ) { _, method, _ ->
            when (method.returnType) {
                Flow::class.java -> flowOf(emptyList<Any>())
                List::class.java -> emptyList<Any>()
                Int::class.java, Int::class.javaPrimitiveType -> 0
                else -> Unit
            }
        } as PureTicDao
        val noopCachedDao = Proxy.newProxyInstance(
            CachedExoplanetDao::class.java.classLoader,
            arrayOf(CachedExoplanetDao::class.java)
        ) { _, method, _ ->
            when (method.returnType) {
                Flow::class.java -> flowOf(emptyList<Any>())
                List::class.java -> emptyList<Any>()
                Int::class.java, Int::class.javaPrimitiveType -> 0
                else -> Unit
            }
        } as CachedExoplanetDao
        val noopExoApi = Proxy.newProxyInstance(
            ExoplanetArchiveApi::class.java.classLoader,
            arrayOf(ExoplanetArchiveApi::class.java)
        ) { _, _, _ -> emptyList<Any>() } as ExoplanetArchiveApi
        val noopSimbadApi = Proxy.newProxyInstance(
            SimbadTapApi::class.java.classLoader,
            arrayOf(SimbadTapApi::class.java)
        ) { _, _, _ -> null } as SimbadTapApi
        val noopVizieRApi = Proxy.newProxyInstance(
            VizieRTapApi::class.java.classLoader,
            arrayOf(VizieRTapApi::class.java)
        ) { _, _, _ -> null } as VizieRTapApi

        val astrometry = AstrometryEngine()
        val pureRepo = PureTicCatalogRepository(
            pureTicDao = noopPureDao,
            cachedExoplanetDao = noopCachedDao,
            astrometryEngine = astrometry,
            validationEngine = TessHeasarcValidationEngine(astrometry),
            exoplanetArchiveApi = noopExoApi,
            simbadTapApi = noopSimbadApi,
            vizieRTapApi = noopVizieRApi,
            okHttpClient = OkHttpClient()
        )
        val catalogRepo = ExoplanetCatalogRepository(noopExoApi, pureRepo)
        val candidates = catalogRepo.getCandidatesFlow().first().associateBy { it.toiId }

        // Exact 18-Dec NASA TOI source row; UI may round 9.7556 to 9.76.
        val toi1895 = candidates.getValue("TOI-1895.01")
        assertEquals(9.7556, toi1895.stellarTessMagnitude ?: -1.0, 1e-6)
        assertEquals("Tmag", toi1895.photometricBand)
        assertEquals("TOI-1895.01", toi1895.officialToiId)
        assertTrue(toi1895.isLocalSnapshot)
        assertEquals(9.5710516, toi1895.planetRadiusEarth ?: -1.0, 1e-8)
        assertTrue(toi1895.parameterReferences["st_tmag"].orEmpty().contains("384159646"))
        assertEquals("TIC 438702139", candidates["HIP 65426 b"]?.ticId)
        assertEquals(null, candidates.getValue("HIP 65426 b").orbitalPeriodDays)
        assertEquals(37.423457, candidates.getValue("TOI-700 d").orbitalPeriodDays ?: -1.0, 1e-8)
        assertEquals(27.810124, candidates.getValue("TOI-700 e").orbitalPeriodDays ?: -1.0, 1e-8)
        assertEquals("TIC 268159861", candidates["Kepler-186 f"]?.ticId)
        val aliases = candidates.values.mapNotNull { c -> c.officialToiId?.let { it to c } }.toMap()
        val expected = mapOf(
            "TOI-2459.01" to 2.9531, "TOI-1338.01" to 7.661,
            "TOI-2404.01" to 4.2523478, "TOI-5171.01" to 10.8171259
        )
        expected.forEach { (id, radius) ->
            val row=aliases.getValue(id)
            assertEquals(radius, row.planetRadiusEarth ?: -1.0, 1e-8)
            assertTrue(row.isLocalSnapshot)
            assertEquals(null, row.archiveRetrievedAtMillis)
            assertEquals(null, row.anomalyType)
            assertTrue(row.parameterReferences["pl_rade"].orEmpty().isNotBlank())
        }
        assertEquals(null, aliases.getValue("TOI-2459.01").planetMassEarth)
        assertTrue(aliases.getValue("TOI-1338.01").isCircumbinary)
        assertEquals("UNKNOWN", aliases.getValue("TOI-1338.01").hzStatus)
    }

    @Test
    fun testUnvettedHuntToi2180ParametersMatchDalba2022() {
        val finder = ExoplanetCandidateFinder()
        val noopExoApi = Proxy.newProxyInstance(
            ExoplanetArchiveApi::class.java.classLoader,
            arrayOf(ExoplanetArchiveApi::class.java)
        ) { _, _, _ -> emptyList<Any>() } as ExoplanetArchiveApi
        val noopVizieRApi = Proxy.newProxyInstance(
            VizieRTapApi::class.java.classLoader,
            arrayOf(VizieRTapApi::class.java)
        ) { _, _, _ -> null } as VizieRTapApi

        val repo = UnvettedHuntRepository(
            monoTransitHunterEngine = MonoTransitHunterEngine(finder),
            ttvInversionEngine = TtvInversionEngine(),
            atmosphericTsmEngine = AtmosphericTsmEngine(finder),
            exoplanetArchiveApi = noopExoApi,
            vizieRTapApi = noopVizieRApi
        )

        val toi2180 = repo.getCuratedMonoTransits().first { it.ticId == "298663873" }
        // Dalba et al. (2022), Table 3, not the previously rounded/mixed seed.
        assertEquals(1830.7652, toi2180.epochBtjd!!, 1e-6)
        assertEquals(24.096, toi2180.transitDurationHours, 1e-6)
        assertEquals(4766.0, toi2180.transitDepthPpm, 1e-6)
        assertEquals("https://doi.org/10.3847/1538-3881/ac415b", toi2180.sourceUrl)
    }

    @Test
    fun testAdvancedDiscoverySkyRadarToi1895AndToi1231Coordinates() {
        val repo = AdvancedDiscoveryRepository(
            biosignatureEngine = BiosignatureTechnosignatureEngine(),
            dilutionEngine = DilutionDeBlenderEngine(),
            harmonicStitcherEngine = MultiSectorHarmonicStitcherEngine(),
            climateEngine = EnergyBalanceClimateEngine(),
            skyRadarEngine = TransitSkyRadarEngine(),
            platoEngine = PlatoAsteroseismologyEngine(),
            jwstEngine = JwstTransmissionSpectroscopyEngine(),
            exomoonEngine = ExomoonTidalOceanEngine(),
            spaceWeatherEngine = SpaceWeatherMagnetosphereEngine()
        )
        val clock = java.time.Instant.parse("2026-12-21T21:32:28Z").toEpochMilli()
        val targets = repo.getCuratedLiveTransits(clock).associateBy { it.ticId }

        val toi1895 = targets["384159646"]!!
        assertEquals("Octans", toi1895.constellation)
        assertEquals("243.7134590", toi1895.rightAscension)
        assertEquals("-81.6805970", toi1895.declination)
        assertEquals(5.0652033, requireNotNull(toi1895.transitDurationHours), 1e-8)
        assertNull(toi1895.apparentVisualMag) // NASA supplies TESS magnitude here, not Johnson V.
        assertNull(toi1895.nextTransitEpochBtjd) // TOI snapshot says BJD without an explicit TDB scale.
        assertNull(toi1895.hoursUntilIngress)

        val toi1231 = targets.getValue("447061717")
        assertEquals("-52.4678724", toi1231.declination)
        assertEquals(24.245586, toi1231.periodDays, 1e-8)
        assertEquals(4920.0, requireNotNull(toi1231.transitDepthPpm), 1e-8)
        assertEquals(2458685.1163 - 2457000.0 + 112 * 24.245586,
            requireNotNull(toi1231.nextTransitEpochBtjd), 1e-8)

        val toi700 = targets.getValue("150428135")
        assertEquals(27.80978, toi700.periodDays, 1e-8)
        assertEquals(2458964.8112 - 2457000.0 + 88 * 27.80978,
            requireNotNull(toi700.nextTransitEpochBtjd), 1e-8)
        assertNull(toi700.transitDepthPpm) // Missing in the matching NASA PS literature row.
    }

    @Test
    fun testBigBangCosmology2026HighRedshiftBenchmarks() {
        val engine = BigBangCosmologyEngine()
        val byId = engine.epochs.associateBy { it.id }

        val jades = byId["jwst_jades"]!!
        assertEquals(14.1793, jades.redshiftZ, 1e-8)
        assertTrue(jades.referenceSource.contains("ALMA"))
        assertTrue(jades.referenceSource.contains("10.3847/1538-4357/adbf1b"))
        assertTrue(jades.name.contains("± 0.0007"))

        val mom = byId["jwst_mom_z14"]!!
        assertEquals(14.44, mom.redshiftZ, 1e-6)
        assertTrue(mom.name.contains("MoM-z14"))
        assertTrue(mom.referenceSource.contains("10.33232/001c.156033"))
        assertTrue(mom.name.contains("± 0.02"))
    }
}
