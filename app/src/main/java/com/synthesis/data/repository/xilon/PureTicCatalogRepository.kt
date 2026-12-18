package com.synthesis.data.repository.xilon

import com.synthesis.data.remote.api.requireTapRows
import com.synthesis.data.local.dao.CachedExoplanetDao
import com.synthesis.data.local.dao.PureTicDao
import com.synthesis.data.local.entity.PureTicEntity
import com.synthesis.data.remote.api.ExoplanetArchiveApi
import com.synthesis.data.remote.api.SimbadTapApi
import com.synthesis.data.remote.api.VizieRTapApi
import com.synthesis.domain.model.ExoplanetCandidate
import com.synthesis.domain.model.ExoplanetCatalogSource
import com.synthesis.domain.model.TfopwgDisposition
import com.synthesis.domain.model.xilon.MastStarProperties
import com.synthesis.domain.model.xilon.PureTicCandidate
import com.synthesis.domain.model.xilon.TargetStarCandidate
import com.synthesis.engine.astrometry.AstrometryEngine
import com.synthesis.engine.physics.AstrophysicsConstants
import com.synthesis.engine.validation.TessHeasarcValidationEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedReader
import java.io.StringReader
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * A TIC identifies a host, not a TOI candidate. Only structured provider keys
 * from trusted NASA source paths, or typed bundled seeds, establish a designation.
 */
internal fun resolvedOfficialToiId(candidate: PureTicCandidate): String? {
    fun canonical(raw: String): String? {
        val fields = raw.split('.')
        if (fields.size != 2 || !fields[0].matches(Regex("[1-9][0-9]{0,8}")) ||
            !fields[1].matches(Regex("[0-9]{1,2}"))) return null
        val suffix = fields[1].padEnd(2, '0')
        return if (suffix == "00") null else "${fields[0]}.$suffix"
    }
    candidate.officialToiId?.let { return canonical(it) }
    if (candidate.discoveryOrigin != "NASA Exoplanet Archive TAP Live (toi table)" &&
        candidate.discoveryOrigin != "NASA Exoplanet Archive TAP Live Polling") return null
    val prefix = "${candidate.ticId}_TOI_"
    return if (candidate.candidateKey.startsWith(prefix)) canonical(candidate.candidateKey.removePrefix(prefix)) else null
}

@Singleton
class PureTicCatalogRepository @Inject constructor(
    private val pureTicDao: PureTicDao,
    private val cachedExoplanetDao: CachedExoplanetDao,
    private val astrometryEngine: AstrometryEngine,
    private val validationEngine: TessHeasarcValidationEngine,
    private val exoplanetArchiveApi: ExoplanetArchiveApi,
    private val simbadTapApi: SimbadTapApi,
    private val vizieRTapApi: VizieRTapApi,
    private val okHttpClient: OkHttpClient
) {
    private val repositoryScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val liveQueueMutex = Mutex()
    private val liveBatchQueue = ArrayDeque<PureTicCandidate>()
    private var nasaToiQueryCursor = 0
    private var lowestFetchedToi: Double? = null
    private var vizierPhtExhausted = false
    private var vizierCooldownUntilMs = 0L
    private var exofopCtoiCooldownUntilMs = 0L
    private var exofopCtoiCachedRows: List<PureTicCandidate> = emptyList()
    private var exofopCtoiLastFetchedMs = 0L

    // NASA TAP snapshot. Keep the same identity as live TOI imports.
    private val baseCatalog = listOf(
        PureTicCandidate(
            ticId = "142087638",
            name = "TIC 142087638 • TOI-2404.01",
            sector = "Sector neverificat",
            apparentMag = 11.1464,
            estimatedPeriodDays = 20.362741,
            transitDurationHours = 4.5890238,
            transitDepthPpm = 1126.8782473,
            stellarTeffK = 6142.0,
            stellarRadiusSun = 1.18003,
            distancePc = 295.737,
            raDeg = 98.442149,
            decDeg = -74.190098,
            discoveryOrigin = "NASA Exoplanet Archive • TOI 2404.01 • 2026-12-17",
            whyNoToi = "TOI 2404.01 • TFOPWG PC la data importului",
            potentialPlanetaryType = "Rază din tabelul TOI: 4.2523478 R⊕",
            scientificPriority = "NASA TOI • PC",
            scientificNotes = "Instantaneu TOI. Valorile pot diferi de soluția publicată în PSCompPars.",
            isLiveIngested = false,
            candidateKey = "142087638_TOI_2404.01",
            officialToiId = "2404.01",
            toiCatalogRadiusEarth = 4.2523478,
            toiCatalogTeqK = 751.630191,
            toiCatalogInsolation = 75.428916,
            toiCatalogRowUpdated = "2024-12-05 16:02:02"
        ),
        PureTicCandidate(
            ticId = "110996418",
            name = "TIC 110996418 • TOI-5171.01",
            sector = "Sector neverificat",
            apparentMag = 13.4003,
            estimatedPeriodDays = 15.7814103,
            transitDurationHours = 3.9122053,
            transitDepthPpm = 11238.72916,
            stellarTeffK = 5780.0,
            stellarRadiusSun = 1.0,
            distancePc = 696.695,
            raDeg = 188.696788,
            decDeg = -10.31971,
            discoveryOrigin = "NASA Exoplanet Archive • TOI 5171.01 • 2026-12-17",
            whyNoToi = "TOI 5171.01 • TFOPWG PC la data importului",
            potentialPlanetaryType = "Rază din tabelul TOI: 10.8171259 R⊕",
            scientificPriority = "NASA TOI • PC",
            scientificNotes = "Instantaneu TOI. Valorile pot diferi de soluția publicată în PSCompPars.",
            isLiveIngested = false,
            candidateKey = "110996418_TOI_5171.01",
            officialToiId = "5171.01",
            toiCatalogRadiusEarth = 10.8171259,
            toiCatalogTeqK = 726.6525784,
            toiCatalogInsolation = 65.8913305,
            toiCatalogRowUpdated = "2026-07-15 12:03:17"
        ),
        PureTicCandidate(
            ticId = "192790476",
            name = "TIC 192790476 • TOI-2459 b",
            sector = "Sector neverificat",
            apparentMag = 9.3951,
            estimatedPeriodDays = 19.1047019,
            transitDurationHours = 3.2516728,
            transitDepthPpm = 1906.0596245,
            stellarTeffK = 4195.0,
            stellarRadiusSun = 0.675093,
            distancePc = 36.6113,
            raDeg = 82.143332,
            decDeg = -39.373046,
            discoveryOrigin = "NASA Exoplanet Archive • TOI 2459.01 • 2026-12-17",
            whyNoToi = "TOI 2459.01 • TFOPWG CP la data importului",
            potentialPlanetaryType = "Rază din tabelul TOI: 2.9365337 R⊕",
            scientificPriority = "NASA TOI • CP",
            scientificNotes = "Instantaneu TOI. Valorile pot diferi de soluția publicată în PSCompPars.",
            isLiveIngested = false,
            candidateKey = "192790476_TOI_2459.01",
            officialToiId = "2459.01",
            toiCatalogRadiusEarth = 2.9365337,
            toiCatalogTeqK = 435.7259839,
            toiCatalogInsolation = 8.5187297,
            toiCatalogRowUpdated = "2024-09-02 12:03:01"
        ),
        PureTicCandidate(
            ticId = "260128333",
            name = "TIC 260128333 • TOI-1338 b",
            sector = "Sector neverificat",
            apparentMag = 11.4881,
            estimatedPeriodDays = 95.174,
            transitDurationHours = 11.6316864,
            transitDepthPpm = 2600.061605,
            stellarTeffK = 5723.2,
            stellarRadiusSun = 1.51811,
            distancePc = 399.017,
            raDeg = 92.133096,
            decDeg = -59.540985,
            discoveryOrigin = "NASA Exoplanet Archive • TOI 1338.01 • 2026-12-17",
            whyNoToi = "TOI 1338.01 • TFOPWG CP la data importului",
            potentialPlanetaryType = "Rază din tabelul TOI: 7.8498891 R⊕",
            scientificPriority = "NASA TOI • CP",
            scientificNotes = "Instantaneu TOI. Valorile pot diferi de soluția publicată în PSCompPars.",
            isLiveIngested = false,
            candidateKey = "260128333_TOI_1338.01",
            officialToiId = "1338.01",
            toiCatalogRadiusEarth = 7.8498891,
            toiCatalogTeqK = 254.6525048,
            toiCatalogInsolation = 0.9938316,
            toiCatalogRowUpdated = "2024-08-13 12:02:59"
        ),
        PureTicCandidate(
            ticId = "103633434",
            name = "TIC 103633434 • TOI-1235 b",
            sector = "Sector neverificat",
            apparentMag = 9.91924,
            estimatedPeriodDays = 3.4447015,
            transitDurationHours = 1.912,
            transitDepthPpm = 796.0,
            stellarTeffK = 3912.0,
            stellarRadiusSun = 0.63,
            distancePc = 39.6345,
            raDeg = 152.218255,
            decDeg = 69.27662,
            discoveryOrigin = "NASA Exoplanet Archive • TOI 1235.01 • 2026-12-17",
            whyNoToi = "TOI 1235.01 • TFOPWG CP la data importului",
            potentialPlanetaryType = "Rază din tabelul TOI: 2.00495 R⊕",
            scientificPriority = "NASA TOI • CP",
            scientificNotes = "Instantaneu TOI. Valorile pot diferi de soluția publicată în PSCompPars.",
            isLiveIngested = false,
            candidateKey = "103633434_TOI_1235.01",
            officialToiId = "1235.01",
            toiCatalogRadiusEarth = 2.00495,
            toiCatalogTeqK = 1086.0,
            toiCatalogInsolation = 231.437,
            toiCatalogRowUpdated = "2024-04-02 10:08:02"
        ),
        PureTicCandidate(
            ticId = "166184428",
            name = "TIC 166184428 • TOI-4336 A b",
            sector = "Sector neverificat",
            apparentMag = 11.0196,
            estimatedPeriodDays = 16.3363665,
            transitDurationHours = 1.9933922,
            transitDepthPpm = 3884.6785375,
            stellarTeffK = 3365.0,
            stellarRadiusSun = 0.326568,
            distancePc = 22.5455,
            raDeg = 206.107013,
            decDeg = -40.337351,
            discoveryOrigin = "NASA Exoplanet Archive • TOI 4336.01 • 2026-12-17",
            whyNoToi = "TOI 4336.01 • TFOPWG CP la data importului",
            potentialPlanetaryType = "Rază din tabelul TOI: 2.0492403 R⊕",
            scientificPriority = "NASA TOI • CP",
            scientificNotes = "Instantaneu TOI. Valorile pot diferi de soluția publicată în PSCompPars.",
            isLiveIngested = false,
            candidateKey = "166184428_TOI_4336.01",
            officialToiId = "4336.01",
            toiCatalogRadiusEarth = 2.0492403,
            toiCatalogTeqK = 290.9398052,
            toiCatalogInsolation = 1.6932987,
            toiCatalogRowUpdated = "2025-11-17 12:03:38"
        ),
        PureTicCandidate(
            ticId = "27491137",
            name = "TIC 27491137 • TOI-2076 c",
            sector = "Sector neverificat",
            apparentMag = 8.3745,
            estimatedPeriodDays = 21.0153047,
            transitDurationHours = 4.315,
            transitDepthPpm = 2072.0,
            stellarTeffK = 5149.6,
            stellarRadiusSun = 0.77,
            distancePc = 41.9091,
            raDeg = 217.392016,
            decDeg = 39.790399,
            discoveryOrigin = "NASA Exoplanet Archive • TOI 2076.03 • 2026-12-17",
            whyNoToi = "TOI 2076.03 • TFOPWG CP la data importului",
            potentialPlanetaryType = "Rază din tabelul TOI: 3.78219 R⊕",
            scientificPriority = "NASA TOI • CP",
            scientificNotes = "Instantaneu TOI. Valorile pot diferi de soluția publicată în PSCompPars.",
            isLiveIngested = false,
            candidateKey = "27491137_TOI_2076.03",
            officialToiId = "2076.03",
            toiCatalogRadiusEarth = 3.78219,
            toiCatalogTeqK = 641.0,
            toiCatalogInsolation = 28.033,
            toiCatalogRowUpdated = "2023-02-24 12:02:44"
        ),
        PureTicCandidate(
            ticId = "307958020",
            name = "TIC 307958020 • TOI-4633 c",
            sector = "Sector neverificat",
            apparentMag = 8.3498,
            estimatedPeriodDays = 271.938639,
            transitDurationHours = 11.1292466,
            transitDepthPpm = 483.1688883,
            stellarTeffK = 5490.04,
            stellarRadiusSun = 1.5819,
            distancePc = 95.2016,
            raDeg = 256.843102,
            decDeg = 62.475548,
            discoveryOrigin = "NASA Exoplanet Archive • TOI 4633.01 • 2026-12-17",
            whyNoToi = "TOI 4633.01 • TFOPWG CP la data importului",
            potentialPlanetaryType = "Rază din tabelul TOI: 3.5295923 R⊕",
            scientificPriority = "NASA TOI • CP",
            scientificNotes = "Instantaneu TOI. Valorile pot diferi de soluția publicată în PSCompPars.",
            isLiveIngested = false,
            candidateKey = "307958020_TOI_4633.01",
            officialToiId = "4633.01",
            toiCatalogRadiusEarth = 3.5295923,
            toiCatalogTeqK = 268.5690786,
            toiCatalogInsolation = 1.2295467,
            toiCatalogRowUpdated = "2025-04-21 12:03:49"
        )
    )

    private val _dynamicCatalogFlow = MutableStateFlow<List<PureTicCandidate>>(
        baseCatalog.map { sanitizeCandidateSector(it) }
    )
    val dynamicCatalogFlow: StateFlow<List<PureTicCandidate>> = _dynamicCatalogFlow.asStateFlow()

    init {
        repositoryScope.launch {
            // Static snapshots are supplied from this build. Never revive obsolete Room seeds.
            try {
                pureTicDao.observeAll().collect { entities ->
                    val dbCandidates = entities
                        .filter { it.isLiveIngested }
                        .map { sanitizeCandidateSector(it.toDomainModel()) }
                    val dbKeys = dbCandidates.map { it.candidateKey }.toSet()
                    val missingDefaults = baseCatalog
                        .filter { it.candidateKey !in dbKeys && dbCandidates.none { d -> d.ticId == it.ticId && d.name == it.name } }
                        .map { sanitizeCandidateSector(it) }
                    _dynamicCatalogFlow.value = (dbCandidates + missingDefaults)
                        .distinctBy { it.candidateKey }
                        .sortedByDescending { it.ingestionTimestamp }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            }
        }
    }

    private fun sanitizeCandidateSector(candidate: PureTicCandidate): PureTicCandidate {
        // SYN-031 / SYN-259: Accept valid (0,0) and near-zero ICRS coordinates via hasValidIcrsCoordinates;
        // represent missing coordinates with Double.NaN + hasValidCoordinates = false.
        val fallbackRa = candidate.raDeg.takeIf { candidate.hasValidCoordinates && it.isFinite() }
        val fallbackDec = candidate.decDeg.takeIf { candidate.hasValidCoordinates && it.isFinite() }
        val resolvedCoords = astrometryEngine.resolveCanonicalIcrsCoordinatesOrNull(
            ticId = candidate.ticId,
            fallbackRa = fallbackRa,
            fallbackDec = fallbackDec
        )
        // Preserve original catalog/MAST sector verbatim; never silently overwrite with a local geometric FOV estimate.
        val geometric = candidate.discoveryOrigin == "NASA Exoplanet Archive TAP Live (toi table)" ||
            candidate.discoveryOrigin.startsWith("NASA/IPAC ExoFOP-TESS CTOI Live") ||
            candidate.discoveryOrigin.startsWith("VizieR TAP Live: Planet Hunters")
        val sectorClean = if (geometric && candidate.sector.startsWith("Sector ")) {
            "Estimare geometrică • ${candidate.sector}"
        } else candidate.sector
        val aAu = if (candidate.stellarMassSun > 0.0 && (candidate.estimatedPeriodDays ?: 0.0) > 0.0) {
            AstrophysicsConstants.semiMajorAxisAu(candidate.stellarMassSun, candidate.estimatedPeriodDays!!)
        } else 0.0
        val realHz = if (aAu > 0.0 && candidate.stellarTeffK > 0.0 && candidate.stellarRadiusSun > 0.0) {
            AstrophysicsConstants.isInHabitableZone(candidate.stellarTeffK, candidate.stellarRadiusSun, aAu, optimistic = true)
        } else if (candidate.isLiveIngested && candidate.stellarMassSun <= 0.0) {
            candidate.isInHabitableZone
        } else false

        // SYN-064 / SYN-262: Unanalyzed static entries have unmeasured SNR/symmetry (NaN, not 0.0)
        val cleanSnr = if (!candidate.isLiveIngested || !candidate.snrMeasured) Double.NaN else candidate.snrSigma
        val cleanSym = if (!candidate.symmetryMeasured) Double.NaN else candidate.profileSymmetryDeltaSigma
        val validCoords = resolvedCoords != null

        return candidate.copy(
            sector = sectorClean,
            raDeg = resolvedCoords?.first ?: Double.NaN,
            decDeg = resolvedCoords?.second ?: Double.NaN,
            hasValidCoordinates = validCoords,
            isInHabitableZone = realHz,
            isHabitableZone = realHz,
            snr = cleanSnr,
            snrSigma = cleanSnr,
            snrMeasured = cleanSnr.isFinite() && cleanSnr > 0.0,
            profileSymmetryDeltaSigma = cleanSym,
            symmetryMeasured = cleanSym.isFinite(),
            tmagAvailable = candidate.tmagAvailable && candidate.apparentMag.isFinite()
        )
    }

    fun getPureTicCatalog(): List<PureTicCandidate> = _dynamicCatalogFlow.value

    fun getCandidateByTic(ticId: String): PureTicCandidate? {
        val clean = extractStrictTicDigits(ticId) ?: return null
        return _dynamicCatalogFlow.value.firstOrNull { it.ticId == clean }
            ?: baseCatalog.firstOrNull { it.ticId == clean }

    }

    /**
     * Fetches the next genuinely unseen candidate from live remote catalogs (VizieR PHT II or NASA TOI TAP).
     * Never recycles static local entries or fabricates live detections.
     */
    suspend fun fetchNextLiveCandidate(sectorHint: Int? = null): PureTicCandidate? = withContext(Dispatchers.IO) {
        val remoteCand = fetchNextRealCandidateFromRemoteCatalogs(sectorHint) ?: return@withContext null
        pureTicDao.insert(PureTicEntity.fromDomainModel(remoteCand))
        val updated = _dynamicCatalogFlow.value.filter { it.candidateKey != remoteCand.candidateKey }
        _dynamicCatalogFlow.value = listOf(remoteCand) + updated
        remoteCand
    }

    private suspend fun fetchNextRealCandidateFromRemoteCatalogs(sectorHint: Int?): PureTicCandidate? = withContext(Dispatchers.IO) {
        val existingCandidateKeys = _dynamicCatalogFlow.value.map { it.candidateKey }.toSet()

        // 1. Drain next unseen real candidate already fetched in current live batch
        val buffered = liveQueueMutex.withLock {
            var next: PureTicCandidate? = null
            while (liveBatchQueue.isNotEmpty()) {
                val cand = liveBatchQueue.removeFirst()
                if (cand.candidateKey !in existingCandidateKeys) {
                    next = cand.copy(ingestionTimestamp = System.currentTimeMillis())
                    break
                }
            }
            next
        }
        if (buffered != null) return@withContext buffered

        val nowMs = System.currentTimeMillis()

        // 2. Primary Live Source: Official NASA/IPAC ExoFOP-TESS Community TOI (CTOI) CSV feed
        // Fast (~2s), unblocked, 4,300+ genuine unpromoted CTOIs updated continuously.
        if (nowMs >= exofopCtoiCooldownUntilMs) {
            try {
                val ctoiCand = fetchUnseenCandidateFromExoFopCtoi(existingCandidateKeys)
                if (ctoiCand != null) return@withContext ctoiCand
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                exofopCtoiCooldownUntilMs = System.currentTimeMillis() + 60_000L
            }
        }

        // 3. Secondary Live Source: NASA Exoplanet Archive TOI TAP (Cloudflare-safe ADQL without IS NOT NULL)
        try {
            val nasaToiCand = fetchUnseenCandidateFromNasaToi(sectorHint ?: 1)
            if (nasaToiCand != null) return@withContext nasaToiCand
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }

        // 4. Tertiary Fallback: VizieR TAP Planet Hunters TESS II CTOI catalog (with timeout cooldown)
        if (!vizierPhtExhausted && nowMs >= vizierCooldownUntilMs) {
            try {
                val vizierCand = fetchPureTicFromVizieRPhtCatalog(sectorHint ?: 10)
                if (vizierCand != null) return@withContext vizierCand
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                vizierCooldownUntilMs = System.currentTimeMillis() + 300_000L
            }
        }
        null
    }

    private suspend fun fetchUnseenCandidateFromExoFopCtoi(existingCandidateKeys: Set<String>): PureTicCandidate? = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        val cacheExpired = exofopCtoiCachedRows.isEmpty() || (nowMs - exofopCtoiLastFetchedMs) > 15 * 60_000L
        if (cacheExpired) {
            val url = "https://exofop.ipac.caltech.edu/tess/download_ctoi.php?sort=ctoi&output=csv"
            val req = Request.Builder().url(url).get().build()
            val parsed = okHttpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    exofopCtoiCooldownUntilMs = System.currentTimeMillis() + 60_000L
                    return@withContext null
                }
                val body = resp.body?.string() ?: return@withContext null
                parseExoFopCtoiCsv(body)
            }
            if (parsed.isNotEmpty()) {
                exofopCtoiCachedRows = parsed
                exofopCtoiLastFetchedMs = System.currentTimeMillis()
            }
        }

        val unseenBatch = mutableListOf<PureTicCandidate>()
        val seenInBatch = HashSet<String>(existingCandidateKeys)
        for (cand in exofopCtoiCachedRows) {
            if (!seenInBatch.add(cand.candidateKey)) continue
            unseenBatch.add(cand.copy(ingestionTimestamp = System.currentTimeMillis()))
            if (unseenBatch.size >= 120) break
        }

        if (unseenBatch.isEmpty()) return@withContext null
        val first = unseenBatch.first()
        if (unseenBatch.size > 1) {
            liveQueueMutex.withLock {
                unseenBatch.drop(1).forEach { liveBatchQueue.addLast(it) }
            }
        }
        first
    }

    private fun parseExoFopCtoiCsv(csvText: String): List<PureTicCandidate> {
        val reader = BufferedReader(StringReader(csvText))
        val headerLine = reader.readLine() ?: return emptyList()
        val headers = parseCsvRow(headerLine).map { it.trim() }
        val colIndex = headers.withIndex().associate { (idx, name) -> name to idx }

        val idxTic = colIndex["TIC ID"] ?: return emptyList()
        val idxCtoi = colIndex["CTOI"] ?: return emptyList()
        val idxPromoted = colIndex["Promoted to TOI"]
        val idxUserDisp = colIndex["User Disposition"]
        val idxTfopDisp = colIndex["TFOPWG Disposition"]
        val idxTmag = colIndex["TESS Mag"]
        val idxRa = colIndex["RA"]
        val idxDec = colIndex["Dec"]
        val idxPeriod = colIndex["Period (days)"]
        val idxDepthPpm = colIndex["Depth ppm"]
        val idxDuration = colIndex["Duration (hrs)"]
        val idxRpEarth = colIndex["Planet Radius (R_Earth)"]
        val idxInsol = colIndex["Insolation (Earth Flux)"]
        val idxDist = colIndex["Stellar Distance (pc)"]
        val idxTeff = colIndex["Stellar Eff Temp (K)"]
        val idxRadSun = colIndex["Stellar Radius (R_Sun)"]
        val idxLastMod = colIndex["CTOI lastmod"]
        val idxUser = colIndex["User"]
        val idxPaper = colIndex["Paper"]
        val idxNotes = colIndex["Notes"]

        data class ScoredCtoi(val lastMod: String, val isUnpromoted: Boolean, val candidate: PureTicCandidate)
        val parsed = mutableListOf<ScoredCtoi>()
        val seenKeys = HashSet<String>()

        while (true) {
            val line = reader.readLine() ?: break
            if (line.isBlank()) continue
            val cols = parseCsvRow(line)
            if (cols.size <= idxCtoi) continue

            // SYN-266: Strict TIC validation (do not silently concatenate stray digits)
            val rawTic = extractStrictTicDigits(cols.getOrNull(idxTic).orEmpty()) ?: continue

            val tfopDisp = idxTfopDisp?.let { cols.getOrNull(it)?.trim() }.orEmpty()
            val userDisp = idxUserDisp?.let { cols.getOrNull(it)?.trim() }.orEmpty()
            val dispUpper = (tfopDisp.ifBlank { userDisp }).uppercase(Locale.US)
            if (dispUpper in setOf("FP", "FA", "EB", "SB", "NEB", "BEB")) continue

            val ra = idxRa?.let { cols.getOrNull(it)?.trim()?.toDoubleOrNull() }?.takeIf { it.isFinite() } ?: continue
            val dec = idxDec?.let { cols.getOrNull(it)?.trim()?.toDoubleOrNull() }?.takeIf { it.isFinite() } ?: continue
            if (!astrometryEngine.hasValidIcrsCoordinates(ra, dec)) continue
            val depthPpm = idxDepthPpm?.let { cols.getOrNull(it)?.trim()?.toDoubleOrNull() }?.takeIf { it.isFinite() && it > 0.0 && it < 1_000_000.0 } ?: continue

            // SYN-260: Never fabricate "$rawTic.01" when CTOI column is blank
            val rawCtoi = cols.getOrNull(idxCtoi)?.trim().orEmpty()
            val ctoiLabel = rawCtoi.ifBlank { "UNASSIGNED" }
            val compositeKey = "${rawTic}_CTOI_${rawCtoi.ifBlank { "${depthPpm}_${idxPeriod?.let { cols.getOrNull(it)?.trim() }.orEmpty()}" }}"
            // SYN-265: Deduplicate per candidate key rather than TIC alone to preserve multi-planet hosts
            if (!seenKeys.add(compositeKey)) continue

            val promotedToi = idxPromoted?.let { cols.getOrNull(it)?.trim() }.orEmpty()
            val isUnpromoted = promotedToi.isBlank()
            val periodDays = idxPeriod?.let { cols.getOrNull(it)?.trim()?.toDoubleOrNull() }?.takeIf { it.isFinite() && it > 0.0 }
            val durHours = idxDuration?.let { cols.getOrNull(it)?.trim()?.toDoubleOrNull() }?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
            // SYN-064 / SYN-262: Preserve valid <=0 Tmag; represent missing Tmag with NaN + tmagAvailable=false
            val tmagVal = idxTmag?.let { cols.getOrNull(it)?.trim()?.toDoubleOrNull() }?.takeIf { it.isFinite() }
            val teff = idxTeff?.let { cols.getOrNull(it)?.trim()?.toDoubleOrNull() }?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
            val radSun = idxRadSun?.let { cols.getOrNull(it)?.trim()?.toDoubleOrNull() }?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
            val distPc = idxDist?.let { cols.getOrNull(it)?.trim()?.toDoubleOrNull() }?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
            val insol = idxInsol?.let { cols.getOrNull(it)?.trim()?.toDoubleOrNull() }?.takeIf { it.isFinite() && it > 0.0 }
            val rpEarth = idxRpEarth?.let { cols.getOrNull(it)?.trim()?.toDoubleOrNull() }?.takeIf { it.isFinite() && it > 0.0 }
                ?: if (radSun > 0.0) AstrophysicsConstants.earthRadiusFromTransitDepth(radSun, depthPpm) else 0.0
            val lastMod = idxLastMod?.let { cols.getOrNull(it)?.trim() }.orEmpty()
            val userTag = idxUser?.let { cols.getOrNull(it)?.trim() }.orEmpty()
            val paper = idxPaper?.let { cols.getOrNull(it)?.trim() }.orEmpty()
            val notes = idxNotes?.let { cols.getOrNull(it)?.trim() }.orEmpty()

            val ecl = astrometryEngine.equatorialToEcliptic(ra, dec)
            val sectors = validationEngine.calculateObservedSectors(rawTic, ecl.lambdaDeg, ecl.betaDeg)
            val sectorFormatted = if (sectors.isNotEmpty()) {
                val top = sectors.take(2)
                "Sector ${top.joinToString(" / ")} (${top.joinToString(", ") { "s${String.format(Locale.US, "%04d", it)}" }})"
            } else "ExoFOP-TESS Live"

            // SYN-261: Never invent PC disposition when blank; use UNKNOWN
            val dispLabel = dispUpper.ifBlank { "UNKNOWN" }
            val isHz = AstrophysicsConstants.habitableZoneFluxStatus(insol, teff) == "IN_HZ"
            val originSuffix = listOfNotNull(
                userTag.takeIf { it.isNotBlank() }?.let { "User: $it" },
                paper.takeIf { it.isNotBlank() }
            ).joinToString(" • ")

            val cand = PureTicCandidate(
                ticId = rawTic,
                name = if (isUnpromoted) {
                    "TIC $rawTic • CTOI-$ctoiLabel (ExoFOP Live • Fără TOI)"
                } else {
                    "TIC $rawTic • CTOI-$ctoiLabel / TOI-$promotedToi (ExoFOP Live)"
                },
                sector = sectorFormatted,
                tmag = tmagVal ?: Double.NaN,
                apparentMag = tmagVal ?: Double.NaN,
                periodDays = periodDays,
                estimatedPeriodDays = periodDays,
                transitDurationHours = durHours,
                transitDepthPpm = depthPpm,
                stellarTeffK = teff,
                stellarRadiusSun = radSun,
                stellarMassSun = 0.0,
                distancePc = distPc,
                discoveryOrigin = if (originSuffix.isNotBlank()) {
                    "NASA/IPAC ExoFOP-TESS CTOI Live ($originSuffix)"
                } else {
                    "NASA/IPAC ExoFOP-TESS CTOI Live"
                },
                whyNoToi = if (isUnpromoted) {
                    "Candidat CTOI-$ctoiLabel descărcat live din ExoFOP-TESS fără desemnare TOI oficială (dispoziție $dispLabel)."
                } else {
                    "ARE DEJA NUME OFICIAL: CTOI-$ctoiLabel promovat la TOI-$promotedToi (dispoziție $dispLabel)."
                },
                potentialPlanetaryType = if (rpEarth > 0.0) {
                    "Candidat CTOI (${String.format(Locale.US, "%.2f", rpEarth)} R⊕)"
                } else {
                    "Candidat CTOI ($dispLabel)"
                },
                isHabitableZone = isHz,
                isInHabitableZone = isHz,
                scientificPriority = if (isUnpromoted) "EXOFOP CTOI LIVE ($dispLabel)" else "EXOFOP TOI-$promotedToi ($dispLabel)",
                scientificNotes = buildString {
                    append("TIC $rawTic / CTOI-$ctoiLabel | Depth=${depthPpm.toInt()} ppm")
                    if (periodDays != null) append(", P=${String.format(Locale.US, "%.3f", periodDays)} d")
                    if (lastMod.isNotBlank()) append(" | Actualizat: ${lastMod.take(10)}")
                    if (notes.isNotBlank()) append(" | ${notes.take(120)}")
                },
                isLiveIngested = true,
                ingestionTimestamp = System.currentTimeMillis(),
                snr = Double.NaN,
                snrSigma = Double.NaN,
                profileSymmetryDeltaSigma = Double.NaN,
                raDeg = ra,
                decDeg = dec,
                candidateKey = compositeKey,
                hasValidCoordinates = true,
                tmagAvailable = tmagVal != null,
                snrMeasured = false,
                symmetryMeasured = false
            )
            parsed.add(ScoredCtoi(lastMod = lastMod, isUnpromoted = isUnpromoted, candidate = sanitizeCandidateSector(cand)))
        }

        // Prioritize unpromoted CTOIs sorted by most recent modification timestamp descending
        return parsed
            .sortedWith(compareByDescending<ScoredCtoi> { it.isUnpromoted }.thenByDescending { it.lastMod })
            .map { it.candidate }
    }

    private fun parseCsvRow(line: String): List<String> {
        val result = ArrayList<String>(76)
        val sb = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val ch = line[i]
            when {
                ch == '"' -> {
                    if (inQuotes && i + 1 < line.length && line[i + 1] == '"') {
                        sb.append('"')
                        i++
                    } else {
                        inQuotes = !inQuotes
                    }
                }
                ch == ',' && !inQuotes -> {
                    result.add(sb.toString())
                    sb.setLength(0)
                }
                else -> sb.append(ch)
            }
            i++
        }
        result.add(sb.toString())
        return result
    }

    private suspend fun fetchUnseenCandidateFromNasaToi(sectorHint: Int): PureTicCandidate? = withContext(Dispatchers.IO) {
        val existingCandidateKeys = _dynamicCatalogFlow.value.map { it.candidateKey }.toSet()
        val selectCols = "toi,tid,tfopwg_disp,ra,dec,st_tmag,st_teff,st_rad,st_dist,pl_orbper,pl_trandurh,pl_trandep,pl_rade,pl_insol,pl_eqt,toi_created,rowupdate"

        // Try up to 3 distinct Cloudflare-safe ADQL windows (never use IS NOT NULL; use > 0 instead)
        repeat(3) {
            val slot = (nasaToiQueryCursor + sectorHint) % 8
            nasaToiQueryCursor++
            val cursorBound = lowestFetchedToi
            val adql = when (slot) {
                0 -> if (cursorBound != null && cursorBound > 150.0) {
                    "select top 150 $selectCols from toi where tfopwg_disp='PC' and toi < $cursorBound and pl_trandep > 0 and pl_orbper > 0 order by toi desc"
                } else {
                    "select top 150 $selectCols from toi where tfopwg_disp='PC' and pl_trandep > 0 and pl_orbper > 0 order by toi desc"
                }
                1 -> "select top 150 $selectCols from toi where tfopwg_disp='PC' and pl_trandep > 0 and pl_orbper > 0 order by toi asc"
                2 -> "select top 150 $selectCols from toi where tfopwg_disp='APC' and pl_trandep > 0 and pl_orbper > 0 order by toi desc"
                3 -> "select top 150 $selectCols from toi where tfopwg_disp='PC' and pl_trandep > 0 and pl_orbper > 0 order by pl_trandep desc"
                4 -> "select top 150 $selectCols from toi where tfopwg_disp='PC' and pl_trandep > 0 and pl_orbper > 0 order by pl_orbper asc"
                5 -> "select top 150 $selectCols from toi where tfopwg_disp='PC' and pl_trandep > 0 and pl_orbper > 0 order by st_tmag asc"
                6 -> "select top 150 $selectCols from toi where tfopwg_disp='KP' and pl_trandep > 0 and pl_orbper > 0 order by toi desc"
                else -> "select top 150 $selectCols from toi where tfopwg_disp in ('PC','APC') and pl_rade > 0 and pl_trandep > 0 and pl_orbper > 0 order by pl_rade asc"
            }

            val rows = exoplanetArchiveApi.queryToiTable(adql)
            val minToiInBatch = rows.mapNotNull { it.toi }.minOrNull()
            if (slot == 0 && minToiInBatch != null) {
                lowestFetchedToi = minToiInBatch
            }

            val newlyParsed = mutableListOf<PureTicCandidate>()
            val existingKeys = _dynamicCatalogFlow.value.map { it.candidateKey }.toSet()
            val seenInBatch = HashSet<String>(existingKeys)
            for (row in rows) {
                val rawTic = extractStrictTicDigits(row.tid?.toString().orEmpty()) ?: continue
                val toi = row.toi?.takeIf { it.isFinite() && it > 0.0 } ?: continue
                val toiKey = "${rawTic}_TOI_$toi"
                if (!seenInBatch.add(toiKey)) continue
                val ra = row.ra?.takeIf { it.isFinite() } ?: continue
                val dec = row.dec?.takeIf { it.isFinite() } ?: continue
                if (!astrometryEngine.hasValidIcrsCoordinates(ra, dec)) continue
                val teff = row.stTeff?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
                val radSun = row.stRad?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
                val period = row.plOrbPer?.takeIf { it.isFinite() && it > 0.0 } ?: continue
                val depthPpm = row.plTranDep?.takeIf { it.isFinite() && it > 0.0 && it < 1_000_000.0 } ?: continue
                val durH = row.plTranDurH?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
                val catalogRadius = row.plRadE?.takeIf { it.isFinite() && it > 0.0 }
                val rpEarth = catalogRadius
                    ?: if (radSun > 0.0) AstrophysicsConstants.earthRadiusFromTransitDepth(radSun, depthPpm) else 0.0
                val ecl = astrometryEngine.equatorialToEcliptic(ra, dec)
                val sectors = validationEngine.calculateObservedSectors(rawTic, ecl.lambdaDeg, ecl.betaDeg)
                val sectorFormatted = if (sectors.isNotEmpty()) {
                    val top = sectors.take(2)
                    "Sector ${top.joinToString(" / ")} (${top.joinToString(", ") { "s${String.format(Locale.US, "%04d", it)}" }})"
                } else "TESS Archive"
                val isHz = AstrophysicsConstants.habitableZoneFluxStatus(row.plInsol, teff) == "IN_HZ"
                // SYN-261: Never fabricate PC disposition when blank
                val disp = row.tfopwgDisp?.trim()?.uppercase(Locale.US)?.takeIf { it.isNotBlank() } ?: "UNKNOWN"
                val tmagVal = row.stTmag?.takeIf { it.isFinite() }

                val cand = PureTicCandidate(
                    ticId = rawTic,
                    name = "TIC $rawTic • TOI-${row.toi} (NASA TOI $disp Live)",
                    sector = sectorFormatted,
                    tmag = tmagVal ?: Double.NaN,
                    apparentMag = tmagVal ?: Double.NaN,
                    periodDays = period,
                    estimatedPeriodDays = period,
                    transitDurationHours = durH,
                    transitDepthPpm = depthPpm,
                    stellarTeffK = teff,
                    stellarRadiusSun = radSun,
                    stellarMassSun = 0.0,
                    distancePc = row.stDist?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0,
                    discoveryOrigin = "NASA Exoplanet Archive TAP Live (toi table)",
                    whyNoToi = "Obiect NASA TOI-${row.toi} (TFOPWG: $disp), descărcat live.",
                    potentialPlanetaryType = if (rpEarth > 0.0) "Planet Candidate (${String.format(Locale.US, "%.2f", rpEarth)} R⊕)" else "Planet Candidate",
                    isHabitableZone = isHz,
                    isInHabitableZone = isHz,
                    scientificPriority = "NASA TOI LIVE ($disp)",
                    scientificNotes = "TIC $rawTic / TOI-${row.toi} | P=${String.format(Locale.US, "%.3f", period)} d, Depth=${depthPpm.toInt()} ppm.",
                    isLiveIngested = true,
                    ingestionTimestamp = System.currentTimeMillis(),
                    snr = Double.NaN,
                    snrSigma = Double.NaN,
                    profileSymmetryDeltaSigma = Double.NaN,
                    raDeg = ra,
                    decDeg = dec,
                    candidateKey = toiKey,
                    officialToiId = toi.toString(),
                    toiCatalogRadiusEarth = catalogRadius,
                    toiCatalogTeqK = row.plEqt?.takeIf { it.isFinite() && it > 0.0 },
                    toiCatalogInsolation = row.plInsol?.takeIf { it.isFinite() && it > 0.0 },
                    toiCatalogRowUpdated = row.rowUpdate,
                    hasValidCoordinates = true,
                    tmagAvailable = tmagVal != null,
                    snrMeasured = false,
                    symmetryMeasured = false
                )
                newlyParsed.add(sanitizeCandidateSector(cand))
                if (newlyParsed.size >= 40) break
            }

            if (newlyParsed.isNotEmpty()) {
                val first = newlyParsed.first()
                if (newlyParsed.size > 1) {
                    liveQueueMutex.withLock {
                        newlyParsed.drop(1).forEach { liveBatchQueue.addLast(it) }
                    }
                }
                return@withContext first
            }
        }
        null
    }

    private suspend fun fetchPureTicFromVizieRPhtCatalog(sectorHint: Int): PureTicCandidate? = withContext(Dispatchers.IO) {
        try {
            val orderClause = if (sectorHint % 2 == 0) "ORDER BY TIC DESC" else "ORDER BY TIC ASC"
            val adql = "SELECT TOP 200 TIC, Per, Dur, Depth, Rp FROM \"J/MNRAS/501/4669/table1\" $orderClause"
            val json = vizieRTapApi.queryVizieRTap(query = adql)
            val dataArray = json.getAsJsonArray("data") ?: return@withContext null
            if (dataArray.size() == 0) return@withContext null

            // SYN-263: Inspect TAP metadata array for explicit Depth column unit instead of discontinuous magnitude heuristic
            val depthUnit = extractVizieRColumnUnit(json, "Depth")

            val existingKeys = _dynamicCatalogFlow.value.map { it.candidateKey }.toSet()
            var checkedUnseen = 0
            for (i in 0 until dataArray.size()) {
                val row = dataArray[i].asJsonArray
                if (row.size() < 4) continue
                val rawTic = if (!row[0].isJsonNull) extractStrictTicDigits(row[0].asString) ?: "" else ""
                if (rawTic.isBlank()) continue
                val perDays = if (!row[1].isJsonNull) row[1].asDouble.takeIf { it.isFinite() && it > 0.0 } else null
                val durHours = if (!row[2].isJsonNull) row[2].asDouble.takeIf { it.isFinite() && it > 0.0 } ?: 0.0 else 0.0
                val depthRaw = if (!row[3].isJsonNull) row[3].asDouble.takeIf { it.isFinite() && it > 0.0 } ?: 0.0 else 0.0
                val depthPpm = convertVizieRDepthToPpm(depthRaw, depthUnit)
                if (!depthPpm.isFinite() || depthPpm <= 0.0 || depthPpm >= 1_000_000.0) continue
                val signature = perDays?.toString() ?: "unknown_${depthPpm}_${durHours}"
                val vizKey = "${rawTic}_VIZIER_PHT_$signature"
                if (vizKey in existingKeys) continue
                checkedUnseen++
                val rpEarth = if (row.size() > 4 && !row[4].isJsonNull) row[4].asDouble.takeIf { it.isFinite() && it > 0.0 } ?: 0.0 else 0.0

                val starProps = queryVizieRTic82(rawTic, allowLocalFallback = false) ?: continue
                val ra = starProps.ra?.takeIf { it.isFinite() } ?: continue
                val dec = starProps.dec?.takeIf { it.isFinite() } ?: continue
                if (!astrometryEngine.hasValidIcrsCoordinates(ra, dec)) continue
                val simbadId = querySimbadMainIdForTic(rawTic)

                val ecl = astrometryEngine.equatorialToEcliptic(ra, dec)
                val sectors = validationEngine.calculateObservedSectors(rawTic, ecl.lambdaDeg, ecl.betaDeg)
                val sectorCodes = sectors.take(2).joinToString(", ") { "s${String.format(Locale.US, "%04d", it)}" }
                val sectorNames = sectors.take(2).joinToString(" / ")
                val sectorFormatted = if (sectors.isNotEmpty()) "Sector $sectorNames ($sectorCodes)" else "TESS Archive"

                val teff = starProps.teff?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
                val radSun = starProps.radiusSun?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
                val massSun = starProps.massSun?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0
                val aAu = if (massSun > 0.0 && perDays != null && perDays > 0.0) {
                    AstrophysicsConstants.semiMajorAxisAu(massSun, perDays)
                } else 0.0
                val realHz = aAu > 0.0 && teff > 0.0 && radSun > 0.0 &&
                    AstrophysicsConstants.isInHabitableZone(teff, radSun, aAu, optimistic = true)

                val namePrefix = if (!simbadId.isNullOrBlank()) "TIC $rawTic • $simbadId" else "TIC $rawTic"
                val tmagVal = starProps.tMag?.takeIf { it.isFinite() }
                // SYN-264: Do not claim "fără desemnare TOI oficială" without live NASA TOI verification
                val cand = PureTicCandidate(
                    ticId = rawTic,
                    name = "$namePrefix (VizieR Planet Hunters TESS II • TOI neverificat)",
                    sector = sectorFormatted,
                    tmag = tmagVal ?: Double.NaN,
                    apparentMag = tmagVal ?: Double.NaN,
                    periodDays = perDays,
                    estimatedPeriodDays = perDays,
                    transitDurationHours = durHours,
                    transitDepthPpm = depthPpm,
                    stellarTeffK = teff,
                    stellarRadiusSun = radSun,
                    stellarMassSun = massSun,
                    distancePc = starProps.distancePc?.takeIf { it.isFinite() && it > 0.0 } ?: 0.0,
                    discoveryOrigin = "VizieR TAP Live: Planet Hunters TESS II (J/MNRAS/501/4669)",
                    whyNoToi = "Candidat publicat în VizieR J/MNRAS/501/4669/table1 (Eisner et al. 2021); statutul TOI actual necesită verificare în tabelul NASA TOI.",
                    potentialPlanetaryType = if (rpEarth > 0.0) "Candidat PHT II (${String.format(Locale.US, "%.2f", rpEarth)} R⊕)" else "Candidat PHT II",
                    isHabitableZone = realHz,
                    isInHabitableZone = realHz,
                    scientificPriority = "PHT II VIZIER LIVE (VERIFICĂ TOI)",
                    scientificNotes = "TIC $rawTic | Adâncime: ${depthPpm.toInt()} ppm (unitate TAP: ${depthUnit ?: "neprecizată"}), Durată: ${String.format(Locale.US, "%.1f", durHours)}h.",
                    isLiveIngested = true,
                    ingestionTimestamp = System.currentTimeMillis(),
                    snr = Double.NaN,
                    snrSigma = Double.NaN,
                    profileSymmetryDeltaSigma = Double.NaN,
                    raDeg = ra,
                    decDeg = dec,
                    candidateKey = vizKey,
                    hasValidCoordinates = true,
                    tmagAvailable = tmagVal != null,
                    snrMeasured = false,
                    symmetryMeasured = false
                )
                return@withContext sanitizeCandidateSector(cand)
            }
            if (checkedUnseen == 0 && depthUnit != null) {
                vizierPhtExhausted = true
            }
            null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun querySimbadMainIdForTic(ticId: String): String? = withContext(Dispatchers.IO) {
        try {
            val cleanTic = extractStrictTicDigits(ticId) ?: return@withContext null
            val adql = "SELECT TOP 1 basic.main_id, basic.otype_txt FROM basic JOIN ident ON basic.oid = ident.oidref WHERE ident.id = 'TIC $cleanTic'"
            val resp = simbadTapApi.querySimbadTap(query = adql)
            val data = resp.requireTapRows()
            if (data.size() == 0) return@withContext null
            val row = data[0].asJsonArray
            val mainId = if (!row[0].isJsonNull) row[0].asString.trim() else ""
            val otype = if (row.size() > 1 && !row[1].isJsonNull) row[1].asString.trim() else ""
            if (mainId.isBlank()) null
            else if (otype.isNotBlank()) "$mainId [$otype]"
            else mainId
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    suspend fun queryVizieRTic82(ticId: String, allowLocalFallback: Boolean = true): MastStarProperties? = withContext(Dispatchers.IO) {
        val cleanTic = extractStrictTicDigits(ticId) ?: return@withContext null
        try {
            val adql = "SELECT TOP 1 TIC, RAJ2000, DEJ2000, Tmag, Teff, Rad, Mass, d, Lum FROM \"IV/39/tic82\" WHERE TIC = $cleanTic"
            val resp = vizieRTapApi.queryVizieRTap(query = adql)
            val data = resp.requireTapRows()
            if (data != null && data.size() > 0) {
                val row = data[0].asJsonArray
                if (row.size() == 0 || row[0].isJsonNull ||
                    extractStrictTicDigits(row[0].asString) != cleanTic) return@withContext null
                fun number(index: Int): Double? {
                    if (index >= row.size() || row[index].isJsonNull) return null
                    return row[index].asString.toDoubleOrNull()?.takeIf { it.isFinite() }
                }
                val ra = number(1)
                val dec = number(2)
                val validPair = ra != null && dec != null && astrometryEngine.hasValidIcrsCoordinates(ra, dec)
                val tmag = number(3)
                val teff = number(4)?.takeIf { it > 0.0 }
                val rad = number(5)?.takeIf { it > 0.0 }
                val mass = number(6)?.takeIf { it > 0.0 }
                val dist = number(7)?.takeIf { it > 0.0 }
                val lum = number(8)?.takeIf { it > 0.0 }

                return@withContext MastStarProperties(
                    ticId = cleanTic,
                    tMag = tmag,
                    teff = teff,
                    radiusSun = rad,
                    massSun = mass,
                    distancePc = dist,
                    ra = if (validPair) ra else null,
                    dec = if (validPair) dec else null,
                    luminosity = lum
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
        }

        if (!allowLocalFallback) return@withContext null
        val localCand = getCandidateByTic(cleanTic) ?: return@withContext null
        val validCoords = localCand.hasValidCoordinates && astrometryEngine.hasValidIcrsCoordinates(localCand.raDeg, localCand.decDeg)
        val validRad = localCand.stellarRadiusSun.takeIf { it > 0.0 }
        val validTeff = localCand.stellarTeffK.takeIf { it > 0.0 }
        MastStarProperties(
            ticId = localCand.ticId,
            tMag = localCand.apparentMag.takeIf { localCand.tmagAvailable && it.isFinite() },
            teff = validTeff,
            radiusSun = validRad,
            massSun = localCand.stellarMassSun.takeIf { it > 0.0 },
            distancePc = localCand.distancePc.takeIf { it > 0.0 },
            ra = localCand.raDeg.takeIf { validCoords },
            dec = localCand.decDeg.takeIf { validCoords },
            luminosity = if (validRad != null && validTeff != null) AstrophysicsConstants.stellarLuminositySun(validRad, validTeff) else null
        )
    }

    suspend fun savePolledCandidatesToRoom(candidates: List<PureTicCandidate>) = withContext(Dispatchers.IO) {
        if (candidates.isEmpty()) return@withContext
        val sanitized = candidates.map { sanitizeCandidateSector(it) }
        pureTicDao.insertAll(sanitized.map { PureTicEntity.fromDomainModel(it) })
        val sanitizedKeys = sanitized.map { it.candidateKey }.toSet()
        val current = _dynamicCatalogFlow.value.filter { c -> c.candidateKey !in sanitizedKeys }
        _dynamicCatalogFlow.value = (sanitized + current).distinctBy { it.candidateKey }
    }

    fun toTargetStarCandidate(c: PureTicCandidate): TargetStarCandidate {
        val sanitized = sanitizeCandidateSector(c)
        val toiId = resolvedOfficialToiId(sanitized)
        val periodStr = sanitized.estimatedPeriodDays?.let { "${String.format(Locale.US, "%.2f", it)} d" } ?: "perioadă necunoscută"
        val snrStr = if (sanitized.snrMeasured && sanitized.snrSigma.isFinite() && sanitized.snrSigma > 0.0) {
            "${String.format(Locale.US, "%.1f", sanitized.snrSigma)}σ"
        } else "N/A"
        return TargetStarCandidate(
            ticId = sanitized.ticId,
            name = sanitized.name,
            description = "${sanitized.discoveryOrigin}. ${sanitized.whyNoToi}",
            sector = sanitized.sector,
            tce = "N/A",
            estimatedMag = if (sanitized.tmagAvailable && sanitized.apparentMag.isFinite()) sanitized.apparentMag else Double.NaN,
            targetType = if (toiId != null) "NASA TOI-$toiId" else "TIC / statut TOI neverificat",
            knownClassification = sanitized.scientificPriority,
            advisoryPriority = sanitized.scientificPriority,
            scientificReason = "${sanitized.potentialPlanetaryType} | Adâncime: ${sanitized.transitDepthPpm.toInt()} ppm, P: $periodStr, SNR: $snrStr",
            raDeg = sanitized.raDeg,
            decDeg = sanitized.decDeg,
            sourceCatalog = if (toiId != null) "NASA_TOI" else "PURE_TIC"
        )
    }

    fun toExoplanetCandidate(c: PureTicCandidate): ExoplanetCandidate {
        val sanitized = sanitizeCandidateSector(c)
        val validRadiusSun = sanitized.stellarRadiusSun.takeIf { it > 0.0 }
        val validMassSun = sanitized.stellarMassSun.takeIf { it > 0.0 }
        val validTeffK = sanitized.stellarTeffK.takeIf { it > 0.0 }
        val toiId = resolvedOfficialToiId(sanitized)
        val catalogRadius = sanitized.toiCatalogRadiusEarth?.takeIf { it.isFinite() && it > 0.0 }
        val rpEarth = catalogRadius ?: if (validRadiusSun != null && sanitized.transitDepthPpm > 0.0) {
            AstrophysicsConstants.earthRadiusFromTransitDepth(validRadiusSun, sanitized.transitDepthPpm)
        } else null
        val periodDays = sanitized.estimatedPeriodDays?.takeIf { it > 0.0 }
        val aAu = if (validMassSun != null && periodDays != null) {
            AstrophysicsConstants.semiMajorAxisAu(validMassSun, periodDays)
        } else null
        val catalogTeq = sanitized.toiCatalogTeqK?.takeIf { it.isFinite() && it > 0.0 }
        val teqK = catalogTeq ?: if (aAu != null && aAu > 0.0 && validTeffK != null && validRadiusSun != null) {
            AstrophysicsConstants.equilibriumTempK(validTeffK, validRadiusSun, aAu)
        } else null
        val catalogFlux = sanitized.toiCatalogInsolation?.takeIf { it.isFinite() && it > 0.0 }
        val insolation = catalogFlux ?: if (aAu != null && aAu > 0.0 && validTeffK != null && validRadiusSun != null) {
            AstrophysicsConstants.insolationEarthFlux(validTeffK, validRadiusSun, aAu)
        } else null
        // Only the explicit NASA TFOPWG field, preserved in the ingestion metadata,
        // can establish a disposition here. A TOI name or user label is not confirmation.
        val nasaLabel = when (sanitized.discoveryOrigin) {
            "NASA Exoplanet Archive TAP Live (toi table)" -> sanitized.scientificPriority
            "NASA Exoplanet Archive TAP Live Polling" -> sanitized.scientificPriority
                .takeIf { it.startsWith("NASA TAP LIVE • ") }
                ?.let { "NASA TOI LIVE (${it.removePrefix("NASA TAP LIVE • ")})" }
            else -> baseCatalog.firstOrNull { !sanitized.isLiveIngested &&
                it.candidateKey == sanitized.candidateKey && it.discoveryOrigin == sanitized.discoveryOrigin }
                ?.let { "NASA TOI LIVE (${it.scientificPriority.substringAfterLast(" ")})" }
        }
        val disposition = if (nasaLabel != null) {
            when (nasaLabel) {
                "NASA TOI LIVE (CP)" -> TfopwgDisposition.CP
                "NASA TOI LIVE (KP)" -> TfopwgDisposition.KP
                "NASA TOI LIVE (PC)" -> TfopwgDisposition.PC
                "NASA TOI LIVE (APC)" -> TfopwgDisposition.APC
                "NASA TOI LIVE (FP)" -> TfopwgDisposition.FP
                "NASA TOI LIVE (FA)" -> TfopwgDisposition.FA
                else -> TfopwgDisposition.UNKNOWN
            }
        } else TfopwgDisposition.UNKNOWN
        val hzStatus = if (toiId == "1338.01") "UNKNOWN" else AstrophysicsConstants.habitableZoneFluxStatus(insolation, validTeffK)

        val esi = AstrophysicsConstants.radiusEquilibriumSimilarity(rpEarth, teqK)

        return ExoplanetCandidate(
            toiId = sanitized.name,
            ticId = "TIC ${sanitized.ticId}",
            disposition = disposition,
            catalogSource = ExoplanetCatalogSource.PURE_TIC_CATALOG,
            orbitalPeriodDays = periodDays,
            transitDurationHours = sanitized.transitDurationHours.takeIf { it > 0.0 },
            transitDepthPpm = sanitized.transitDepthPpm.takeIf { it > 0.0 },
            planetRadiusEarth = rpEarth?.takeIf { it > 0.0 },
            planetMassEarth = null,
            insolationEarthFlux = insolation,
            equilibriumTempK = teqK,
            // SYN-064: Preserve valid <=0 Tmag for bright stars while returning null when tmagAvailable == false
            stellarTessMagnitude = sanitized.apparentMag.takeIf { sanitized.tmagAvailable && it.isFinite() },
            stellarDistancePc = sanitized.distancePc.takeIf { it > 0.0 },
            stellarEffTempK = validTeffK,
            stellarRadiusSun = validRadiusSun,
            createdDate = null,
            lastUpdated = sanitized.toiCatalogRowUpdated,
            worthInvestigatingScore = if (sanitized.snrMeasured && sanitized.snrSigma.isFinite() && sanitized.snrSigma > 0.0) {
                (sanitized.snrSigma.toFloat() / 20f).coerceIn(0.1f, 0.99f)
            } else 0f,
            earthSimilarityIndex = esi,
            isInHabitableZone = hzStatus == "IN_HZ",
            hzStatus = hzStatus,
            isUnvettedCandidate = disposition in setOf(TfopwgDisposition.PC, TfopwgDisposition.APC),
            anomalyType = null,
            discoveryMethod = sanitized.discoveryOrigin,
            scoreReasoning = listOf(
                sanitized.discoveryOrigin,
                sanitized.whyNoToi,
                sanitized.scientificNotes,
                sanitized.scientificPriority
            ),
            discoveryYear = null,
            candidateName = sanitized.name,
            photometricBand = "Tmag",
            isLocalSnapshot = true,
            radiusProvenance = when {
                catalogRadius != null -> "CATALOG_TRANSIT_RADIUS"
                rpEarth != null -> "DERIVED_FROM_CATALOG_DEPTH"
                else -> "UNKNOWN"
            },
            officialToiId = toiId?.let { "TOI-$it" },
            archiveTable = if (toiId != null) "toi" else null,
            parameterReferences = if (toiId == null) emptyMap() else buildMap {
                val source = "NASA Exoplanet Archive TOI-$toiId / ExoFOP"
                if (periodDays != null) put("pl_orbper", "$source pl_orbper")
                if (catalogRadius != null) put("pl_rade", "$source pl_rade")
                if (catalogTeq != null) put("pl_eqt", "$source pl_eqt (model)")
                if (catalogFlux != null) put("pl_insol", "$source pl_insol")
            }
        )
    }

    companion object {
        private val STRICT_TIC_REGEX = Regex("^(?:TIC\\s*)?(\\d{1,12})$", RegexOption.IGNORE_CASE)

        /**
         * SYN-266: Strictly validates a TIC identifier without concatenating stray digits
         * from malformed inputs like "TIC 12-34" or "TOI-123.01".
         */
        fun extractStrictTicDigits(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            val match = STRICT_TIC_REGEX.matchEntire(raw.trim()) ?: return null
            return match.groupValues[1]
        }

        /**
         * SYN-263: Reads explicit unit metadata from a VizieR TAP JSON response (`metadata` array).
         */
        fun extractVizieRColumnUnit(tapJson: com.google.gson.JsonObject, columnName: String): String? {
            val metadata = tapJson.getAsJsonArray("metadata") ?: return null
            for (elem in metadata) {
                if (!elem.isJsonObject) continue
                val obj = elem.asJsonObject
                val name = obj.get("name")?.takeIf { !it.isJsonNull }?.asString ?: continue
                if (name.equals(columnName, ignoreCase = true)) {
                    return obj.get("unit")?.takeIf { !it.isJsonNull }?.asString?.trim()?.takeIf { it.isNotBlank() }
                }
            }
            return null
        }

        /**
         * SYN-263: Converts VizieR Depth value to ppm using explicit TAP unit metadata.
         * For J/MNRAS/501/4669/table1, VizieR reports Depth in percent ("%") or ppt ("10-3").
         */
        fun convertVizieRDepthToPpm(depthRaw: Double, unit: String?): Double {
            if (!depthRaw.isFinite() || depthRaw <= 0.0) return Double.NaN
            val u = unit?.trim()?.lowercase(Locale.US) ?: ""
            return when {
                u == "%" || u.contains("percent") || u == "10-2" -> depthRaw * 10_000.0
                u == "ppt" || u == "10-3" || u.contains("per mille") -> depthRaw * 1_000.0
                u == "ppm" || u == "10-6" -> depthRaw
                u == "mmag" -> -Math.expm1(-depthRaw * kotlin.math.ln(10.0) / 2500.0) * 1_000_000.0
                else -> Double.NaN
            }
        }
    }
}
