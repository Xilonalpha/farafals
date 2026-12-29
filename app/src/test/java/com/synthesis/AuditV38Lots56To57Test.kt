package com.synthesis

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.gson.JsonParser
import com.synthesis.data.local.UserApiKeysStore
import com.synthesis.data.local.dao.AnomalyDao
import com.synthesis.data.local.dao.DiscoveryDao
import com.synthesis.data.local.dao.EvidenceNodeDao
import com.synthesis.data.local.dao.HypothesisDao
import com.synthesis.data.local.dao.InvestigationDao
import com.synthesis.data.local.dao.ObservationDao
import com.synthesis.data.remote.api.ArxivApi
import com.synthesis.data.remote.api.CernApi
import com.synthesis.data.remote.api.CopernicusApi
import com.synthesis.data.remote.api.CrossRefApi
import com.synthesis.data.remote.api.ExoplanetArchiveApi
import com.synthesis.data.remote.api.GaiaApi
import com.synthesis.data.remote.api.GbifApi
import com.synthesis.data.remote.api.JplCadApi
import com.synthesis.data.remote.api.JplHorizonsApi
import com.synthesis.data.remote.api.MastExoApi
import com.synthesis.data.remote.api.NasaApi
import com.synthesis.data.remote.api.NasaEonetApi
import com.synthesis.data.remote.api.NasaPowerApi
import com.synthesis.data.remote.api.NcbiVirusApi
import com.synthesis.data.remote.api.NoaaApi
import com.synthesis.data.remote.api.NoaaSwpcApi
import com.synthesis.data.remote.api.OpenAlexApi
import com.synthesis.data.remote.api.OpenMeteoApi
import com.synthesis.data.remote.api.OpenMeteoMarineApi
import com.synthesis.data.remote.api.PubMedApi
import com.synthesis.data.remote.api.SentinelApi
import com.synthesis.data.remote.api.SimbadTapApi
import com.synthesis.data.remote.api.UsgsApi
import com.synthesis.data.remote.api.VizieRTapApi
import com.synthesis.data.remote.api.WorldBankApi
import com.synthesis.data.remote.dto.PubMedESearchResponse
import com.synthesis.data.remote.dto.PubMedESearchResult
import com.synthesis.data.remote.dto.PubMedESummaryResponse
import com.synthesis.data.repository.SynthesisRepository
import com.synthesis.data.repository.exoplanet.PublicSpectralDatasetRegistry
import com.synthesis.domain.model.exoplanet.ActiveTelescopeTelemetry
import com.synthesis.domain.model.exoplanet.MastBatchJob
import com.synthesis.domain.model.exoplanet.MastObservationTarget
import com.synthesis.domain.model.exoplanet.RealTelemetryPoint
import com.synthesis.domain.model.exoplanet.RetrievedPlanetarySpectrum
import com.synthesis.domain.model.exoplanet.SpectralDataOrigin
import com.synthesis.domain.model.exoplanet.SpectralDataPoint
import com.synthesis.domain.model.exoplanet.SpectralObservableType
import com.synthesis.domain.model.exoplanet.TelemetryDataOrigin
import com.synthesis.domain.model.exoplanet.TessSurveyScoutStatus
import com.synthesis.service.PlanetarySpectralAnomalyService
import com.synthesis.service.StellarTemplateLibraryService
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.lang.reflect.Proxy
import java.time.Instant
import java.util.TimeZone
import kotlin.math.abs

/**
 * Regression test suite for Audit v38 Lots 56–57 (items 546–566).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AuditV38Lots56To57Test {

    private inline fun <reified T> stubInterface(): T {
        return Proxy.newProxyInstance(
            T::class.java.classLoader,
            arrayOf(T::class.java)
        ) { _, method, _ ->
            throw UnsupportedOperationException("Unexpected call to ${T::class.java.simpleName}.${method.name}")
        } as T
    }

    private fun buildRepository(
        pubMedApi: PubMedApi = stubInterface(),
        crossRefApi: CrossRefApi = stubInterface(),
        openAlexApi: OpenAlexApi = stubInterface(),
        jplHorizonsApi: JplHorizonsApi = stubInterface()
    ): SynthesisRepository {
        val context: Context = ApplicationProvider.getApplicationContext()
        return SynthesisRepository(
            investigationDao = stubInterface<InvestigationDao>(),
            observationDao = stubInterface<ObservationDao>(),
            anomalyDao = stubInterface<AnomalyDao>(),
            hypothesisDao = stubInterface<HypothesisDao>(),
            evidenceNodeDao = stubInterface<EvidenceNodeDao>(),
            discoveryDao = stubInterface<DiscoveryDao>(),
            userApiKeysStore = UserApiKeysStore(context),
            nasaApi = stubInterface<NasaApi>(),
            usgsApi = stubInterface<UsgsApi>(),
            openMeteoApi = stubInterface<OpenMeteoApi>(),
            nasaPowerApi = stubInterface<NasaPowerApi>(),
            pubMedApi = pubMedApi,
            arxivApi = stubInterface<ArxivApi>(),
            gaiaApi = stubInterface<GaiaApi>(),
            cernApi = stubInterface<CernApi>(),
            copernicusApi = stubInterface<CopernicusApi>(),
            gbifApi = stubInterface<GbifApi>(),
            sentinelApi = stubInterface<SentinelApi>(),
            ncbiVirusApi = stubInterface<NcbiVirusApi>(),
            worldBankApi = stubInterface<WorldBankApi>(),
            jplHorizonsApi = jplHorizonsApi,
            exoplanetArchiveApi = stubInterface<ExoplanetArchiveApi>(),
            mastExoApi = stubInterface<MastExoApi>(),
            simbadTapApi = stubInterface<SimbadTapApi>(),
            vizieRTapApi = stubInterface<VizieRTapApi>(),
            noaaSwpcApi = stubInterface<NoaaSwpcApi>(),
            nasaEonetApi = stubInterface<NasaEonetApi>(),
            openMeteoMarineApi = stubInterface<OpenMeteoMarineApi>(),
            jplCadApi = stubInterface<JplCadApi>(),
            crossRefApi = crossRefApi,
            openAlexApi = openAlexApi
        )
    }

    // ==================== LOT 56 (546–555) ====================

    @Test
    fun audit546_openMeteoHistoricalDataUsesArchiveHostAndEndpointFor1950Window() = runBlocking {
        var capturedRequest: Request? = null
        val archiveFixtureJson = """
            {
              "latitude": 44.43,
              "longitude": 26.10,
              "daily": {
                "time": ["1950-01-01", "1950-01-02"],
                "temperature_2m_max": [1.5, 2.1],
                "temperature_2m_min": [-4.2, -3.8],
                "precipitation_sum": [0.0, 1.2]
              }
            }
        """.trimIndent()

        val retrofit = Retrofit.Builder()
            .baseUrl("https://api.open-meteo.com/")
            .addConverterFactory(GsonConverterFactory.create())
            .callFactory { req ->
                capturedRequest = req
                object : okhttp3.Call {
                    override fun request(): Request = req
                    override fun execute(): Response = Response.Builder()
                        .request(req)
                        .protocol(Protocol.HTTP_1_1)
                        .code(200)
                        .message("OK")
                        .body(archiveFixtureJson.toResponseBody("application/json".toMediaType()))
                        .build()
                    override fun enqueue(responseCallback: okhttp3.Callback) {
                        responseCallback.onResponse(this, execute())
                    }
                    override fun cancel() {}
                    override fun isExecuted(): Boolean = true
                    override fun isCanceled(): Boolean = false
                    override fun timeout(): okio.Timeout = okio.Timeout.NONE
                    override fun clone(): okhttp3.Call = this
                }
            }
            .build()

        val api = retrofit.create(OpenMeteoApi::class.java)
        val resp = api.getHistoricalData(
            latitude = 44.43,
            longitude = 26.10,
            startDate = "1950-01-01",
            endDate = "1950-01-02"
        )

        val url = capturedRequest?.url
        assertNotNull("Expected Retrofit to execute archive request", url)
        assertEquals("archive-api.open-meteo.com", url!!.host)
        assertEquals("/v1/archive", url.encodedPath)
        assertEquals("1950-01-01", url.queryParameter("start_date"))
        assertEquals("1950-01-02", url.queryParameter("end_date"))
        assertEquals(2, resp.daily?.time?.size)
        assertEquals("1950-01-01", resp.daily?.time?.first())
    }

    @Test
    fun audit547_548_mastObservationTargetHasNoFabricatedCatalogDefaults() {
        val target = MastObservationTarget(
            id = "tic_unknown_01",
            targetName = "TIC 999000111",
            ticId = "999000111"
        )
        // 547: No fabricated TCE=1 or magnitude=10.0
        assertNull("TCE must default to null when unverified", target.tceNumber)
        assertNull("Estimated magnitude must default to null when unmeasured", target.estimatedMag)
        assertNull("Sector/quarter must default to null until resolved", target.sectorOrQuarter)
        assertNull("Mission must default to null until resolved", target.mission)
        // 548: No fabricated max priority, G/K spectral type, or live sync availability
        assertNull("Scientific priority must default to null", target.scientificPriority)
        assertNull("Spectral type must default to null", target.spectralType)
        assertFalse("isLiveSyncAvailable must default to false", target.isLiveSyncAvailable)
    }

    @Test
    fun audit549_550_extraterrestrialTelemetryDefaultsAndDistinctUnitsProvenance() {
        // 549: Minimal constructor of ActiveTelescopeTelemetry defaults isLiveConnected to false
        val minimalFeed = ActiveTelescopeTelemetry(
            telescopeName = "JWST",
            primaryAstrobiologyInstrument = "NIRSpec",
            currentTarget = "K2-18 b",
            status = "Unverified"
        )
        assertFalse("ActiveTelescopeTelemetry.isLiveConnected must default to false", minimalFeed.isLiveConnected)

        // 550: RealTelemetryPoint preserves explicit units, uncertainties, provenance, and observation vs model origin
        val jwstPoint = RealTelemetryPoint(
            wavelengthMicrons = 3.30,
            signalIntensity = 3110.0,
            isBiomarkerPeak = true,
            moleculeName = "CH4",
            signalUncertainty = 38.0,
            intensityUnit = "ppm (Rp/R*)²",
            provenanceSource = "Madhusudhan et al. 2023",
            dataOrigin = TelemetryDataOrigin.PUBLISHED_SUMMARY
        )
        val ramanPoint = RealTelemetryPoint(
            wavelengthMicrons = 1600.0,
            signalIntensity = 340.0,
            isBiomarkerPeak = true,
            moleculeName = "G-band",
            signalUncertainty = 15.0,
            intensityUnit = "Raman intensity (a.u.)",
            provenanceSource = "SHERLOC Synthetic Reference",
            dataOrigin = TelemetryDataOrigin.SYNTHETIC_MODEL
        )
        assertNotEquals(jwstPoint.intensityUnit, ramanPoint.intensityUnit)
        assertNotEquals(jwstPoint.dataOrigin, ramanPoint.dataOrigin)
        assertEquals(38.0, jwstPoint.signalUncertainty!!, 1e-9)
        assertEquals("Madhusudhan et al. 2023", jwstPoint.provenanceSource)
    }

    @Test
    fun audit551_pubMedExposesRetstartPaginationAndPreservesTotalHitCount() = runBlocking {
        var capturedRetmax = -1
        var capturedRetstart = -1
        val fakePubMed = object : PubMedApi {
            override suspend fun searchPubMed(
                db: String,
                term: String,
                retmax: Int,
                retstart: Int,
                retmode: String,
                sort: String
            ): PubMedESearchResponse {
                capturedRetmax = retmax
                capturedRetstart = retstart
                val ids = (1..retmax).map { (retstart + it + 39000000).toString() }
                return PubMedESearchResponse(
                    esearchResult = PubMedESearchResult(
                        count = "25",
                        retmax = retmax.toString(),
                        retstart = retstart.toString(),
                        idList = ids
                    )
                )
            }

            override suspend fun getArticleSummaries(db: String, ids: String, retmode: String): PubMedESummaryResponse {
                return PubMedESummaryResponse()
            }
        }

        val repo = buildRepository(pubMedApi = fakePubMed)
        val result = repo.fetchPubMedPapers(query = "exoplanet biosignature", retmax = 10, retstart = 10).getOrThrow()

        assertEquals(10, capturedRetmax)
        assertEquals(10, capturedRetstart)
        assertEquals(10, result.size)
        assertTrue(
            "PubMed normalizedData must disclose returned subset vs total count (25) and retstart",
            result.all { it.normalizedData.contains("10 returned of 25 total") && it.normalizedData.contains("retstart=10") }
        )
    }

    @Test
    fun audit552_553_554_crossRefAndOpenAlexDisclosePreprintsPaginationAndRankIndependentDoiId() = runBlocking {
        var crossRefRows = -1
        var crossRefOffset = -1
        var returnReversed = false

        val fakeCrossRef = object : CrossRefApi {
            override suspend fun searchWorks(query: String, rows: Int, offset: Int): com.google.gson.JsonObject {
                crossRefRows = rows
                crossRefOffset = offset
                val itemA = """{"DOI":"10.1038/s41586-023-06143-z","type":"journal-article","title":["Paper A"],"is-referenced-by-count":42,"issued":{"date-parts":[[2023]]}}"""
                val itemB = """{"DOI":"10.48550/arXiv.2401.00001","type":"posted-content","title":["Preprint B"],"issued":{"date-parts":[[2024]]}}"""
                val ordered = if (returnReversed) "[$itemB,$itemA]" else "[$itemA,$itemB]"
                val jsonStr = """{"message":{"total-results":30,"items":$ordered}}"""
                return JsonParser.parseString(jsonStr).asJsonObject
            }
        }

        var openAlexPerPage = -1
        var openAlexPage = -1
        val fakeOpenAlex = object : OpenAlexApi {
            override suspend fun searchWorks(search: String, perPage: Int, page: Int): com.google.gson.JsonObject {
                openAlexPerPage = perPage
                openAlexPage = page
                val jsonStr = """
                    {
                      "meta": {"count": 30},
                      "results": [
                        {
                          "id": "https://openalex.org/W1001",
                          "title": "Preprint Study",
                          "type": "preprint",
                          "primary_location": {"source": {"type": "repository"}},
                          "publication_year": 2024
                        }
                      ]
                    }
                """.trimIndent()
                return JsonParser.parseString(jsonStr).asJsonObject
            }
        }

        val repo = buildRepository(crossRefApi = fakeCrossRef, openAlexApi = fakeOpenAlex)

        // First ordering
        val firstOrder = repo.fetchCrossRefWorks(query = "k2-18b", rows = 8, offset = 8).getOrThrow()
        // Reversed ordering (same DOIs at swapped ranks)
        returnReversed = true
        val reversedOrder = repo.fetchCrossRefWorks(query = "k2-18b", rows = 8, offset = 8).getOrThrow()

        // 553: Pagination forwarded and total=30 preserved
        assertEquals(8, crossRefRows)
        assertEquals(8, crossRefOffset)
        assertTrue(firstOrder.all { it.normalizedData.contains("2 returned of 30 total") && it.normalizedData.contains("offset=8") })

        // 552: Preprint (posted-content) explicitly marked NOT_PEER_REVIEWED_PREPRINT
        val preprintEntity = firstOrder.first { it.rawData.contains("arxiv.2401.00001") }
        assertTrue(
            "CrossRef posted-content must be explicitly flagged as not peer-reviewed preprint",
            preprintEntity.normalizedData.contains("NOT_PEER_REVIEWED_PREPRINT")
        )

        // 554: Reordering results keeps exact same canonical DOI ID for each work
        val idByDoiFirst = firstOrder.associateBy({ it.rawData }, { it.id })
        val idByDoiReversed = reversedOrder.associateBy({ it.rawData }, { it.id })
        assertEquals(idByDoiFirst, idByDoiReversed)
        assertTrue(
            "Canonical DOI ID must be deterministic and normalized (no rank suffix)",
            idByDoiFirst.values.all { it.startsWith("crossref_10.") }
        )

        // 552 & 553 for OpenAlex
        val oaResults = repo.fetchOpenAlexWorks(query = "exoplanet", perPage = 10, page = 2).getOrThrow()
        assertEquals(10, openAlexPerPage)
        assertEquals(2, openAlexPage)
        assertEquals(1, oaResults.size)
        assertTrue(oaResults.first().normalizedData.contains("NOT_PEER_REVIEWED_PREPRINT"))
        assertTrue(oaResults.first().normalizedData.contains("1 returned of 30 total"))
        assertTrue(oaResults.first().normalizedData.contains("page=2"))
    }

    @Test
    fun audit555_jplHorizonsForwardsExplicitTimeWindowsStepAndEphemType() = runBlocking {
        data class HorizonsCall(
            val command: String,
            val center: String,
            val ephemType: String,
            val startTime: String?,
            val stopTime: String?,
            val stepSize: String?,
            val csvFormat: String?,
        )
        val recordedCalls = mutableListOf<HorizonsCall>()

        val fakeHorizons = object : JplHorizonsApi {
            override suspend fun streamEphemeris(
                command: String, center: String, ephemType: String, startTime: String, stopTime: String, stepSize: String,
                timeType: String?, calendar: String?, timeDigits: String?,
            ): okhttp3.ResponseBody = error("The legacy JSON compatibility test must not use the streamed API")

            override suspend fun getEphemeris(
                command: String,
                center: String,
                makeEphem: String,
                ephemType: String,
                startTime: String?,
                stopTime: String?,
                stepSize: String?,
                objData: String,
                csvFormat: String?,
                format: String
            ): com.google.gson.JsonObject {
                recordedCalls += HorizonsCall(command, center, ephemType, startTime, stopTime, stepSize, csvFormat)
                // Request/response contract fixtures; not observations or orbital measurements.
                val row = if (ephemType == "OBSERVER") {
                    "2025-Jan-01 00:00, , , 01 23 45.67, +12 34 56.7,"
                } else {
                    "2461192.500000000, A.D. 2026-Jun-01 00:00:00.0000, 0.1, 0.2, 0.3,"
                }
                val jsonStr = """{"result":"Header\n${'$'}${'$'}SOE\n$row\n${'$'}${'$'}EOE\nFooter"}"""
                return JsonParser.parseString(jsonStr).asJsonObject
            }
        }

        val repo = buildRepository(jplHorizonsApi = fakeHorizons)
        val firstWindow = repo.fetchJplEphemeris(
            target = "499",
            startTime = "2025-01-01",
            endTime = "2025-01-05",
            stepSize = "1 d",
            ephemType = "OBSERVER"
        ).getOrThrow()
        val secondWindow = repo.fetchJplEphemeris(
            target = "499",
            startTime = "2026-06-01",
            endTime = "2026-06-10",
            stepSize = "6 h",
            ephemType = "VECTORS"
        ).getOrThrow()

        assertEquals(2, recordedCalls.size)
        assertTrue(recordedCalls.all { it.csvFormat == "YES" })
        assertEquals("'2025-01-01'", recordedCalls[0].startTime)
        assertEquals("'2025-01-05'", recordedCalls[0].stopTime)
        assertEquals("'1 d'", recordedCalls[0].stepSize)
        assertEquals("OBSERVER", recordedCalls[0].ephemType)

        assertEquals("'2026-06-01'", recordedCalls[1].startTime)
        assertEquals("'2026-06-10'", recordedCalls[1].stopTime)
        assertEquals("'6 h'", recordedCalls[1].stepSize)
        assertEquals("VECTORS", recordedCalls[1].ephemType)

        assertTrue(firstWindow.first().normalizedData.contains("2025-Jan-01 00:00"))
        assertTrue(secondWindow.first().normalizedData.contains("VECTORS"))
        assertEquals(0L, firstWindow.first().timestamp)
        assertEquals(0L, secondWindow.first().timestamp)
        assertTrue(firstWindow.first().normalizedData.contains("EVENT_TIME_UNKNOWN"))
        assertTrue(secondWindow.first().normalizedData.contains("EVENT_TIME_UNKNOWN"))
    }

    // ==================== LOT 57 (556–566) ====================

    @Test
    fun audit556_mandelAgolTransitHasSmoothIngressAndLimbDarkeningSensitivity() {
        val service = StellarTemplateLibraryService()
        val transit = service.getAllTemplates().first { it.id == "planetary_transit_mandel_agol" }

        val uniformDisk = transit.generateCurve(
            numPoints = 401,
            customDepthPpm = 10_000.0,
            customDurationPhase = 0.20,
            limbDarkeningU1 = 0.0,
            limbDarkeningU2 = 0.0
        )
        val limbDarkened = transit.generateCurve(
            numPoints = 401,
            customDepthPpm = 10_000.0,
            customDurationPhase = 0.20,
            limbDarkeningU1 = 0.6,
            limbDarkeningU2 = 0.2
        )

        // Must have intermediate ingress points strictly between baseline (1.0) and full transit minimum (not a box!)
        val minUniform = uniformDisk.minOf { it.normalizedFlux }
        val ingressPoints = uniformDisk.filter { it.normalizedFlux > minUniform + 1e-4 && it.normalizedFlux < 1.0 - 1e-4 }
        assertTrue("Transit must exhibit intermediate ingress/egress flux points, not a rectangular box", ingressPoints.size >= 4)

        // Stronger limb darkening makes central transit deeper than uniform disk for equal mean depth
        val centerUniform = uniformDisk.minBy { abs(it.phase) }.normalizedFlux
        val centerLimbDark = limbDarkened.minBy { abs(it.phase) }.normalizedFlux
        assertTrue(
            "Limb darkening (u1=0.6, u2=0.2) must deepen transit center relative to uniform disk (u1=0, u2=0)",
            centerLimbDark < centerUniform - 1e-4
        )
    }

    @Test
    fun audit557_davenportFlareHasContinuousRiseAndBiExponentialDecayWithoutAbruptCutoff() {
        val service = StellarTemplateLibraryService()
        val flare = service.getAllTemplates().first { it.id == "stellar_flare_davenport" }

        val curve = flare.generateCurve(
            numPoints = 1001,
            customDepthPpm = 100_000.0,
            customDurationPhase = 0.20
        )

        // Rise phase exists strictly before phase = 0 (continuous polynomial rise, not instant jump)
        val risePoints = curve.filter { it.phase < 0.0 && it.normalizedFlux > 1.0 + 1e-4 && it.normalizedFlux < 1.1 - 1e-4 }
        assertTrue("Davenport flare must have a continuous rise phase before peak (phase < 0)", risePoints.size >= 10)

        // No discontinuous jump anywhere along adjacent samples (including peak at t=0 and tail past effectiveDurPhase)
        val maxStep = curve.zipWithNext().maxOf { (a, b) -> abs(b.normalizedFlux - a.normalizedFlux) }
        assertTrue("Flare curve must be continuous without jump discontinuities (maxStep=$maxStep)", maxStep < 0.02)

        // Verify bi-exponential decay matches Davenport 2014 formula at t = 2 (phase = 2 * tHalf = 0.10)
        val tHalf = 0.20 / 4.0
        val sampleAtT2 = curve.minBy { abs(it.phase - 2.0 * tHalf) }
        val expectedAtT2 = 1.0 + 0.1 * (0.6890 * kotlin.math.exp(-1.600 * 2.0) + 0.3110 * kotlin.math.exp(-0.2783 * 2.0))
        assertEquals(expectedAtT2, sampleAtT2.normalizedFlux, 1e-3)

        // Tail past phase = effectiveDurPhase (=0.20) decays smoothly (> 1.0), not abruptly cut to 1.0
        val tailSample = curve.minBy { abs(it.phase - 0.25) }
        assertTrue("Flare decay tail must remain smoothly above 1.0 without abrupt truncation", tailSample.normalizedFlux > 1.001)
    }

    @Test
    fun audit558_559_560_byDraRrLyraeAndPaczynskiFollowDistinctAstrophysicalLaws() {
        val service = StellarTemplateLibraryService()
        val all = service.getAllTemplates().associateBy { it.id }

        // 558: BY Dra varies smoothly outside central window (|phase| > 0.2)
        val byDra = all.getValue("starspot_rotational_bydra").generateCurve(numPoints = 201, customDepthPpm = 20_000.0)
        val outsideWindow = byDra.filter { abs(it.phase) > 0.2 }.map { it.normalizedFlux }
        assertTrue(
            "BY Dra rotational modulation must vary sinusoidally outside the central window",
            outsideWindow.max() - outsideWindow.min() > 0.005
        )

        // 559: RR Lyrae has asymmetric rise time (< 0.25) vs fall time (> 0.70)
        val rrLyrae = all.getValue("pulsating_rr_lyrae").generateCurve(numPoints = 401, customDepthPpm = 50_000.0)
        val peakIdx = rrLyrae.indices.maxBy { rrLyrae[it].normalizedFlux }
        val riseSpan = rrLyrae[peakIdx].phase - rrLyrae.first().phase
        val fallSpan = rrLyrae.last().phase - rrLyrae[peakIdx].phase
        assertTrue("RR Lyrae rise time ($riseSpan) must be significantly shorter than fall time ($fallSpan)", riseSpan < 0.25 && fallSpan > 0.70)

        // 560: Paczyński microlensing amplifies flux strictly > 1.0 for all finite u > 0 and rejects u0 <= 0
        val paczynski = all.getValue("gravitational_microlensing_paczynski")
        val microCurve = paczynski.generateCurve(
            numPoints = 201,
            customDepthPpm = 1_500_000.0, // 2.5x peak magnification allowed for amplification models
            customDurationPhase = 0.20,
            paczynskiU0 = 0.4
        )
        assertTrue("Paczyński microlensing flux must amplify > 1.0 for all finite u > 0", microCurve.all { it.normalizedFlux > 1.0 })
        assertEquals(2.5, microCurve.maxOf { it.normalizedFlux }, 1e-3)

        try {
            paczynski.generateCurve(numPoints = 50, paczynskiU0 = 0.0)
            fail("Paczyński must reject u0 <= 0")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
    }

    @Test
    fun audit561_562_templateCurveValidatesNumPointsDepthAndDurationStrictly() {
        val service = StellarTemplateLibraryService()
        val transit = service.getAllTemplates().first { it.id == "planetary_transit_mandel_agol" }
        val flare = service.getAllTemplates().first { it.id == "stellar_flare_davenport" }

        // 561: numPoints = 0 and 1 must throw; numPoints = 2 must succeed without NaN
        for (badN in listOf(0, 1)) {
            try {
                transit.generateCurve(numPoints = badN)
                fail("Expected IllegalArgumentException for numPoints=$badN")
            } catch (_: IllegalArgumentException) {
                // Expected
            }
        }
        val twoPts = transit.generateCurve(numPoints = 2)
        assertEquals(2, twoPts.size)
        assertTrue(twoPts.all { it.phase.isFinite() && it.normalizedFlux.isFinite() })

        // 562: Absorption depth > 1e6 ppm, zero duration, and NaN must be rejected
        try {
            transit.generateCurve(customDepthPpm = 1_500_000.0)
            fail("Absorption template must reject depth > 1,000,000 ppm")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
        try {
            transit.generateCurve(customDurationPhase = 0.0)
            fail("Template must reject duration == 0.0")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
        try {
            transit.generateCurve(customDepthPpm = Double.NaN)
            fail("Template must reject NaN depth")
        } catch (_: IllegalArgumentException) {
            // Expected
        }
        // Separate rule for amplification: > 1e6 ppm (> 100% brightening) is physically valid for flares
        val superFlare = flare.generateCurve(numPoints = 51, customDepthPpm = 2_000_000.0, customDurationPhase = 0.15)
        assertTrue("Superflare amplification > 1e6 ppm must be allowed", superFlare.maxOf { it.normalizedFlux } > 2.5)
    }

    @Test
    fun audit563_564_spectralPointNullableResolutionAndEmissionVsSyntheticProvenanceWarnings() {
        // 563: Missing instrumental resolution defaults to null, never fabricated R = 100
        val pt = SpectralDataPoint(wavelengthMicrons = 4.30, fluxOrDepthPpm = 22100.0, uncertaintyPpm = 38.0)
        assertNull("resolutionR must default to null when instrumental metadata is absent", pt.resolutionR)

        // 564: Synthetic emission spectrum compared against published transmission benchmark must preserve provenance & emit comparability warnings
        val anomalyService = PlanetarySpectralAnomalyService(
            registry = PublicSpectralDatasetRegistry(),
            exoplanetArchiveApi = stubInterface()
        )
        val syntheticEmission = RetrievedPlanetarySpectrum(
            id = "sim_wasp39b_emission",
            targetName = "WASP-39 b",
            hostStar = "WASP-39",
            instrumentFacility = "Forward Radiative Model",
            spectralPoints = listOf(
                SpectralDataPoint(2.7, 21800.0, 35.0),
                SpectralDataPoint(4.3, 22100.0, 40.0)
            ),
            dataOrigin = SpectralDataOrigin.SYNTHETIC_MODEL,
            observableType = SpectralObservableType.EMISSION_CONTRAST_PPM,
            observableUnit = "ppm (Fp/F*)",
            provenanceSource = "Synthetic Thermal Grid v1"
        )
        val comparison = anomalyService.compareAgainstPublicRegistry(
            retrievedSpectrum = syntheticEmission,
            requestedBenchmarkId = "wasp39b_jwst_ers"
        )
        assertNotNull("Expected explicit comparabilityWarning for synthetic + emission mismatch", comparison.comparabilityWarning)
        assertTrue(
            "Warning must flag SYNTHETIC_MODEL origin",
            comparison.comparabilityWarning!!.contains("SYNTHETIC_MODEL")
        )
        assertTrue(
            "Warning must flag EMISSION_CONTRAST_PPM vs TRANSMISSION_DEPTH_PPM mismatch",
            comparison.comparabilityWarning!!.contains("EMISSION_CONTRAST_PPM") &&
                comparison.comparabilityWarning!!.contains("TRANSMISSION_DEPTH_PPM")
        )
    }

    @Test
    fun audit565_mastBatchJobDoesNotDefaultToHardcodedSector14() {
        val jobWithoutSector = MastBatchJob(
            id = "job_tic_other",
            targetName = "TIC 441420236"
        )
        assertNull("MastBatchJob.sectorOrQuarter must default to null until resolved from archive", jobWithoutSector.sectorOrQuarter)

        val jobSector61 = MastBatchJob(
            id = "job_tic_s61",
            targetName = "TIC 441420236",
            sectorOrQuarter = "Sector 61"
        )
        assertEquals("Sector 61", jobSector61.sectorOrQuarter)
    }

    @Test
    fun audit566_tessSurveyScoutStatusFormatsTrueUtcAndHandlesFutureTimestampsExplicitly() {
        val originalTz = TimeZone.getDefault()
        try {
            // Force non-UTC JVM timezone (Europe/Rome = UTC+1 in winter / UTC+2 in summer)
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/Rome"))
            val fixedRunMs = Instant.parse("2026-07-15T10:30:00Z").toEpochMilli()
            val status = TessSurveyScoutStatus(
                isPeriodicEnabled = true,
                lastRunTimestampMs = fixedRunMs,
                lastRunStatus = "OK",
                totalStarsEvaluated = 12,
                discoveriesCount = 1,
                lastDiscoveredTic = "TIC 12345"
            )

            // > 24h later: must format as 10:30 UTC (NOT 12:30 UTC from Europe/Rome CEST!)
            val laterMs = Instant.parse("2026-07-18T10:30:00Z").toEpochMilli()
            val formattedPast = status.formatLastRunAt(nowMs = laterMs)
            assertEquals("15 Jul, 10:30 UTC", formattedPast)

            // Future timestamp relative to nowMs: must NOT display "Chiar acum"
            val earlierNowMs = Instant.parse("2026-07-15T09:00:00Z").toEpochMilli()
            val formattedFuture = status.formatLastRunAt(nowMs = earlierNowMs)
            assertFalse("Future timestamp must never be displayed as 'Chiar acum'", formattedFuture == "Chiar acum")
            assertTrue(
                "Future timestamp must explicitly disclose future status in UTC",
                formattedFuture.contains("Timestamp viitor") && formattedFuture.contains("10:30 UTC")
            )
        } finally {
            TimeZone.setDefault(originalTz)
        }
    }
}
