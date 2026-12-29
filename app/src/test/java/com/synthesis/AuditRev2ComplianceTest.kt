package com.synthesis

import android.content.Context
import android.content.ContextWrapper
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.synthesis.data.billing.PlayBillingService
import com.synthesis.data.billing.SubscriptionPlan
import com.synthesis.data.local.dao.PureTicDao
import com.synthesis.data.local.dao.XilonDiscoveryDao
import com.synthesis.data.local.entity.XilonDiscoveryEntity
import com.synthesis.data.remote.api.ExoplanetArchiveApi
import com.synthesis.data.remote.api.MastPortalApi
import com.synthesis.data.remote.dto.ConfirmedExoplanetDto
import com.synthesis.data.remote.dto.K2CandidateDto
import com.synthesis.data.remote.dto.KeplerKoiDto
import com.synthesis.data.remote.dto.TessObjectOfInterestDto
import com.synthesis.data.repository.exoplanet.ExoplanetCatalogRepository
import com.synthesis.data.repository.exoplanet.SurveyScanStatus
import com.synthesis.data.repository.exoplanet.TessArchiveSurveyRepository
import com.synthesis.data.repository.xilon.XilonRepository
import com.synthesis.domain.model.TfopwgDisposition
import com.synthesis.domain.model.exoplanet.*
import com.synthesis.domain.model.xilon.*
import com.synthesis.engine.astrometry.AstrometryEngine
import com.synthesis.engine.exoplanet.*
import com.synthesis.engine.physics.AstrophysicsConstants
import com.synthesis.engine.terra.TerraFrontierEngine
import com.synthesis.engine.validation.TessHeasarcValidationEngine
import com.synthesis.engine.xilon.TessFitsLightCurveEngine
import com.synthesis.engine.xilon.XilonTransitDetector
import com.synthesis.service.AavsoEtdReportGenerator
import com.synthesis.service.AgencyReportProtocolService
import com.synthesis.service.FitsImageParser
import com.synthesis.service.NasaExoFopExporter
import com.synthesis.ui.i18n.TranslationsExoplanets
import com.synthesis.viewmodel.exoplanet.AdvancedDiscoveryViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * Automated verification suite covering all 18 scientific & technical findings
 * from Audit-Sintesys-7-rev2 (2) with concrete regression counterexamples.
 */
class AuditRev2ComplianceTest {

    // ==================== FINDING 01: Synthetic WASP-12 b labeling & non-observational exports ====================

    @Test
    fun finding01_syntheticWasp12bLabeledHonestlyInReportsAndTranslations() {
        val etdGen = AavsoEtdReportGenerator()
        val agencySvc = AgencyReportProtocolService(BayesianUncertaintyEngine())
        val syntheticSession = LiveObservationSession(
            candidateName = "WASP-12 b (Model Sintetic)",
            hostStar = "WASP-12",
            isRealImportedData = false,
            timeScale = PhotometricTimeScale.SYNTHETIC_BENCHMARK,
            dataPoints = listOf(
                PhotometricDataPoint(-10.0, 2457000.493, 1.0, 0.0008),
                PhotometricDataPoint(0.0, 2457000.500, 0.9862, 0.0008),
                PhotometricDataPoint(10.0, 2457000.507, 1.0, 0.0008)
            ),
            measuredDepthPpm = 13800.0,
            signalToNoiseRatio = 25.0,
            calculatedMidTransitBjd = 2457000.500
        )

        val etd = etdGen.generateEtdReport(syntheticSession)
        val aavso = etdGen.generateAavsoReport(syntheticSession)
        val tfop = agencySvc.generateNasaTfopReport(syntheticSession)
        val votable = agencySvc.generateVoTableXml(syntheticSession)

        assertTrue(etd.contains("SYNTHETIC BENCHMARK MODEL (NON-OBSERVATIONAL)"))
        assertFalse(etd.contains("EMPIRICAL OBSERVATIONAL PHOTOMETRY"))
        assertTrue(aavso.contains("SYNTHETIC MODEL (NON-OBSERVATIONAL - DO NOT SUBMIT TO AAVSO)"))
        assertTrue(tfop.contains("SYNTHETIC BENCHMARK MODEL (NON-OBSERVATIONAL)"))
        assertTrue(votable.contains("SYNTHETIC_NON_OBSERVATIONAL"))

        // Translations must never call WASP-12 b model "Real Example"
        val badLabel = TranslationsExoplanets.entries.any { t ->
            t.en.contains("Real Example (WASP-12", ignoreCase = true)
        }
        assertFalse("WASP-12 b synthetic model must not be translated as 'Real Example'", badLabel)
    }

    // ==================== FINDING 02: TFOPWG Dispositions (FP/FA/APC/null/CP/KP) ====================

    @Test
    fun finding02_tfopwgDispositionsSeparatedAndFalsePositivesExcluded() {
        assertEquals(TfopwgDisposition.CP, ExoplanetCatalogRepository.parseTfopwgDisposition("CP"))
        assertEquals(TfopwgDisposition.KP, ExoplanetCatalogRepository.parseTfopwgDisposition("KP"))
        assertEquals(TfopwgDisposition.PC, ExoplanetCatalogRepository.parseTfopwgDisposition("PC"))
        assertEquals(TfopwgDisposition.APC, ExoplanetCatalogRepository.parseTfopwgDisposition("APC"))
        assertEquals(TfopwgDisposition.FP, ExoplanetCatalogRepository.parseTfopwgDisposition("FP"))
        assertEquals(TfopwgDisposition.FA, ExoplanetCatalogRepository.parseTfopwgDisposition("FA"))
        assertEquals(TfopwgDisposition.UNKNOWN, ExoplanetCatalogRepository.parseTfopwgDisposition(null))
        assertEquals(TfopwgDisposition.UNKNOWN, ExoplanetCatalogRepository.parseTfopwgDisposition("   "))

        val fpDto = TessObjectOfInterestDto(toi = 999.01, tid = 123456L, tfopwgDisp = "FP", plOrbPer = 3.2, plRadE = 2.1, plTranDep = 500.0)
        val faDto = TessObjectOfInterestDto(toi = 998.01, tid = 123457L, tfopwgDisp = "FA", plOrbPer = 4.5, plRadE = 1.9, plTranDep = 400.0)
        val nullDto = TessObjectOfInterestDto(toi = 997.01, tid = 123458L, tfopwgDisp = null, plOrbPer = 5.1, plRadE = 2.0, plTranDep = 600.0)
        val apcDto = TessObjectOfInterestDto(toi = 996.01, tid = 123459L, tfopwgDisp = "APC", plOrbPer = 6.0, plRadE = 2.5, plTranDep = 700.0)
        val cpDto = TessObjectOfInterestDto(toi = 995.01, tid = 123460L, tfopwgDisp = "CP", plOrbPer = 7.0, plRadE = 2.2, plTranDep = 800.0)

        assertNull("FP must be excluded from planetary candidates", ExoplanetCatalogRepository.mapToiDtoToCandidate(fpDto))
        assertNull("FA must be excluded from planetary candidates", ExoplanetCatalogRepository.mapToiDtoToCandidate(faDto))

        val nullMapped = ExoplanetCatalogRepository.mapToiDtoToCandidate(nullDto)
        assertNotNull(nullMapped)
        assertEquals("Null disposition must stay UNKNOWN, never coerced to PC", TfopwgDisposition.UNKNOWN, nullMapped!!.disposition)

        val apcMapped = ExoplanetCatalogRepository.mapToiDtoToCandidate(apcDto)
        assertEquals(TfopwgDisposition.APC, apcMapped!!.disposition)

        val cpMapped = ExoplanetCatalogRepository.mapToiDtoToCandidate(cpDto)
        assertEquals(TfopwgDisposition.CP, cpMapped!!.disposition)

        // ExoplanetCandidateFinder multi-catalog ranking must also exclude FP/FA and preserve null as UNKNOWN
        val finder = ExoplanetCandidateFinder()
        val rankedTess = finder.rankCandidates(listOf(fpDto, faDto, nullDto, apcDto, cpDto))
        assertEquals(3, rankedTess.size)
        assertTrue(rankedTess.none { it.disposition == TfopwgDisposition.FP || it.disposition == TfopwgDisposition.FA })
        assertEquals(TfopwgDisposition.UNKNOWN, rankedTess.first { it.toiId == "TOI-997.01" }.disposition)

        val rankedKepler = finder.rankKeplerCandidates(
            listOf(
                KeplerKoiDto(kepoiName = "K00001.01", koiDisposition = "FALSE POSITIVE", koiPrad = 2.0),
                KeplerKoiDto(kepoiName = "K00002.01", koiDisposition = null, koiPdisposition = null, koiPrad = 1.5),
                KeplerKoiDto(kepoiName = "K00003.01", koiDisposition = "CANDIDATE", koiPrad = 1.4)
            )
        )
        assertEquals(2, rankedKepler.size)
        assertTrue(rankedKepler.none { it.toiId == "K00001.01" })
        assertEquals(TfopwgDisposition.UNKNOWN, rankedKepler.first { it.toiId == "K00002.01" }.disposition)
        assertEquals(TfopwgDisposition.CANDIDATE, rankedKepler.first { it.toiId == "K00003.01" }.disposition)

        val rankedK2 = finder.rankK2Candidates(
            listOf(
                K2CandidateDto(epicCandName = "EPIC 201001.01", k2cDisp = "FALSE POSITIVE", plRadE = 2.0),
                K2CandidateDto(epicCandName = "EPIC 201002.01", k2cDisp = null, plRadE = 1.8),
                K2CandidateDto(epicCandName = "EPIC 201003.01", k2cDisp = "CONFIRMED", plRadE = 1.6)
            )
        )
        assertEquals(2, rankedK2.size)
        assertTrue(rankedK2.none { it.toiId == "EPIC 201001.01" })
        assertEquals(TfopwgDisposition.UNKNOWN, rankedK2.first { it.toiId == "EPIC 201002.01" }.disposition)
        assertEquals(TfopwgDisposition.CONFIRMED, rankedK2.first { it.toiId == "EPIC 201003.01" }.disposition)
    }

    // ==================== FINDING 03: Multi-planet matching & flat flux on confirmed planet ====================

    @Test
    fun finding03_multiPlanetOrderIndependenceAndFlatCurveNeverValidated() {
        // Multi-planet rows in reverse order: must match observed period ~10.0 d, NOT first row (2.5 d)
        val planets = listOf(
            ConfirmedExoplanetDto(plName = "Multi-1 b", plOrbPer = 2.5, plTranDep = 0.05, plRadE = 1.5),
            ConfirmedExoplanetDto(plName = "Multi-1 c", plOrbPer = 10.02, plTranDep = 0.12, plRadE = 2.3),
            ConfirmedExoplanetDto(plName = "Multi-1 d", plOrbPer = 28.4, plTranDep = 0.20, plRadE = 3.1)
        )
        val matched = XilonRepository.selectMatchingConfirmedPlanet(planets, targetPeriodDays = 10.0)
        assertNotNull(matched)
        assertEquals("Multi-1 c", matched!!.plName)

        // Same test in reversed order
        val matchedReversed = XilonRepository.selectMatchingConfirmedPlanet(planets.reversed(), targetPeriodDays = 10.0)
        assertNotNull(matchedReversed)
        assertEquals("Multi-1 c", matchedReversed!!.plName)

        // Flat flux curve on a confirmed NASA planet must NEVER yield CONFIRMED_BENCHMARK_VALIDATION
        val detector = XilonTransitDetector(AstrometryEngine())
        val star = MastStarProperties("25155310", 10.2, 5700.0, 1.0, 1.0, 100.0, 63.37, -69.23, 1.0)
        val flatCurve = (-25..25).map { i -> MastPhotometryPoint(phase = i * 0.01, detrendedFlux = 0.0, modelFlux = 0.0) }
        val confirmedArchive = ArchivalCrossMatch(
            status = ArchivalCatalogStatus.CONFIRMED_PLANET_VALIDATION,
            canonicalName = "WASP-126 b",
            officialDisposition = "CONFIRMED",
            discoveryYear = 2016,
            discoveryFacility = "WASP-South",
            literaturePeriodDays = 3.2888,
            literatureDurationHours = 3.2,
            literatureDepthPpm = 6000.0,
            literatureRadiusEarth = 10.7,
            isBenchmarkTarget = true
        )
        val flatResult = detector.analyzePhotometricTimeSeries(
            rawPoints = flatCurve,
            star = star,
            periodDays = 3.2888,
            sector = "Sector 1",
            tceName = "TCE_1",
            archivalMatch = confirmedArchive,
            dvDurationHours = 3.2,
            phaseUnit = PhaseUnit.ORBITAL_PHASE
        )
        assertNotEquals(
            "Flat curve on confirmed planet must NEVER yield CONFIRMED_BENCHMARK_VALIDATION",
            XilonDiscoveryVerdict.CONFIRMED_BENCHMARK_VALIDATION,
            flatResult.verdict
        )
        assertEquals(XilonDiscoveryVerdict.NO_SIGNIFICANT_TRANSIT, flatResult.verdict)

        // Archive FALSE_POSITIVE_REJECTED must never be promoted to candidate
        val deepCurve = (-25..25).map { i ->
            val phase = i * 0.005
            val inTransit = abs(phase) <= 0.02
            MastPhotometryPoint(phase = phase, detrendedFlux = if (inTransit) -0.008 else 0.0, modelFlux = if (inTransit) -0.008 else 0.0)
        }
        val fpArchive = confirmedArchive.copy(
            status = ArchivalCatalogStatus.FALSE_POSITIVE_REJECTED,
            officialDisposition = "FP",
            isBenchmarkTarget = false
        )
        val fpResult = detector.analyzePhotometricTimeSeries(
            rawPoints = deepCurve,
            star = star,
            periodDays = 3.2888,
            sector = "Sector 1",
            tceName = "TCE_FP",
            archivalMatch = fpArchive,
            dvDurationHours = 3.2,
            phaseUnit = PhaseUnit.ORBITAL_PHASE
        )
        assertEquals(XilonDiscoveryVerdict.ECLIPSING_BINARY_FALSE_POSITIVE, fpResult.verdict)
    }

    // ==================== FINDING 04: Network / HTTP failures never reported as UNRECORDED or SUCCESS ====================

    @Test
    fun finding04_networkErrorReturnsNetworkStatusNotSuccessOrUnrecorded() = runBlocking {
        val throwingApi = Proxy.newProxyInstance(
            ExoplanetArchiveApi::class.java.classLoader,
            arrayOf(ExoplanetArchiveApi::class.java)
        ) { _, _, _ -> throw IOException("Simulated HTTP 503 / DNS outage") } as ExoplanetArchiveApi

        val surveyRepo = TessArchiveSurveyRepository(throwingApi)
        val surveyResult = surveyRepo.executeArchiveSurveyScan(TessSurveyCriteria())
        assertEquals(SurveyScanStatus.NETWORK_ERROR, surveyResult.status)
        assertTrue(surveyResult.discoveries.isEmpty())
        assertNotNull(surveyResult.errorMessage)
    }

    // ==================== FINDING 05: Time scales (1200, 1201 min), FITS DATE-OBS, target BTJD ====================

    @Test
    fun finding05_relativeMinutesNotCorruptedToBtjdAndFitsDateObsParsed() {
        val csvMinutes = """
            # time_min, flux, err
            1200, 1.0000, 0.0005
            1201, 0.9999, 0.0005
            1202, 0.9900, 0.0005
            1203, 0.9901, 0.0005
            1204, 1.0001, 0.0005
        """.trimIndent()

        val parsed = AdvancedDiscoveryViewModel.parsePhotometricImportLines(csvMinutes, ImportTimeUnit.RELATIVE_MINUTES)
        assertEquals(5, parsed.points.size)
        assertEquals(PhotometricTimeScale.RELATIVE_MINUTES, parsed.timeScale)
        assertEquals(0.0, parsed.points[0].minuteOffset, 1e-9)
        assertEquals(1.0, parsed.points[1].minuteOffset, 1e-9)
        assertEquals(4.0, parsed.points[4].minuteOffset, 1e-9)
        // Must NOT fabricate BJD or reinterpret 1200..1204 as BTJD days (+2457000)
        assertTrue("Relative minutes must keep bjdTime == 0.0", parsed.points.all { it.bjdTime == 0.0 })

        // FITS DATE-OBS + EXPTIME/2 -> mid-exposure JD_TT (2024-01-01T00:00:00Z + 60s half-exp + 69.184s TT-UTC)
        val jdTt = AdvancedDiscoveryViewModel.parseIsoDateObsToJdTt("2024-01-01T00:00:00Z", expTimeSeconds = 120.0)
        assertNotNull(jdTt)
        val expectedJdTt = 2460310.5 + (60.0 + 69.184) / 86_400.0
        assertEquals(expectedJdTt, jdTt!!, 1e-7)

        // Target-specific Roemer delay in TransitSkyRadarEngine must differ for opposite sky hemispheres
        val radar = TransitSkyRadarEngine()
        val fixedUnixMs = 1704067200000L // 2024-01-01 00:00:00 UTC
        val btjdTargetA = radar.computeTargetBtjd(fixedUnixMs, "06h 00m 00s", "+00° 00' 00\"")
        val btjdTargetB = radar.computeTargetBtjd(fixedUnixMs, "18h 00m 00s", "+00° 00' 00\"")
        assertTrue(
            "Opposite ecliptic targets must have measurably different Roemer-corrected BTJD (diff=${abs(btjdTargetA - btjdTargetB)})",
            abs(btjdTargetA - btjdTargetB) > 0.005 // ~1000s (~0.0115 d) across 2 AU
        )
    }

    // ==================== FINDING 06: Preserve original sector verbatim & no HEASARC VALIDATED fabrication ====================

    @Test
    fun finding06_exofopExporterPreservesOriginalSectorWithoutFabricatedHeasarcValidatedTag() = runBlocking {
        val astrometry = AstrometryEngine()
        val validation = TessHeasarcValidationEngine(astrometry)
        val dummyContext: Context = ContextWrapper(null)
        val noopXilonDao = Proxy.newProxyInstance(
            XilonDiscoveryDao::class.java.classLoader,
            arrayOf(XilonDiscoveryDao::class.java)
        ) { _, method, _ ->
            when (method.returnType) {
                Flow::class.java -> flowOf(emptyList<Any>())
                List::class.java -> emptyList<Any>()
                else -> null
            }
        } as XilonDiscoveryDao
        val noopPureDao = Proxy.newProxyInstance(
            PureTicDao::class.java.classLoader,
            arrayOf(PureTicDao::class.java)
        ) { _, method, _ ->
            when (method.returnType) {
                Flow::class.java -> flowOf(emptyList<Any>())
                List::class.java -> emptyList<Any>()
                else -> null
            }
        } as PureTicDao

        val exporter = NasaExoFopExporter(dummyContext, noopXilonDao, noopPureDao, astrometry, validation)
        val entity = XilonDiscoveryEntity(
            ticId = "123891044",
            canonicalName = "TIC 123891044",
            sector = "Sector 75 (s0075)",
            verdict = "HABITABLE_ZONE_CANDIDATE",
            verdictTitle = "HABITABLE ZONE CANDIDATE",
            verdictSummary = "Candidate transit",
            periodDays = 7.15,
            depthPpm = 1100.0,
            durationHours = 2.8,
            planetRadiusEarth = 1.62,
            planetMassEarth = 3.2,
            surfaceGravityG = 1.2,
            bulkDensityGcm3 = 4.1,
            equilibriumTempK = 278.0,
            snr = 10.1,
            isHabitableZone = true,
            archetype = "Rocky",
            archivalStatus = "POTENTIAL_NEW_SIGNAL",
            notes = "Initial detection",
            raDeg = 103.5412,
            decDeg = -8.8524,
            epochBjd = 2460100.5
        )

        val record = exporter.convertEntityToCtoiRecord(entity)
        assertEquals("Original sector must be preserved verbatim", "Sector 75 (s0075)", record.sector)
        assertFalse(
            "Must NOT fabricate [HEASARC VALIDATED: Sector corrected]",
            record.notes.orEmpty().contains("HEASARC VALIDATED", ignoreCase = true)
        )
        assertNotNull("Geometric estimate should be exposed separately", record.geometricEstimatedSector)
        assertEquals("GEOMETRIC_FOV_MISMATCH_UNVERIFIED", record.sectorVerificationStatus)
    }

    // ==================== FINDING 07: Single isolated dip & single-point outlier rejected from periodic confirmation ====================

    @Test
    fun finding07_isolatedSingleDipAndSinglePointOutlierNotConfirmedAsPeriodic() {
        val engine = PeriodicTransitAnalysisEngine()

        // Counterexample A: 100 points over 10 days, single isolated dip at indices 47..50
        val isolatedDipSamples = (0 until 100).map { i ->
            val t = i * 0.1
            val flux = if (i in 47..50) 0.990 else 1.0
            FramePhotometrySample(
                frameIndex = i.toLong(),
                timestampMs = (t * 86_400_000.0).toLong(),
                timeMinutes = t * 1440.0,
                bjd = 2460000.0 + t,
                targetFlux = flux * 100_000.0,
                comparisonFlux = 100_000.0,
                relativeFlux = flux,
                normalizedFlux = flux,
                fluxError = 0.0005,
                targetX = 50f,
                targetY = 50f,
                driftXPix = 0f,
                driftYPix = 0f,
                seeingFwhmPix = 2.0f,
                skyBackgroundAdu = 10.0
            )
        }
        val dipResult = engine.analyzeSamples(isolatedDipSamples, minPeriodDays = 0.5, maxPeriodDays = 5.0)
        assertFalse("Single isolated dip must NEVER be confirmed as periodic", dipResult.isTransitConfirmed)
        assertFalse("Single isolated dip must NOT set isPeriodicCandidate", dipResult.isPeriodicCandidate)
        assertTrue("Single isolated dip should be classified as single-event dip", dipResult.isSingleEventDetected)
        assertEquals(TransitDetectionClass.SINGLE_EVENT_DIP, dipResult.detectionClass)
        assertNull("Period must be null for single isolated dip", dipResult.detectedPeriodDaysNullable)

        // Counterexample B: 20 points at 1.0 + 1 single outlier point at 0.99
        val singleOutlierFluxes = MutableList(21) { 1.0 }.apply { this[10] = 0.99 }
        val outlierResult = engine.analyzePeriodicity(singleOutlierFluxes)
        assertFalse("Single-point outlier must NOT confirm transit", outlierResult.isTransitConfirmed)
        assertFalse("Single-point outlier must NOT trigger single-event dip", outlierResult.isSingleEventDetected)
        assertEquals(TransitDetectionClass.NONE, outlierResult.detectionClass)
        assertEquals(0.0, outlierResult.signalToNoiseRatio, 1e-9)
    }

    // ==================== FINDING 08: Explicit pscomppars %->ppm & explicit PHASE unit ====================

    @Test
    fun finding08_pscompparsDepthPercentConversionAndExplicitPhaseUnit() {
        // 50.0% depth is 500,000 ppm (old < 50.0 heuristic returned 50.0 ppm!)
        assertEquals(500_000.0, XilonRepository.pscompparsDepthPercentToPpm(50.0)!!, 1e-6)
        assertEquals(12_500.0, XilonRepository.pscompparsDepthPercentToPpm(1.25)!!, 1e-6)
        assertEquals(500_000.0, RealTransitPlannerEngine.pscompparsDepthPercentToPpm(50.0)!!, 1e-6)
        assertNull(XilonRepository.pscompparsDepthPercentToPpm(0.0))
        assertNull(XilonRepository.pscompparsDepthPercentToPpm(150.0))

        // Explicit MAST PHASE unit detection from table metadata fields
        val hoursMeta = JsonObject().apply {
            add("fields", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("name", "PHASE")
                    addProperty("unit", "hours")
                })
            })
        }
        val phaseMeta = JsonObject().apply {
            add("fields", JsonArray().apply {
                add(JsonObject().apply {
                    addProperty("name", "PHASE")
                    addProperty("unit", "phase")
                })
            })
        }
        assertEquals(PhaseUnit.HOURS_FROM_MID_TRANSIT, XilonRepository.detectMastPhaseUnit(hoursMeta))
        assertEquals(PhaseUnit.ORBITAL_PHASE, XilonRepository.detectMastPhaseUnit(phaseMeta))

        // Hours in [-0.9, +0.9] (all |phase| <= 1.0!) must be handled accurately when PhaseUnit.HOURS_FROM_MID_TRANSIT is passed
        val detector = XilonTransitDetector(AstrometryEngine())
        val star = MastStarProperties("777777", 10.5, 5800.0, 1.0, 1.0, 100.0, 80.0, -60.0, 1.0)
        val hoursCurve = (-18..18).map { k ->
            val h = k * 0.05 // -0.90h .. +0.90h
            val inTransit = abs(h) <= 0.30
            val deltaFlux = if (inTransit) -0.010 else ((k % 3 - 1) * 0.0002)
            MastPhotometryPoint(phase = h, detrendedFlux = deltaFlux, modelFlux = if (inTransit) -0.010 else 0.0)
        }
        val unrecordedArchive = ArchivalCrossMatch(
            status = ArchivalCatalogStatus.POTENTIAL_NEW_SIGNAL,
            canonicalName = "TIC 777777",
            officialDisposition = "UNRECORDED",
            discoveryYear = null,
            discoveryFacility = null,
            literaturePeriodDays = null,
            literatureDurationHours = null,
            literatureDepthPpm = null,
            literatureRadiusEarth = null,
            isBenchmarkTarget = false
        )
        val res = detector.analyzePhotometricTimeSeries(
            rawPoints = hoursCurve,
            star = star,
            periodDays = 4.0,
            sector = "Sector 5",
            tceName = "TCE_HOURS",
            archivalMatch = unrecordedArchive,
            dvDurationHours = 0.6,
            phaseUnit = PhaseUnit.HOURS_FROM_MID_TRANSIT
        )
        assertTrue(
            "Hours-based phase curve [-0.9, +0.9]h must recover ~10,000 ppm depth (got ${res.transitDepthPpm})",
            abs(res.transitDepthPpm - 10_000.0) < 1_000.0
        )
        assertTrue("SNR must be >= 7.1 (got ${res.signalToNoiseRatio})", res.signalToNoiseRatio >= 7.1)
    }

    // ==================== FINDING 09: Billing SKU allowlist & no YEARLY fallback ====================

    @Test
    fun finding09_unknownSkuRejectedAndNotCoercedToYearly() {
        assertEquals(SubscriptionPlan.MONTHLY, SubscriptionPlan.fromProductId(PlayBillingService.SKU_MONTHLY))
        assertEquals(SubscriptionPlan.YEARLY, SubscriptionPlan.fromProductId(PlayBillingService.SKU_YEARLY))
        assertNull("Unknown SKU must return null, NEVER SubscriptionPlan.YEARLY", SubscriptionPlan.fromProductId("unknown_sku_999"))
        assertNull(SubscriptionPlan.fromProductId(""))
        assertNull(SubscriptionPlan.fromProductIds(listOf("promo_legacy", "unknown")))
        assertEquals(SubscriptionPlan.MONTHLY, SubscriptionPlan.fromProductIds(listOf("unknown", PlayBillingService.SKU_MONTHLY)))
    }

    // ==================== FINDING 10: FITS QUALITY status & AAVSO multi-char filter / CSV escape / invalid flux ====================

    @Test
    fun finding10_fitsQualityColumnStatusAndAavsoFilterAndCsvEscaping() {
        val noopMastApi = Proxy.newProxyInstance(
            MastPortalApi::class.java.classLoader,
            arrayOf(MastPortalApi::class.java)
        ) { _, _, _ -> JsonObject() } as MastPortalApi
        val fitsLcEngine = TessFitsLightCurveEngine(noopMastApi, OkHttpClient())

        val noQualityFits = buildSyntheticTessLightCurveFits(includeQualityColumn = false)
        val parsedNoQ = fitsLcEngine.parseTessFitsLightCurve(noQualityFits)
        assertNotNull(parsedNoQ)
        assertEquals("UNKNOWN_NO_QUALITY_COLUMN", parsedNoQ!!.qualityFlagStatus)
        assertEquals(12, parsedNoQ.times.size)

        val withQualityFits = buildSyntheticTessLightCurveFits(includeQualityColumn = true)
        val parsedWithQ = fitsLcEngine.parseTessFitsLightCurve(withQualityFits)
        assertNotNull(parsedWithQ)
        assertEquals("FILTERED_QUALITY_ZERO", parsedWithQ!!.qualityFlagStatus)
        assertEquals("Flagged cadence with QUALITY!=0 must be filtered out", 11, parsedWithQ.times.size)

        // AAVSO multi-char filter, blank filter -> "na", comma escaping, invalid flux skip
        val aavsoGen = AavsoEtdReportGenerator()
        val sessionWithFilter = LiveObservationSession(
            candidateName = "HD 209458, b",
            aavsoObserverCode = "OBS1",
            isRealImportedData = true,
            timeScale = com.synthesis.domain.model.exoplanet.PhotometricTimeScale.BJD_TDB,
            filterBand = "Sloan r'",
            dataPoints = listOf(
                PhotometricDataPoint(0.0, 2460218.30, 1.000, 0.001),
                PhotometricDataPoint(5.0, 2460218.31, -0.5, 0.001), // invalid negative flux -> must be skipped
                PhotometricDataPoint(10.0, 2460218.32, Double.NaN, 0.001) // invalid NaN flux -> must be skipped
            )
        )
        val aavsoOut = aavsoGen.generateAavsoReport(sessionWithFilter)
        val dataLines = aavsoOut.lines().filter { it.isNotBlank() && !it.startsWith("#") }
        assertEquals("Only valid positive finite flux row should be emitted", 1, dataLines.size)
        assertTrue("Comma in star name must be RFC-4180 quoted", dataLines[0].startsWith("\"HD 209458, b\","))
        assertTrue("Multi-character filter must be preserved intact (not truncated to 'S')", dataLines[0].contains(",Sloan r',"))

        val sessionBlankFilter = sessionWithFilter.copy(candidateName = "WASP-18 b", filterBand = "")
        val blankFilterLines = aavsoGen.generateAavsoReport(sessionBlankFilter).lines().filter { it.isNotBlank() && !it.startsWith("#") }
        assertTrue("Blank filter must emit 'na' (never fabricated 'V')", blankFilterLines[0].contains(",na,"))
    }

    // ==================== FINDING 11: Physical model boundaries (Terra rebound, TSM, Astrometry) ====================

    @Test
    fun finding11_physicalModelLimitsExplicitlyDistinguished() {
        val terra = TerraFrontierEngine()
        val rebound = terra.computeIsostaticRebound(1.0f)
        assertTrue("Simplified linear model flag must be true", rebound.isSimplifiedLinearModel)
        assertTrue(
            "Peak rebound (${rebound.crustalReboundMaxMeters} m) must exceed continental mean (${rebound.crustalReboundMeanMeters} m)",
            rebound.crustalReboundMaxMeters > rebound.crustalReboundMeanMeters
        )
        assertEquals(600.5, rebound.crustalReboundMeanMeters, 1.0)
        assertTrue(rebound.crustalReboundMaxMeters > 1000.0)

        val tsmEngine = AtmosphericTsmEngine(ExoplanetCandidateFinder())
        val score = tsmEngine.calculateAtmosphericScore(
            candidateName = "Hot Jupiter X",
            ticId = "TIC 1",
            planetRadiusEarth = 12.0,
            measuredMassEarth = 200.0,
            equilibriumTempK = 1600.0,
            stellarRadiusSun = 1.0,
            jMagnitude = 8.0,
            kMagnitude = 7.8,
            stellarTeffK = 5800.0,
            massProvenance = "Mass"
        )
        assertFalse("TSM must not promise fixed '1–2 tranzite'", score.jwstRecommendation.contains("1–2 tranzite"))
        assertFalse("TSM must not promise fixed '3–5 tranzite'", score.jwstRecommendation.contains("3–5 tranzite"))

        val dossier = AstrometryEngine().buildAstrometricDossier("150428135", 97.0957, -65.5786)
        assertTrue("Nearest-center constellation must be flagged as approximate", dossier.constellationIsApproximate)
        assertTrue("Constellation string should indicate approximation", dossier.constellation.contains("approx."))
    }

    // ==================== FINDINGS 12, 13, 17: FITS parser truncation, overflow, BITPIX=64, strict header ====================

    @Test
    fun findings12_13_17_fitsStrictValidationTruncationAndBitpix64Precision() {
        val parser = FitsImageParser()

        // 1) Truncated 2x2 16-bit FITS (header 2880 + only 2 bytes instead of 8 bytes) -> MUST throw
        val truncated2x2 = buildImageFits(bitpix = 16, naxis = 2, naxis1 = 2, naxis2 = 2, payloadBytes = byteArrayOf(0, 1))
        assertThrows(IllegalArgumentException::class.java) {
            parser.parseFitsImage(truncated2x2)
        }

        // 2) 32-bit Int overflow guard: NAXIS1=50000, NAXIS2=50000 (2.5e9 > Int.MAX_VALUE) -> MUST throw
        val hugeHeader = buildImageFits(bitpix = 16, naxis = 2, naxis1 = 50_000, naxis2 = 50_000, payloadBytes = ByteArray(16))
        assertThrows(IllegalArgumentException::class.java) {
            parser.parseFitsImage(hugeHeader)
        }

        // 3) BITPIX=64 exact double path: [100L, 200L] -> doublePixels == [100.0, 200.0]
        val buf64 = ByteBuffer.allocate(16).order(ByteOrder.BIG_ENDIAN).putLong(100L).putLong(200L).array()
        val fits64 = buildImageFits(bitpix = 64, naxis = 2, naxis1 = 2, naxis2 = 1, payloadBytes = buf64)
        val parsed64 = parser.parseFitsImage(fits64)
        assertNotNull(parsed64.doublePixels)
        assertEquals(100.0, parsed64.doublePixels!![0], 1e-9)
        assertEquals(200.0, parsed64.doublePixels!![1], 1e-9)

        // 4) BITPIX=64 exceeding IEEE-754 double exact integer range (> 2^53) -> MUST throw
        val bufTooLarge = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putLong((1L shl 53) + 5L).array()
        val fits64Loss = buildImageFits(bitpix = 64, naxis = 2, naxis1 = 1, naxis2 = 1, payloadBytes = bufTooLarge)
        assertThrows(IllegalArgumentException::class.java) {
            parser.parseFitsImage(fits64Loss)
        }

        // 4b) BITPIX=64 with Long.MIN_VALUE must NOT bypass precision guard via abs(Long.MIN_VALUE) overflow
        val bufLongMin = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putLong(Long.MIN_VALUE).array()
        val fits64LongMin = buildImageFits(bitpix = 64, naxis = 2, naxis1 = 1, naxis2 = 1, payloadBytes = bufLongMin)
        assertThrows(IllegalArgumentException::class.java) {
            parser.parseFitsImage(fits64LongMin)
        }

        // 5) Missing SIMPLE = T -> MUST throw
        val noSimpleHeader = buildRawHeader(listOf(
            "BITPIX  =                   16",
            "NAXIS   =                    2",
            "NAXIS1  =                    2",
            "NAXIS2  =                    2",
            "END"
        ))
        assertThrows(IllegalArgumentException::class.java) {
            parser.parseFitsHeader(noSimpleHeader)
        }

        // 6) Missing END keyword -> MUST throw
        val noEndHeader = buildRawHeader(listOf(
            "SIMPLE  =                    T",
            "BITPIX  =                   16",
            "NAXIS   =                    2",
            "NAXIS1  =                    2",
            "NAXIS2  =                    2"
        ))
        assertThrows(IllegalArgumentException::class.java) {
            parser.parseFitsHeader(noEndHeader)
        }

        // 7) NAXIS = 3 data cube -> MUST throw
        val cubeFits = buildImageFits(bitpix = 16, naxis = 3, naxis1 = 2, naxis2 = 2, payloadBytes = ByteArray(16))
        assertThrows(IllegalArgumentException::class.java) {
            parser.parseFitsImage(cubeFits)
        }
    }

    // ==================== FINDING 14: Strict maxPeriodDays range enforcement ====================

    @Test
    fun finding14_narrowPeriodRangeNeverExceedsMaxPeriodDays() {
        val engine = PeriodicTransitAnalysisEngine()
        // Periodic signal at P = 1.005 d over 6 days
        val samples = (0..300).map { i ->
            val t = i * 0.02
            val inTransit = (t % 1.005) < 0.06
            val flux = if (inTransit) 0.985 else 1.0 + ((i % 3 - 1) * 0.0002)
            FramePhotometrySample(
                frameIndex = i.toLong(),
                timestampMs = (t * 86_400_000.0).toLong(),
                timeMinutes = t * 1440.0,
                bjd = 2460000.0 + t,
                targetFlux = flux * 50_000.0,
                comparisonFlux = 100_000.0,
                relativeFlux = flux,
                normalizedFlux = flux,
                fluxError = 0.0005,
                targetX = 50f,
                targetY = 50f,
                driftXPix = 0f,
                driftYPix = 0f,
                seeingFwhmPix = 2.0f,
                skyBackgroundAdu = 10.0
            )
        }
        val res = engine.analyzeSamples(samples, minPeriodDays = 1.0, maxPeriodDays = 1.01)
        assertTrue("Detected period (${res.detectedPeriodDays}) must stay strictly <= 1.01", res.detectedPeriodDays <= 1.01)
        if (res.isPeriodicCandidate) {
            assertTrue(res.detectedPeriodDays in 1.0..1.01)
        }
    }

    // ==================== FINDINGS 15 & 16: Flat series returns null period/epoch & N/A mid-transit ====================

    @Test
    fun findings15_16_flatSeriesReturnsNullPeriodEpochAndNaMidTransitInReports() {
        val engine = PeriodicTransitAnalysisEngine()
        val flatSamples = (0..80).map { i ->
            val t = i * 0.05
            FramePhotometrySample(
                frameIndex = i.toLong(),
                timestampMs = (t * 86_400_000.0).toLong(),
                timeMinutes = t * 1440.0,
                bjd = 2460000.0 + t,
                targetFlux = 50_000.0,
                comparisonFlux = 100_000.0,
                relativeFlux = 1.0,
                normalizedFlux = 1.0,
                fluxError = 0.0005,
                targetX = 50f,
                targetY = 50f,
                driftXPix = 0f,
                driftYPix = 0f,
                seeingFwhmPix = 2.0f,
                skyBackgroundAdu = 10.0
            )
        }
        val bls = engine.analyzeSamples(flatSamples)
        assertEquals(TransitDetectionClass.NONE, bls.detectionClass)
        assertEquals(0.0, bls.detectedPeriodDays, 1e-9)
        assertNull(bls.detectedPeriodDaysNullable)
        assertEquals(0.0, bls.bestFitEpochBjd, 1e-9)
        assertNull(bls.bestFitEpochBjdNullable)

        val flatSession = LiveObservationSession(
            candidateName = "Flat Target",
            hostStar = "TIC 101010",
            isRealImportedData = true,
            dataPoints = listOf(
                PhotometricDataPoint(0.0, 2460218.30, 1.0, 0.0005),
                PhotometricDataPoint(10.0, 2460218.31, 1.0, 0.0005)
            ),
            measuredDepthPpm = 0.0,
            signalToNoiseRatio = 0.0,
            calculatedMidTransitBjd = 0.0
        )
        val etd = AavsoEtdReportGenerator().generateEtdReport(flatSession)
        val tfop = AgencyReportProtocolService(BayesianUncertaintyEngine()).generateNasaTfopReport(flatSession)
        assertTrue("ETD must report N/A when no transit event detected", etd.contains("N/A (no transit event detected)"))
        assertTrue("TFOP must report N/A when no transit event detected", tfop.contains("N/A (no transit event detected)"))
    }

    // ==================== FINDING 18: Mass-radius continuity & Jovian degeneracy flag ====================

    @Test
    fun finding18_massRadiusFiniteBelowBoundaryAndFlagsJovianDegeneracy() {
        val mBelow = AstrophysicsConstants.estimateMassEarthChenKipping2017(11.099)
        val mEarlier = AstrophysicsConstants.estimateMassEarthChenKipping2017(11.098)
        assertTrue(mBelow.isFinite() && mBelow > 0.0)
        assertTrue(mEarlier.isFinite() && mEarlier <= mBelow)
        assertTrue(abs(mBelow - mEarlier) < 0.5)

        for (radius in listOf(11.100, 11.209)) {
            val est = AstrophysicsConstants.estimateMassEarthWithUncertainty(radius)
            assertTrue(est.isDegenerateJovian)
            assertEquals(AstrophysicsConstants.MassRadiusRegime.JOVIAN_DEGENERATE, est.regime)
            assertTrue(est.uncertaintyNote.contains("degenerate", ignoreCase = true))
            assertTrue("Radius alone must not fabricate a unique Jovian mass", est.estimatedMassEarth.isNaN())
            assertTrue(est.lower1SigmaMassEarth.isNaN())
            assertTrue(est.upper1SigmaMassEarth.isNaN())
            assertTrue(AstrophysicsConstants.estimateMassEarthChenKipping2017(radius).isNaN())
        }
    }

    // ==================== Helpers ====================

    private fun buildRawHeader(cards: List<String>): ByteArray {
        val sb = StringBuilder()
        for (card in cards) {
            sb.append(card.padEnd(80, ' ').take(80))
        }
        while (sb.length % 2880 != 0) sb.append(' ')
        return sb.toString().toByteArray(Charsets.US_ASCII)
    }

    private fun buildImageFits(bitpix: Int, naxis: Int, naxis1: Int, naxis2: Int, payloadBytes: ByteArray): ByteArray {
        val header = buildRawHeader(listOf(
            "SIMPLE  =                    T",
            "BITPIX  = ${bitpix.toString().padStart(20)}",
            "NAXIS   = ${naxis.toString().padStart(20)}",
            "NAXIS1  = ${naxis1.toString().padStart(20)}",
            "NAXIS2  = ${naxis2.toString().padStart(20)}",
            "END"
        ))
        return header + payloadBytes
    }

    private fun buildSyntheticTessLightCurveFits(includeQualityColumn: Boolean): ByteArray {
        val primaryHeader = buildRawHeader(listOf(
            "SIMPLE  =                    T",
            "BITPIX  =                    8",
            "NAXIS   =                    0",
            "END"
        ))
        val rowBytes = if (includeQualityColumn) 16 else 12
        val nRows = 12
        val extCards = mutableListOf(
            "XTENSION= 'BINTABLE'",
            "BITPIX  =                    8",
            "NAXIS   =                    2",
            "NAXIS1  = ${rowBytes.toString().padStart(20)}",
            "NAXIS2  = ${nRows.toString().padStart(20)}",
            "PCOUNT  =                    0",
            "GCOUNT  =                    1",
            "TIMESYS = 'TDB'",
            "TIMEUNIT= 'd'",
            "TUNIT1  = 'BJD - 2457000, days'",
            "BJDREFI =              2457000",
            "TFIELDS = ${(if (includeQualityColumn) 3 else 2).toString().padStart(20)}",
            "TTYPE1  = 'TIME    '",
            "TFORM1  = 'D       '",
            "TTYPE2  = 'PDCSAP_FLUX'",
            "TFORM2  = 'E       '"
        )
        if (includeQualityColumn) {
            extCards.add("TTYPE3  = 'QUALITY '")
            extCards.add("TFORM3  = 'J       '")
        }
        extCards.add("END")
        val extHeader = buildRawHeader(extCards)

        val dataBuf = ByteBuffer.allocate(nRows * rowBytes).order(ByteOrder.BIG_ENDIAN)
        for (i in 0 until nRows) {
            dataBuf.putDouble(1500.0 + i * 0.02)
            dataBuf.putFloat(10_000f)
            if (includeQualityColumn) {
                // Mark row 5 with non-zero quality bit so it must be filtered out
                dataBuf.putInt(if (i == 5) 128 else 0)
            }
        }
        return primaryHeader + extHeader + dataBuf.array().copyOf(2880)
    }
}
