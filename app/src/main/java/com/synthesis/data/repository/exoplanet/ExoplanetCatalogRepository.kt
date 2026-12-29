package com.synthesis.data.repository.exoplanet

import android.content.Context
import androidx.room.InvalidationTracker
import com.synthesis.data.local.SynthesisDatabase
import com.synthesis.data.repository.xilon.PureTicRosterReplay
import com.synthesis.domain.model.xilon.PureTicCandidate
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import com.synthesis.data.remote.api.ExoplanetArchiveApi
import com.synthesis.data.remote.api.NasaArchivePopulationApi
import com.synthesis.data.remote.dto.TessObjectOfInterestDto
import com.synthesis.data.remote.dto.ConfirmedExoplanetDto
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import com.synthesis.data.repository.xilon.PureTicCatalogRepository
import com.synthesis.domain.model.ExoplanetCandidate
import com.synthesis.domain.model.ExoplanetCatalogSource
import com.synthesis.domain.model.TfopwgDisposition
import com.synthesis.engine.physics.AstrophysicsConstants
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.pow
import kotlin.math.sqrt

@Singleton
class ExoplanetCatalogRepository internal constructor(
    private val populationApi: NasaArchivePopulationApi?,
    private val pureTicCatalogRepo: PureTicCatalogRepository,
    private val disk: NasaArchiveDiskSnapshot?,
    private val recoverableStaging: File? = null,
    private val mixedSourceDatabase: SynthesisDatabase? = null,
) {
    @Inject constructor(api: NasaArchivePopulationApi, pure: PureTicCatalogRepository,
        @ApplicationContext context: Context, database: SynthesisDatabase) :
        this(api,pure,NasaArchiveDiskSnapshot(File(context.filesDir,"nasa_archive_v3.json")),
            File(context.filesDir, "nasa-verified-ingest-v3"), database)

    @Suppress("UNUSED_PARAMETER")
    constructor(legacyOfflineApi: ExoplanetArchiveApi, pure: PureTicCatalogRepository) : this(null,pure,null)

    internal suspend fun latestArchiveDiskGeneration(): Long? = withContext(Dispatchers.IO) {
        disk?.latestGeneration(System.currentTimeMillis())
    }

    /** A cold reopen checks the full persisted document without materializing the archive. */
    internal suspend fun latestVerifiedArchiveDiskMetadata(): NasaArchiveDiskSnapshot.GenerationMetadata? =
        withContext(Dispatchers.IO) {
            val ctx = currentCoroutineContext()
            disk?.latestVerifiedMetadata(System.currentTimeMillis(), ctx::ensureActive)
        }

    /** Historic pre-v3 files are preserved, not reclassified or counted as a validated current catalog. */
    internal suspend fun hasLegacyArchiveOnDisk(): Boolean = withContext(Dispatchers.IO) {
        disk?.hasLegacyArchiveOnDisk() == true
    }

    internal suspend fun browseArchiveDisk(
        generation: Long, offset: Long, size: Int, matches: (ExoplanetCandidate) -> Boolean
    ): NasaArchiveDiskSnapshot.BrowsePage? = withContext(Dispatchers.IO) {
        val jobContext = currentCoroutineContext()
        disk?.browse(generation, offset, size, matches) { jobContext.ensureActive() }
    }

    internal suspend fun browseUnfilteredArchiveDisk(
        generation: Long, offset: Long, size: Int,
    ): NasaArchiveDiskSnapshot.BrowsePage? = withContext(Dispatchers.IO) {
        val jobContext = currentCoroutineContext()
        disk?.browseUnfiltered(generation,offset,size) { jobContext.ensureActive() }
    }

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
            equilibriumTempK = null,
            effectiveTempK = 1500.0, // Archived imaging-model estimate, not irradiation equilibrium.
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

    enum class CatalogRefreshPhase { CHECKING_LOCAL_RECOVERY, COUNTING, FETCHING, RECHECKING_COUNT, SEALING, MERGING }
    data class CatalogRefreshProgress(
        val phase: CatalogRefreshPhase,
        val table: String? = null,
        val fetchedRows: Int? = null,
        val expectedRows: Int? = null,
        val completedTables: Int = 0,
        val totalTables: Int = 3,
    )

    data class CatalogRefreshState(
        val lastFetchedMs: Long? = null,
        val lastError: String? = null,
        val isStale: Boolean = true,
        val liveCount: Int = 0,
        val cachedCount: Int = 0,
        val rawTableCounts: Map<String, Int> = emptyMap(),
        val diskOnlyRawTableCounts: Map<String, Int> = emptyMap(),
        val progress: CatalogRefreshProgress? = null,
        val lastFailureProgress: CatalogRefreshProgress? = null,
        val lastHttpStatus: Int? = null,
    )

    private data class Population(val rows: List<ExoplanetCandidate> = emptyList(), val allToiIds: Set<String> = emptySet())
    private val remote = MutableStateFlow(Population())
    private val state = MutableStateFlow(CatalogRefreshState())
    val refreshState: kotlinx.coroutines.flow.StateFlow<CatalogRefreshState> = state
    private val cacheLoadLock = Mutex()
    private val updateLock = Mutex()
    private var didLoadCache = false
    private val offlineReference by lazy {
        (referenceNasaCatalog.map { original ->
            val item = original.withCheckedOfflineConfirmedFields()
            val supported = item.parameterReferences.isNotEmpty()
            val mass = item.planetMassEarth.takeIf { item.nasaMassProvenance == "Mass" }
            val flux = item.insolationEarthFlux.takeIf { supported }
            val teq = item.equilibriumTempK.takeIf { supported }
            val hz = if (item.effectiveTempK != null) "UNKNOWN" else
                AstrophysicsConstants.habitableZoneFluxStatus(flux, item.stellarEffTempK.takeIf { supported })
            val radius = item.planetRadiusEarth.takeIf { supported }
            val period = item.orbitalPeriodDays.takeIf { supported }
            val name = item.toiId.removeSuffix(" (Benchmark)")
            item.copy(candidateName=name, archiveTable="PSCompPars snapshot",
                archiveObjectKey="PS:${name.archivePlanetNameKey()}", isLocalSnapshot=true,
                createdDate=null, lastUpdated=null, photometricBand="Catalog_Mag", tmag=null, hostStarTmag=null,
                stellarTessMagnitude=null, stellarDistancePc=null, anomalyType=null, worthInvestigatingScore=0f,
                scoreReasoning=emptyList(), planetMassEarth=mass, planetRadiusEarth=radius,
                estimatedRadiusEarth=radius, derivedRadiusEarth=null, insolationEarthFlux=flux, equilibriumTempK=teq,
                orbitalPeriodDays=period, estimatedPeriodDays=period,
                transitDurationHours=null, transitDepthPpm=null, depthPpm=null,
                stellarEffTempK=item.stellarEffTempK.takeIf { supported }, stellarTeffK=item.stellarEffTempK.takeIf { supported },
                stellarRadiusSun=item.stellarRadiusSun.takeIf { supported }, hostStarRadiusSun=item.stellarRadiusSun.takeIf { supported },
                earthSimilarityIndex=null, esi=null, isInHabitableZone=hz=="IN_HZ", hzStatus=hz)
        } + verifiedOfflineSupplement()).map { it.copy(timestamp = 0L, isBundledArchiveRecord = true) }
    }

    private fun verifiedOfflineSupplement(): List<ExoplanetCandidate> {
        val mistry="Mistry et al. 2023 https://ui.adsabs.harvard.edu/abs/2023AJ....166....9M/abstract"
        val wang="Wang & Liu 2024 https://ui.adsabs.harvard.edu/abs/2024AJ....168...31W/abstract"
        val exofop="ExoFOP https://exofop.ipac.caltech.edu/tess/view_toi.php"
        val calculated="NASA calculated value https://exoplanetarchive.ipac.caltech.edu/docs/pscp_calc.html"
        val examples=listOf(
            ConfirmedExoplanetDto(plName="TOI-2459 b",hostName="TOI-2459",ticId="TIC 192790476",
                plOrbPer=19.104718,plRadE=2.9531,plEqt=445.01,plInsol=8.5187,stTeff=4195.0,stRad=0.6751,
                plBmassE=9.03,plBmassProv="M-R relationship",circumbinaryFlag=0,periodReference=mistry,radiusReference=mistry,
                massReference=calculated,equilibriumTempReference=mistry,insolationReference=exofop,stellarTeffReference=mistry,stellarRadiusReference=mistry)
                to "TOI-2459.01",
            ConfirmedExoplanetDto(plName="TOI-1338 b",hostName="TOI-1338 A",ticId="TIC 260128333",
                plOrbPer=95.4001,plRadE=7.661,plEqt=254.65,plInsol=0.9938,stTeff=5723.20,stRad=1.313,
                plBmassE=11.3,plBmassProv="Mass",circumbinaryFlag=1,periodReference=wang,radiusReference=wang,
                massReference=wang,equilibriumTempReference=exofop,insolationReference=exofop,stellarTeffReference=exofop,stellarRadiusReference=wang)
                to "TOI-1338.01"
        )
        return examples.mapNotNull { (dto,toi) ->
            mapNasaConfirmed(dto,0)?.let { item ->
                item.copy(isLocalSnapshot=true, archiveRetrievedAtMillis=null, archiveTable="PSCompPars snapshot",
                    officialToiId=toi, parameterReferences=item.parameterReferences +
                        ("toi_alias" to "$toi • NASA Exoplanet Archive TOI match"))
            }
        } + listOfNotNull(
            // Dated, exact NASA TOI table reference; keep Tmag and the photometric band.
            mapNasaToi(TessObjectOfInterestDto(toi=1895.01,tid=384159646,tfopwgDisp="PC",
                stTmag=9.7556,stDist=206.229,stRad=1.37387,stTeff=6762.0,plOrbPer=748.0739416,
                plTranDep=4627.3105593,plTranDurH=5.0652033,plRadE=9.5710516,plEqt=256.91938,
                plInsol=1.0296947,toiCreated="2020-05-29 16:46:26",rowUpdate="2025-07-22 12:04:25"),
                null)?.copy(isLocalSnapshot=true,archiveTable="TOI snapshot")
        )
    }

    private fun loadCacheLocked() {
        if (didLoadCache) return
        didLoadCache = true
        disk?.read(System.currentTimeMillis())?.let {
            remote.value = Population(it.offlineRows(),it.sourceToiIds)
            state.update { previous ->
                if ((previous.lastFetchedMs ?: 0L) >= it.retrievedMillis) previous
                else previous.copy(lastFetchedMs=it.retrievedMillis, cachedCount=it.rows.size,
                    liveCount=0,isStale=true,rawTableCounts=it.rawTableCounts)
            }
        }
    }

    internal val mixedSourcesChanged: Flow<Unit> get() {
        // Progress changes are not data changes; do not rebuild or reopen the chart for every TAP page.
        val publication = refreshState.map { state ->
            Triple(state.lastFetchedMs, state.liveCount, state.isStale)
        }.distinctUntilChanged()
        val database = mixedSourceDatabase ?: return combine(pureTicCatalogRepo.dynamicCatalogFlow, publication) { _, _ -> Unit }
        val invalidations = callbackFlow {
            val tracker = database.invalidationTracker
            val observer = object : InvalidationTracker.Observer("pure_tic_candidates") {
                override fun onInvalidated(tables: Set<String>) { trySend(Unit) }
            }
            tracker.addObserver(observer)
            trySend(Unit)
            awaitClose { tracker.removeObserver(observer) }
        }.conflate().flowOn(Dispatchers.IO)
        return combine(invalidations, publication) { _, _ -> Unit }
    }

    /** Bounded join for the Archive and Dashboard; legacy list access remains explicit. */
    internal suspend fun <T> readMixedDashboard(
        directory: File, generation: Long?, reuse: (String, () -> Unit) -> T?,
        useRows: (String, Iterable<ExoplanetCandidate>, () -> Unit) -> T,
    ): T = withContext(Dispatchers.IO) {
        val ctx = currentCoroutineContext()
        val refresh = state.value
        val officialIsLive = !refresh.isStale && refresh.liveCount > 0 && refresh.lastFetchedMs == generation
        val sha = java.security.MessageDigest.getInstance("SHA-256")
        fun encode(text: String) {
            val bytes = text.toByteArray(Charsets.UTF_8)
            sha.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.size).array())
            sha.update(bytes)
        }
        fun officialDigest(): String? = generation?.let { pinned ->
            val fingerprint = java.security.MessageDigest.getInstance("SHA-256")
            checkNotNull(disk).addMixedSourceDigest(pinned, fingerprint, ctx::ensureActive)
            fingerprint.digest().joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
        }
        val officialSource = officialDigest()
        encode("SINTESYS|exoplanet-mixed-join-v4|$generation|$officialIsLive|${officialSource.orEmpty()}")
        val gson = com.google.gson.GsonBuilder().serializeSpecialFloatingPointValues().create()
        encode("bundled:${offlineReference.size}")
        offlineReference.forEach { ctx.ensureActive(); encode(gson.toJson(it)) }
        encode("pure")
        fun complete(local: PureTicRosterReplay): T {
            local.read { rows ->
                rows.forEach { ctx.ensureActive(); encode(gson.toJson(pureTicCatalogRepo.toExoplanetCandidate(it))) }
            }
            val scope = sha.digest().joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
            reuse(scope, ctx::ensureActive)?.let { return it }
            return MixedCatalogDiskJoin(directory).use { join ->
                join.build {
                    generation?.let { pinned ->
                        checkNotNull(disk).visitForMix(pinned, ctx::ensureActive,
                            { official(if (officialIsLive) it else it.copy(isLocalSnapshot = true)) }, ::sourceToi)
                    }
                    offlineReference.forEach { ctx.ensureActive(); offline(it) }
                    local.read { rows ->
                        rows.forEach { ctx.ensureActive(); pure(pureTicCatalogRepo.toExoplanetCandidate(it)) }
                    }
                }
                check(officialDigest() == officialSource) { "NASA source changed while constructing the combined chart" }
                join.read { useRows(scope, it, ctx::ensureActive) }
            }
        }
        val database = mixedSourceDatabase
        if (database != null) pureTicCatalogRepo.readBoundedRosterReplay(database, directory, ::complete)
        else {
            // Non-Android compatibility constructor used by the legacy test/client API.
            val rows = pureTicCatalogRepo.dynamicCatalogFlow.value
            complete(object : PureTicRosterReplay {
                override fun <R> read(consume: (Iterable<PureTicCandidate>) -> R): R = consume(rows)
            })
        }
    }

    fun getCandidatesFlow(): Flow<List<ExoplanetCandidate>> = flow {
        // A new reader can use the disk snapshot while the NASA import runs.
        withContext(Dispatchers.IO) { cacheLoadLock.withLock { loadCacheLocked() } }
        emitAll(combine(pureTicCatalogRepo.dynamicCatalogFlow, remote) { pureList, population ->
            val official = population.rows
            val coveredTois = population.allToiIds
            val localReference = offlineReference.filter { it.officialToiId == null || it.officialToiId !in coveredTois }
            val localReferenceTois = localReference.mapNotNull { it.officialToiId }.toHashSet()
            // The broad official tables take precedence by planet/event, never by TIC alone.
            val pure = pureList.map(pureTicCatalogRepo::toExoplanetCandidate).filterNot {
                it.disposition in setOf(TfopwgDisposition.FP,TfopwgDisposition.FA) ||
                    (it.officialToiId != null && (it.officialToiId in coveredTois || it.officialToiId in localReferenceTois))
            }
            val knownToiHosts = (official.asSequence() + pure.asSequence())
                .filter { it.officialToiId != null }.mapNotNull { it.ticId.archiveTicDigits() }.toHashSet()
            (official + localReference + pure.filterNot {
                it.officialToiId == null && it.localSignalPeriod() == null && it.ticId.archiveTicDigits() in knownToiHosts
            }).distinctBy(::mixedCatalogIdentity).sortedWith(compareBy<ExoplanetCandidate> { it.isLocalSnapshot }.thenBy { it.candidateName.lowercase(java.util.Locale.ROOT) })
        }.flowOn(Dispatchers.Default))
    }

    suspend fun refreshAllData(diskPresentation: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        if (!diskPresentation) cacheLoadLock.withLock { loadCacheLocked() }
        updateLock.withLock {
            var completedTables = 0
            fun progress(phase: CatalogRefreshPhase, table: String? = null,
                         fetched: Int? = null, expected: Int? = null) {
                state.update { previous -> previous.copy(progress = CatalogRefreshProgress(
                    phase, table, fetched, expected, completedTables)) }
            }
            progress(CatalogRefreshPhase.CHECKING_LOCAL_RECOVERY)
            try {
                val api = checkNotNull(populationApi) { "NASA TAP population client unavailable" }
                val now=System.currentTimeMillis()
                val storage = checkNotNull(disk) { "Persistent NASA catalog storage unavailable" }
                val refreshContext = currentCoroutineContext()
                val pending = recoverableStaging?.let(storage::newRecoverableSpool)
                var acquisitionMillis = now
                var restored = false
                val snapshot = (pending ?: storage.newSpool()).use { spool ->
                    val recovery = if (pending == null) null else
                        spool.restoreVerifiedCohort(now, storage.latestVerifiedMetadata(now, refreshContext::ensureActive)?.retrievedMillis, refreshContext::ensureActive)
                    val counts = if (recovery != null) {
                        restored = true
                        acquisitionMillis = recovery.retrievedMillis
                        completedTables = recovery.counts.size
                        recovery.counts
                    } else {
                        val ps = spool.stage("pscomppars") { emit ->
                            fetchTable(api,"pscomppars","pl_name", PS_FIELDS, { it.plName }, api::confirmed,
                                onProgress = { phase, fetched, expected -> progress(phase,"pscomppars",fetched,expected) }) {
                                emit(mapNasaConfirmed(it,now), null)
                            }
                        }
                        completedTables++
                        val toi = spool.stage("toi") { emit ->
                            fetchTable(api,"toi","toi", TOI_FIELDS, { it.archiveToiKey }, api::toi,
                                onProgress = { phase, fetched, expected -> progress(phase,"toi",fetched,expected) }) {
                                emit(mapNasaToi(it,now), toiArchiveNumber(it)?.let { n -> "TOI-$n" })
                            }
                        }
                        completedTables++
                        val koi = spool.stage("cumulative") { emit ->
                            fetchTable(api,"cumulative","kepoi_name", KOI_FIELDS, { it.kepoiName }, api::kepler,
                                onProgress = { phase, fetched, expected -> progress(phase,"cumulative",fetched,expected) }) {
                                emit(mapNasaKoi(it,now), null)
                            }
                        }
                        completedTables++
                        progress(CatalogRefreshPhase.SEALING)
                        val fetched = mapOf("pscomppars" to ps, "toi" to toi, "cumulative" to koi)
                        if (pending != null) spool.retainVerifiedCohort(now, refreshContext::ensureActive)
                        fetched
                    }
                    progress(CatalogRefreshPhase.MERGING)
                    val result = try {
                        spool.withMergeIndex(counts, refreshContext::ensureActive) { index ->
                            if (diskPresentation) {
                                storage.publishMergedOnDisk(acquisitionMillis, counts, index, refreshContext::ensureActive) to null
                            } else {
                                val snapshot = storage.writeMerged(acquisitionMillis, counts, index, refreshContext::ensureActive)
                                snapshot.rows.size to snapshot
                            }
                        }
                    } catch (e: NasaArchiveDiskOnlyException) {
                        if (pending != null) spool.published()
                        throw e
                    }
                    if (pending != null) spool.published()
                    Triple(result.first, result.second, counts)
                }
                val (rowCount, legacy, counts) = snapshot
                if (legacy != null) {
                    remote.value = Population(if (restored) legacy.offlineRows() else legacy.rows, legacy.sourceToiIds)
                } else {
                    cacheLoadLock.withLock { didLoadCache = false }
                }
                state.value = CatalogRefreshState(lastFetchedMs = acquisitionMillis, isStale = restored,
                    liveCount = if (restored) 0 else rowCount,
                    cachedCount = if (restored) rowCount else 0,
                    rawTableCounts = counts)
                !restored
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val previous = state.value
                val cachedCount = if (diskPresentation) maxOf(previous.liveCount, previous.cachedCount) else {
                    val retained = remote.value
                    val fallback = retained.rows.map { it.copy(isLocalSnapshot = true) }
                    remote.value = retained.copy(rows = fallback)
                    fallback.size
                }
                state.value=previous.copy(lastError=e.message ?: e.javaClass.simpleName,
                    isStale=true,liveCount=0,cachedCount=cachedCount,
                    diskOnlyRawTableCounts=(e as? NasaArchiveDiskOnlyException)?.rawCounts.orEmpty(),
                    lastFailureProgress=previous.progress,lastHttpStatus=generateSequence<Throwable>(e) { it.cause }.take(8)
                        .filterIsInstance<retrofit2.HttpException>().firstOrNull()?.code(),
                    progress=null)
                false
            } finally {
                state.update { last -> if (last.progress != null) last.copy(progress = null) else last }
            }
        }
    }

    private suspend fun <T> fetchTable(
        api: NasaArchivePopulationApi, table: String, key: String, fields: String,
        rowKey: (T) -> String?, load: suspend (String, Int) -> List<T>,
        onProgress: (CatalogRefreshPhase, Int?, Int?) -> Unit,
        visit: (T) -> Unit
    ): Int {
        val countQuery="select count(*) as total_rows from $table where $key is not null"
        suspend fun count(phase: CatalogRefreshPhase) = nasaArchiveRequest(table, phase.name) {
            api.count(countQuery)
        }.singleOrNull()?.totalRows ?: error("NASA $table count missing")
        onProgress(CatalogRefreshPhase.COUNTING,null,null)
        val expected=count(CatalogRefreshPhase.COUNTING)
        onProgress(CatalogRefreshPhase.FETCHING,0,expected)
        var verified = 0
        visitVerifiedArchivePages(expected, key=rowKey, visit={ row ->
            visit(row)
            verified++
            if (verified % ARCHIVE_PAGE_SIZE == 0 || verified == expected)
                onProgress(CatalogRefreshPhase.FETCHING,verified,expected)
        }) { after ->
            nasaArchiveRequest(table, CatalogRefreshPhase.FETCHING.name) {
                load(archivePageQuery(table,key,fields,after), ARCHIVE_PAGE_SIZE)
            }
        }
        onProgress(CatalogRefreshPhase.RECHECKING_COUNT,verified,expected)
        check(count(CatalogRefreshPhase.RECHECKING_COUNT)==expected) { "NASA $table changed size during import; retry required" }
        return expected
    }

    companion object {
        fun parseTfopwgDisposition(raw: String?): TfopwgDisposition = parseNasaTfopwgDisposition(raw)

        fun mapToiDtoToCandidate(dto: TessObjectOfInterestDto): ExoplanetCandidate? =
            mapNasaToi(dto, null)

    }
}

// Apply only to the 7 manually laminated confirmed reference cards. Others unchanged.
// Dates are retrieval only, not catalog/paper update times. Raw TAP response recorded in evidence.
// Never pass HIP 65426 b archive temperature to an equilibrium/HZ/ESI calculation.
private fun ExoplanetCandidate.withCheckedOfflineConfirmedFields(): ExoplanetCandidate = when (toiId.removeSuffix(" (Benchmark)")) {
    "HIP 65426 b" -> copy(
        orbitalPeriodDays = null,
        planetRadiusEarth = 16.8135,
        planetMassEarth = 2860.47,
        equilibriumTempK = null, // Archive reports 1500 K for self-luminous imaging model, not irradiative Teq.
        insolationEarthFlux = 0.0022,
        stellarEffTempK = 8840.0,
        stellarRadiusSun = 1.77,
        nasaMassProvenance = "Mass",
        parameterReferences = mapOf(
            "planet_effective_temperature" to "1500 K (+100/-200 K); NASA PSCompPars imaging model; Chauvin et al. 2017 (https://doi.org/10.1051/0004-6361/201731152)",
            "pl_rade" to "https://ui.adsabs.harvard.edu/abs/2017A&A...605L...9C/abstract",
            "pl_bmasse" to "https://ui.adsabs.harvard.edu/abs/2017A&A...605L...9C/abstract",
            "pl_insol" to "https://exoplanetarchive.ipac.caltech.edu/docs/pscp_calc.html",
            "st_teff" to "https://ui.adsabs.harvard.edu/abs/2017A&A...605L...9C/abstract",
            "st_rad" to "https://ui.adsabs.harvard.edu/abs/2017A&A...605L...9C/abstract"
        )
    )
    "K2-18 b" -> copy(
        orbitalPeriodDays = 32.939623,
        planetRadiusEarth = 2.37,
        planetMassEarth = 8.92,
        equilibriumTempK = 284.0,
        insolationEarthFlux = 1.005,
        stellarEffTempK = 3457.0,
        stellarRadiusSun = 0.411,
        nasaMassProvenance = "Mass",
        parameterReferences = mapOf(
            "pl_orbper" to "https://ui.adsabs.harvard.edu/abs/2018AJ....155..257S/abstract",
            "pl_rade" to "https://ui.adsabs.harvard.edu/abs/2018AJ....155..257S/abstract",
            "pl_bmasse" to "https://ui.adsabs.harvard.edu/abs/2018AJ....155..257S/abstract",
            "pl_eqt" to "https://ui.adsabs.harvard.edu/abs/2018AJ....155..257S/abstract",
            "pl_insol" to "https://ui.adsabs.harvard.edu/abs/2019ApJ...887L..14B/abstract",
            "st_teff" to "https://ui.adsabs.harvard.edu/abs/2018AJ....155..257S/abstract",
            "st_rad" to "https://ui.adsabs.harvard.edu/abs/2018AJ....155..257S/abstract"
        )
    )
    "Kepler-186 f" -> copy(
        orbitalPeriodDays = 129.9441,
        planetRadiusEarth = 1.17,
        planetMassEarth = 1.71,
        equilibriumTempK = 177.0,
        insolationEarthFlux = 0.3,
        stellarEffTempK = 3755.0,
        stellarRadiusSun = 0.523,
        nasaMassProvenance = "M-R relationship",
        parameterReferences = mapOf(
            "pl_orbper" to "https://ui.adsabs.harvard.edu/abs/2015ApJ...800...99T/abstract",
            "pl_rade" to "https://ui.adsabs.harvard.edu/abs/2015ApJ...800...99T/abstract",
            "pl_bmasse" to "https://exoplanetarchive.ipac.caltech.edu/docs/pscp_calc.html",
            "pl_eqt" to "https://exoplanetarchive.ipac.caltech.edu/docs/Kepler_KOI_docs.html",
            "pl_insol" to "https://ui.adsabs.harvard.edu/abs/2015ApJ...800...99T/abstract",
            "st_teff" to "https://ui.adsabs.harvard.edu/abs/2015ApJ...800...99T/abstract",
            "st_rad" to "https://ui.adsabs.harvard.edu/abs/2015ApJ...800...99T/abstract"
        )
    )
    "LHS 1140 b" -> copy(
        orbitalPeriodDays = 24.73723,
        planetRadiusEarth = 1.73,
        planetMassEarth = 5.6,
        equilibriumTempK = 226.0,
        insolationEarthFlux = 0.43,
        stellarEffTempK = 3096.0,
        stellarRadiusSun = 0.2159,
        nasaMassProvenance = "Mass",
        parameterReferences = mapOf(
            "pl_orbper" to "https://ui.adsabs.harvard.edu/abs/2024ApJ...960L...3C/abstract",
            "pl_rade" to "https://ui.adsabs.harvard.edu/abs/2024ApJ...960L...3C/abstract",
            "pl_bmasse" to "https://ui.adsabs.harvard.edu/abs/2024ApJ...960L...3C/abstract",
            "pl_eqt" to "https://ui.adsabs.harvard.edu/abs/2024ApJ...960L...3C/abstract",
            "pl_insol" to "https://ui.adsabs.harvard.edu/abs/2024ApJ...960L...3C/abstract",
            "st_teff" to "https://ui.adsabs.harvard.edu/abs/2024ApJ...960L...3C/abstract",
            "st_rad" to "https://ui.adsabs.harvard.edu/abs/2024ApJ...960L...3C/abstract"
        )
    )
    "TOI-700 d" -> copy(
        orbitalPeriodDays = 37.423457,
        planetRadiusEarth = 1.145,
        planetMassEarth = 1.58,
        equilibriumTempK = 268.8,
        insolationEarthFlux = 0.85,
        stellarEffTempK = 3459.0,
        stellarRadiusSun = 0.4104,
        nasaMassProvenance = "M-R relationship",
        parameterReferences = mapOf(
            "pl_orbper" to "https://ui.adsabs.harvard.edu/abs/2026AJ....172..175P/abstract",
            "pl_rade" to "https://ui.adsabs.harvard.edu/abs/2026AJ....172..175P/abstract",
            "pl_bmasse" to "https://exoplanetarchive.ipac.caltech.edu/docs/pscp_calc.html",
            "pl_eqt" to "https://ui.adsabs.harvard.edu/abs/2020AJ....160..117R/abstract",
            "pl_insol" to "https://ui.adsabs.harvard.edu/abs/2023ApJ...944L..35G/abstract",
            "st_teff" to "https://ui.adsabs.harvard.edu/abs/2023ApJ...944L..35G/abstract",
            "st_rad" to "https://ui.adsabs.harvard.edu/abs/2026AJ....172..175P/abstract"
        )
    )
    "TOI-700 e" -> copy(
        orbitalPeriodDays = 27.810124,
        planetRadiusEarth = 0.919,
        planetMassEarth = 0.718,
        equilibriumTempK = 272.9,
        insolationEarthFlux = 1.27,
        stellarEffTempK = 3459.0,
        stellarRadiusSun = 0.4104,
        nasaMassProvenance = "M-R relationship",
        parameterReferences = mapOf(
            "pl_orbper" to "https://ui.adsabs.harvard.edu/abs/2026AJ....172..175P/abstract",
            "pl_rade" to "https://ui.adsabs.harvard.edu/abs/2026AJ....172..175P/abstract",
            "pl_bmasse" to "https://exoplanetarchive.ipac.caltech.edu/docs/pscp_calc.html",
            "pl_eqt" to "https://exofop.ipac.caltech.edu/tess/view_toi.php",
            "pl_insol" to "https://ui.adsabs.harvard.edu/abs/2023ApJ...944L..35G/abstract",
            "st_teff" to "https://ui.adsabs.harvard.edu/abs/2023ApJ...944L..35G/abstract",
            "st_rad" to "https://ui.adsabs.harvard.edu/abs/2026AJ....172..175P/abstract"
        )
    )
    "WASP-126 b" -> copy(
        orbitalPeriodDays = 3.28883,
        planetRadiusEarth = 10.51358773,
        planetMassEarth = 90.3,
        equilibriumTempK = 1480.0,
        insolationEarthFlux = 759.3374,
        stellarEffTempK = 5800.0,
        stellarRadiusSun = 1.27,
        nasaMassProvenance = "Mass",
        parameterReferences = mapOf(
            "pl_orbper" to "https://ui.adsabs.harvard.edu/abs/2019AJ....158..243P/abstract",
            "pl_rade" to "https://exofop.ipac.caltech.edu/tess/view_toi.php",
            "pl_bmasse" to "https://ui.adsabs.harvard.edu/abs/2019AJ....158..243P/abstract",
            "pl_eqt" to "https://ui.adsabs.harvard.edu/abs/2016A&A...591A..55M/abstract",
            "pl_insol" to "https://exofop.ipac.caltech.edu/tess/view_toi.php",
            "st_teff" to "https://ui.adsabs.harvard.edu/abs/2019AJ....158..243P/abstract",
            "st_rad" to "https://ui.adsabs.harvard.edu/abs/2019AJ....158..243P/abstract"
        )
    )
    else -> this
}
