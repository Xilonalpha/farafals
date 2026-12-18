package com.synthesis.data.repository.exoplanet

import com.synthesis.data.remote.api.ExoplanetArchiveApi
import com.synthesis.data.remote.api.VizieRTapApi
import com.synthesis.domain.model.exoplanet.*
import com.synthesis.engine.exoplanet.AtmosphericTsmEngine
import com.synthesis.engine.exoplanet.ExoplanetCandidateFinder
import com.synthesis.engine.exoplanet.MonoTransitHunterEngine
import com.synthesis.engine.exoplanet.TtvInversionEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UnvettedHuntRepository @Inject constructor(
    private val monoTransitHunterEngine: MonoTransitHunterEngine,
    private val ttvInversionEngine: TtvInversionEngine,
    private val atmosphericTsmEngine: AtmosphericTsmEngine,
    private val exoplanetArchiveApi: ExoplanetArchiveApi,
    private val vizieRTapApi: VizieRTapApi
) {

    /**
     * Curated catalog of real TESS long-period / single-transit targets with verified TIC identifiers.
     */
    fun getCuratedMonoTransits(): List<MonoTransitCandidate> {
        return listOf(
            monoTransitHunterEngine.analyzeSingleTransit(
                ticId = "384159646",
                candidateName = "TOI-1895.01 (Long-Period TESS Candidate • Planet Hunters TESS)",
                sector = "s0012",
                epochBtjd = 1662.41,
                transitDurationHours = 11.8,
                transitDepthPpm = 4065.0,
                stellarTeffK = 6762.0,
                stellarRadiusSun = 1.37,
                stellarMassSun = 1.35,
                stellarDistancePc = 205.12,
                apparentMagV = 10.20
            ),
            monoTransitHunterEngine.analyzeSingleTransit(
                ticId = "27491137",
                candidateName = "TOI-2076 d (Young Multi-Planet Sub-Neptune • Osborn et al. 2022)",
                sector = "s0016",
                epochBtjd = 1748.69,
                transitDurationHours = 4.32,
                transitDepthPpm = 1180.0,
                stellarTeffK = 5187.0,
                stellarRadiusSun = 0.76,
                stellarMassSun = 0.82,
                stellarDistancePc = 41.9,
                apparentMagV = 9.14
            ),
            monoTransitHunterEngine.analyzeSingleTransit(
                ticId = "307958020",
                candidateName = "TOI-4633 c / Percival (Habitable-Zone Binary Host • Eisner et al. 2024)",
                sector = "s0014",
                epochBtjd = 1683.15,
                transitDurationHours = 16.2,
                transitDepthPpm = 780.0,
                stellarTeffK = 5800.0,
                stellarRadiusSun = 1.05,
                stellarMassSun = 1.04,
                stellarDistancePc = 95.2,
                apparentMagV = 8.95
            ),
            monoTransitHunterEngine.analyzeSingleTransit(
                ticId = "298663873",
                candidateName = "TOI-2180 b (Planet Hunters Single-Transit Giant • Dalba et al. 2022)",
                sector = "s0019",
                epochBtjd = 1830.8,
                transitDurationHours = 24.08,
                transitDepthPpm = 4748.0,
                stellarTeffK = 5695.0,
                stellarRadiusSun = 1.636,
                stellarMassSun = 1.111,
                stellarDistancePc = 116.3,
                apparentMagV = 9.16
            )
        )
    }

    /**
     * Curated real systems exhibiting major Transit Timing Variations (TTVs):
     * - TOI-216 b (Dawson et al. 2019/2021, AJ 161, 161): 2:1 MMR with TOI-216 c, super-period ~1,620 d, amplitude ~3,000 min (~2.1 d).
     * - Kepler-19 b (Ballard et al. 2011, ApJ 743, 200): sinusoidal TTV super-period ~316 d, amplitude ~5.0 min.
     * Epochs below are sampled along each system's published sinusoidal O-C ephemeris model for analytical TTV inversion.
     */
    fun getCuratedTtvSystems(): List<TtvCompanionAnalysis> {
        val toi216Transits = listOf(
            TtvObservedTransit(0, 1325.328, 0.0, 1.5),
            TtvObservedTransit(11, 1514.781, 1999.2, 1.5),
            TtvObservedTransit(22, 1703.528, 2981.1, 1.5),
            TtvObservedTransit(33, 1891.220, 2445.6, 1.5),
            TtvObservedTransit(44, 2078.049, 665.7, 1.5),
            TtvObservedTransit(55, 2264.642, -1454.1, 1.5),
            TtvObservedTransit(66, 2451.750, -2832.6, 1.5),
            TtvObservedTransit(77, 2639.858, -2770.2, 1.5),
            TtvObservedTransit(88, 2828.944, -1298.4, 1.5)
        )

        val toi216 = ttvInversionEngine.analyzeTtvResiduals(
            candidateName = "TOI-216 b (2:1 MMR cu TOI-216 c • Model Ephemeris Dawson et al. 2021)",
            primaryPeriodDays = 17.0968,
            primaryRadiusEarth = 8.0,
            stellarMassSun = 0.77,
            stellarRadiusSun = 0.75,
            stellarTeffK = 5026.0,
            observedTransits = toi216Transits
        )

        val kepler19Transits = listOf(
            TtvObservedTransit(0, 164.468, 0.0, 1.0),
            TtvObservedTransit(5, 210.906, 3.99, 1.0),
            TtvObservedTransit(10, 257.341, 4.81, 1.0),
            TtvObservedTransit(15, 303.774, 1.82, 1.0),
            TtvObservedTransit(20, 350.206, -2.62, 1.0),
            TtvObservedTransit(25, 396.640, -4.98, 1.0),
            TtvObservedTransit(30, 443.076, -3.39, 1.0),
            TtvObservedTransit(35, 489.514, 0.90, 1.0),
            TtvObservedTransit(40, 535.951, 4.46, 1.0)
        )

        val kepler19 = ttvInversionEngine.analyzeTtvResiduals(
            candidateName = "Kepler-19 b (Model O-C ~5 min / 316 d • Ballard et al. 2011)",
            primaryPeriodDays = 9.287,
            primaryRadiusEarth = 2.2,
            stellarMassSun = 0.93,
            stellarRadiusSun = 0.85,
            stellarTeffK = 5541.0,
            observedTransits = kepler19Transits
        )

        return listOf(toi216, kepler19)
    }

    /**
     * Historical example parameters; not a verified live ranking.
     */
    fun getTopAtmosphericTsmScores(): List<AtmosphericCharacterizationScore> {
        return listOf(
            atmosphericTsmEngine.calculateAtmosphericScore(
                candidateName = "TOI-700 e (Habitable Zone Terrestrial)",
                ticId = "150428135",
                planetRadiusEarth = 0.953,
                measuredMassEarth = null,
                equilibriumTempK = 273.0,
                stellarRadiusSun = 0.42,
                jMagnitude = 9.47,
                kMagnitude = 8.63,
                stellarTeffK = 3480.0
            ),
            atmosphericTsmEngine.calculateAtmosphericScore(
                candidateName = "TOI-1231 b (Temperate Sub-Neptune • Burt et al. 2021)",
                ticId = "447061717",
                planetRadiusEarth = 3.65,
                measuredMassEarth = 15.4,
                equilibriumTempK = 330.0,
                stellarRadiusSun = 0.47,
                jMagnitude = 8.88,
                kMagnitude = 8.07,
                stellarTeffK = 3553.0
            ),
            atmosphericTsmEngine.calculateAtmosphericScore(
                candidateName = "TOI-2257 b (Eccentric Sub-Neptune • Schanche et al. 2022)",
                ticId = "198485881",
                planetRadiusEarth = 2.19,
                measuredMassEarth = null,
                equilibriumTempK = 256.0,
                stellarRadiusSun = 0.31,
                jMagnitude = 10.67,
                kMagnitude = 9.81,
                stellarTeffK = 3430.0
            ),
            atmosphericTsmEngine.calculateAtmosphericScore(
                candidateName = "TOI-1468 b (Short-Period Rocky Planet • Chaturvedi et al. 2022)",
                ticId = "243185500",
                planetRadiusEarth = 1.28,
                measuredMassEarth = 3.21,
                equilibriumTempK = 682.0,
                stellarRadiusSun = 0.34,
                jMagnitude = 9.34,
                kMagnitude = 8.50,
                stellarTeffK = 3496.0
            )
        )
    }

    /**
     * Real TESS multi-planet & follow-up targets with verified TIC IDs.
     */
    fun getNeglectedJewels(): List<NeglectedJewelTarget> {
        val esiFinder = ExoplanetCandidateFinder()
        return listOf(
            NeglectedJewelTarget(
                candidateName = "TOI-1895.01 (Long-Period TESS PC • Unconfirmed)",
                ticId = "384159646",
                yearsInBacklog = 6.5,
                snr = 0.0,
                periodDays = 748.0739416,
                planetRadiusEarth = 9.53,
                stellarMag = 10.20,
                esi = esiFinder.calculateEarthSimilarityIndex(9.53, 266.0) ?: 0f,
                whyNasaIgnoredIt = "Candidat neconfirmat de perioadă foarte lungă (P ≈ 748.1 d, descoperit ca mono-tranzit în Sectorul 12 via Planet Hunters TESS); ferestrele rare de tranzit și campaniile RV de durată încetinesc confirmarea dinamică.",
                validationPath = "Monitorizare RV pe termen lung (HARPS/CHIRON) + fotometrie de efemeridă la următorul tranzit prezis."
            ),
            NeglectedJewelTarget(
                candidateName = "TOI-1749 c / d (Validated M-Dwarf • RV Mass Follow-Up)",
                ticId = "233602827",
                yearsInBacklog = 5.5,
                snr = 0.0,
                periodDays = 4.4929,
                planetRadiusEarth = 2.12,
                stellarMag = 12.60,
                esi = esiFinder.calculateEarthSimilarityIndex(2.12, 673.0) ?: 0f,
                whyNasaIgnoredIt = "Sistem multi-planetar validat fotometric (Fukui et al. 2021), dar cu mase dinamice încă slab constrânse datorită magnitudinii slabe a piticei M0.",
                validationPath = "Monitorizare TTV multi-sector TESS + spectrografie infraroșu apropiat (IRD / CARMENES / MAROON-X)."
            ),
            NeglectedJewelTarget(
                candidateName = "TOI-2088 b (ex-TOI-2088.01 • Confirmed, RV/JWST Follow-Up)",
                ticId = "441765914",
                yearsInBacklog = 6.2,
                snr = 0.0,
                periodDays = 124.73,
                planetRadiusEarth = 3.68,
                stellarMag = 11.64,
                esi = esiFinder.calculateEarthSimilarityIndex(3.68, 300.0) ?: 0f,
                whyNasaIgnoredIt = "Planeta a fost confirmată (TOI-2088 b, P = 124.7 d) în CVZ Nord, dar caracterizarea masei dinamice și a atmosferei temperate necesită follow-up RV/JWST dedicat.",
                validationPath = "Determinare masă prin viteză radială (HIRES/NEID/HARPS-N) + rafinare efemeridă multi-sector TESS."
            )
        )
    }

    suspend fun analyzeCustomSingleTransit(
        ticId: String,
        candidateName: String,
        sector: String,
        epochBtjd: Double,
        durationHours: Double,
        depthPpm: Double,
        teffK: Double,
        radSun: Double,
        massSun: Double,
        distPc: Double?,
        vMag: Double,
        impactB: Double
    ): MonoTransitCandidate = withContext(Dispatchers.Default) {
        monoTransitHunterEngine.analyzeSingleTransit(
            ticId = ticId,
            candidateName = candidateName,
            sector = sector,
            epochBtjd = epochBtjd,
            transitDurationHours = durationHours,
            transitDepthPpm = depthPpm,
            stellarTeffK = teffK,
            stellarRadiusSun = radSun,
            stellarMassSun = massSun,
            stellarDistancePc = distPc,
            apparentMagV = vMag,
            impactParameter = impactB
        )
    }

    suspend fun fetchLiveConfirmedTsmScores(limit: Int = 40): Result<List<AtmosphericCharacterizationScore>> = withContext(Dispatchers.IO) {
        try {
            val adql = """
                SELECT TOP $limit pl_name,hostname,tic_id,pl_rade,pl_bmasse,pl_bmassprov,pl_bmasseerr1,pl_bmasseerr2,pl_eqt,st_rad,st_teff,sy_jmag,sy_kmag,sy_vmag,discoverymethod
                FROM pscomppars
                WHERE tran_flag = 1
                  AND sy_jmag IS NOT NULL
                  AND pl_rade IS NOT NULL
                  AND pl_eqt IS NOT NULL
                  AND st_rad IS NOT NULL
                ORDER BY sy_jmag ASC
            """.trimIndent()

            val scopeNote = "Clasament TSM în subsetul celor mai strălucitoare $limit stele în banda J (ORDER BY sy_jmag ASC) — NU reprezintă clasament global al catalogului."
            val planets = exoplanetArchiveApi.queryConfirmedTable(adql)
            val computed = planets.mapNotNull { p ->
                val rPlanet = p.plRadE ?: return@mapNotNull null
                val teq = p.plEqt ?: return@mapNotNull null
                val rStar = p.stRad ?: return@mapNotNull null
                val jmag = p.syJmag ?: return@mapNotNull null
                val name = p.plName ?: p.hostName ?: return@mapNotNull null
                val tic = p.ticId?.replace("TIC ", "") ?: "N/A"

                atmosphericTsmEngine.calculateAtmosphericScore(
                    candidateName = name,
                    ticId = tic,
                    planetRadiusEarth = rPlanet,
                    measuredMassEarth = p.plBmassE,
                    equilibriumTempK = teq,
                    stellarRadiusSun = rStar,
                    jMagnitude = jmag,
                    kMagnitude = p.syKmag,
                    stellarTeffK = p.stTeff,
                    massProvenance = p.plBmassProv,
                    massUncertaintyUpperEarth = p.plBmassEErr1,
                    massUncertaintyLowerEarth = p.plBmassEErr2,
                    rankingScopeNote = scopeNote
                )
            }.sortedByDescending { it.tsmScore.takeIf { value -> value.isFinite() } ?: Double.NEGATIVE_INFINITY }

            Result.success(computed)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun fetchLiveToiTsmScores(limit: Int = 40): Result<List<AtmosphericCharacterizationScore>> = withContext(Dispatchers.IO) {
        try {
            val adql = """
                select top $limit toi,tid,tfopwg_disp,pl_rade,pl_eqt,st_tmag,st_teff,st_rad
                from toi
                where tfopwg_disp in ('PC','APC')
                  and pl_rade > 0
                  and pl_eqt > 0
                  and st_rad > 0
                  and tid > 0
                order by st_tmag asc
            """.trimIndent()

            val tois = exoplanetArchiveApi.queryToiTable(adql)
            val tidList = tois.mapNotNull { it.tid }.distinct()
            if (tidList.isEmpty()) {
                return@withContext Result.success(emptyList())
            }

            // Fetch genuine 2MASS J/K magnitudes and Teff from VizieR TIC v8.2 (IV/39/tic82) — never approximate from Tmag
            val ticPhotoMap = mutableMapOf<Long, Triple<Double, Double?, Double?>>()
            val inClause = tidList.joinToString(",")
            val vizQuery = "SELECT TIC, Jmag, Kmag, Teff FROM \"IV/39/tic82\" WHERE TIC IN ($inClause) AND Jmag IS NOT NULL"
            val vizResp = vizieRTapApi.queryVizieRTap(query = vizQuery)
            val rows = vizResp.getAsJsonArray("data")
            if (rows != null) {
                for (el in rows) {
                    val arr = el.asJsonArray
                    if (arr.size() >= 2 && !arr[0].isJsonNull && !arr[1].isJsonNull) {
                        val ticNum = arr[0].asLong
                        val jMag = arr[1].asDouble.takeIf { it.isFinite() } ?: continue
                        val kMag = if (arr.size() > 2 && !arr[2].isJsonNull) arr[2].asDouble else null
                        val teff = if (arr.size() > 3 && !arr[3].isJsonNull) arr[3].asDouble else null
                        ticPhotoMap[ticNum] = Triple(jMag, kMag, teff)
                    }
                }
            }

            val toiScopeNote = "Clasament TSM în subsetul celor mai strălucitoare $limit TOI în banda TESS (ORDER BY st_tmag ASC) — NU reprezintă clasament global."
            val computed = tois.mapNotNull { t ->
                val toiNum = t.toi ?: return@mapNotNull null
                val tid = t.tid ?: return@mapNotNull null
                val rPlanet = t.plRadE ?: return@mapNotNull null
                val teq = t.plEqt ?: return@mapNotNull null
                val rStar = t.stRad ?: return@mapNotNull null
                val realPhoto = ticPhotoMap[tid] ?: return@mapNotNull null
                val (jMag, kMag, vizTeff) = realPhoto
                val name = "TOI-${String.format(Locale.US, "%.2f", toiNum)} (TESS Candidate)"

                atmosphericTsmEngine.calculateAtmosphericScore(
                    candidateName = name,
                    ticId = tid.toString(),
                    planetRadiusEarth = rPlanet,
                    measuredMassEarth = null,
                    equilibriumTempK = teq,
                    stellarRadiusSun = rStar,
                    jMagnitude = jMag,
                    kMagnitude = kMag,
                    stellarTeffK = t.stTeff ?: vizTeff,
                    massProvenance = "ESTIMAT_CHEN_KIPPING_2017",
                    rankingScopeNote = toiScopeNote
                )
            }.sortedByDescending { it.tsmScore.takeIf { value -> value.isFinite() } ?: Double.NEGATIVE_INFINITY }

            Result.success(computed)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun calculateCustomAtmosphericScore(
        candidateName: String,
        ticId: String,
        planetRadiusEarth: Double,
        measuredMassEarth: Double?,
        equilibriumTempK: Double,
        stellarRadiusSun: Double,
        jMagnitude: Double,
        kMagnitude: Double?
    ): AtmosphericCharacterizationScore {
        return atmosphericTsmEngine.calculateAtmosphericScore(
            candidateName = candidateName,
            ticId = ticId,
            planetRadiusEarth = planetRadiusEarth,
            measuredMassEarth = measuredMassEarth,
            equilibriumTempK = equilibriumTempK,
            stellarRadiusSun = stellarRadiusSun,
            jMagnitude = jMagnitude,
            kMagnitude = kMagnitude
        )
    }
}
