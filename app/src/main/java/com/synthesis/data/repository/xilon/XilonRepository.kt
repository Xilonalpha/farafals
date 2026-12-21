package com.synthesis.data.repository.xilon

import com.google.gson.JsonObject
import com.synthesis.data.local.dao.XilonDiscoveryDao
import com.synthesis.data.local.entity.XilonDiscoveryEntity
import com.synthesis.data.remote.api.ExoplanetArchiveApi
import com.synthesis.data.remote.api.GaiaApi
import com.synthesis.data.remote.api.MastExoApi
import com.synthesis.data.remote.api.MastPortalApi
import com.synthesis.data.remote.api.SimbadTapApi
import com.synthesis.data.remote.api.VizieRTapApi
import com.synthesis.domain.model.xilon.*
import com.synthesis.engine.astrometry.AstrometryEngine
import com.synthesis.engine.validation.TessHeasarcValidationEngine
import com.synthesis.engine.xilon.XilonTransitDetector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.channels.awaitClose
import androidx.room.InvalidationTracker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

@Singleton
class XilonRepository @Inject constructor(
    private val database: com.synthesis.data.local.SynthesisDatabase,
    @ApplicationContext private val context: android.content.Context,
    private val mastExoApi: MastExoApi,
    private val mastPortalApi: MastPortalApi,
    private val exoplanetArchiveApi: ExoplanetArchiveApi,
    private val gaiaApi: GaiaApi,
    private val simbadTapApi: SimbadTapApi,
    private val vizieRTapApi: VizieRTapApi,
    private val xilonTransitDetector: XilonTransitDetector,
    private val xilonDiscoveryDao: XilonDiscoveryDao,
    private val pureTicCatalogRepo: PureTicCatalogRepository,
    private val astrometryEngine: AstrometryEngine,
    private val tessHeasarcValidationEngine: TessHeasarcValidationEngine
) {

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    internal fun browse(filters: Flow<TicFilter>, offsets: StateFlow<Long>, retry: Flow<Long>): Flow<TicPage> {
        val changes = callbackFlow {
            val tracker = database.invalidationTracker
            val observer = object : InvalidationTracker.Observer("pure_tic_candidates") {
                override fun onInvalidated(tables: Set<String>) { trySend(Unit) }
            }
            tracker.addObserver(observer)
            trySend(Unit)
            awaitClose { tracker.removeObserver(observer) }
        }.conflate()
        return combine(changes, retry) { _, _ -> Unit }.transformLatest {
            emit(TicPage(loading = true))
            try {
                pureTicCatalogRepo.readBoundedRosterReplay(database, context.cacheDir) { roster ->
                    val reader = roster.reader()
                    filters.distinctUntilChanged().collectLatest { filter ->
                        emit(TicPage(loading = true, filter = filter))
                        reader.index(roster, filter)
                        offsets.collect { emit(reader.page(it).copy(filter = filter)) }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                XilonDiagnostic.record(XilonStage.BROWSE, e)
                emit(TicPage(failed = true))
            }
        }.flowOn(Dispatchers.IO)
    }

    suspend fun fetchNextLiveCandidate(sectorHint: Int? = null): PureTicCandidate? =
        pureTicCatalogRepo.fetchNextLiveCandidate(sectorHint)

    fun getSavedDiscoveries(): Flow<List<XilonDiscoveryEntity>> = xilonDiscoveryDao.getAllDiscoveries()

    private suspend fun resolveCoordinatesForTic(ticId: String, candidateRa: Double?, candidateDec: Double?): Pair<Double, Double>? {
        val cleanTic = ticId.trim().replace("TIC", "", ignoreCase = true).trim()
        val pureCand = if (candidateRa == null || candidateDec == null) pureTicCatalogRepo.getCandidateByTic(cleanTic) else null
        return astrometryEngine.resolveCanonicalIcrsCoordinatesOrNull(
            ticId = cleanTic,
            fallbackRa = candidateRa ?: pureCand?.raDeg,
            fallbackDec = candidateDec ?: pureCand?.decDeg
        )
    }

    /**
     * Audit Finding 06: Preserves the original observed/claimed sector verbatim instead of
     * overwriting it with a geometric FOV estimate. Only fills an empty sector label as an
     * explicitly marked geometric estimate when no observed sector string is present.
     */
    suspend fun sanitizeSectorForResult(result: XilonDetectionResult): String {
        val original = result.sector.trim()
        if (original.isNotBlank()) return original
        val coords = resolveCoordinatesForTic(
            ticId = result.star.ticId,
            candidateRa = result.star.ra ?: result.astrometry?.raDeg,
            candidateDec = result.star.dec ?: result.astrometry?.decDeg
        ) ?: return ""
        val est = resolveFallbackSectorForTid(result.star.ticId, coords.first, coords.second)
        return if (est.isNotBlank()) "$est (est. geometric)" else ""
    }

    private fun formatSectorLabel(sectors: List<Int>): String {
        if (sectors.isEmpty()) return ""
        val ordered = sectors.distinct().sorted()
        if (ordered.size == 1) {
            val sectorNum = ordered.first()
            return "Sector $sectorNum (s${String.format(Locale.US, "%04d", sectorNum)})"
        }
        val topTwo = ordered.take(2)
        val sectorCodes = topTwo.joinToString(", ") { sectorNum ->
            "s${String.format(Locale.US, "%04d", sectorNum)}"
        }
        val sectorNames = topTwo.joinToString(" / ") { sectorNum ->
            "$sectorNum"
        }
        return "Sector $sectorNames ($sectorCodes)"
    }

    private suspend fun resolveFallbackSectorForTid(ticId: String, raDeg: Double?, decDeg: Double?): String {
        val coords = resolveCoordinatesForTic(ticId, raDeg, decDeg) ?: return ""
        val ecliptic = astrometryEngine.equatorialToEcliptic(coords.first, coords.second)
        val sectors = tessHeasarcValidationEngine.calculateObservedSectors(ticId, ecliptic.lambdaDeg, ecliptic.betaDeg)
        return formatSectorLabel(sectors)
    }

    suspend fun saveDiscovery(result: XilonDetectionResult, notes: String? = null): Long = withContext(Dispatchers.IO) {
        val coords = resolveCoordinatesForTic(
            ticId = result.star.ticId,
            candidateRa = result.star.ra ?: result.astrometry?.raDeg,
            candidateDec = result.star.dec ?: result.astrometry?.decDeg
        )
        val resolvedRa = coords?.first
        val resolvedDec = coords?.second
        val sanitizedSector = sanitizeSectorForResult(result)
        val entity = XilonDiscoveryEntity(
            ticId = result.star.ticId,
            canonicalName = result.archivalCrossMatch.canonicalName,
            sector = sanitizedSector,
            verdict = result.verdict.name,
            verdictTitle = result.verdictTitle,
            verdictSummary = result.verdictSummary,
            periodDays = result.orbitalPeriodDays,
            depthPpm = result.transitDepthPpm,
            durationHours = result.transitDurationHours,
            planetRadiusEarth = result.derivedPlanetRadiusEarth,
            planetMassEarth = result.derivedPlanetMassEarth,
            surfaceGravityG = result.surfaceGravityEarthG,
            bulkDensityGcm3 = result.planetDensityGcm3,
            equilibriumTempK = result.derivedEquilibriumTempK,
            snr = result.signalToNoiseRatio,
            isHabitableZone = result.isHabitableZone,
            archetype = result.compositionClass?.label,
            archivalStatus = result.archivalCrossMatch.status.name,
            notes = notes ?: result.verdictSummary,
            raDeg = resolvedRa,
            decDeg = resolvedDec,
            epochBjd = null
        )
        xilonDiscoveryDao.insertDiscovery(entity)
    }

    suspend fun deleteDiscovery(id: Int) = withContext(Dispatchers.IO) {
        xilonDiscoveryDao.deleteById(id)
    }

    fun getCuratedTargets(): List<TargetStarCandidate> {
        return listOf(
            TargetStarCandidate(
                ticId = "384159646",
                name = "TIC 384159646 (TOI-1895.01 Candidate)",
                description = "Planetary Candidate înregistrat în NASA TOI (P ≈ 748.07 d, ~2.71 R⊕, d ≈ 205 pc). Mono-tranzit inițial în Sectorul 12 via Planet Hunters TESS.",
                sector = "Sector 12 / 39 (s0012, s0039)",
                tce = "1",
                estimatedMag = 9.76,
                targetType = "NASA TOI Candidate (PC)",
                knownClassification = "TOI-1895.01 (Neconfirmată încă în pscomppars)",
                advisoryPriority = "RECOMANDARE #1: CANDIDAT TOI-1895.01",
                scientificReason = "Candidat sub-Neptun cu perioadă lungă (~2.71 R⊕) în sectoarele TESS 12/39/66. Cross-ID: TOI-1895.",
                raDeg = 243.713459,
                decDeg = -81.680597
            ),
            TargetStarCandidate(
                ticId = "27491137",
                name = "TIC 27491137 (TOI-2076 b/c/d • BD+40 2790)",
                description = "Sistem multi-planetar real (TIC 27491137 = TOI-2076, Osborn et al. 2022) cu 3 sub-Neptuni în Sectoarele 16, 23 și 50.",
                sector = "Sector 16 / 23 (s0016, s0023)",
                tce = "1",
                estimatedMag = 8.92,
                targetType = "Sistem Confirmat Multi-Planetar",
                knownClassification = "Confirmat NASA (TOI-2076 b, c, d)",
                advisoryPriority = "RECOMANDARE #2: SISTEM TOI-2076",
                scientificReason = "Stea K2V strălucitoare (Tmag 8.92) cu tranzite de lungă durată verificate în arhiva NASA.",
                raDeg = 217.392016,
                decDeg = 39.790399
            ),
            TargetStarCandidate(
                ticId = "307958020",
                name = "TIC 307958020 (TOI-4633 c / Percival • HU 918)",
                description = "Tranzit în Zona Locuibilă (P=271.94 d, durată 16.2h) în sistem binar (Eisner et al. 2024). Identificată inițial de Planet Hunters TESS.",
                sector = "Sector 14 / 15 (s0014, s0015)",
                tce = "1",
                estimatedMag = 8.95,
                targetType = "Planet Hunters TESS • Validat",
                knownClassification = "TOI-4633 c / Percival (Zonă Locuibilă)",
                advisoryPriority = "RECOMANDARE #3: ZONĂ LOCUIBILĂ",
                scientificReason = "Cross-ID real: TIC 307958020 = TOI-4633 = HU 918 (CVZ Nord).",
                raDeg = 256.843102,
                decDeg = 62.475548
            ),
            TargetStarCandidate(
                ticId = "142087638",
                name = "TIC 142087638 (TOI-2404.01 • Planet Hunters TESS II)",
                description = "Candidat publicat în Eisner et al. (2021, MNRAS 501, 4669) cu mono-tranzit în Sectorul 7 și promovat ulterior la TOI-2404.01 (P ≈ 20.36 d, ~1127 ppm).",
                sector = "Sector 1 / 7 (s0001, s0007)",
                tce = "1",
                estimatedMag = 11.15,
                targetType = "Candidat TOI-2404.01 (Planet Hunters TESS II)",
                knownClassification = "TOI-2404.01 (Eisner et al. 2021)",
                advisoryPriority = "RECOMANDARE #4: TOI-2404.01 (CVZ SUD)",
                scientificReason = "Țintă din catalogul VizieR J/MNRAS/501/4669/table1 și ExoFOP TOI-2404.01 (posibil tranzit razant).",
                raDeg = 98.442149,
                decDeg = -74.190098
            ),
            TargetStarCandidate(
                ticId = "25155310",
                name = "TIC 25155310 (WASP-126 b Benchmark)",
                description = "Exoplanetă confirmată istoric (SuperWASP-South, P=3.288 d). Folosită drept etalon de calibrare pentru verificarea preciziei motorului tău.",
                sector = "Sector 1 / 2 (s0001, s0002)",
                tce = "1",
                estimatedMag = 11.2,
                targetType = "Etalon Calibrare",
                knownClassification = "Planeta Cunoscută (WASP-126 b)",
                advisoryPriority = "CONTROL & CALIBRARE",
                scientificReason = "Etalon pentru verificarea perioadei WASP-126 b. Un singur caz nu validează întregul algoritm.",
                raDeg = 63.374706,
                decDeg = -69.2265926
            ),
            TargetStarCandidate(
                ticId = "388104525",
                name = "TIC 388104525 (WASP-119 b Benchmark)",
                description = "Exoplanetă confirmată cu tranzit adânc de 1.46%. Etalon pentru calibrarea detecției fotometrice de tranzit.",
                sector = "Sector 1 / 2 (s0001, s0002)",
                tce = "1",
                estimatedMag = 10.4,
                targetType = "Etalon Calibrare",
                knownClassification = "Planeta Cunoscută (WASP-119 b)",
                advisoryPriority = "CONTROL & CALIBRARE",
                scientificReason = "Semnal fotometric curat cu SNR ridicat pentru validarea tranzitului trapezoidal.",
                raDeg = 55.9336392,
                decDeg = -65.19378
            )
        )
    }

    /**
     * Multi-Catalog Autonomous Detection Pipeline:
     * Queries 5 independent astronomical catalogs in cascade:
     * 1. STScI MAST (Mast.Catalogs.Filtered.Tic & MastExo DV)
     * 2. CDS VizieR TAP (IV/39/tic82 — TESS Input Catalog v8.2 & J/MNRAS/501/4669/table1)
     * 3. NASA Exoplanet Archive TAP (pscomppars, toi, stellarhosts)
     * 4. ESA Gaia DR3 ConeSearch (gaiadr3.gaia_source)
     * 5. CDS SIMBAD TAP (basic + ident) for cross-identification of existing star/planet names.
     */
    private suspend fun matchingLocalCandidate(tic: String, period: Double?): PureTicCandidate? {
        val rows = pureTicCatalogRepo.candidatesForTic(tic)
        val index = uniqueEventIndex(rows.map { it.estimatedPeriodDays }, period) ?: return null
        return rows[index]
    }

    suspend fun runAutonomousDetection(
        ticId: String,
        targetPeriodDays: Double? = null,
        selected: PureTicCandidate? = null,
        selectedEvent: MastEventChoice? = null
    ): Result<XilonDetectionResult> = withContext(Dispatchers.IO) {
        try {
            val cleanTic = PureTicCatalogRepository.extractStrictTicDigits(ticId) ?: error("TIC invalid")
            require(selected == null || selected.ticId == cleanTic) { "Candidatul nu corespunde stelei TIC." }
            require(cleanTic.matches(Regex("[0-9]{1,12}")) && cleanTic.toLong() > 0L) { "TIC invalid" }
            val pureCandidate = selected ?: matchingLocalCandidate(cleanTic, targetPeriodDays)

            // 1. Multi-catalog stellar properties cascade (MAST TIC -> VizieR TIC-8.2 -> NASA stellarhosts/toi -> Gaia DR3 -> Verified Reference)
            val starProps = fetchStarPropertiesMultiCatalog(cleanTic, pureCandidate)

            val ensuredCoords = resolveCoordinatesForTic(cleanTic, starProps.ra, starProps.dec)
            val finalStarProps = starProps.copy(ra = ensuredCoords?.first, dec = ensuredCoords?.second)

            val tcesJson = try {
                mastExoApi.getTces(cleanTic)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                XilonDiagnostic.record(XilonStage.MAST_TCE, e)
                null
            }
            val tceArray = tcesJson?.getAsJsonArray("TCE")

            val fallbackSectorStr = resolveFallbackSectorForTid(cleanTic, finalStarProps.ra, finalStarProps.dec)
            val requestedPeriod = targetPeriodDays ?: selected?.estimatedPeriodDays
            require(requestedPeriod == null || (requestedPeriod.isFinite() && requestedPeriod > 0.0)) {
                "Perioadă orbitală invalidă"
            }
            val headers = linkedMapOf<Pair<String, String>, JsonObject>()
            val events = linkedSetOf<Pair<String, String>>()
            if (tceArray != null) for (entry in tceArray) {
                if (!entry.isJsonPrimitive) continue
                val parts = entry.asString.split(":")
                if (parts.size != 2) continue
                val sector = parts[0].trim().takeIf { it.isNotEmpty() } ?: continue
                val number = parts[1].trim().removePrefix("TCE_")
                if ((number.toIntOrNull() ?: 0) <= 0) continue
                events.add(sector to number)
            }
            fun positive(header: JsonObject?, field: String): Double? =
                header?.get(field)?.takeIf { it.isJsonPrimitive }?.asString?.toDoubleOrNull()
                    ?.takeIf { it.isFinite() && it > 0.0 }
            if (events.isNotEmpty()) {
                for (event in events) {
                    try {
                        val header = mastExoApi.getDvInfo(cleanTic, event.second, event.first)
                            .getAsJsonObject("DV Data Header") ?: continue
                        if (header.get("TICID")?.asString != cleanTic ||
                            header.get("SECTORS")?.asString != event.first ||
                            header.get("EXTNAME")?.asString != "TCE_${event.second}" ||
                            header.get("SIMDATA")?.asString != "0") continue
                        headers[event] = header
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        XilonDiagnostic.record(XilonStage.MAST_DV_HEADER, e)
                        // An unavailable header cannot establish a period match.
                    }
                }
            }
            val choices = events.toList()
            val periods = choices.map { positive(headers[it], "TPERIOD") }
            val index = if (selectedEvent == null) uniqueEventIndex(periods, requestedPeriod)
                else choices.indexOf(selectedEvent.sector to selectedEvent.tce).takeIf { i ->
                    i >= 0 && periods[i] == selectedEvent.periodDays && selectedEvent.tic == cleanTic
                }
            if ((events.isNotEmpty() || selectedEvent != null) &&
                (index == null || choices[index] !in headers)) {
                val verified = choices.mapIndexedNotNull { i, event ->
                    periods[i]?.let { MastEventChoice(cleanTic, event.first, event.second, it) }
                }
                throw MastEventSelectionRequired(verified)
            }
            val chosen = index?.let { choices[it] }
            val header = chosen?.let { headers[it] }
            val sectorStr = chosen?.first ?: fallbackSectorStr.takeIf { it.isNotBlank() }
                ?.let { "$it (est. geometric)" }.orEmpty()
            val tceNum = chosen?.second ?: "N/A"
            val dvTdur = positive(header, "TDUR")
            val dvTdepth = positive(header, "TDEPTH")?.takeIf { it < 1_000_000.0 }
            val dvTsnr = positive(header, "TSNR")
            val dvTperiod = positive(header, "TPERIOD")
            var phaseUnit = PhaseUnit.UNKNOWN
            val points = mutableListOf<MastPhotometryPoint>()

            if (tceNum != "N/A") try {
                val tableJson = mastExoApi.getLightCurveTable(
                    ticId = cleanTic,
                    tce = tceNum,
                    sector = sectorStr
                )

                // Audit Finding 08: Read PHASE column unit explicitly from MAST table metadata instead of guessing by value range.
                val periodForFold = dvTperiod
                val inDays = phaseEncoding(tableJson, header != null) == "days"
                phaseUnit = if (inDays && periodForFold != null) PhaseUnit.ORBITAL_PHASE
                    else detectMastPhaseUnit(tableJson)

                val dataRows = tableJson.getAsJsonArray("data")
                if (dataRows != null) {
                    for (elem in dataRows) {
                        val obj = elem.asJsonObject
                        val rawPhase = obj.get("PHASE")?.takeIf { !it.isJsonNull }?.asDouble ?: continue
                        val phase = if (inDays && periodForFold != null) rawPhase / periodForFold else rawPhase
                        if (!phase.isFinite()) continue
                        val detrend = obj.get("LC_DETREND")?.takeIf { !it.isJsonNull }?.asDouble
                            ?: obj.get("LC_INIT")?.takeIf { !it.isJsonNull }?.asDouble
                            ?: continue
                        val model = obj.get("MODEL_INIT")?.takeIf { !it.isJsonNull }?.asDouble

                        if (!phase.isFinite() || !detrend.isFinite()) continue
                        points.add(MastPhotometryPoint(phase = phase, detrendedFlux = detrend, modelFlux = model?.takeIf { it.isFinite() }))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                XilonDiagnostic.record(XilonStage.MAST_PHOTOMETRY, e)
            }

            // 2. Multi-catalog cross-match using the observed/target period for multi-planet systems (Audit Finding 03)
            val signalPeriodHint = dvTperiod ?: targetPeriodDays ?: pureCandidate?.estimatedPeriodDays
            val archivalCrossMatch = crossMatchArchivalDatabases(cleanTic, signalPeriodHint, selected)

            // Audit Finding 06: Preserve the observed MAST/catalog sector verbatim without overwriting via geometric FOV.
            var sectorResolved = sectorStr
            if (chosen == null && points.isEmpty() && pureCandidate != null && pureCandidate.sector.isNotBlank()) {
                sectorResolved = pureCandidate.sector
            }

            val period = dvTperiod
                ?: targetPeriodDays
                ?: archivalCrossMatch.literaturePeriodDays
                ?: pureCandidate?.estimatedPeriodDays
                ?: 0.0

            val result = xilonTransitDetector.analyzePhotometricTimeSeries(
                rawPoints = points,
                star = finalStarProps,
                periodDays = period,
                sector = sectorResolved,
                tceName = if (tceNum == "N/A") "N/A" else "TCE_$tceNum",
                archivalMatch = archivalCrossMatch,
                dvDurationHours = dvTdur ?: archivalCrossMatch.literatureDurationHours,
                dvDepthPpm = dvTdepth,
                dvSnr = dvTsnr,
                phaseUnit = phaseUnit
            )

            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e is MastEventSelectionRequired) return@withContext Result.failure(e)
            val diagnostic = XilonDiagnostic.record(XilonStage.MAST_RESULT, e)
            Result.failure(IllegalStateException(diagnostic))
        }
    }

    /**
     * Multi-Catalog Cross-Match Cascade:
     * Checks selected astronomical databases. A non-match is limited to queried catalogs,
     * not evidence of worldwide novelty.
     */
    suspend fun crossMatchArchivalDatabases(
        cleanTic: String,
        targetPeriodDays: Double? = null,
        selected: PureTicCandidate? = null
    ): ArchivalCrossMatch = withContext(Dispatchers.IO) {
        require(cleanTic.matches(Regex("[0-9]+")) && (cleanTic.toLongOrNull() ?: 0L) > 0L) { "Invalid TIC identifier" }
        // 0. Check SIMBAD for canonical star/system name (HD, HIP, WASP, TOI, TYC)
        val simbadAlias = pureTicCatalogRepo.querySimbadMainIdForTic(cleanTic)

        var pscompparsFailed = false
        var pscompparsError: String? = null
        var toiFailed = false
        var toiError: String? = null
        var unmatchedConfirmedHost = false
        var unmatchedToi = false

        // 1. Check NASA Confirmed Exoplanets (pscomppars)
        try {
            val queryConfirmed = "SELECT pl_name,hostname,hd_name,hip_name,tic_id,disc_year,disc_facility,pl_orbper,pl_trandur,pl_trandep,pl_rade,pl_bmasse,pl_bmassprov,pl_eqt FROM pscomppars WHERE tic_id='TIC $cleanTic' OR tic_id='$cleanTic'"
            val confirmedList = exoplanetArchiveApi.queryConfirmedTable(queryConfirmed)
            require(confirmedList.all { it.ticId?.trim()?.uppercase()?.removePrefix("TIC")?.trim()?.toLongOrNull() == cleanTic.toLong() }) { "TIC mismatch in pscomppars" }
            if (confirmedList.isNotEmpty()) {
                val matched = selectMatchingConfirmedPlanet(confirmedList, targetPeriodDays)
                if (matched != null) {
                    val depthPpm = pscompparsDepthPercentToPpm(matched.plTranDep)
                    val altNames = listOfNotNull(matched.hdName, matched.hipName, simbadAlias).distinct().joinToString(" / ")
                    val fullCanonical = if (altNames.isNotBlank()) "${matched.plName ?: "Confirmed Planet"} ($altNames)" else (matched.plName ?: "Confirmed Planet")
                    return@withContext ArchivalCrossMatch(
                        status = ArchivalCatalogStatus.CONFIRMED_PLANET_VALIDATION,
                        canonicalName = fullCanonical,
                        officialDisposition = "CONFIRMED PLANET (NASA pscomppars)",
                        discoveryYear = matched.discYear,
                        discoveryFacility = matched.discFacility,
                        literaturePeriodDays = matched.plOrbPer,
                        literatureDurationHours = matched.plTranDur,
                        literatureDepthPpm = depthPpm,
                        literatureRadiusEarth = matched.plRadE,
                        literatureMassEarth = matched.physicalMassEarth,
                        isBenchmarkTarget = true
                    )
                } else {
                    unmatchedConfirmedHost = true
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val diagnostic = XilonDiagnostic.record(XilonStage.NASA_CONFIRMED, e)
            pscompparsFailed = true
            pscompparsError = diagnostic
        }

        // 2. Check NASA TESS Objects of Interest (toi)
        try {
            val numericTic = cleanTic.filter { it.isDigit() }
            if (numericTic.isNotBlank()) {
                val queryToi = "SELECT toi,tid,tfopwg_disp,pl_orbper,pl_trandurh,pl_trandep,pl_rade,pl_eqt,toi_created FROM toi WHERE tid=$numericTic"
                val toiList = exoplanetArchiveApi.queryToiTable(queryToi)
                require(toiList.all { it.tid == cleanTic.toLong() }) { "TIC mismatch in TOI" }
                if (toiList.isNotEmpty()) {
                    unmatchedToi = true
                    val matchedToi = selectMatchingToi(toiList, targetPeriodDays)
                    if (matchedToi != null) {
                        val disp = matchedToi.tfopwgDisp?.trim()?.uppercase()?.takeIf { it.isNotBlank() } ?: "UNKNOWN"
                        val aliasSuffix = if (!simbadAlias.isNullOrBlank()) " ($simbadAlias)" else ""
                        val parsedYear = matchedToi.toiCreated?.trim()?.take(4)?.toIntOrNull()
                        return@withContext when (disp) {
                            // NASA TOI table only defines FP and FA as negative dispositions.
                            "FP", "FA" -> ArchivalCrossMatch(
                                status = ArchivalCatalogStatus.FALSE_POSITIVE_REJECTED,
                                canonicalName = "TOI-${matchedToi.toi} ($disp)",
                                officialDisposition = "NASA TOI-$disp (RESPINS / FALS POZITIV)",
                                discoveryYear = parsedYear,
                                discoveryFacility = "NASA TESS / TFOPWG",
                                literaturePeriodDays = matchedToi.plOrbPer,
                                literatureDurationHours = matchedToi.plTranDurH,
                                literatureDepthPpm = matchedToi.plTranDep,
                                literatureRadiusEarth = matchedToi.plRadE,
                                literatureMassEarth = null,
                                isBenchmarkTarget = false
                            )
                            "CP", "KP" -> ArchivalCrossMatch(
                                status = ArchivalCatalogStatus.CONFIRMED_PLANET_VALIDATION,
                                canonicalName = "TOI-${matchedToi.toi}$aliasSuffix",
                                officialDisposition = "NASA TOI-$disp (PLANETĂ CONFIRMATĂ)",
                                discoveryYear = parsedYear,
                                discoveryFacility = "NASA TESS / TFOPWG",
                                literaturePeriodDays = matchedToi.plOrbPer,
                                literatureDurationHours = matchedToi.plTranDurH,
                                literatureDepthPpm = matchedToi.plTranDep,
                                literatureRadiusEarth = matchedToi.plRadE,
                                literatureMassEarth = null,
                                isBenchmarkTarget = true
                            )
                            "PC" -> ArchivalCrossMatch(
                                status = ArchivalCatalogStatus.NASA_TOI_CANDIDATE,
                                canonicalName = "TOI-${matchedToi.toi}$aliasSuffix",
                                officialDisposition = "NASA TOI-PC (CANDIDAT OFICIAL TOI)",
                                discoveryYear = parsedYear,
                                discoveryFacility = "NASA TESS / TFOPWG",
                                literaturePeriodDays = matchedToi.plOrbPer,
                                literatureDurationHours = matchedToi.plTranDurH,
                                literatureDepthPpm = matchedToi.plTranDep,
                                literatureRadiusEarth = matchedToi.plRadE,
                                literatureMassEarth = null,
                                isBenchmarkTarget = false
                            )
                            "APC" -> ArchivalCrossMatch(
                                status = ArchivalCatalogStatus.AMBIGUOUS_CANDIDATE,
                                canonicalName = "TOI-${matchedToi.toi}$aliasSuffix",
                                officialDisposition = "NASA TOI-APC (CANDIDAT AMBIGUU)",
                                discoveryYear = parsedYear,
                                discoveryFacility = "NASA TESS / TFOPWG",
                                literaturePeriodDays = matchedToi.plOrbPer,
                                literatureDurationHours = matchedToi.plTranDurH,
                                literatureDepthPpm = matchedToi.plTranDep,
                                literatureRadiusEarth = matchedToi.plRadE,
                                literatureMassEarth = null,
                                isBenchmarkTarget = false
                            )
                            else -> ArchivalCrossMatch(
                                status = ArchivalCatalogStatus.UNKNOWN_DISPOSITION,
                                canonicalName = "TOI-${matchedToi.toi}$aliasSuffix",
                                officialDisposition = "NASA TOI-$disp (DISPOZIȚIE NECUNOSCUTĂ)",
                                discoveryYear = parsedYear,
                                discoveryFacility = "NASA TESS / TFOPWG",
                                literaturePeriodDays = matchedToi.plOrbPer,
                                literatureDurationHours = matchedToi.plTranDurH,
                                literatureDepthPpm = matchedToi.plTranDep,
                                literatureRadiusEarth = matchedToi.plRadE,
                                literatureMassEarth = null,
                                isBenchmarkTarget = false
                            )
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val diagnostic = XilonDiagnostic.record(XilonStage.NASA_TOI, e)
            toiFailed = true
            toiError = diagnostic
        }

        // Audit Finding 04: Never report archival absence ("POTENTIAL_NEW_SIGNAL" / "UNRECORDED")
        // when either NASA catalog query failed (IOException, HTTP 500, timeout, parse error, etc.).
        if (pscompparsFailed && toiFailed) {
            return@withContext ArchivalCrossMatch(
                status = ArchivalCatalogStatus.NETWORK_UNAVAILABLE,
                canonicalName = "TIC $cleanTic",
                officialDisposition = "EROARE REȚEA / ARHIVĂ NASA INDISPONIBILĂ (${listOfNotNull(pscompparsError, toiError).joinToString(", ")})",
                discoveryYear = null,
                discoveryFacility = null,
                literaturePeriodDays = null,
                literatureDurationHours = null,
                literatureDepthPpm = null,
                literatureRadiusEarth = null,
                literatureMassEarth = null,
                isBenchmarkTarget = false
            )
        }
        if (pscompparsFailed || toiFailed) {
            val failedCatalog = if (pscompparsFailed) "pscomppars ($pscompparsError)" else "toi ($toiError)"
            return@withContext ArchivalCrossMatch(
                status = ArchivalCatalogStatus.INCOMPLETE_CATALOG_CHECK,
                canonicalName = "TIC $cleanTic",
                officialDisposition = "VERIFICARE INCOMPLETĂ ARHIVĂ NASA — eșec interogare $failedCatalog",
                discoveryYear = null,
                discoveryFacility = null,
                literaturePeriodDays = null,
                literatureDurationHours = null,
                literatureDepthPpm = null,
                literatureRadiusEarth = null,
                literatureMassEarth = null,
                isBenchmarkTarget = false
            )
        }
        if (unmatchedConfirmedHost || unmatchedToi) {
            return@withContext ArchivalCrossMatch(
                status = ArchivalCatalogStatus.AMBIGUOUS_CANDIDATE,
                canonicalName = "TIC $cleanTic (unmatched period)",
                officialDisposition = "ASOCIERE NECONCLUDENTĂ • Verifică perioadele și armonicile din TOI și pscomppars",
                discoveryYear = null,
                discoveryFacility = null,
                literaturePeriodDays = null,
                literatureDurationHours = null,
                literatureDepthPpm = null,
                literatureRadiusEarth = null,
                literatureMassEarth = null,
                isBenchmarkTarget = false
            )
        }

        // Bundled historical benchmarks must not override a current catalog non-match.
        // 4. Check Curated CTOI / Planet Hunters TESS II Catalog
        val pureCand = selected?.takeIf { it.ticId == cleanTic } ?: matchingLocalCandidate(cleanTic, targetPeriodDays)
        if (pureCand != null) {
            val aliasNote = if (!simbadAlias.isNullOrBlank()) " • SIMBAD: $simbadAlias" else ""
            return@withContext ArchivalCrossMatch(
                status = ArchivalCatalogStatus.UNKNOWN_DISPOSITION,
                canonicalName = "${pureCand.name}$aliasNote",
                officialDisposition = "Statut neverificat • ${pureCand.discoveryOrigin}",
                discoveryYear = null,
                discoveryFacility = pureCand.discoveryOrigin,
                literaturePeriodDays = pureCand.estimatedPeriodDays,
                literatureDurationHours = pureCand.transitDurationHours.takeIf { it.isFinite() && it > 0.0 },
                literatureDepthPpm = pureCand.transitDepthPpm.takeIf { it.isFinite() && it > 0.0 && it < 1_000_000.0 },
                literatureRadiusEarth = null,
                isBenchmarkTarget = false
            )
        }

        // 5. Check NASA Stellar Hosts & SIMBAD if star has another name
        val hostAlias = try {
            val hostList = exoplanetArchiveApi.queryStellarHostsTable(
                "SELECT TOP 1 hostname,hd_name,hip_name,gaia_id FROM stellarhosts WHERE tic_id='TIC $cleanTic' OR tic_id='$cleanTic'"
            )
            hostList.firstOrNull()?.let { h ->
                listOfNotNull(h.hostName, h.hdName, h.hipName, h.gaiaId).distinct().joinToString(" / ")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            XilonDiagnostic.record(XilonStage.NASA_HOST_ALIAS, e)
            null
        }

        val combinedAlias = listOfNotNull(hostAlias?.takeIf { it.isNotBlank() }, simbadAlias?.takeIf { it.isNotBlank() })
            .distinct()
            .joinToString(" • ")

        ArchivalCrossMatch(
            status = ArchivalCatalogStatus.POTENTIAL_NEW_SIGNAL,
            canonicalName = if (combinedAlias.isNotBlank()) "TIC $cleanTic ($combinedAlias)" else "TIC $cleanTic",
            officialDisposition = if (combinedAlias.isNotBlank()) "STEA CATALOGATĂ ($combinedAlias) • FĂRĂ ASOCIERE TOI ÎN INTEROGAREA CURENTĂ" else "NO MATCH IN QUERIED NASA TOI / PSCOMPPARS",
            discoveryYear = null,
            discoveryFacility = null,
            literaturePeriodDays = null,
            literatureDurationHours = null,
            literatureDepthPpm = null,
            literatureRadiusEarth = null,
            isBenchmarkTarget = false
        )
    }

    /**
     * Multi-Catalog Stellar Properties Cascade:
     * If a parameter (`ra`, `dec`, `tMag`, `teff`, `radiusSun`, `massSun`, `distancePc`, `luminosity`)
     * is missing in STScI MAST, it automatically queries:
     * 1. STScI MAST (`Mast.Catalogs.Filtered.Tic`)
     * 2. CDS VizieR TAP (`IV/39/tic82` — TESS Input Catalog v8.2)
     * 3. NASA Exoplanet Archive TAP (`stellarhosts` & `toi`)
     * 4. ESA Gaia DR3 ConeSearch (`gaiadr3.gaia_source` via `GaiaApi`)
     * 5. Peer-reviewed CTOI catalog record (`PureTicCandidate`)
     */
    suspend fun fetchStarPropertiesMultiCatalog(
        cleanTic: String,
        pureCandidate: PureTicCandidate?
    ): MastStarProperties = withContext(Dispatchers.IO) {
        // Step 1: Query STScI MAST TIC
        val mastProps = fetchStarProperties(cleanTic).getOrNull()

        // Step 2: If any core field is missing, query CDS VizieR TIC v8.2 ("IV/39/tic82")
        val needsVizieR = mastProps == null || mastProps.ra == null || mastProps.teff == null || mastProps.radiusSun == null || mastProps.distancePc == null
        val vizierProps = if (needsVizieR) pureTicCatalogRepo.queryVizieRTic82(cleanTic) else null

        // Step 3: If still missing fields, query NASA Exoplanet Archive `stellarhosts`
        val needsNasaHost = (mastProps?.teff == null && vizierProps?.teff == null) || (mastProps?.radiusSun == null && vizierProps?.radiusSun == null)
        val nasaHost = if (needsNasaHost) {
            try {
                exoplanetArchiveApi.queryStellarHostsTable(
                    "SELECT TOP 1 ra,dec,sy_tmag,st_teff,st_rad,st_mass,st_lum,sy_dist FROM stellarhosts WHERE tic_id='TIC $cleanTic' OR tic_id='$cleanTic'"
                ).firstOrNull()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                XilonDiagnostic.record(XilonStage.NASA_HOST_PROPERTIES, e)
                null
            }
        } else null

        val raResolved = mastProps?.ra ?: vizierProps?.ra ?: nasaHost?.ra ?: pureCandidate?.raDeg
        val decResolved = mastProps?.dec ?: vizierProps?.dec ?: nasaHost?.dec ?: pureCandidate?.decDeg

        // Step 4: If Teff, Radius, or Distance is still missing and we have valid (RA, Dec), query ESA Gaia DR3 TAP
        // SYN-307: Sort cone search by angular separation and flag crowding ambiguity; accept valid (0,0) coordinates.
        // SYN-308: Fetch parallax_over_error so noisy parallaxes (< 5 sigma) are not blindly inverted via 1000/plx.
        val needsGaia = (mastProps?.teff == null && vizierProps?.teff == null && nasaHost?.stTeff == null) ||
            (mastProps?.distancePc == null && vizierProps?.distancePc == null && nasaHost?.syDist == null)
        val hasValidResolvedCoords = astrometryEngine.hasValidIcrsCoordinates(raResolved, decResolved)
        var gaiaAmbiguous = false
        val gaiaRow = if (needsGaia && hasValidResolvedCoords) {
            try {
                val adql = "SELECT TOP 5 ra, dec, g.distance_gspphot, parallax, parallax_over_error, phot_rp_mean_mag, phot_g_mean_mag, g.teff_gspphot, ap.radius_gspphot, " +
                    "DISTANCE(POINT('ICRS', ra, dec), POINT('ICRS', $raResolved, $decResolved)) AS sep_deg " +
                    "FROM gaiadr3.gaia_source AS g LEFT OUTER JOIN gaiadr3.astrophysical_parameters AS ap ON g.source_id=ap.source_id WHERE 1=CONTAINS(POINT('ICRS', ra, dec), CIRCLE('ICRS', $raResolved, $decResolved, 0.005)) " +
                    "ORDER BY sep_deg ASC"
                val resp = gaiaApi.queryGaiaTap(query = adql)
                val dataArr = resp.getAsJsonArray("data")
                if (dataArr != null && dataArr.size() > 0 && dataArr[0].isJsonArray) {
                    val rows = (0 until dataArr.size()).mapNotNull { idx ->
                        dataArr[idx].takeIf { it.isJsonArray }?.asJsonArray
                    }.sortedBy { row ->
                        row.takeIf { it.size() > 9 && !it[9].isJsonNull }?.get(9)?.asDouble ?: Double.MAX_VALUE
                    }
                    val first = rows.firstOrNull()
                    if (rows.size >= 2) {
                        val sep0 = rows[0].takeIf { it.size() > 9 && !it[9].isJsonNull }?.get(9)?.asDouble
                        val sep1 = rows[1].takeIf { it.size() > 9 && !it[9].isJsonNull }?.get(9)?.asDouble
                        if (sep0 == null || sep1 == null || !sep0.isFinite() || !sep1.isFinite() || (sep1 - sep0) < 0.0014) { // < 5 arcsec separation difference
                            gaiaAmbiguous = true
                        }
                    }
                    val closestSep = first?.takeIf { it.size() > 9 && !it[9].isJsonNull }?.get(9)?.asDouble
                    if (closestSep == null || !closestSep.isFinite() || closestSep < 0.0 || closestSep > 0.0028) { // > 10 arcsec offset from target
                        gaiaAmbiguous = true
                    }
                    first.takeUnless { gaiaAmbiguous }
                } else null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                XilonDiagnostic.record(XilonStage.GAIA_PROPERTIES, e)
                null
            }
        } else null

        val gaiaRa = gaiaRow?.takeIf { it.size() > 0 && !it[0].isJsonNull }?.get(0)?.asDouble
        val gaiaDec = gaiaRow?.takeIf { it.size() > 1 && !it[1].isJsonNull }?.get(1)?.asDouble
        val gaiaDistGspphot = gaiaRow?.takeIf { it.size() > 2 && !it[2].isJsonNull }?.get(2)?.asDouble?.takeIf { it.isFinite() && it > 0.0 }
        val gaiaParallax = gaiaRow?.takeIf { it.size() > 3 && !it[3].isJsonNull }?.get(3)?.asDouble?.takeIf { it.isFinite() }
        val gaiaParallaxSnr = gaiaRow?.takeIf { it.size() > 4 && !it[4].isJsonNull }?.get(4)?.asDouble?.takeIf { it.isFinite() }
        // SYN-308: Only invert 1000/parallax when parallax > 0 and SNR >= 5 (Bailer-Jones 2015 / Luri et al. 2018)
        val gaiaDistPc = gaiaDistGspphot ?: if (gaiaParallax != null && gaiaParallax > 0.0 && gaiaParallaxSnr != null && gaiaParallaxSnr >= 5.0) {
            1000.0 / gaiaParallax
        } else null
        val gaiaPhotRp = gaiaRow?.takeIf { it.size() > 5 && !it[5].isJsonNull }?.get(5)?.asDouble?.takeIf { it.isFinite() }
        val gaiaPhotG = gaiaRow?.takeIf { it.size() > 6 && !it[6].isJsonNull }?.get(6)?.asDouble?.takeIf { it.isFinite() }
        val gaiaTeff = gaiaRow?.takeIf { it.size() > 7 && !it[7].isJsonNull }?.get(7)?.asDouble?.takeIf { it.isFinite() && it > 0.0 }
        val gaiaRad = gaiaRow?.takeIf { it.size() > 8 && !it[8].isJsonNull }?.get(8)?.asDouble?.takeIf { it.isFinite() && it > 0.0 }

        val finalRa = raResolved ?: gaiaRa
        val finalDec = decResolved ?: gaiaDec
        // SYN-309/310: Preserve explicit photometric band provenance; never silently label Gaia G/RP as TESS Tmag
        val (finalTMag, resolvedMagBand) = when {
            mastProps?.tMag != null -> mastProps.tMag to "Tmag (MAST TIC)"
            vizierProps?.tMag != null -> vizierProps.tMag to "Tmag (VizieR TIC-8.2)"
            nasaHost?.syTmag != null -> nasaHost.syTmag to "Tmag (NASA Archive)"
            pureCandidate != null && pureCandidate.tmagAvailable && pureCandidate.apparentMag.isFinite() -> pureCandidate.apparentMag to "Tmag (Catalog)"
            gaiaPhotRp != null -> gaiaPhotRp to "Gaia_RP (proxy, not Tmag)"
            gaiaPhotG != null -> gaiaPhotG to "Gaia_G (proxy, not Tmag)"
            else -> null to null
        }
        val finalTeff = mastProps?.teff ?: vizierProps?.teff ?: nasaHost?.stTeff ?: gaiaTeff ?: pureCandidate?.stellarTeffK?.takeIf { it > 0.0 }
        val finalRad = mastProps?.radiusSun ?: vizierProps?.radiusSun ?: nasaHost?.stRad ?: gaiaRad ?: pureCandidate?.stellarRadiusSun?.takeIf { it > 0.0 }
        val finalMass = mastProps?.massSun ?: vizierProps?.massSun ?: nasaHost?.stMass ?: pureCandidate?.stellarMassSun?.takeIf { it > 0.0 }
        val finalDist = mastProps?.distancePc ?: vizierProps?.distancePc ?: nasaHost?.syDist ?: gaiaDistPc ?: pureCandidate?.distancePc?.takeIf { it > 0.0 }
        val finalLum = listOfNotNull(mastProps?.luminosity, vizierProps?.luminosity, nasaHost?.luminositySolar).firstOrNull { it.isFinite() && it > 0.0 }

        MastStarProperties(
            ticId = cleanTic,
            tMag = finalTMag,
            teff = finalTeff,
            radiusSun = finalRad,
            massSun = finalMass,
            distancePc = finalDist,
            ra = finalRa,
            dec = finalDec,
            luminosity = finalLum,
            magBand = resolvedMagBand,
            gaiaMatchAmbiguous = gaiaAmbiguous,
            parallaxSnr = gaiaParallaxSnr
        )
    }

    suspend fun fetchStarProperties(ticId: String): Result<MastStarProperties> = withContext(Dispatchers.IO) {
        try {
            val reqPayload = JsonObject().apply {
                addProperty("service", "Mast.Catalogs.Filtered.Tic")
                addProperty("format", "json")
                val params = JsonObject().apply {
                    addProperty("columns", "ID,ra,dec,Tmag,rad,mass,Teff,d,lum")
                    val filters = com.google.gson.JsonArray().apply {
                        val f = JsonObject().apply {
                            addProperty("paramName", "ID")
                            val v = com.google.gson.JsonArray().apply { add(ticId) }
                            add("values", v)
                        }
                        add(f)
                    }
                    add("filters", filters)
                }
                add("params", params)
            }

            val resp = mastPortalApi.invokePortalQuery(reqPayload.toString())
            require(resp.get("status")?.asString == "COMPLETE") { "MAST TIC incomplete" }
            val dataArray = resp.getAsJsonArray("data")
            if (dataArray != null && dataArray.size() == 1) {
                val row = dataArray[0].asJsonObject
                val requested = ticId.trim().toLongOrNull()
                require(requested != null && requested > 0 && row.get("ID")?.asString?.toLongOrNull() == requested) {
                    "MAST TIC identity mismatch"
                }
                val star = MastStarProperties(
                    ticId = ticId,
                    tMag = row.get("Tmag")?.takeIf { !it.isJsonNull }?.asDouble,
                    teff = row.get("Teff")?.takeIf { !it.isJsonNull }?.asDouble,
                    radiusSun = row.get("rad")?.takeIf { !it.isJsonNull }?.asDouble,
                    massSun = row.get("mass")?.takeIf { !it.isJsonNull }?.asDouble,
                    distancePc = row.get("d")?.takeIf { !it.isJsonNull }?.asDouble,
                    ra = row.get("ra")?.takeIf { !it.isJsonNull }?.asDouble,
                    dec = row.get("dec")?.takeIf { !it.isJsonNull }?.asDouble,
                    luminosity = row.get("lum")?.takeIf { !it.isJsonNull }?.asDouble
                )
                Result.success(star)
            } else {
                Result.failure(Exception("Star TIC $ticId not found in MAST catalog."))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val diagnostic = XilonDiagnostic.record(XilonStage.MAST_TIC, e)
            Result.failure(IllegalStateException(diagnostic))
        }
    }

    companion object {
        // Same relative tolerance as the catalog matchers. Ambiguity is not a detection.
        internal fun uniqueEventIndex(periods: List<Double?>, target: Double?): Int? {
            if (target == null) return periods.indices.singleOrNull()
            if (!target.isFinite() || target <= 0.0) return null
            if (periods.size > 1 && periods.any { it == null || !it.isFinite() || it <= 0.0 }) return null
            return periods.indices.filter { i ->
                val period = periods[i]
                period != null && period.isFinite() && period > 0.0 &&
                    abs(period - target) / target <= 0.05
            }.singleOrNull()
        }

        /**
         * Audit Finding 08: NASA Exoplanet Archive `pscomppars.pl_trandep` is strictly in percent (`%`).
         * Always converts `%` to `ppm` (`* 10_000.0`) without using magnitude heuristics (`< 50.0`).
         */
        fun pscompparsDepthPercentToPpm(depthPercent: Double?): Double? {
            if (depthPercent == null || !depthPercent.isFinite() || depthPercent <= 0.0 || depthPercent > 100.0) {
                return null
            }
            return depthPercent * 10_000.0
        }

        /**
         * Audit Finding 03: Deterministic multi-planet matching by orbital period.
         * Never blindly picks `rows[0]` (which depends on TAP row ordering and breaks multi-planet hosts).
         * When [targetPeriodDays] is supplied, requires a match within [relativePeriodTolerance] (default 5%).
         */
        fun selectMatchingConfirmedPlanet(
            rows: List<com.synthesis.data.remote.dto.ConfirmedExoplanetDto>,
            targetPeriodDays: Double?,
            relativePeriodTolerance: Double = 0.05
        ): com.synthesis.data.remote.dto.ConfirmedExoplanetDto? {
            if (rows.isEmpty()) return null
            val sorted = rows.sortedWith(
                compareBy<com.synthesis.data.remote.dto.ConfirmedExoplanetDto>({ it.plOrbPer ?: Double.MAX_VALUE }, { it.plName ?: "" })
            )
            if (targetPeriodDays != null && targetPeriodDays.isFinite() && targetPeriodDays > 0.0) {
                if (!relativePeriodTolerance.isFinite() || relativePeriodTolerance < 0.0) return null
                return sorted.filter {
                    val period = it.plOrbPer
                    period != null && period.isFinite() && period > 0.0 &&
                        abs(period - targetPeriodDays) / targetPeriodDays <= relativePeriodTolerance
                }.singleOrNull()
            }
            return if (targetPeriodDays == null) sorted.singleOrNull() else null
        }

        /**
         * Audit Finding 03: Deterministic multi-TOI matching by orbital period.
         */
        fun selectMatchingToi(
            rows: List<com.synthesis.data.remote.dto.TessObjectOfInterestDto>,
            targetPeriodDays: Double?,
            relativePeriodTolerance: Double = 0.05
        ): com.synthesis.data.remote.dto.TessObjectOfInterestDto? {
            if (rows.isEmpty()) return null
            val sorted = rows.sortedWith(
                compareBy<com.synthesis.data.remote.dto.TessObjectOfInterestDto>({ it.plOrbPer ?: Double.MAX_VALUE }, { it.toi ?: Double.MAX_VALUE })
            )
            if (targetPeriodDays != null && targetPeriodDays.isFinite() && targetPeriodDays > 0.0) {
                if (!relativePeriodTolerance.isFinite() || relativePeriodTolerance < 0.0) return null
                return sorted.filter {
                    val period = it.plOrbPer
                    period != null && period.isFinite() && period > 0.0 &&
                        abs(period - targetPeriodDays) / targetPeriodDays <= relativePeriodTolerance
                }.singleOrNull()
            }
            return if (targetPeriodDays == null) sorted.singleOrNull() else null
        }

        /**
         * Audit Finding 08 / SYN-311: Inspects explicit MAST table metadata (`fields`) for the `PHASE` column unit.
         * Returns [PhaseUnit.UNKNOWN] if `fields` metadata or `PHASE` unit is absent/unrecognized rather than
         * silently assuming orbital phase.
         */
        fun detectMastPhaseUnit(tableJson: JsonObject?): PhaseUnit =
            when (phaseEncoding(tableJson, false)) {
                "cycles" -> PhaseUnit.ORBITAL_PHASE
                "hours" -> PhaseUnit.HOURS_FROM_MID_TRANSIT
                else -> PhaseUnit.UNKNOWN
            }

        // NASA TESS Science Data Products Description, table 56. PHASE is in days
        // only for the verified DVT schema when the API omits units.
        internal fun phaseEncoding(table: JsonObject?, verifiedDvt: Boolean): String? {
            val fields = table?.get("fields")?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
            val columns = fields.filter { it.isJsonObject }.map { it.asJsonObject }
            fun label(o: JsonObject, key: String) = o.get(key)?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
            fun name(o: JsonObject) = label(o, "colname").ifBlank { label(o, "name") }.uppercase(Locale.US)
            val column = columns.singleOrNull { name(it) == "PHASE" } ?: return null
            return when (label(column, "unit").lowercase(Locale.US)) {
                "h", "hr", "hrs", "hour", "hours" -> "hours"
                "phase", "cycle", "cycles", "1", "dimensionless", "orbital phase" -> "cycles"
                "d", "day", "days" -> "days"
                "" -> if (verifiedDvt && label(column, "colname") == "PHASE" &&
                    columns.map { name(it) }.containsAll(listOf("LC_DETREND", "MODEL_INIT")) &&
                    label(column, "description").contains("Phase using period and epoch", ignoreCase = true))
                    "days" else null
                else -> null
            }
        }
    }
}


data class MastEventChoice(val tic: String, val sector: String, val tce: String, val periodDays: Double)
class MastEventSelectionRequired(val choices: List<MastEventChoice>) : IllegalStateException(
    if (choices.isEmpty()) "MAST: niciun antet TCE verificabil; identificarea semnalului rămâne neconcludentă."
    else "Selectează un eveniment TCE verificat. Fiecare semnal este analizat separat."
)
