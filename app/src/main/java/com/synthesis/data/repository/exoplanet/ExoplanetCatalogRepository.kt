package com.synthesis.data.repository.exoplanet

import com.synthesis.data.remote.api.ExoplanetArchiveApi
import com.synthesis.data.repository.xilon.PureTicCatalogRepository
import com.synthesis.domain.model.ExoplanetCandidate
import com.synthesis.domain.model.ExoplanetCatalogSource
import com.synthesis.domain.model.TfopwgDisposition
import com.synthesis.engine.physics.AstrophysicsConstants
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.pow
import kotlin.math.sqrt

@Singleton
class ExoplanetCatalogRepository @Inject constructor(
    private val exoplanetArchiveApi: ExoplanetArchiveApi,
    private val pureTicCatalogRepo: PureTicCatalogRepository
) {
    private val referenceNasaCatalog: List<ExoplanetCandidate> = listOf(
        ExoplanetCandidate(
            toiId = "TOI-700 d",
            ticId = "TIC 150428135",
            disposition = TfopwgDisposition.CONFIRMED,
            catalogSource = ExoplanetCatalogSource.PHL_HABITABLE,
            orbitalPeriodDays = 37.423457, // NASA pscomppars 2026-12-18
            transitDurationHours = 3.21,
            transitDepthPpm = 624.0,
            planetRadiusEarth = 1.144,
            planetMassEarth = null,
            insolationEarthFlux = 0.86,
            equilibriumTempK = 268.8,
            stellarTessMagnitude = 10.91,
            stellarDistancePc = 31.13,
            stellarEffTempK = 3480.0,
            stellarRadiusSun = 0.42,
            createdDate = "2020-01-06",
            lastUpdated = "2026-12",
            worthInvestigatingScore = 0.98f,
            earthSimilarityIndex = 0.93f,
            isInHabitableZone = true,
            isUnvettedCandidate = false,
            anomalyType = "Habitable Zone Terrestrial World (Gilbert et al. 2020)",
            discoveryMethod = "TESS Transit Photometry & Spitzer Validation",
            scoreReasoning = listOf(
                "Planeta terestră confirmată în Zona Locuibilă (1.14 R⊕, 0.86 S⊕, adâncime ~624 ppm).",
                "Validată cu telescopul spațial Spitzer (Gilbert et al. 2020, AJ 160, 116)."
            ),
            discoveryYear = 2020
        ),
        ExoplanetCandidate(
            toiId = "TOI-700 e",
            ticId = "TIC 150428135",
            disposition = TfopwgDisposition.CONFIRMED,
            catalogSource = ExoplanetCatalogSource.PHL_HABITABLE,
            orbitalPeriodDays = 27.810124, // NASA pscomppars 2026-12-18
            transitDurationHours = 2.65,
            transitDepthPpm = 433.0,
            planetRadiusEarth = 0.953,
            planetMassEarth = null,
            insolationEarthFlux = 1.27,
            equilibriumTempK = 295.0,
            stellarTessMagnitude = 10.91,
            stellarDistancePc = 31.13,
            stellarEffTempK = 3480.0,
            stellarRadiusSun = 0.42,
            createdDate = "2023-01-10",
            lastUpdated = "2026-12",
            worthInvestigatingScore = 0.96f,
            earthSimilarityIndex = 0.91f,
            isInHabitableZone = true,
            isUnvettedCandidate = false,
            anomalyType = "Optimistic Habitable Zone Rocky Planet (Gilbert et al. 2023)",
            discoveryMethod = "TESS Extended Mission Photometry",
            scoreReasoning = listOf(
                "A doua planetă din Zona Locuibilă a sistemului TOI-700 (0.95 R⊕, adâncime ~433 ppm)."
            ),
            discoveryYear = 2023
        ),
        ExoplanetCandidate(
            toiId = "TOI-1895.01",
            ticId = "TIC 384159646",
            disposition = TfopwgDisposition.PC,
            catalogSource = ExoplanetCatalogSource.TESS,
            orbitalPeriodDays = 748.0739416, // NASA toi 2026-12-18
            transitDurationHours = 11.8,
            transitDepthPpm = 4065.0,
            planetRadiusEarth = 9.53,
            planetMassEarth = null,
            insolationEarthFlux = 1.18,
            equilibriumTempK = 266.0,
            stellarTessMagnitude = 9.76,
            stellarDistancePc = 205.12,
            stellarEffTempK = 6762.0,
            stellarRadiusSun = 1.37,
            createdDate = "2021-05-14",
            lastUpdated = "2026-12",
            worthInvestigatingScore = 0.90f,
            earthSimilarityIndex = 0.56f,
            isInHabitableZone = true,
            isUnvettedCandidate = true,
            anomalyType = "Candidat TOI Perioadă Lungă (P = 748.07 d, ~0.85 R_J)",
            discoveryMethod = "TESS Planet Hunters Single-Transit Recovery",
            scoreReasoning = listOf(
                "Candidat gigant temperat (0.85 R_J, F2V la 205 pc) oficial NASA TOI neconfirmat încă în pscomppars."
            ),
            discoveryYear = 2021
        ),
        ExoplanetCandidate(
            toiId = "K2-18 b",
            ticId = "TIC 388804061",
            disposition = TfopwgDisposition.CONFIRMED,
            catalogSource = ExoplanetCatalogSource.KEPLER,
            orbitalPeriodDays = 32.939623, // NASA pscomppars 2026-12-18
            transitDurationHours = 2.68,
            transitDepthPpm = 2850.0,
            planetRadiusEarth = 2.61,
            planetMassEarth = 8.63,
            insolationEarthFlux = 1.01,
            equilibriumTempK = 255.0,
            stellarTessMagnitude = 11.95,
            stellarDistancePc = 38.07,
            stellarEffTempK = 3457.0,
            stellarRadiusSun = 0.44,
            createdDate = "2015-08-01",
            lastUpdated = "2026-12",
            worthInvestigatingScore = 0.99f,
            earthSimilarityIndex = 0.73f,
            isInHabitableZone = true,
            isUnvettedCandidate = false,
            anomalyType = "Sub-Neptune Temperate • JWST CH4 & CO2 Detected (Madhusudhan et al. 2023)",
            discoveryMethod = "Kepler K2 & JWST NIRSpec/NIRISS Transmission Spectroscopy",
            scoreReasoning = listOf(
                "Spectru JWST publicat cu detecții de CH4 și CO2 în atmosferă bogată în H2 (Madhusudhan et al. 2023)."
            ),
            discoveryYear = 2015
        ),
        ExoplanetCandidate(
            toiId = "LHS 1140 b",
            ticId = "TIC 92226327",
            disposition = TfopwgDisposition.CONFIRMED,
            catalogSource = ExoplanetCatalogSource.PHL_HABITABLE,
            orbitalPeriodDays = 24.73723, // NASA pscomppars 2026-12-18
            transitDurationHours = 2.1,
            transitDepthPpm = 5300.0,
            planetRadiusEarth = 1.73,
            planetMassEarth = 5.60,
            insolationEarthFlux = 0.43,
            equilibriumTempK = 226.0,
            stellarTessMagnitude = 11.42,
            stellarDistancePc = 14.99,
            stellarEffTempK = 3096.0,
            stellarRadiusSun = 0.21,
            createdDate = "2017-04-19",
            lastUpdated = "2026-12",
            worthInvestigatingScore = 0.97f,
            earthSimilarityIndex = 0.82f,
            isInHabitableZone = true,
            isUnvettedCandidate = false,
            anomalyType = "Temperate Super-Earth / Candidate Ocean World (Cadieux et al. 2024)",
            discoveryMethod = "MEarth, TESS & JWST NIRISS",
            scoreReasoning = listOf(
                "Super-Pământ temperat la 15 pc; JWST NIRISS a exclus o atmosferă primordială bogată în H2 (Cadieux et al. 2024)."
            ),
            discoveryYear = 2017
        ),
        ExoplanetCandidate(
            toiId = "HIP 65426 b",
            ticId = "TIC 438702139",
            disposition = TfopwgDisposition.CONFIRMED,
            catalogSource = ExoplanetCatalogSource.CHEOPS_GAIA,
            orbitalPeriodDays = null, // NASA pscomppars 2026-12-18
            transitDurationHours = null,   // Directly imaged planet — does NOT transit
            transitDepthPpm = null,
            planetRadiusEarth = 16.2,      // ~1.45 R_J (Carter et al. 2023 JWST)
            planetMassEarth = 2256.0,      // ~7.1 M_J
            insolationEarthFlux = 0.002,
            equilibriumTempK = null,       // SYN-116: Radiative Teq at 92 AU is ~55 K; 1280 K is self-luminous effective temperature (internal cooling at ~14 Myr)
            effectiveTempK = 1280.0,
            stellarTessMagnitude = 6.98,
            stellarDistancePc = 107.5,
            stellarEffTempK = 8840.0,
            stellarRadiusSun = 1.77,
            createdDate = "2017-07-06",
            lastUpdated = "2026-12",
            worthInvestigatingScore = 0.91f,
            earthSimilarityIndex = 0.08f,
            isInHabitableZone = false,
            hzStatus = "OUTSIDE_HZ",
            isLocalSnapshot = true,
            isUnvettedCandidate = false,
            anomalyType = "Directly Imaged Young Super-Jupiter (Chauvin et al. 2017; JWST Carter et al. 2023)",
            discoveryMethod = "Direct Imaging (VLT/SPHERE & JWST NIRCam/MIRI)",
            scoreReasoning = listOf(
                "Descoperită în 2017 prin imagistică directă VLT/SPHERE la ~92 AU (perioadă indisponibilă în pscomppars).",
                "T_eff = 1280 K este temperatura efectivă auto-luminoasă (planetă tânără ~14 Myr), nu temperatura radiativă de echilibru (T_eq).",
                "Prima exoplanetă fotografiată direct de JWST (Carter et al. 2023)."
            ),
            discoveryYear = 2017
        ),
        ExoplanetCandidate(
            toiId = "Kepler-186 f",
            ticId = "TIC 268159861",
            disposition = TfopwgDisposition.CONFIRMED,
            catalogSource = ExoplanetCatalogSource.KEPLER,
            orbitalPeriodDays = 129.9441, // NASA pscomppars 2026-12-18
            transitDurationHours = 4.2,
            transitDepthPpm = 425.0,
            planetRadiusEarth = 1.17,
            planetMassEarth = null,
            insolationEarthFlux = 0.29,
            equilibriumTempK = 188.0,
            stellarTessMagnitude = 13.4,
            stellarDistancePc = 178.5,
            stellarEffTempK = 3755.0,
            stellarRadiusSun = 0.52,
            createdDate = "2014-04-17",
            lastUpdated = "2026-12",
            worthInvestigatingScore = 0.95f,
            earthSimilarityIndex = 0.64f,
            isInHabitableZone = true,
            isUnvettedCandidate = false,
            anomalyType = "First Earth-Size Planet in Habitable Zone (Quintana et al. 2014)",
            discoveryMethod = "NASA Kepler Space Telescope",
            scoreReasoning = listOf(
                "Prima exoplanetă de dimensiunea Pământului descoperită în zona locuibilă a unei alte stele."
            ),
            discoveryYear = 2014
        ),
        ExoplanetCandidate(
            toiId = "WASP-126 b (Benchmark)",
            ticId = "TIC 25155310",
            disposition = TfopwgDisposition.CONFIRMED,
            catalogSource = ExoplanetCatalogSource.CONFIRMED_BENCHMARK,
            orbitalPeriodDays = 3.28883, // NASA pscomppars 2026-12-18
            transitDurationHours = 3.44,
            transitDepthPpm = 6100.0,
            planetRadiusEarth = 10.76,
            planetMassEarth = 89.0,
            insolationEarthFlux = 410.0,
            equilibriumTempK = 1480.0,
            stellarTessMagnitude = 11.2,
            stellarDistancePc = 234.0,
            stellarEffTempK = 5800.0,
            stellarRadiusSun = 1.27,
            createdDate = "2016-05-01",
            lastUpdated = "2026-12",
            worthInvestigatingScore = 0.92f,
            earthSimilarityIndex = 0.09f,
            isInHabitableZone = false,
            isUnvettedCandidate = false,
            anomalyType = "TESS CVZ South Calibration Benchmark",
            discoveryMethod = "SuperWASP-South & TESS Sectors 1–13",
            scoreReasoning = listOf(
                "Etalon oficial de calibrare fotometrică Xilon în CVZ Sud."
            ),
            discoveryYear = 2016
        )
    )

    data class CatalogRefreshState(
        val lastFetchedMs: Long? = null,
        val lastError: String? = null,
        val isStale: Boolean = true,
        val liveCount: Int = 0
    )

    private val _remoteToiCandidates = MutableStateFlow<List<ExoplanetCandidate>>(emptyList())
    private val _refreshState = MutableStateFlow(CatalogRefreshState())
    val refreshState: kotlinx.coroutines.flow.StateFlow<CatalogRefreshState> = _refreshState

    fun getCandidatesFlow(): Flow<List<ExoplanetCandidate>> = combine(
        pureTicCatalogRepo.dynamicCatalogFlow,
        _remoteToiCandidates
    ) { pureList, remoteList ->
        val pureMapped = pureList.map { pureTicCatalogRepo.toExoplanetCandidate(it) }
        val taggedStatic = referenceNasaCatalog.map {
            val hz = AstrophysicsConstants.habitableZoneFluxStatus(it.insolationEarthFlux, it.stellarEffTempK)
            it.copy(isLocalSnapshot = true, photometricBand = "Catalog_Mag", tmag = null,
                hostStarTmag = null, planetMassEarth = null,
                earthSimilarityIndex = AstrophysicsConstants.radiusEquilibriumSimilarity(it.planetRadiusEarth, it.equilibriumTempK),
                isInHabitableZone = hz == "IN_HZ", hzStatus = hz)
        }
        // SYN-113: Prioritize live NASA TAP rows over static bundled snapshots on deduplication
        val livePure = pureMapped.filter { !it.isLocalSnapshot }
        val staticPure = pureMapped.filter { it.isLocalSnapshot }
        (remoteList + livePure + taggedStatic + staticPure).distinctBy {
            "${it.ticId.trim().uppercase()}_${it.toiId.trim().uppercase()}"
        }
    }

    suspend fun refreshAllData(): Boolean = withContext(Dispatchers.IO) {
        try {
            val query = "select top 25 toi,tid,tfopwg_disp,st_tmag,st_dist,st_rad,st_teff,pl_orbper,pl_trandep,pl_trandurh,pl_rade,pl_eqt,pl_insol from toi where pl_trandep > 0 order by toi desc"
            val rows = exoplanetArchiveApi.queryToiTable(query)
            val mapped = rows.mapNotNull { dto -> mapToiDtoToCandidate(dto) }
            val nowMs = System.currentTimeMillis()
            if (mapped.isEmpty()) {
                _refreshState.value = _refreshState.value.copy(
                    lastError = "No valid NASA TOI rows returned", isStale = true
                )
                return@withContext false
            }
            _remoteToiCandidates.value = mapped
            _refreshState.value = CatalogRefreshState(
                lastFetchedMs = nowMs,
                lastError = null,
                isStale = false,
                liveCount = mapped.size
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("ExoplanetCatalogRepo", "NASA TOI TAP refresh failed: ${e.message}")
            // SYN-114: Expose stale/error status explicitly instead of silent failure
            _refreshState.value = _refreshState.value.copy(
                lastError = e.message ?: e.javaClass.simpleName,
                isStale = true
            )
            false
        }
    }

    companion object {
        /**
         * Maps raw TFOPWG disposition string strictly without promoting null, FP, FA, or APC to PC.
         */
        fun parseTfopwgDisposition(raw: String?): TfopwgDisposition {
            val normalized = raw?.trim()?.uppercase()
            if (normalized.isNullOrBlank()) return TfopwgDisposition.UNKNOWN
            return when (normalized) {
                "CP" -> TfopwgDisposition.CP
                "KP" -> TfopwgDisposition.KP
                "CONFIRMED" -> TfopwgDisposition.CONFIRMED
                "PC" -> TfopwgDisposition.PC
                "APC" -> TfopwgDisposition.APC
                "FP" -> TfopwgDisposition.FP
                "FA" -> TfopwgDisposition.FA
                else -> TfopwgDisposition.UNKNOWN
            }
        }

        /**
         * Maps a NASA TOI table row to an ExoplanetCandidate.
         * Explicitly excludes False Positives (FP) and False Alarms (FA) from candidate lists.
         */
        fun mapToiDtoToCandidate(dto: com.synthesis.data.remote.dto.TessObjectOfInterestDto): ExoplanetCandidate? {
            val tid = dto.tid?.takeIf { it > 0 } ?: return null
            val toi = dto.toi?.takeIf { it.isFinite() && it > 0 } ?: return null
            val disp = parseTfopwgDisposition(dto.tfopwgDisp)
            // Audit Finding 02: Never turn False Positives (FP) or False Alarms (FA) into planet candidates.
            if (disp == TfopwgDisposition.FP || disp == TfopwgDisposition.FA) {
                return null
            }

            val dispLabel = dto.tfopwgDisp?.trim()?.uppercase()?.takeIf { it.isNotBlank() } ?: "UNKNOWN"
            val isConf = disp == TfopwgDisposition.CP || disp == TfopwgDisposition.KP || disp == TfopwgDisposition.CONFIRMED
            val isUnvetted = disp == TfopwgDisposition.PC || disp == TfopwgDisposition.APC

            // SYN-115: Separate UNKNOWN vs OUTSIDE_HZ vs IN_HZ and apply Teff-dependent Kopparapu flux limits when available
            val insol = dto.plInsol?.takeIf { it.isFinite() && it > 0.0 }
            val teff = dto.stTeff?.takeIf { it.isFinite() && it > 0.0 }
            val hzStatus = AstrophysicsConstants.habitableZoneFluxStatus(insol, teff)
            val isHz = hzStatus == "IN_HZ"

            val rEarth = dto.plRadE?.takeIf { it.isFinite() && it > 0.0 }
            val teq = dto.plEqt?.takeIf { it.isFinite() && it > 0.0 }
            val esi = AstrophysicsConstants.radiusEquilibriumSimilarity(rEarth, teq)

            val brightnessFactor = dto.stTmag?.takeIf { it.isFinite() }?.let { ((14.0 - it) / 8.0).coerceIn(0.0, 1.0).toFloat() }
            val score = (
                (if (brightnessFactor != null) 0.4f + 0.35f * brightnessFactor else 0.35f) +
                    if (isHz) 0.2f else 0f
                ).coerceIn(0.1f, 0.99f)

            return ExoplanetCandidate(
                toiId = "TOI-$toi",
                ticId = "TIC $tid",
                disposition = disp,
                catalogSource = ExoplanetCatalogSource.TESS,
                orbitalPeriodDays = dto.plOrbPer,
                transitDurationHours = dto.plTranDurH,
                transitDepthPpm = dto.plTranDep,
                planetRadiusEarth = rEarth,
                planetMassEarth = null,
                insolationEarthFlux = insol,
                equilibriumTempK = teq,
                stellarTessMagnitude = dto.stTmag,
                stellarDistancePc = dto.stDist,
                stellarEffTempK = dto.stTeff,
                stellarRadiusSun = dto.stRad,
                createdDate = "NASA-TAP",
                lastUpdated = "LIVE",
                worthInvestigatingScore = score,
                earthSimilarityIndex = esi,
                isInHabitableZone = isHz,
                hzStatus = hzStatus,
                isLocalSnapshot = false,
                isUnvettedCandidate = isUnvetted,
                anomalyType = "NASA TESS Object of Interest ($dispLabel)",
                discoveryMethod = "NASA Exoplanet Archive TAP Live Sync"
            )
        }
    }
}
