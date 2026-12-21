package com.synthesis.data.repository

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.synthesis.data.remote.api.requireTapRows
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.synthesis.data.local.UserApiKeysStore
import com.synthesis.data.local.dao.*
import com.synthesis.data.local.entity.*
import com.synthesis.data.local.mapper.*
import com.synthesis.data.remote.api.*
import com.synthesis.domain.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.pow

@Singleton
class SynthesisRepository @Inject constructor(
    private val investigationDao: InvestigationDao,
    private val observationDao: ObservationDao,
    private val anomalyDao: AnomalyDao,
    private val hypothesisDao: HypothesisDao,
    private val evidenceNodeDao: EvidenceNodeDao,
    private val discoveryDao: DiscoveryDao,
    private val userApiKeysStore: UserApiKeysStore,
    private val nasaApi: NasaApi,
    private val usgsApi: UsgsApi,
    private val openMeteoApi: OpenMeteoApi,
    private val nasaPowerApi: NasaPowerApi,
    private val pubMedApi: PubMedApi,
    private val arxivApi: ArxivApi,
    private val gaiaApi: GaiaApi,
    private val cernApi: CernApi,
    private val copernicusApi: CopernicusApi,
    private val gbifApi: GbifApi,
    private val sentinelApi: SentinelApi,
    private val ncbiVirusApi: NcbiVirusApi,
    private val worldBankApi: WorldBankApi,
    private val jplHorizonsApi: JplHorizonsApi,
    private val exoplanetArchiveApi: ExoplanetArchiveApi,
    private val mastExoApi: MastExoApi,
    private val simbadTapApi: SimbadTapApi,
    private val vizieRTapApi: VizieRTapApi,
    private val noaaSwpcApi: NoaaSwpcApi,
    private val nasaEonetApi: NasaEonetApi,
    private val openMeteoMarineApi: OpenMeteoMarineApi,
    private val jplCadApi: JplCadApi,
    private val crossRefApi: CrossRefApi,
    private val openAlexApi: OpenAlexApi,
    @ApplicationContext private val archiveContext: Context? = null,
) {

    fun getAllInvestigations(): Flow<List<InvestigationEntity>> = investigationDao.getAll()

    fun getAllDiscoveries(): Flow<List<DiscoveryEntity>> = discoveryDao.getAll()

    suspend fun getInvestigationById(id: String): InvestigationEntity? = investigationDao.getById(id)

    suspend fun createInvestigation(investigation: InvestigationEntity) {
        investigationDao.insert(investigation)
    }

    fun getObservations(investigationId: String): Flow<List<ObservationEntity>> =
        observationDao.getByInvestigation(investigationId)

    fun getAnomalies(investigationId: String): Flow<List<AnomalyEntity>> =
        anomalyDao.getByInvestigation(investigationId)

    fun getHypotheses(investigationId: String): Flow<List<HypothesisEntity>> =
        hypothesisDao.getByInvestigation(investigationId)

    fun getEvidenceNodes(investigationId: String): Flow<List<EvidenceNodeEntity>> =
        evidenceNodeDao.getByInvestigation(investigationId)

    fun getDiscoveries(investigationId: String): Flow<List<DiscoveryEntity>> =
        discoveryDao.getByInvestigation(investigationId)

    suspend fun updateInvestigationStatus(id: String, status: String) {
        val existing = investigationDao.getById(id)
        if (existing != null) {
            investigationDao.update(existing.copy(status = status, updatedAt = System.currentTimeMillis()))
        }
    }

    suspend fun updateInvestigationStatus(id: String, status: InvestigationStatus) {
        updateInvestigationStatus(id, status.name)
    }

    suspend fun fetchNasaNeoData(startDate: String, endDate: String): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val nasaApiKey = userApiKeysStore.getNasaApiKey()
                if (nasaApiKey.isBlank()) {
                    throw IllegalStateException("Cheia NASA API nu este configurată. Adaugă cheia ta gratuită de pe api.nasa.gov în Setări (⚙️).")
                }
                val json = nasaApi.getNeoFeed(startDate = startDate, endDate = endDate, apiKey = nasaApiKey)
                val neosByDate = json.getAsJsonObject("near_earth_objects") ?: return@runCatchingPreservingCancellation emptyList()
                val list = mutableListOf<ObservationEntity>()
                for ((dateKey, elem) in neosByDate.entrySet()) {
                    if (!elem.isJsonArray) continue
                    val dateEpochMs = parseDateToEpochMs(dateKey)
                    for (item in elem.asJsonArray) {
                        val obj = item.asJsonObject
                        val id = obj.get("id")?.asString ?: continue
                        val name = obj.get("name")?.asString ?: "NEO-$id"
                        val absMagH = obj.get("absolute_magnitude_h")?.takeIf { !it.isJsonNull }?.asDouble
                        // SYN-062: Preserve nullable PHA status; never coerce missing to false
                        val hazardous: Boolean? = obj.get("is_potentially_hazardous_asteroid")?.takeIf { !it.isJsonNull }?.asBoolean
                        val approach = obj.getAsJsonArray("close_approach_data")?.firstOrNull()?.asJsonObject
                        val epochApproachMs = approach?.get("epoch_date_close_approach")?.takeIf { !it.isJsonNull }?.asLong
                        val eventTimeMs = epochApproachMs // Date-only bucket is not an exact approach instant.
                        val timeTag = if (eventTimeMs == null) " [EVENT_TIME_UNKNOWN]" else ""
                        val missKm = approach?.getAsJsonObject("miss_distance")?.get("kilometers")?.asString?.toDoubleOrNull()?.takeIf { it.isFinite() }
                        val velKps = approach?.getAsJsonObject("relative_velocity")?.get("kilometers_per_second")?.asString?.toDoubleOrNull()?.takeIf { it.isFinite() }
                        val jplUrl = obj.get("nasa_jpl_url")?.takeIf { !it.isJsonNull }?.asString
                            ?: "https://ssd.jpl.nasa.gov/tools/sbdb_lookup.html#/?sstr=$id"
                        // SYN-062: Keep miss_distance (km) as primary quantity; never silently mix H_mag into a km series.
                        // Emit H_mag only as a clearly distinct unit when missKm is absent.
                        val primaryValue = missKm ?: absMagH?.takeIf { it.isFinite() } ?: continue
                        val primaryUnit = if (missKm != null) "km" else "H_mag"
                        list.add(
                            ObservationEntity(
                                id = "nasa_neo_${id}_$dateKey",
                                investigationId = "",
                                sourceId = "nasa",
                                sourceName = "NASA NeoWs",
                                entity = name,
                                timestamp = eventTimeMs ?: 0L,
                                latitude = null,
                                longitude = null,
                                altitude = null, // SYN-058: Do not put miss distance in WGS84 altitude
                                value = primaryValue,
                                unit = primaryUnit,
                                expectedValue = null,
                                deviation = null,
                                rawData = "$jplUrl | ${obj.toString().take(350)}",
                                normalizedData = "NEO $name | date=$dateKey | H=${absMagH?.let { String.format(Locale.US, "%.2f", it) } ?: "N/A"} | miss_km=${missKm?.let { String.format(Locale.US, "%.0f", it) } ?: "N/A"} | v_rel=${velKps?.let { String.format(Locale.US, "%.2f km/s", it) } ?: "N/A"} | PHA=${hazardous?.toString() ?: "UNKNOWN"}$timeTag",
                                uncertainty = Float.NaN, // SYN-061: API omits uncertainty
                                observationType = ObservationType.ASTRONOMICAL.name,
                                timeRole = ObservationTimeRole.MODEL_PREDICTION.name
                            )
                        )
                    }
                }
                list
            }
        }

    suspend fun fetchUsgsData(minMagnitude: Double): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                require(minMagnitude.isFinite())
                val to = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
                val from = to.minus(30, java.time.temporal.ChronoUnit.DAYS)
                val features = readInvestigationUsgsWindow(from, to, count = {
                    usgsApi.getTerraEarthquakeCount(from.toString(), to.toString(), minMagnitude)
                        .get("count").asString.toInt()
                }, query = { offset, limit ->
                    usgsApi.getTerraEarthquakePage(from.toString(), to.toString(), minMagnitude, limit, offset)
                })
                val list = mutableListOf<ObservationEntity>()
                for ((idx, featureElem) in features.withIndex()) {
                    val f = featureElem.asJsonObject
                    val props = f.getAsJsonObject("properties") ?: continue
                    val geom = f.getAsJsonObject("geometry")
                    val coords = geom?.getAsJsonArray("coordinates")
                    val lon = coords?.takeIf { it.size() >= 1 && !it[0].isJsonNull }?.get(0)?.asDouble?.takeIf { it.isFinite() && it in -180.0..180.0 }
                    val lat = coords?.takeIf { it.size() >= 2 && !it[1].isJsonNull }?.get(1)?.asDouble?.takeIf { it.isFinite() && it in -90.0..90.0 }
                    val depthKm = coords?.takeIf { it.size() >= 3 && !it[2].isJsonNull }?.get(2)?.asDouble?.takeIf { it.isFinite() }
                    val mag = props.get("mag")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() }
                    val magType = props.get("magType")?.takeIf { !it.isJsonNull }?.asString?.takeIf { it.isNotBlank() } ?: "mag"
                    val place = props.get("place")?.takeIf { !it.isJsonNull }?.asString ?: "USGS Event"
                    // SYN-056: Preserve missing USGS origin time as 0L + [EVENT_TIME_UNKNOWN] (never System.currentTimeMillis())
                    val timeMs = props.get("time")?.takeIf { !it.isJsonNull }?.asLong
                    val timeTag = if (timeMs == null) " [EVENT_TIME_UNKNOWN]" else ""
                    val eventId = f.get("id")?.takeIf { !it.isJsonNull }?.asString ?: "eq_${timeMs ?: idx}"
                    val usgsUrl = props.get("url")?.takeIf { !it.isJsonNull }?.asString
                        ?: "https://earthquake.usgs.gov/earthquakes/eventpage/$eventId/executive"
                    list.add(
                        ObservationEntity(
                            id = "usgs_$eventId",
                            investigationId = "",
                            sourceId = "usgs",
                            sourceName = "USGS Earthquake Catalog",
                            entity = place,
                            timestamp = timeMs ?: 0L,
                            latitude = lat,
                            longitude = lon,
                            altitude = depthKm?.let { -it * 1000.0 },
                            value = mag ?: Double.NaN,
                            unit = if (mag == null) "event_unquantified" else magType,
                            expectedValue = null,
                            deviation = null,
                            rawData = "$usgsUrl | ${props.toString().take(350)}",
                            normalizedData = "M${mag?.let { String.format(Locale.US, "%.1f", it) } ?: "N/A"} ($magType) earthquake at $place (depth ${depthKm?.let { String.format(Locale.US, "%.1f km", it) } ?: "N/A"}) | USGS UTC $from – $to, minimum magnitude $minMagnitude$timeTag",
                            uncertainty = Float.NaN, // SYN-061: Do not fabricate 0.1f uncertainty
                            observationType = ObservationType.GEOLOGICAL.name,
                            timeRole = ObservationTimeRole.OBSERVED_EVENT.name,
                            coordinateFrame = "WGS84"
                        )
                    )
                }
                list
            }
        }

    suspend fun fetchOpenMeteoData(latitude: Double, longitude: Double): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val resp = openMeteoApi.getForecast(latitude = latitude, longitude = longitude, forecastDays = 3)
                val list = mutableListOf<ObservationEntity>()
                resp.current?.let { c ->
                    // SYN-056 / SYN-391: Parse model valid time from Open-Meteo response and label [NWP_MODEL_FORECAST]
                    val validTimeMs = parseOpenMeteoTimeMs(c.time, resp.utcOffsetSeconds ?: 0)
                    val timeTag = if (validTimeMs == null) " [EVENT_TIME_UNKNOWN]" else ""
                    val idTime = validTimeMs ?: 0L
                    c.temperature2m?.takeIf { it.isFinite() }?.let { temp ->
                        list.add(
                            ObservationEntity(
                                id = "openmeteo_temp_${latitude}_${longitude}_$idTime",
                                investigationId = "",
                                sourceId = "open_meteo",
                                sourceName = "Open-Meteo (NWP Forecast)",
                                entity = "Surface Temperature (${String.format(Locale.US, "%.2f, %.2f", latitude, longitude)})",
                                timestamp = validTimeMs ?: 0L,
                                latitude = resp.latitude ?: latitude,
                                longitude = resp.longitude ?: longitude,
                                altitude = resp.elevation,
                                value = temp,
                                unit = "°C",
                                expectedValue = null,
                                deviation = null,
                                rawData = c.toString(),
                                normalizedData = "[NWP_MODEL_FORECAST] T2m=${temp}°C | valid=${c.time ?: "N/A"} | RH=${c.relativeHumidity2m?.let { "$it%" } ?: "N/A"} | P_msl=${c.pressureMsl?.let { "$it hPa" } ?: "N/A"} | Wind=${c.windSpeed10m?.let { "$it km/h" } ?: "N/A"}$timeTag",
                                uncertainty = Float.NaN,
                                observationType = ObservationType.ATMOSPHERIC.name,
                                timeRole = ObservationTimeRole.MODEL_VALIDITY.name
                            )
                        )
                    }
                    c.pressureMsl?.takeIf { it.isFinite() }?.let { pressure ->
                        list.add(
                            ObservationEntity(
                                id = "openmeteo_press_${latitude}_${longitude}_$idTime",
                                investigationId = "",
                                sourceId = "open_meteo",
                                sourceName = "Open-Meteo (NWP Forecast)",
                                entity = "Sea-Level Pressure (${String.format(Locale.US, "%.2f, %.2f", latitude, longitude)})",
                                timestamp = validTimeMs ?: 0L,
                                latitude = resp.latitude ?: latitude,
                                longitude = resp.longitude ?: longitude,
                                altitude = resp.elevation,
                                value = pressure,
                                unit = "hPa",
                                expectedValue = 1013.25,
                                deviation = null,
                                rawData = c.toString(),
                                normalizedData = "[NWP_MODEL_FORECAST] Mean sea-level barometric pressure = $pressure hPa (valid=${c.time ?: "N/A"}, ISA ref 1013.25 hPa)$timeTag",
                                uncertainty = Float.NaN,
                                observationType = ObservationType.ATMOSPHERIC.name,
                                timeRole = ObservationTimeRole.MODEL_VALIDITY.name
                            )
                        )
                    }
                }
                list
            }
        }

    suspend fun fetchNasaPowerData(latitude: Double, longitude: Double): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val endUtc = LocalDate.now(ZoneOffset.UTC).minusDays(4)
                val startUtc = endUtc.minusDays(7)
                val fmt = DateTimeFormatter.BASIC_ISO_DATE
                val json = nasaPowerApi.getPointData(
                    latitude = latitude,
                    longitude = longitude,
                    start = startUtc.format(fmt),
                    end = endUtc.format(fmt)
                )
                val paramObj = json.getAsJsonObject("properties")?.getAsJsonObject("parameter")
                    ?: return@runCatchingPreservingCancellation emptyList()
                val t2m = paramObj.getAsJsonObject("T2M")
                val list = mutableListOf<ObservationEntity>()
                if (t2m != null) {
                    for ((dayKey, valElem) in t2m.entrySet().take(14)) {
                        val temp = valElem.asDouble
                        if (!temp.isFinite() || temp <= -900.0) continue // NASA POWER fill value -999
                        // SYN-055: Parse actual YYYYMMDD observation date into UTC epoch ms
                        val dayEpochMs = parseBasicDateToEpochMs(dayKey)
                        val timeTag = if (dayEpochMs == null) " [EVENT_TIME_UNKNOWN]" else ""
                        list.add(
                            ObservationEntity(
                                id = "nasapower_t2m_${dayKey}_${latitude}_${longitude}",
                                investigationId = "",
                                sourceId = "nasa_power",
                                sourceName = "NASA POWER",
                                entity = "NASA POWER T2M ($dayKey)",
                                timestamp = dayEpochMs ?: 0L,
                                latitude = latitude,
                                longitude = longitude,
                                altitude = null,
                                value = temp,
                                unit = "°C",
                                expectedValue = null,
                                deviation = null,
                                rawData = "$dayKey:$temp",
                                normalizedData = "Daily 2m air temperature on $dayKey = $temp °C$timeTag",
                                uncertainty = Float.NaN,
                                observationType = ObservationType.ATMOSPHERIC.name,
                                timeRole = ObservationTimeRole.AGGREGATE_PERIOD.name
                            )
                        )
                    }
                }
                list
            }
        }

    suspend fun fetchPubMedPapers(
        query: String,
        retmax: Int = 10,
        retstart: Int = 0
    ): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val cleanQuery = query.ifBlank { "exoplanet astrophysics" }
                val safeRetmax = retmax.coerceAtLeast(1)
                val safeRetstart = retstart.coerceAtLeast(0)
                val search = pubMedApi.searchPubMed(
                    term = cleanQuery,
                    retmax = safeRetmax,
                    retstart = safeRetstart
                )
                val esearch = search.esearchResult
                val ids = esearch?.idList.orEmpty().take(safeRetmax)
                val totalCount = esearch?.count?.toIntOrNull()
                if (ids.isEmpty()) return@runCatchingPreservingCancellation emptyList()
                val coverageTag = if (totalCount != null) {
                    "[SUBSET: ${ids.size} returned of $totalCount total, retstart=$safeRetstart, sort=relevance]"
                } else {
                    "[SUBSET: ${ids.size} returned (total unknown), retstart=$safeRetstart, sort=relevance]"
                }
                // SYN-053 / SYN-054 / 551: PubMed esearch returns paginated PMIDs only (no publication timestamp or complete inventory)
                ids.map { pmid ->
                    ObservationEntity(
                        id = "pubmed_$pmid",
                        investigationId = "",
                        sourceId = "pubmed",
                        sourceName = "PubMed / NCBI",
                        entity = "PMID:$pmid",
                        timestamp = 0L,
                        latitude = null,
                        longitude = null,
                        altitude = null,
                        value = Double.NaN,
                        unit = "bibliographic_id",
                        expectedValue = null,
                        deviation = null,
                        rawData = "https://pubmed.ncbi.nlm.nih.gov/$pmid/",
                        normalizedData = "PubMed indexed record PMID:$pmid for query '$cleanQuery' $coverageTag [EVENT_TIME_UNKNOWN]",
                        uncertainty = Float.NaN,
                        observationType = ObservationType.HISTORICAL.name
                    )
                }
            }
        }

    suspend fun fetchArxivPapers(query: String): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val cleanQuery = if (query.isBlank()) "all:exoplanet" else "all:${query.trim()}"
                val xml = arxivApi.searchPapers(query = cleanQuery, maxResults = 10).string()
                val entryRegex = Regex("<entry>(.*?)</entry>", setOf(RegexOption.DOT_MATCHES_ALL))
                val titleRegex = Regex("<title>(.*?)</title>", setOf(RegexOption.DOT_MATCHES_ALL))
                val idRegex = Regex("<id>(.*?)</id>", setOf(RegexOption.DOT_MATCHES_ALL))
                val pubRegex = Regex("<published>(.*?)</published>", setOf(RegexOption.DOT_MATCHES_ALL))
                entryRegex.findAll(xml).mapIndexed { idx, match ->
                    val block = match.groupValues[1]
                    val title = titleRegex.find(block)?.groupValues?.get(1)?.replace(Regex("\\s+"), " ")?.trim() ?: "arXiv paper #$idx"
                    val url = idRegex.find(block)?.groupValues?.get(1)?.trim() ?: "arxiv_$idx"
                    val publishedStr = pubRegex.find(block)?.groupValues?.get(1)?.trim()
                    val publishedMs = parseIsoToEpochMs(publishedStr)
                    val timeTag = if (publishedMs == null) " [EVENT_TIME_UNKNOWN]" else ""
                    ObservationEntity(
                        id = "arxiv_${url.substringAfterLast('/')}",
                        investigationId = "",
                        sourceId = "arxiv",
                        sourceName = "arXiv",
                        entity = title.take(120),
                        timestamp = publishedMs ?: 0L,
                        latitude = null,
                        longitude = null,
                        altitude = null,
                        value = Double.NaN, // SYN-053: Search rank is not a physical measurement
                        unit = "bibliographic_record",
                        expectedValue = null,
                        deviation = null,
                        rawData = url,
                        normalizedData = "arXiv: $title ($url, published=${publishedStr ?: "N/A"})$timeTag",
                        uncertainty = Float.NaN,
                        observationType = ObservationType.HISTORICAL.name,
                        timeRole = ObservationTimeRole.PUBLICATION.name
                    )
                }.toList()
            }
        }

    suspend fun fetchGaiaData(latitude: Double, longitude: Double, useDr4: Boolean = true): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                readInvestigationGaiaCone(longitude, latitude, useDr4, query = { gaiaApi.queryGaiaTap(query = it) })
                    .map { gaiaObservation(it, useDr4) }
            }
        }

    private fun gaiaObservation(arr: com.google.gson.JsonArray, useDr4: Boolean): ObservationEntity {
        val release = if (useDr4) "DR4" else "DR3"
        val gaiaEpochMs = 0L // Reference epoch is not an observation event timestamp.
        val sourceId = arr[0].takeIf { !it.isJsonNull }?.asString?.takeIf { it.toLongOrNull()?.let { id -> id > 0 } == true } ?: error("Invalid Gaia sourceId")
        val starRa = arr[1].takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() && it >= 0.0 && it < 360.0 } ?: error("Invalid Gaia starRa")
        val starDec = arr[2].takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() && it in -90.0..90.0 } ?: error("Invalid Gaia starDec")
        val gMag = arr[3].takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() }
        val plx = if (arr.size() >= 5 && !arr[4].isJsonNull) arr[4].asDouble.takeIf { it.isFinite() } else null
        val plxErr = if (arr.size() >= 6 && !arr[5].isJsonNull) arr[5].asDouble.takeIf { it.isFinite() } else null
        return ObservationEntity(
            id = if (useDr4) "gaia_dr4_$sourceId" else "gaia_$sourceId",
            investigationId = "",
            sourceId = if (useDr4) "gaia_dr4" else "gaia",
            sourceName = "ESA Gaia $release",
            entity = "Gaia $release $sourceId",
            timestamp = gaiaEpochMs,
            // SYN-058: Tag [ICRS] explicitly and do NOT store parallax (mas) in WGS84 altitude (meters)
            latitude = starDec,
            longitude = starRa,
            altitude = null,
            value = gMag ?: Double.NaN,
            unit = if (gMag == null) "G_mag_unavailable" else "G_mag",
            expectedValue = null,
            deviation = null,
            rawData = arr.toString(),
            normalizedData = "[ICRS] Gaia $release $sourceId | RA=${String.format(Locale.US, "%.4f", starRa)}° Dec=${String.format(Locale.US, "%.4f", starDec)}° | G=${gMag?.let { String.format(Locale.US, "%.2f", it) } ?: "N/A"} | plx=${plx?.let { String.format(Locale.US, "%.3f mas", it) } ?: "N/A"}${plxErr?.let { " ± ${String.format(Locale.US, "%.3f mas", it)}" } ?: ""} | epoch=${arr.get(6).takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() } ?: "N/A"} TCB [EVENT_TIME_UNKNOWN]",
            uncertainty = Float.NaN,
            observationType = ObservationType.ASTRONOMICAL.name,
            timeRole = ObservationTimeRole.CATALOG_EPOCH.name,
            coordinateFrame = "ICRS"
        )
    }

    internal data class ArchivedCatalog(
        val archive: InvestigationArchiveWriter.Seal,
        val analysisRows: List<ObservationEntity>,
        val analysisDeferred: Boolean,
        val coverage: InvestigationArchiveCoverage,
        val reusedPages: Int = 0,
        val providerNote: String? = null,
        val simbadNamedPositionOnly: Boolean = false,
    )

    private fun archiveAnalysisEstimate(row: ObservationEntity): Long =
        256L + 2L * (row.rawData.length.toLong() + row.normalizedData.length +
            row.id.length + row.sourceId.length + row.sourceName.length + row.entity.length + row.unit.length)

    private fun investigationArchiveDir(investigationId: String): java.io.File {
        require(investigationId.isNotBlank())
        val context = requireNotNull(archiveContext) { "Archive storage unavailable" }
        return java.io.File(context.filesDir, "investigation-catalogs/${archiveFileKey(investigationId)}")
    }

    private fun archiveWriter(investigationId: String, provider: String, scope: JsonObject): InvestigationArchiveWriter {
        scope.addProperty("provider", provider)
        scope.addProperty("investigationId", investigationId)
        scope.addProperty("retrievedAtUtc", Instant.now().toString())
        return InvestigationArchiveWriter(investigationArchiveDir(investigationId), scope.toString(), scope)
    }

    internal suspend fun listInvestigationArchives(investigationId: String): List<InvestigationArchiveListing> =
        withContext(Dispatchers.IO) {
            if (archiveContext == null) return@withContext emptyList()
            investigationArchiveDir(investigationId).listFiles().orEmpty().filter {
                it.isFile && it.name.matches(Regex("[0-9a-f]{64}\\.jsonl"))
            }.sortedByDescending { it.lastModified() }.mapNotNull { file ->
                runCatching {
                    val header = file.bufferedReader(Charsets.UTF_8).use { it.readLine() }
                    val state = com.google.gson.JsonParser.parseString(header).asJsonObject
                    val scope = state.getAsJsonObject("scope")
                    check(state.get("schema").asString == "sintesys.catalog-jsonl.v1" &&
                        scope.get("investigationId").asString == investigationId)
                    InvestigationArchiveListing(file.name, scope.get("provider").asString,
                        scope.get("retrievedAtUtc").asString)
                }.getOrNull()
            }
        }

    internal suspend fun exportInvestigationArchive(
        investigationId: String, name: String, destination: android.net.Uri,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatchingPreservingCancellation {
            require(name.matches(Regex("[0-9a-f]{64}\\.jsonl")) && destination.scheme == "content")
            val context = requireNotNull(archiveContext)
            val file = java.io.File(investigationArchiveDir(investigationId), name)
            val coroutine = currentCoroutineContext()
            file.inputStream().use { input ->
                verifyInvestigationArchive(input) { coroutine.ensureActive() }
                input.channel.position(0L)
                requireNotNull(context.contentResolver.openOutputStream(destination, "w")).use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val size = input.read(buffer)
                        if (size < 0) break
                        out.write(buffer, 0, size)
                    }
                }
            }
        }
    }

    internal suspend fun archiveGaiaInvestigation(
        investigationId: String, latitude: Double, longitude: Double, useDr4: Boolean,
    ): Result<ArchivedCatalog> = withContext(Dispatchers.IO) {
        runCatchingPreservingCancellation {
            val release = if (useDr4) "DR4" else "DR3"
            val scope = JsonObject().apply {
                addProperty("release", release)
                addProperty("endpoint", "https://gea.esac.esa.int/tap-server/tap/sync")
                addProperty("raIcrsDegrees", longitude)
                addProperty("decIcrsDegrees", latitude)
                addProperty("radiusDegrees", 0.25)
                addProperty("columns", "source_id,ra,dec,phot_g_mean_mag,parallax,parallax_error,ref_epoch")
                addProperty("retrievalNote", "Archive assembly time; verified ESA TAP pages may be resumed from the preceding 24 hours")
            }
            archiveWriter(investigationId, "ESA Gaia TAP", scope).use { archive ->
                val analysis = InvestigationAnalysisWindow<ObservationEntity>()
                val coverage = InvestigationArchiveCoverage()
                var reusedPages = 0
                val checkpoint = InvestigationGaiaCheckpoint(java.io.File(investigationArchiveDir(investigationId),
                    "gaia-page-checkpoints-v1")).also { it.pruneExpired() }
                val count = walkInvestigationGaiaCone(longitude, latitude, useDr4,
                    query = { gaiaApi.queryGaiaTap(query = it) }, checkpoint = checkpoint,
                    onPage = { if (it) reusedPages++ },
                    onPageReceipt = { archive.sourceTrailer(it.asArchiveNote()) }) { row ->
                    currentCoroutineContext().ensureActive()
                    val observation = gaiaObservation(row, useDr4)
                    coverage.row(observation.value, hasVerifiedEventTime = false)
                    // Put large Gaia identifiers in an exact JSON string for common consumers.
                    archive.row(JsonObject().apply {
                        addProperty("sourceId", row[0].asString)
                        add("tapRow", row)
                    })
                    analysis.add(observation, archiveAnalysisEstimate(observation))
                }
                currentCoroutineContext().ensureActive()
                ArchivedCatalog(archive.seal(count), analysis.completeRows(), analysis.deferred, coverage, reusedPages)
            }
        }
    }

    internal suspend fun archiveHorizonsInvestigation(
        investigationId: String, target: String, start: String, stop: String, step: String,
        center: String = "500@399", type: String = "OBSERVER",
    ): Result<ArchivedCatalog> = withContext(Dispatchers.IO) {
        runCatchingPreservingCancellation {
            fun checkedParameter(value: String): String {
                require(value.length in 1..128 && value.none { it.isISOControl() || it == '\'' })
                return "'$value'"
            }
            require(type in setOf("OBSERVER", "VECTORS", "ELEMENTS"))
            val resumable = HorizonsDailyScope.from(target, center, start, stop, step, type)
            val scope = JsonObject().apply {
                addProperty("target", target)
                addProperty("center", center)
                addProperty("start", start)
                addProperty("stop", stop)
                addProperty("step", step)
                addProperty("type", type)
                if (resumable != null) {
                    addProperty("timeSystem", "${resumable.timeSystem} (NASA JPL Horizons)")
                    addProperty("transport", "Overlapping validated calendar windows; archived assembly time; response segments can be up to 24h old")
                }
            }
            val coroutine = currentCoroutineContext()
            archiveWriter(investigationId, "NASA JPL Horizons", scope).use { archive ->
                val analysis = InvestigationAnalysisWindow<ObservationEntity>()
                val coverage = InvestigationArchiveCoverage()
                fun accept(row: String) {
                    coroutine.ensureActive()
                    val ordinal = archive.rows
                    // Raw CSV ephemerides are not calibrated scalar observations; do not infer a measurement or event time.
                    coverage.row(Double.NaN, hasVerifiedEventTime = false)
                    archive.row(JsonObject().apply { addProperty("csv", row) })
                    if (!analysis.deferred) {
                        val observation = ObservationEntity(
                        id = "jpl_${target}_${ordinal}_$ordinal",
                        investigationId = "", sourceId = "jpl", sourceName = "NASA JPL Horizons",
                        entity = "JPL Target $target", timestamp = 0L,
                        latitude = null, longitude = null, altitude = null, value = Double.NaN,
                        unit = "ephem_row", expectedValue = null, deviation = null,
                        rawData = "https://ssd.jpl.nasa.gov/horizons/app.html | $row",
                        normalizedData = "JPL Horizons [$target]: $row [WINDOW: $start..$stop, STEP=$step, TYPE=$type] [EVENT_TIME_UNKNOWN]",
                        uncertainty = Float.NaN, observationType = ObservationType.ASTRONOMICAL.name,
                        timeRole = ObservationTimeRole.MODEL_PREDICTION.name
                        )
                        analysis.add(observation, archiveAnalysisEstimate(observation))
                    }
                }
                val replay = if (resumable != null) walkResumableHorizonsDaily(
                    java.io.File(investigationArchiveDir(investigationId), "horizons-checkpoints-v1"), resumable,
                    checkActive = { coroutine.ensureActive() }, fetch = { from, to ->
                        jplHorizonsApi.streamEphemeris(
                            checkedParameter(target), checkedParameter(center), type, checkedParameter("$from 00:00"),
                            checkedParameter("$to 00:00"), checkedParameter(step), timeType = resumable.timeSystem,
                            calendar = "CAL".takeIf { type == "OBSERVER" },
                            timeDigits = "MINUTES".takeIf { type == "OBSERVER" },
                        ).charStream()
                    }, saveHeader = archive::sourceHeader, saveSource = archive::sourceTrailer, accept = ::accept,
                ) else null
                val count = replay?.rows ?: jplHorizonsApi.streamEphemeris(
                    checkedParameter(target), checkedParameter(center), type, checkedParameter(start),
                    checkedParameter(stop), checkedParameter(step),
                ).use { response ->
                    response.charStream().use { reader ->
                        walkInvestigationHorizonsTable(boundedHorizonsLines(reader) { coroutine.ensureActive() },
                            type, archive::sourceHeader, archive::sourceTrailer, ::accept)
                    }
                }
                coroutine.ensureActive()
                ArchivedCatalog(archive.seal(count), analysis.completeRows(), analysis.deferred, coverage, replay?.resumedSegments ?: 0)
            }
        }
    }

    suspend fun fetchCernData(query: String): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val resp = cernApi.searchRecords(query = query.ifBlank { "CMS" }, size = 10)
                val records = resp.hits?.hits.orEmpty()
                records.mapIndexed { idx, rec ->
                    val recId = rec.id ?: "cern_$idx"
                    val title = rec.metadata?.title ?: "CERN Open Data #$recId"
                    val doi = rec.metadata?.doi
                    val cernUrl = if (!doi.isNullOrBlank()) "https://doi.org/$doi" else "https://opendata.cern.ch/record/$recId"
                    val createdMs = parseIsoToEpochMs(rec.created)
                    val timeTag = if (createdMs == null) " [EVENT_TIME_UNKNOWN]" else ""
                    ObservationEntity(
                        id = "cern_$recId",
                        investigationId = "",
                        sourceId = "cern",
                        sourceName = "CERN Open Data",
                        entity = title.take(120),
                        timestamp = createdMs ?: 0L,
                        latitude = null,
                        longitude = null,
                        altitude = null,
                        value = Double.NaN, // SYN-053: Record list index is not a physical measurement
                        unit = "dataset_record",
                        expectedValue = null,
                        deviation = null,
                        rawData = cernUrl,
                        normalizedData = "CERN [${rec.metadata?.experiment?.name ?: "OpenData"}]: $title$timeTag",
                        uncertainty = Float.NaN,
                        observationType = ObservationType.HISTORICAL.name,
                        timeRole = ObservationTimeRole.PUBLICATION.name
                    )
                }
            }
        }

    suspend fun fetchCopernicusData(latitude: Double, longitude: Double): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val json = copernicusApi.searchProducts(maxRecords = 10)
                val features = json.getAsJsonArray("features") ?: return@runCatchingPreservingCancellation emptyList()
                features.mapIndexedNotNull { idx, elem ->
                    val obj = elem.asJsonObject
                    val props = obj.getAsJsonObject("properties") ?: return@mapIndexedNotNull null
                    val id = obj.get("id")?.asString ?: "cop_$idx"
                    val title = props.get("title")?.takeIf { !it.isJsonNull }?.asString
                        ?: props.get("s2:product_uri")?.takeIf { !it.isJsonNull }?.asString
                        ?: id
                    val cloudCover = props.get("eo:cloud_cover")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() }
                        ?: props.get("cloudCover")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() }
                        ?: return@mapIndexedNotNull null
                    // SYN-057 / SYN-392: Extract actual product footprint centroid & acquisition datetime;
                    // NEVER stamp requested (latitude, longitude) onto an unrelated global STAC feature.
                    val acqTimeStr = props.get("datetime")?.takeIf { !it.isJsonNull }?.asString
                        ?: props.get("start_datetime")?.takeIf { !it.isJsonNull }?.asString
                    val acqTimeMs = parseIsoToEpochMs(acqTimeStr)
                    val timeTag = if (acqTimeMs == null) " [EVENT_TIME_UNKNOWN]" else ""
                    val bbox = obj.getAsJsonArray("bbox")
                    val (prodLat, prodLon) = if (bbox != null && bbox.size() >= 4) {
                        val minLon = bbox[0].asDouble
                        val minLat = bbox[1].asDouble
                        val maxLon = bbox[2].asDouble
                        val maxLat = bbox[3].asDouble
                        ((minLat + maxLat) / 2.0) to ((minLon + maxLon) / 2.0)
                    } else {
                        extractGeoJsonCentroid(obj.get("geometry"))
                    }
                    ObservationEntity(
                        id = "copernicus_$id",
                        investigationId = "",
                        sourceId = "copernicus",
                        sourceName = "Copernicus Data Space",
                        entity = title.take(100),
                        timestamp = acqTimeMs ?: 0L,
                        latitude = prodLat,
                        longitude = prodLon,
                        altitude = null,
                        value = cloudCover,
                        unit = "% cloud",
                        expectedValue = null,
                        deviation = null,
                        rawData = props.toString().take(400),
                        normalizedData = "Sentinel-2 product $title | cloudCover=${String.format(Locale.US, "%.1f", cloudCover)}% | acquired=${acqTimeStr ?: "N/A"}$timeTag",
                        uncertainty = Float.NaN,
                        observationType = ObservationType.SATELLITE.name,
                        timeRole = ObservationTimeRole.OBSERVED_EVENT.name.takeIf { explicitObservationClock(acqTimeStr) }
                    )
                }
            }
        }

    suspend fun fetchGbifData(query: String): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val json = gbifApi.searchOccurrences(query = query.ifBlank { "extremophile" }, limit = 15)
                val results = json.getAsJsonArray("results") ?: return@runCatchingPreservingCancellation emptyList()
                results.mapIndexedNotNull { idx, elem ->
                    val obj = elem.asJsonObject
                    val key = obj.get("key")?.takeIf { !it.isJsonNull }?.asString
                        ?.takeIf { it.toLongOrNull()?.let { n -> n > 0L } == true } ?: return@mapIndexedNotNull null
                    val species = obj.get("species")?.takeIf { !it.isJsonNull }?.asString
                        ?: obj.get("scientificName")?.takeIf { !it.isJsonNull }?.asString
                        ?: return@mapIndexedNotNull null
                    val lat = obj.get("decimalLatitude")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() && it in -90.0..90.0 }
                    val lon = obj.get("decimalLongitude")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() && it in -180.0..180.0 }
                    val count = obj.get("individualCount")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() && it >= 0.0 && it <= Int.MAX_VALUE && it == kotlin.math.floor(it) }
                    val coordinateError = obj.get("coordinateUncertaintyInMeters")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() && it > 0.0 }
                    // SYN-068 / SYN-069: Parse actual eventDate; do not fabricate individualCount = 1.0 when absent
                    val eventDateStr = obj.get("eventDate")?.takeIf { !it.isJsonNull }?.asString
                    val eventTimeMs = parseIsoToEpochMs(eventDateStr) ?: parseYearToEpochMs(obj.get("year")?.takeIf { !it.isJsonNull }?.asString)
                    val timeTag = if (eventTimeMs == null) " [EVENT_TIME_UNKNOWN]" else ""
                    ObservationEntity(
                        id = "gbif_$key",
                        investigationId = "",
                        sourceId = "gbif",
                        sourceName = "GBIF Biodiversity",
                        entity = species,
                        timestamp = eventTimeMs ?: 0L,
                        latitude = lat,
                        longitude = lon,
                        altitude = null,
                        value = count ?: Double.NaN,
                        unit = if (count != null) "individuals" else "occurrence_presence",
                        expectedValue = null,
                        deviation = null,
                        rawData = "https://www.gbif.org/occurrence/$key | ${obj}",
                        normalizedData = "GBIF occurrence: $species | count=${count?.let { "${it.toInt()}" } ?: "unreported (presence only)"} | date=${eventDateStr ?: "N/A"} | country=${obj.get("country")?.takeIf { !it.isJsonNull }?.asString ?: "N/A"} | coordinate uncertainty (m)=${coordinateError ?: "N/A"}$timeTag",
                        uncertainty = Float.NaN,
                        observationType = ObservationType.BIOLOGICAL.name
                    )
                }
            }
        }

    suspend fun fetchSentinelData(latitude: Double, longitude: Double): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val to = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
                val from = to.minus(7, java.time.temporal.ChronoUnit.DAYS)
                val filter = sentinelScope(latitude, longitude, from, to)
                val values = readInvestigationSentinel(filter, fetch = { skip, limit ->
                    sentinelApi.getProducts(top = limit, filter = filter, orderBy = SENTINEL_ORDER, skip = skip, count = true)
                })
                values.map { obj ->
                    val id = obj.get("Id").asString
                    val name = obj.get("Name")?.takeIf { !it.isJsonNull }?.asString ?: id
                    val sizeBytes = obj.get("ContentLength")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() && it >= 0.0 }
                    // SYN-057 / SYN-392: Extract actual product GeoFootprint centroid & ContentDate.Start/OriginDate
                    val startDateStr = obj.getAsJsonObject("ContentDate")?.get("Start")?.takeIf { !it.isJsonNull }?.asString
                        ?: obj.get("OriginDate")?.takeIf { !it.isJsonNull }?.asString
                    val acqTimeMs = parseIsoToEpochMs(startDateStr)
                    val timeTag = if (acqTimeMs == null) " [EVENT_TIME_UNKNOWN]" else ""
                    val (prodLat, prodLon) = extractGeoJsonCentroid(obj.get("GeoFootprint"))
                    ObservationEntity(
                        id = "sentinel_$id",
                        investigationId = "",
                        sourceId = "sentinel",
                        sourceName = "Copernicus Sentinel OData",
                        entity = name.take(100),
                        timestamp = acqTimeMs ?: 0L,
                        latitude = prodLat,
                        longitude = prodLon,
                        altitude = null,
                        value = sizeBytes?.div(1024.0 * 1024.0) ?: Double.NaN,
                        unit = if (sizeBytes == null) "size_unavailable" else "MiB",
                        expectedValue = null,
                        deviation = null,
                        rawData = obj.toString().take(400),
                        normalizedData = "Sentinel OData product $name (${sizeBytes?.let { String.format(Locale.US, "%.1f MiB", it / (1024.0 * 1024.0)) } ?: "size N/A"}, acquired=${startDateStr ?: "N/A"}) [Sentinel-2 intersects WGS84 point, UTC $from – $to]$timeTag",
                        uncertainty = Float.NaN,
                        observationType = ObservationType.SATELLITE.name,
                        timeRole = ObservationTimeRole.OBSERVED_EVENT.name.takeIf { explicitObservationClock(startDateStr) }
                    )
                }
            }
        }

    suspend fun fetchNcbiVirusData(query: String): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val term = query.ifBlank { "coronavirus" }
                val json = ncbiVirusApi.searchVirusData(term = term)
                val idList = json.getAsJsonObject("esearchresult")?.getAsJsonArray("idlist")
                    ?: return@runCatchingPreservingCancellation emptyList()
                // SYN-053 / SYN-054: Accession IDs are identifiers, not quantitative measurements or timestamps
                idList.take(10).map { idElem ->
                    val nuccoreId = idElem.asString
                    ObservationEntity(
                        id = "ncbi_virus_$nuccoreId",
                        investigationId = "",
                        sourceId = "ncbi_virus",
                        sourceName = "NCBI Nuccore / Virus",
                        entity = "NCBI Nuccore $nuccoreId",
                        timestamp = 0L,
                        latitude = null,
                        longitude = null,
                        altitude = null,
                        value = Double.NaN,
                        unit = "accession_id",
                        expectedValue = null,
                        deviation = null,
                        rawData = "https://www.ncbi.nlm.nih.gov/nuccore/$nuccoreId",
                        normalizedData = "NCBI viral nucleotide accession $nuccoreId for term '$term' [EVENT_TIME_UNKNOWN]",
                        uncertainty = Float.NaN,
                        observationType = ObservationType.BIOLOGICAL.name
                    )
                }
            }
        }

    suspend fun fetchWorldBankData(country: String, indicator: String): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val arr = worldBankApi.getIndicator(country = country, indicator = indicator)
                if (arr.size() < 2 || !arr[1].isJsonArray) return@runCatchingPreservingCancellation emptyList()
                val rows = arr[1].asJsonArray
                rows.mapNotNull { elem ->
                    val obj = elem.asJsonObject
                    val value = obj.get("value")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() } ?: return@mapNotNull null
                    val year = obj.get("date")?.takeIf { !it.isJsonNull }?.asString ?: ""
                    val indName = obj.getAsJsonObject("indicator")?.get("value")?.asString ?: indicator
                    // SYN-055: Parse World Bank reference year into UTC timestamp
                    val yearEpochMs = parseYearToEpochMs(year)
                    val timeTag = if (yearEpochMs == null) " [EVENT_TIME_UNKNOWN]" else ""
                    ObservationEntity(
                        id = "wb_${country}_${indicator}_$year",
                        investigationId = "",
                        sourceId = "worldbank",
                        sourceName = "World Bank Open Data",
                        entity = "$country $indName ($year)",
                        timestamp = yearEpochMs ?: 0L,
                        latitude = null,
                        longitude = null,
                        altitude = null,
                        value = value,
                        unit = indicator,
                        expectedValue = null,
                        deviation = null,
                        rawData = obj.toString().take(400),
                        normalizedData = "World Bank [$country, $year] $indName = $value$timeTag",
                        uncertainty = Float.NaN,
                        observationType = ObservationType.HISTORICAL.name,
                        timeRole = ObservationTimeRole.AGGREGATE_PERIOD.name
                    )
                }
            }
        }

    suspend fun fetchJplEphemeris(
        target: String,
        center: String = "500@399",
        startTime: String = "",
        endTime: String = "",
        stepSize: String = "",
        ephemType: String = "OBSERVER"
    ): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val cmd = if (target.startsWith("'")) target else "'$target'"
                val formattedStart = startTime.trim().takeIf { it.isNotEmpty() }?.let {
                    if (it.startsWith("'")) it else "'$it'"
                }
                val formattedStop = endTime.trim().takeIf { it.isNotEmpty() }?.let {
                    if (it.startsWith("'")) it else "'$it'"
                }
                val formattedStep = stepSize.trim().takeIf { it.isNotEmpty() }?.let {
                    if (it.startsWith("'")) it else "'$it'"
                }
                val cleanEphemType = ephemType.trim().uppercase(Locale.US).ifEmpty { "OBSERVER" }
                require(cleanEphemType in setOf("OBSERVER", "VECTORS", "ELEMENTS")) { "Unsupported JPL Horizons ephemeris type" }
                val json = jplHorizonsApi.getEphemeris(
                    command = cmd,
                    center = center,
                    ephemType = cleanEphemType,
                    startTime = formattedStart,
                    stopTime = formattedStop,
                    stepSize = formattedStep,
                    csvFormat = "YES"
                )
                // SYN-057: Reject explicit Horizons error payload or missing $$SOE/$$EOE ephemeris block
                val apiError = json.get("error")?.takeIf { !it.isJsonNull }?.asString
                if (!apiError.isNullOrBlank()) {
                    throw IllegalStateException("JPL Horizons error: $apiError")
                }
                val resultText = json.get("result")?.takeIf { !it.isJsonNull }?.asString
                    ?: throw IllegalStateException("JPL Horizons returned empty result")
                val lines = parseInvestigationHorizonsTable(resultText, cleanEphemType)
                val windowTag = if (formattedStart != null && formattedStop != null) {
                    " [WINDOW: $formattedStart..$formattedStop, STEP=${formattedStep ?: "DEFAULT"}, TYPE=$cleanEphemType]"
                } else {
                    " [WINDOW: UNSPECIFIED_SERVER_DEFAULT, TYPE=$cleanEphemType]"
                }
                lines.mapIndexed { idx, line ->
                    val parsedEpochMs: Long? = null // Horizons time scale must be established before UTC conversion.
                    val timeTag = if (parsedEpochMs == null) " [EVENT_TIME_UNKNOWN]" else ""
                    ObservationEntity(
                        id = "jpl_${target}_${parsedEpochMs ?: idx}_$idx",
                        investigationId = "",
                        sourceId = "jpl",
                        sourceName = "NASA JPL Horizons",
                        entity = "JPL Target $target",
                        timestamp = parsedEpochMs ?: 0L,
                        latitude = null,
                        longitude = null,
                        altitude = null,
                        value = Double.NaN, // Ephemeris row is tabular state text unless parsed per quantity
                        unit = "ephem_row",
                        expectedValue = null,
                        deviation = null,
                        rawData = "https://ssd.jpl.nasa.gov/horizons/app.html | $line",
                        normalizedData = "JPL Horizons [$target]: $line$windowTag$timeTag",
                        uncertainty = Float.NaN,
                        observationType = ObservationType.ASTRONOMICAL.name,
                        timeRole = ObservationTimeRole.MODEL_PREDICTION.name
                    )
                }
            }
        }

    suspend fun fetchExoplanetArchiveData(query: String): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val name = query.trim()
                require(name.length <= 200 && name.none { it.isISOControl() })
                val safeFilter = name.replace("'", "''")
                val adql = if (safeFilter.isNotBlank()) {
                    "select pl_name,hostname,pl_rade,pl_orbper,pl_eqt,sy_dist,discoverymethod,disc_year from pscomppars where pl_name = '$safeFilter' or hostname = '$safeFilter' order by pl_name"
                } else {
                    "select top 10 pl_name,hostname,pl_rade,pl_orbper,pl_eqt,sy_dist,discoverymethod,disc_year from pscomppars where pl_rade > 0 and pl_eqt between 180 and 330 order by pl_eqt asc"
                }
                val rows = exoplanetArchiveApi.queryConfirmedTable(adql)
                rows.mapIndexedNotNull { idx, dto ->
                    val plName = dto.plName ?: return@mapIndexedNotNull null
                    val encoded = java.net.URLEncoder.encode(plName, "UTF-8")
                    val radius = dto.plRadE?.takeIf { it.isFinite() && it > 0.0 }
                    val rad = radius ?: dto.plOrbPer?.takeIf { it.isFinite() && it > 0.0 } ?: return@mapIndexedNotNull null
                    val discTimeMs = parseYearToEpochMs(dto.discYear?.toString())
                    val timeTag = if (discTimeMs == null) " [EVENT_TIME_UNKNOWN]" else ""
                    ObservationEntity(
                        id = "exoarchive_${plName.replace(" ", "_")}_$idx",
                        investigationId = "",
                        sourceId = "exoplanet_archive",
                        sourceName = "NASA Exoplanet Archive",
                        entity = plName,
                        timestamp = discTimeMs ?: 0L,
                        latitude = null,
                        longitude = null,
                        // SYN-058: Never place stellar distance (pc) into WGS84 altitude (meters)
                        altitude = null,
                        value = rad,
                        unit = if (radius != null) "R_earth" else "days",
                        expectedValue = null,
                        deviation = null,
                        rawData = "https://exoplanetarchive.ipac.caltech.edu/overview/$encoded",
                        normalizedData = "$plName (host ${dto.hostName ?: "N/A"}) | R=${dto.plRadE?.let { String.format(Locale.US, "%.2f R⊕", it) } ?: "N/A"} | P=${dto.plOrbPer?.let { String.format(Locale.US, "%.2f d", it) } ?: "N/A"} | Teq=${dto.plEqt?.toInt()?.let { "$it K" } ?: "N/A"} | d=${dto.syDist?.let { String.format(Locale.US, "%.1f pc", it) } ?: "N/A"}$timeTag",
                        uncertainty = Float.NaN,
                        observationType = ObservationType.ASTRONOMICAL.name,
                        timeRole = ObservationTimeRole.CATALOG_EPOCH.name
                    )
                }
            }
        }

    private fun simbadObservation(arr: com.google.gson.JsonArray, source: String, host: String): ObservationEntity {
        val mainId = arr[1].takeIf { !it.isJsonNull }?.asString ?: error("SIMBAD object lacks its main identifier")
        val ra = arr[2].takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() && it >= 0.0 && it < 360.0 }
        val dec = arr[3].takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() && it in -90.0..90.0 }
        val otype = if (!arr[4].isJsonNull) arr[4].asString else "UNKNOWN"
        val spType = if (!arr[5].isJsonNull) arr[5].asString else "N/A"
        val encoded = java.net.URLEncoder.encode(mainId, "UTF-8")
        return ObservationEntity(
            id = "simbad_${arr[0].asString}",
            investigationId = "",
            sourceId = "simbad",
            sourceName = source,
            entity = mainId,
            timestamp = 0L, // Catalog entry has no event time
            latitude = dec,
            longitude = ra,
            altitude = null,
            value = ra ?: Double.NaN,
            unit = if (ra != null) "RA_deg" else "RA_unavailable",
            expectedValue = null,
            deviation = null,
            rawData = "https://$host/simbad/sim-id?Ident=$encoded",
            normalizedData = "[ICRS] SIMBAD $mainId [$otype, Sp=$spType] | RA=${ra?.let { String.format(Locale.US, "%.4f°", it) } ?: "N/A"} Dec=${dec?.let { String.format(Locale.US, "%.4f°", it) } ?: "N/A"} [EVENT_TIME_UNKNOWN]",
            uncertainty = Float.NaN,
            observationType = ObservationType.ASTRONOMICAL.name,
            coordinateFrame = "ICRS"
        )
    }

    suspend fun fetchSimbadData(query: String): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                readInvestigationSimbadMatches(query, query = { simbadTapApi.querySimbadTap(query = it) })
                    .map { simbadObservation(it, "CDS SIMBAD", "simbad.cds.unistra.fr") }
            }
        }

    internal suspend fun archiveSimbadInvestigation(investigationId: String, target: String): Result<ArchivedCatalog> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val attempts = mutableListOf<String>()
                for (provider in investigationSimbadEndpoints) {
                    currentCoroutineContext().ensureActive()
                    val result = runCatchingPreservingCancellation {
                        val labeledSource = if (provider.isMirror) "CDS SIMBAD mirror (${provider.host})" else "CDS SIMBAD"
                        val scope = JsonObject().apply {
                            addProperty("endpoint", provider.url)
                            addProperty("queryScope", "Canonical main_id substring or exact ident.id alias, deduplicated by basic.oid; not a SIMBAD exclusion")
                            addProperty("target", target.trim())
                            addProperty("providerSnapshot", provider.snapshotNote ?: "Primary provider")
                            addProperty("retrievalNote", "Archive assembly time; verified TAP pages may be resumed from the preceding 24 hours")
                        }
                        val checkpoint = InvestigationGaiaCheckpoint(java.io.File(investigationArchiveDir(investigationId),
                            "simbad-page-${archiveFileKey(provider.url)}")).also { it.pruneExpired() }
                        archiveWriter(investigationId, labeledSource, scope).use { archive ->
                            val analysis = InvestigationAnalysisWindow<ObservationEntity>()
                            val coverage = InvestigationArchiveCoverage()
                            var reused = 0
                            val count = walkInvestigationSimbadMatches(target,
                                query = { simbadTapApi.querySimbadTapAt(provider.url, query = it) },
                                checkpoint = checkpoint, onPage = { if (it) reused++ },
                                onPageReceipt = { archive.sourceTrailer(it.asArchiveNote()) }) { row ->
                                currentCoroutineContext().ensureActive()
                                val observation = simbadObservation(row, labeledSource, provider.host)
                                coverage.row(observation.value, hasVerifiedEventTime = false)
                                archive.row(JsonObject().apply {
                                    addProperty("oid", row[0].asString)
                                    add("tapRow", row)
                                })
                                analysis.add(observation, archiveAnalysisEstimate(observation))
                            }
                            check(count != 0L || provider.canSupportScopedEmpty) {
                                "Empty outdated or unverified mirror result is not coverage"
                            }
                            currentCoroutineContext().ensureActive()
                            ArchivedCatalog(archive.seal(count), analysis.completeRows(), analysis.deferred, coverage,
                                reused, provider.snapshotNote ?: "Primary CDS endpoint")
                        }
                    }
                    result.getOrNull()?.let { return@runCatchingPreservingCancellation it }
                    val failure = result.exceptionOrNull()
                    val code = if (failure is retrofit2.HttpException) "HTTP ${failure.code()}"
                        else failure?.javaClass?.simpleName ?: "unknown"
                    attempts.add("${provider.host}: $code")
                }
                // Independently labeled resolver evidence: a cached SIMBAD-derived position may
                // support a named-object lookup, never fill in a failed broad TAP catalogue scope.
                for (host in investigationSesameHosts) {
                    currentCoroutineContext().ensureActive()
                    val fallback = runCatchingPreservingCancellation {
                        val endpoint = investigationSesameUrl(host, target.trim())
                        val (position, raw) = simbadTapApi.resolveSimbadSesameAt(endpoint).use { body ->
                            parseInvestigationSesame(body.byteStream(), target.trim())
                        }
                        val scope = JsonObject().apply {
                            addProperty("endpoint", endpoint)
                            addProperty("target", target.trim())
                            addProperty("coverage", "Exact named position only; TAP catalogue search unavailable")
                            addProperty("coordinateSystem", "Sesame J2000 position, as published")
                            addProperty("providerReportedCache", position.reportedCache)
                            addProperty("resolver", position.resolver)
                            addProperty("previousTapAttempts", attempts.joinToString("; "))
                        }
                        archiveWriter(investigationId, "CDS Sesame / SIMBAD name resolver", scope).use { archive ->
                            archive.row(JsonObject().apply {
                                addProperty("canonicalName", position.canonicalName)
                                addProperty("raJ2000Degrees", position.raDegrees)
                                addProperty("decJ2000Degrees", position.decDegrees)
                                addProperty("rawResponse", raw)
                            })
                            currentCoroutineContext().ensureActive()
                            val receipt = archive.seal(1)
                            ArchivedCatalog(receipt, emptyList(), false, InvestigationArchiveCoverage().apply {
                                row(Double.NaN, hasVerifiedEventTime = false)
                            }, providerNote = "TAP unavailable; Sesame named position only: ${position.canonicalName}, " +
                                "RA ${position.raDegrees}°, Dec ${position.decDegrees}° (J2000)" +
                                (if (position.reportedCache) "; resolver reports cache" else ""),
                                simbadNamedPositionOnly = true)
                        }
                    }
                    fallback.getOrNull()?.let { return@runCatchingPreservingCancellation it }
                    val failure = fallback.exceptionOrNull()
                    attempts.add("Sesame $host: " + if (failure is retrofit2.HttpException) "HTTP ${failure.code()}"
                        else failure?.javaClass?.simpleName ?: "unknown")
                }
                error("SIMBAD coverage unavailable (${attempts.joinToString("; ")})")
            }
        }

    suspend fun fetchVizieRData(query: String): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val ticDigits = exactInvestigationTic(query)
                val adql = if (ticDigits != null) {
                    "SELECT TIC, RAJ2000, DEJ2000, Tmag, Teff, Rad FROM \"IV/39/tic82\" WHERE TIC=$ticDigits"
                } else {
                    "SELECT TOP 5 TIC, RAJ2000, DEJ2000, Tmag, Teff, Rad FROM \"IV/39/tic82\" WHERE Tmag BETWEEN 8.0 AND 10.5 AND Teff BETWEEN 2800 AND 4500 ORDER BY TIC"
                }
                val json = vizieRTapApi.queryVizieRTap(query = adql)
                val data = json.requireTapRows()
                if (ticDigits != null) check(data.size() <= 1) { "VizieR exact TIC returned duplicate identity" }
                val coverage = if (ticDigits != null) "exact TICv8.2 lookup" else
                    "preview ≤5: 8≤Tmag≤10.5, 2800≤Teff≤4500 K; not a match to the input"
                data.mapIndexedNotNull { idx, elem ->
                    val arr = elem.asJsonArray
                    if (arr.size() < 4) return@mapIndexedNotNull null
                    val tic = arr[0].takeIf { !it.isJsonNull }?.asString ?: return@mapIndexedNotNull null
                    if (ticDigits != null) check(tic.toLongOrNull()?.toString() == ticDigits) { "VizieR returned a different TIC" }
                    val ra = arr[1].takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() }
                    val dec = arr[2].takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() }
                    val tmag = arr[3].takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() }
                    val teff = if (arr.size() > 4 && !arr[4].isJsonNull) arr[4].asDouble.takeIf { it.isFinite() } else null
                    val rad = if (arr.size() > 5 && !arr[5].isJsonNull) arr[5].asDouble.takeIf { it.isFinite() } else null
                    ObservationEntity(
                        id = "vizier_tic_${tic}_$idx",
                        investigationId = "",
                        sourceId = "vizier",
                        sourceName = "CDS VizieR TICv8.2",
                        entity = "TIC $tic",
                        timestamp = 0L,
                        latitude = dec,
                        longitude = ra,
                        altitude = null,
                        value = tmag ?: Double.NaN,
                        unit = if (tmag == null) "Tmag_unavailable" else "Tmag",
                        expectedValue = null,
                        deviation = null,
                        rawData = "https://exofop.ipac.caltech.edu/tess/target.php?id=$tic",
                        normalizedData = "[ICRS] VizieR TIC $tic | Tmag=${tmag?.let { String.format(Locale.US, "%.2f", it) } ?: "N/A"} | Teff=${teff?.toInt() ?: "N/A"} K | R=${rad?.let { String.format(Locale.US, "%.2f R☉", it) } ?: "N/A"} [EVENT_TIME_UNKNOWN] [$coverage]",
                        uncertainty = Float.NaN,
                        observationType = ObservationType.ASTRONOMICAL.name,
                        coordinateFrame = "ICRS"
                    )
                }
            }
        }

    suspend fun fetchMastTceData(ticId: String): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                // SYN-060: Strict TIC validation; fail explicitly instead of silently substituting TOI-700 ("150428135")
                val cleanTic = Regex("^(?:TIC\\s*)?(\\d{1,12})$", RegexOption.IGNORE_CASE)
                    .matchEntire(ticId.trim())
                    ?.groupValues?.get(1)
                    ?: throw IllegalArgumentException("Invalid TIC ID '$ticId' — expected numeric TIC identifier.")
                require(cleanTic.toLongOrNull()?.let { it > 0L } == true) { "Invalid TIC ID" }
                val tceJson = mastExoApi.getTces(cleanTic)
                val tces = parseExoMastTceLabels(tceJson)
                tces.mapIndexed { idx, label ->
                    ObservationEntity(
                        id = "mast_exo_${cleanTic}_$idx",
                        investigationId = "",
                        sourceId = "mast_exo",
                        sourceName = "STScI MAST Exo",
                        entity = "TIC $cleanTic • $label",
                        timestamp = 0L,
                        latitude = null,
                        longitude = null,
                        altitude = null,
                        // SYN-060: Do not encode TCE list index as a physical measurement
                        value = Double.NaN,
                        unit = "TCE_identifier",
                        expectedValue = null,
                        deviation = null,
                        rawData = "https://exo.mast.stsci.edu/exomast_planet.html?planet=TIC%20$cleanTic",
                        normalizedData = "MAST TESS Data Validation TCE: TIC $cleanTic ($label) [EVENT_TIME_UNKNOWN]",
                        uncertainty = Float.NaN,
                        observationType = ObservationType.ASTRONOMICAL.name
                    )
                }
            }
        }

    suspend fun fetchNoaaSwpcSpaceWeather(): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val list = mutableListOf<ObservationEntity>()

                val kpArr = runCatchingPreservingCancellation { noaaSwpcApi.getPlanetaryKpIndex() }.getOrNull()
                if (kpArr != null && kpArr.size() > 1) {
                    val lastRow = kpArr[kpArr.size() - 1].asJsonArray
                    val timeTagStr = lastRow[0].asString
                    val kpVal = lastRow[1].asString.toDoubleOrNull()?.takeIf { it.isFinite() }
                    if (kpVal != null) {
                        val obsTimeMs = parseNoaaSpaceWeatherTimeMs(timeTagStr)
                        val tag = if (obsTimeMs == null) " [EVENT_TIME_UNKNOWN]" else ""
                        list.add(
                            ObservationEntity(
                                id = "swpc_kp_${obsTimeMs ?: timeTagStr.hashCode()}",
                                investigationId = "",
                                sourceId = "noaa_swpc",
                                sourceName = "NOAA SWPC Space Weather",
                                entity = "Planetary Kp Index ($timeTagStr)",
                                timestamp = obsTimeMs ?: 0L,
                                latitude = null,
                                longitude = null,
                                altitude = null,
                                value = kpVal,
                                unit = "Kp",
                                expectedValue = 2.0,
                                deviation = null,
                                rawData = "https://www.swpc.noaa.gov/products/planetary-k-index",
                                normalizedData = "Live Geomagnetic Kp = ${String.format(Locale.US, "%.2f", kpVal)} at $timeTagStr UTC$tag",
                                uncertainty = Float.NaN,
                                observationType = ObservationType.ASTRONOMICAL.name,
                                timeRole = ObservationTimeRole.AGGREGATE_PERIOD.name
                            )
                        )
                    }
                }

                val plasmaArr = runCatchingPreservingCancellation { noaaSwpcApi.getSolarWindPlasma() }.getOrNull()
                if (plasmaArr != null && plasmaArr.size() > 1) {
                    for (i in plasmaArr.size() - 1 downTo 1) {
                        val row = plasmaArr[i].asJsonArray
                        val speed = row.takeIf { it.size() >= 3 }?.get(2)?.takeIf { !it.isJsonNull }?.asString?.toDoubleOrNull()?.takeIf { it.isFinite() }
                        val density = row.takeIf { it.size() >= 2 }?.get(1)?.takeIf { !it.isJsonNull }?.asString?.toDoubleOrNull()?.takeIf { it.isFinite() }
                        if (speed != null) {
                            val timeTagStr = row[0].asString
                            val obsTimeMs = timeTagStr.takeIf(::explicitObservationClock)?.let(::parseNoaaSpaceWeatherTimeMs)
                            val tag = if (obsTimeMs == null) " [EVENT_TIME_UNKNOWN]" else ""
                            list.add(
                                ObservationEntity(
                                    id = "swpc_wind_${obsTimeMs ?: timeTagStr.hashCode()}",
                                    investigationId = "",
                                    sourceId = "noaa_swpc",
                                    sourceName = "NOAA SWPC DSCOVR",
                                    entity = "Solar Wind Speed ($timeTagStr)",
                                    timestamp = obsTimeMs ?: 0L,
                                    latitude = null,
                                    longitude = null,
                                    altitude = null,
                                    value = speed,
                                    unit = "km/s",
                                    expectedValue = 400.0,
                                    deviation = null,
                                    rawData = "https://www.swpc.noaa.gov/products/real-time-solar-wind",
                                    normalizedData = "DSCOVR Solar Wind: v=${String.format(Locale.US, "%.1f", speed)} km/s | n=${density?.let { String.format(Locale.US, "%.2f p/cm³", it) } ?: "N/A"} | source time=$timeTagStr$tag",
                                    uncertainty = Float.NaN,
                                    observationType = ObservationType.ASTRONOMICAL.name,
                                    timeRole = ObservationTimeRole.OBSERVED_EVENT.name.takeIf { explicitObservationClock(timeTagStr) }
                                )
                            )
                            break
                        }
                    }
                }

                val xrayArr = runCatchingPreservingCancellation { noaaSwpcApi.getGoesXrayFlux() }.getOrNull()
                if (xrayArr != null && xrayArr.size() > 0) {
                    val lastObj = xrayArr[xrayArr.size() - 1].asJsonObject
                    val flux = lastObj.get("flux")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() }
                    val timeTagStr = lastObj.get("time_tag")?.takeIf { !it.isJsonNull }?.asString ?: ""
                    if (flux != null) {
                        val obsTimeMs = parseIsoToEpochMs(timeTagStr) ?: parseNoaaSpaceWeatherTimeMs(timeTagStr)
                        val tag = if (obsTimeMs == null) " [EVENT_TIME_UNKNOWN]" else ""
                        list.add(
                            ObservationEntity(
                                id = "swpc_goes_xray_${obsTimeMs ?: timeTagStr.hashCode()}",
                                investigationId = "",
                                sourceId = "noaa_swpc",
                                sourceName = "NOAA GOES X-Ray Flux",
                                entity = "GOES Primary 0.1-0.8nm (${timeTagStr.ifBlank { "latest" }})",
                                timestamp = obsTimeMs ?: 0L,
                                latitude = null,
                                longitude = null,
                                altitude = null,
                                value = flux,
                                unit = "W/m^2",
                                expectedValue = null,
                                deviation = null,
                                rawData = "https://www.swpc.noaa.gov/products/goes-x-ray-flux",
                                normalizedData = "GOES Primary X-ray Flux = ${String.format(Locale.US, "%.2e W/m²", flux)} (${timeTagStr.ifBlank { "latest" }})$tag",
                                uncertainty = Float.NaN,
                                observationType = ObservationType.ASTRONOMICAL.name,
                                timeRole = ObservationTimeRole.OBSERVED_EVENT.name.takeIf { explicitObservationClock(timeTagStr) }
                            )
                        )
                    }
                }

                list
            }
        }

    suspend fun fetchNasaEonetEvents(): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val through = LocalDate.now(ZoneOffset.UTC)
                val from = through.minusDays(INVESTIGATION_EONET_DAYS - 1)
                val json = nasaEonetApi.getTerraEvents("open", from.toString(), through.toString())
                parseInvestigationEonet(json, from, through).map { event ->
                    ObservationEntity(
                        id = "eonet_${event.id}",
                        investigationId = "",
                        sourceId = "nasa_eonet",
                        sourceName = "NASA EONET v3",
                        entity = "${event.title} (${event.category})",
                        timestamp = event.timestamp.toEpochMilli(),
                        latitude = event.latitude,
                        longitude = event.longitude,
                        altitude = null,
                        value = event.magnitude ?: Double.NaN,
                        unit = event.magnitudeUnit,
                        expectedValue = null,
                        deviation = null,
                        rawData = event.sourceUrl,
                        normalizedData = "NASA EONET [${event.category}]: ${event.title} | date=${event.timestamp} | " +
                            "lat=${event.latitude ?: "N/A"}, lon=${event.longitude ?: "N/A"} | " +
                            "provider scope: open, UTC dates $from – $through inclusive",
                        uncertainty = Float.NaN,
                        observationType = ObservationType.SATELLITE.name,
                        timeRole = ObservationTimeRole.CATALOG_EPOCH.name,
                        coordinateFrame = "WGS84"
                    )
                }
            }
        }

    suspend fun fetchOpenMeteoMarineData(latitude: Double, longitude: Double): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val json = openMeteoMarineApi.getMarineConditions(latitude = latitude, longitude = longitude)
                val current = json.getAsJsonObject("current") ?: return@runCatchingPreservingCancellation emptyList()
                val utcOffsetSec = json.get("utc_offset_seconds")?.takeIf { !it.isJsonNull }?.asInt ?: 0
                val validTimeStr = current.get("time")?.takeIf { !it.isJsonNull }?.asString
                val validTimeMs = parseOpenMeteoTimeMs(validTimeStr, utcOffsetSec)
                val timeTag = if (validTimeMs == null) " [EVENT_TIME_UNKNOWN]" else ""
                val list = mutableListOf<ObservationEntity>()
                val waveH = current.get("wave_height")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() }
                val waveP = current.get("wave_period")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() }
                val sst = current.get("sea_surface_temperature")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() }
                val currV = current.get("ocean_current_velocity")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() }
                if (waveH != null) {
                    list.add(
                        ObservationEntity(
                            id = "marine_wave_${latitude}_${longitude}_${validTimeMs ?: 0L}",
                            investigationId = "",
                            sourceId = "open_meteo_marine",
                            sourceName = "Open-Meteo Marine (NWP Forecast)",
                            entity = "Ocean Wave & SST (${String.format(Locale.US, "%.2f, %.2f", latitude, longitude)})",
                            timestamp = validTimeMs ?: 0L,
                            latitude = json.get("latitude")?.takeIf { !it.isJsonNull }?.asDouble ?: latitude,
                            longitude = json.get("longitude")?.takeIf { !it.isJsonNull }?.asDouble ?: longitude,
                            altitude = 0.0,
                            value = waveH,
                            unit = "m",
                            expectedValue = null,
                            deviation = null,
                            rawData = "https://open-meteo.com/en/docs/marine-api",
                            normalizedData = "[NWP_MODEL_FORECAST] Wave=${String.format(Locale.US, "%.2f m", waveH)} (${waveP ?: "N/A"} s) | valid=${validTimeStr ?: "N/A"} | SST=${sst?.let { String.format(Locale.US, "%.1f°C", it) } ?: "N/A"} | Current=${currV?.let { String.format(Locale.US, "%.2f m/s", it) } ?: "N/A"}$timeTag",
                            uncertainty = Float.NaN,
                            observationType = ObservationType.GEOLOGICAL.name,
                            timeRole = ObservationTimeRole.MODEL_VALIDITY.name
                        )
                    )
                }
                list
            }
        }

    suspend fun fetchJplCloseApproaches(): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val json = jplCadApi.getCloseApproaches(distMax = "0.05", limit = 10)
                val data = json.getAsJsonArray("data") ?: return@runCatchingPreservingCancellation emptyList()
                data.mapIndexedNotNull { idx, elem ->
                    val row = elem.asJsonArray
                    if (row.size() < 8) return@mapIndexedNotNull null
                    val des = row[0].takeIf { !it.isJsonNull }?.asString ?: return@mapIndexedNotNull null
                    val cd = row[3].takeIf { !it.isJsonNull }?.asString ?: ""
                    val distAu = row[4].takeIf { !it.isJsonNull }?.asString?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return@mapIndexedNotNull null
                    val vRel = row[7].takeIf { !it.isJsonNull }?.asString?.toDoubleOrNull()?.takeIf { it.isFinite() }
                    val encoded = java.net.URLEncoder.encode(des, "UTF-8")
                    val cdEpochMs: Long? = null // CAD calendar date is not verified UTC.
                    val timeTag = if (cdEpochMs == null) " [EVENT_TIME_UNKNOWN]" else ""
                    ObservationEntity(
                        id = "jpl_cad_${des.replace(" ", "_")}_$idx",
                        investigationId = "",
                        sourceId = "jpl_cad",
                        sourceName = "NASA JPL SBDB CAD",
                        entity = "Close Approach: $des",
                        timestamp = cdEpochMs ?: 0L,
                        latitude = null,
                        longitude = null,
                        altitude = null,
                        value = distAu,
                        unit = "AU",
                        expectedValue = null,
                        deviation = null,
                        rawData = "https://ssd.jpl.nasa.gov/tools/sbdb_lookup.html#/?sstr=$encoded",
                        normalizedData = "JPL CAD [$des] | Date=$cd | dist=${String.format(Locale.US, "%.5f AU", distAu)} | v_rel=${vRel?.let { String.format(Locale.US, "%.2f km/s", it) } ?: "N/A"}$timeTag",
                        uncertainty = Float.NaN,
                        observationType = ObservationType.ASTRONOMICAL.name,
                        timeRole = ObservationTimeRole.MODEL_PREDICTION.name
                    )
                }
            }
        }

    private fun describeScholarlyReviewStatus(workType: String?, sourceType: String? = null): String {
        val normalizedType = workType?.trim()?.lowercase(Locale.US).orEmpty()
        val normalizedSource = sourceType?.trim()?.lowercase(Locale.US).orEmpty()
        return when {
            normalizedType == "posted-content" || normalizedType == "preprint" || normalizedSource == "repository" ->
                "type=${workType ?: "preprint"} [NOT_PEER_REVIEWED_PREPRINT]"
            normalizedType.isBlank() ->
                "type=unknown [PEER_REVIEW_UNVERIFIED]"
            else ->
                "type=$workType [PEER_REVIEW_UNVERIFIED_BY_INDEX]"
        }
    }

    suspend fun fetchCrossRefWorks(
        query: String,
        rows: Int = 8,
        offset: Int = 0
    ): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val q = query.ifBlank { "exoplanet transit photometry" }
                val safeRows = rows.coerceAtLeast(1)
                val safeOffset = offset.coerceAtLeast(0)
                val json = crossRefApi.searchWorks(query = q, rows = safeRows, offset = safeOffset)
                val message = json.getAsJsonObject("message")
                val items = message?.getAsJsonArray("items") ?: return@runCatchingPreservingCancellation emptyList()
                val totalResults = message.get("total-results")?.takeIf { !it.isJsonNull }?.asInt
                val validObjects = items.mapNotNull { elem ->
                    val obj = elem.asJsonObject
                    val doi = obj.get("DOI")?.takeIf { !it.isJsonNull }?.asString?.trim()?.takeIf { it.isNotEmpty() }
                        ?: return@mapNotNull null
                    if (ScholarlyIdentity.doi(doi) == null) return@mapNotNull null
                    doi to obj
                }.distinctBy { ScholarlyIdentity.doi(it.first) }
                val coverageTag = if (totalResults != null) {
                    "[SUBSET: ${validObjects.size} returned of $totalResults total, offset=$safeOffset, sort=relevance]"
                } else {
                    "[SUBSET: ${validObjects.size} returned (total unknown), offset=$safeOffset, sort=relevance]"
                }
                validObjects.map { (doi, obj) ->
                    val canonicalDoi = requireNotNull(ScholarlyIdentity.doi(doi))
                    val title = obj.getAsJsonArray("title")?.firstOrNull()?.asString ?: "DOI:$doi"
                    val workType = obj.get("type")?.takeIf { !it.isJsonNull }?.asString
                    val reviewDisclosure = describeScholarlyReviewStatus(workType)
                    // SYN-063: Preserve missing citations as Double.NaN rather than fabricating 0.0
                    val citations = obj.get("is-referenced-by-count")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() && it >= 0.0 }
                    val doiUrl = ScholarlyIdentity.url(canonicalDoi)
                    val pubYear = obj.getAsJsonObject("issued")?.getAsJsonArray("date-parts")
                        ?.firstOrNull()?.takeIf { it.isJsonArray }?.asJsonArray
                        ?.firstOrNull()?.takeIf { !it.isJsonNull }?.asInt
                    val pubMs = parseYearToEpochMs(pubYear?.toString())
                    val timeTag = if (pubMs == null) " [EVENT_TIME_UNKNOWN]" else ""
                    // 554: Deterministic rank-independent canonical DOI identity (no hashCode or result index)
                    ObservationEntity(
                        id = "crossref_$canonicalDoi",
                        investigationId = "",
                        sourceId = "crossref",
                        sourceName = "CrossRef DOI",
                        entity = title.take(120),
                        timestamp = pubMs ?: 0L,
                        latitude = null,
                        longitude = null,
                        altitude = null,
                        value = citations ?: Double.NaN,
                        unit = if (citations != null) "citations" else "citations_unavailable",
                        expectedValue = null,
                        deviation = null,
                        rawData = doiUrl,
                        normalizedData = "CrossRef DOI $doi | $reviewDisclosure | Citations: ${citations?.toInt()?.toString() ?: "N/A"} | $doiUrl | $coverageTag$timeTag",
                        uncertainty = Float.NaN,
                        observationType = ObservationType.HISTORICAL.name,
                        timeRole = ObservationTimeRole.PUBLICATION.name
                    )
                }
            }
        }

    suspend fun fetchOpenAlexWorks(
        query: String,
        perPage: Int = 8,
        page: Int = 1
    ): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val q = query.ifBlank { "exoplanet atmosphere" }
                val safePerPage = perPage.coerceAtLeast(1)
                val safePage = page.coerceAtLeast(1)
                val json = openAlexApi.searchWorks(search = q, perPage = safePerPage, page = safePage)
                val results = json.getAsJsonArray("results") ?: return@runCatchingPreservingCancellation emptyList()
                val totalCount = json.getAsJsonObject("meta")?.get("count")?.takeIf { !it.isJsonNull }?.asInt
                val validObjects = results.mapNotNull { elem ->
                    val obj = elem.asJsonObject
                    val idUrl = obj.get("id")?.takeIf { !it.isJsonNull }?.asString?.trim()?.takeIf { it.isNotEmpty() }
                        ?: return@mapNotNull null
                    idUrl to obj
                }.distinctBy { it.first }
                val coverageTag = if (totalCount != null) {
                    "[SUBSET: ${validObjects.size} returned of $totalCount total, page=$safePage, per_page=$safePerPage, sort=relevance]"
                } else {
                    "[SUBSET: ${validObjects.size} returned (total unknown), page=$safePage, per_page=$safePerPage, sort=relevance]"
                }
                validObjects.map { (idUrl, obj) ->
                    val title = obj.get("title")?.takeIf { !it.isJsonNull }?.asString ?: idUrl
                    val doiUrl = obj.get("doi")?.takeIf { !it.isJsonNull }?.asString ?: idUrl
                    val workType = obj.get("type")?.takeIf { !it.isJsonNull }?.asString
                    val sourceType = obj.getAsJsonObject("primary_location")
                        ?.takeIf { !it.isJsonNull }
                        ?.getAsJsonObject("source")
                        ?.takeIf { !it.isJsonNull }
                        ?.get("type")
                        ?.takeIf { !it.isJsonNull }
                        ?.asString
                    val reviewDisclosure = describeScholarlyReviewStatus(workType, sourceType)
                    // SYN-063: Preserve missing citations as Double.NaN rather than 0.0
                    val cited = obj.get("cited_by_count")?.takeIf { !it.isJsonNull }?.asDouble?.takeIf { it.isFinite() && it >= 0.0 }
                    val year = obj.get("publication_year")?.takeIf { !it.isJsonNull }?.asInt
                    val pubDateStr = obj.get("publication_date")?.takeIf { !it.isJsonNull }?.asString
                    val pubMs = parseDateToEpochMs(pubDateStr) ?: parseYearToEpochMs(year?.toString())
                    val timeTag = if (pubMs == null) " [EVENT_TIME_UNKNOWN]" else ""
                    ObservationEntity(
                        id = "openalex_${idUrl.substringAfterLast('/')}",
                        investigationId = "",
                        sourceId = "openalex",
                        sourceName = "OpenAlex Research",
                        entity = title.take(120),
                        timestamp = pubMs ?: 0L,
                        latitude = null,
                        longitude = null,
                        altitude = null,
                        value = cited ?: Double.NaN,
                        unit = if (cited != null) "citations" else "citations_unavailable",
                        expectedValue = null,
                        deviation = null,
                        rawData = doiUrl,
                        normalizedData = "OpenAlex (${year ?: "N/A"}) | $reviewDisclosure | Cited: ${cited?.toInt()?.toString() ?: "N/A"} | $doiUrl | $coverageTag$timeTag",
                        uncertainty = Float.NaN,
                        observationType = ObservationType.HISTORICAL.name,
                        timeRole = ObservationTimeRole.PUBLICATION.name
                    )
                }
            }
        }

    suspend fun fetchNasaDonkiFlares(startDate: String, endDate: String): Result<List<ObservationEntity>> =
        withContext(Dispatchers.IO) {
            runCatchingPreservingCancellation {
                val nasaApiKey = userApiKeysStore.getNasaApiKey()
                if (nasaApiKey.isBlank()) {
                    throw IllegalStateException("Cheia NASA API nu este configurată. Adaugă cheia ta gratuită de pe api.nasa.gov în Setări (⚙️).")
                }
                val arr = nasaApi.getDonkiSolarFlares(startDate = startDate, endDate = endDate, apiKey = nasaApiKey)
                arr.take(8).mapIndexedNotNull { idx, elem ->
                    val obj = elem.asJsonObject
                    val flrId = obj.get("flrID")?.takeIf { !it.isJsonNull }?.asString ?: "flr_$idx"
                    val cls = obj.get("classType")?.takeIf { !it.isJsonNull }?.asString ?: "Solar Flare"
                    val peakTime = obj.get("peakTime")?.takeIf { !it.isJsonNull }?.asString ?: ""
                    val beginTime = obj.get("beginTime")?.takeIf { !it.isJsonNull }?.asString ?: ""
                    val link = obj.get("link")?.takeIf { !it.isJsonNull }?.asString ?: "https://kauai.ccmc.gsfc.nasa.gov/DONKI/"
                    val peakEpochMs = parseIsoToEpochMs(peakTime)
                    val eventTimeMs = peakEpochMs ?: parseIsoToEpochMs(beginTime)
                    val eventTimeLabel = if (peakEpochMs != null) peakTime else beginTime
                    val timeTag = if (eventTimeMs == null) " [EVENT_TIME_UNKNOWN]" else ""
                    // SYN-059: Convert GOES flare class (e.g. X2.1, M5.0, C3.4) to physical peak X-ray flux in W/m^2
                    val peakFluxWm2 = parseGoesFlareClassToFluxWm2(cls)
                    ObservationEntity(
                        id = "donki_flr_$flrId",
                        investigationId = "",
                        sourceId = "nasa",
                        sourceName = "NASA DONKI Space Weather",
                        entity = "Solar Flare $cls ($peakTime)",
                        timestamp = eventTimeMs ?: 0L,
                        latitude = null,
                        longitude = null,
                        altitude = null,
                        value = peakFluxWm2 ?: Double.NaN,
                        unit = if (peakFluxWm2 != null) "W/m^2" else "flare_class_unquantified",
                        expectedValue = null,
                        deviation = null,
                        rawData = link,
                        normalizedData = "NASA DONKI Flare $cls (peak_flux=${peakFluxWm2?.let { String.format(Locale.US, "%.2e W/m²", it) } ?: "N/A"}) at $peakTime | $link$timeTag",
                        uncertainty = Float.NaN,
                        observationType = ObservationType.ASTRONOMICAL.name,
                        timeRole = ObservationTimeRole.OBSERVED_EVENT.name.takeIf { explicitObservationClock(eventTimeLabel) }
                    )
                }
            }
        }

    private fun explicitObservationClock(raw: String?): Boolean = raw?.trim()?.takeIf(String::isNotBlank)?.let {
        runCatching { java.time.OffsetDateTime.parse(it.replaceFirst(' ', 'T')).toInstant() }.isSuccess
    } ?: false

    /**
     * SYN-386: Namespace observation IDs by investigationId when saving so identical upstream
     * entity IDs across different investigations never overwrite each other via Room OnConflictStrategy.REPLACE.
     */
    suspend fun saveObservations(observations: List<ObservationEntity>) {
        val scoped = observations.map { obs ->
            val identified = if (obs.investigationId.isNotBlank() && !obs.id.startsWith("${obs.investigationId}_")) {
                obs.copy(id = "${obs.investigationId}_${obs.id}")
            } else {
                obs
            }
            // Legacy Float column is NOT NULL; SQLite binds NaN as NULL.
            // Never make that compatibility placeholder reported uncertainty.
            if (identified.uncertainty.isFinite()) identified else identified.copy(uncertainty = 0f)
        }
        observationDao.insertAll(scoped)
    }

    suspend fun saveObservationsDomain(observations: List<Observation>) {
        saveObservations(observations.map { it.toEntity() })
    }

    suspend fun saveAnomaly(anomaly: AnomalyEntity) {
        anomalyDao.insert(anomaly)
    }

    suspend fun saveAnomalyDomain(anomaly: Anomaly) {
        anomalyDao.insert(anomaly.toEntity())
    }

    suspend fun saveHypothesis(hypothesis: HypothesisEntity) {
        hypothesisDao.insert(hypothesis)
    }

    suspend fun saveHypothesisDomain(hypothesis: Hypothesis) {
        hypothesisDao.insert(hypothesis.toEntity())
    }

    suspend fun saveDiscoveries(discoveries: List<DiscoveryEntity>) {
        discoveryDao.insertAll(discoveries)
    }

    suspend fun saveDiscoveriesDomain(discoveries: List<Discovery>) {
        discoveryDao.insertAll(discoveries.map { it.toEntity() })
    }

    suspend fun saveEvidenceNode(node: EvidenceNodeEntity) {
        evidenceNodeDao.insert(node)
    }

    suspend fun saveEvidenceNodeDomain(node: EvidenceNode) {
        evidenceNodeDao.insert(node.toEntity())
    }

    suspend fun updateInvestigationStats(id: String, sourcesCount: Int, anomaliesCount: Int, confidence: Float) {
        val existing = investigationDao.getById(id)
        if (existing != null) {
            investigationDao.update(
                existing.copy(
                    sourcesConsulted = sourcesCount,
                    anomaliesFound = anomaliesCount,
                    confidenceScore = confidence,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    companion object {
        private val GOES_FLARE_REGEX = Regex("^([ABCMX])\\s*(\\d+(?:\\.\\d+)?)$", RegexOption.IGNORE_CASE)
        private val NOAA_SWPC_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss[.SSS]", Locale.US)
        private val JPL_CAD_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MMM-dd HH:mm", Locale.US)

        /**
         * SYN-059: Converts standard GOES 1-8 Å solar flare class (A/B/C/M/X) into physical peak flux [W/m²].
         * A1 = 1e-8, B1 = 1e-7, C1 = 1e-6, M1 = 1e-5, X1 = 1e-4 W/m².
         */
        fun parseGoesFlareClassToFluxWm2(classType: String?): Double? {
            if (classType.isNullOrBlank()) return null
            val match = GOES_FLARE_REGEX.matchEntire(classType.trim()) ?: return null
            val exp = when (match.groupValues[1].uppercase(Locale.US)) {
                "A" -> -8
                "B" -> -7
                "C" -> -6
                "M" -> -5
                "X" -> -4
                else -> return null
            }
            val multiplier = match.groupValues[2].toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 } ?: return null
            return multiplier * 10.0.pow(exp)
        }

        fun parseIsoToEpochMs(raw: String?): Long? {
            if (raw.isNullOrBlank()) return null
            val s = raw.trim()
            return runCatchingPreservingCancellation { Instant.parse(s).toEpochMilli() }.getOrNull()
                ?: runCatchingPreservingCancellation { OffsetDateTime.parse(s).toInstant().toEpochMilli() }.getOrNull()
                ?: runCatchingPreservingCancellation { LocalDateTime.parse(s).toInstant(ZoneOffset.UTC).toEpochMilli() }.getOrNull()
                ?: parseDateToEpochMs(s)
        }

        fun parseDateToEpochMs(raw: String?): Long? {
            if (raw.isNullOrBlank()) return null
            val s = raw.trim().take(10)
            return runCatchingPreservingCancellation { LocalDate.parse(s).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()
        }

        fun parseBasicDateToEpochMs(yyyymmdd: String?): Long? {
            if (yyyymmdd.isNullOrBlank() || yyyymmdd.trim().length != 8) return null
            return runCatchingPreservingCancellation {
                LocalDate.parse(yyyymmdd.trim(), DateTimeFormatter.BASIC_ISO_DATE)
                    .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            }.getOrNull()
        }

        fun parseYearToEpochMs(yearStr: String?): Long? {
            val yr = yearStr?.trim()?.toIntOrNull()?.takeIf { it in 1000..2200 } ?: return null
            return runCatchingPreservingCancellation { LocalDate.of(yr, 1, 1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()
        }

        fun parseOpenMeteoTimeMs(timeStr: String?, utcOffsetSeconds: Int): Long? {
            if (timeStr.isNullOrBlank()) return null
            val s = timeStr.trim()
            return parseIsoToEpochMs(s) ?: runCatchingPreservingCancellation {
                val ldt = LocalDateTime.parse(s)
                ldt.toInstant(ZoneOffset.ofTotalSeconds(utcOffsetSeconds)).toEpochMilli()
            }.getOrNull()
        }

        fun parseNoaaSpaceWeatherTimeMs(timeTag: String?): Long? {
            if (timeTag.isNullOrBlank()) return null
            return runCatchingPreservingCancellation {
                LocalDateTime.parse(timeTag.trim(), NOAA_SWPC_FORMATTER)
                    .toInstant(ZoneOffset.UTC).toEpochMilli()
            }.getOrNull()
        }

        fun parseJplCadDateToEpochMs(cd: String?): Long? {
            if (cd.isNullOrBlank()) return null
            return runCatchingPreservingCancellation {
                LocalDateTime.parse(cd.trim(), JPL_CAD_FORMATTER)
                    .toInstant(ZoneOffset.UTC).toEpochMilli()
            }.getOrNull()
        }

        fun parseJplHorizonsLineEpochMs(line: String): Long? {
            val match = Regex("\\b(\\d{4}-[A-Za-z]{3}-\\d{2}\\s+\\d{2}:\\d{2})\\b").find(line) ?: return null
            return parseJplCadDateToEpochMs(match.groupValues[1])
        }

        fun extractGeoJsonCentroid(geometryElem: JsonElement?): Pair<Double?, Double?> {
            if (geometryElem == null || !geometryElem.isJsonObject) return null to null
            val geom = geometryElem.asJsonObject
            val coords = geom.get("coordinates") ?: return null to null
            val pts = mutableListOf<Pair<Double, Double>>()
            collectLonLatPoints(coords, pts)
            if (pts.isEmpty()) return null to null
            if (pts.maxOf { it.first } - pts.minOf { it.first } > 180.0) return null to null // Ambiguous antimeridian footprint.
            val avgLon = pts.map { it.first }.average()
            val avgLat = pts.map { it.second }.average()
            return if (avgLat in -90.0..90.0 && avgLon in -180.0..180.0) avgLat to avgLon else null to null
        }

        private fun collectLonLatPoints(elem: JsonElement, out: MutableList<Pair<Double, Double>>) {
            if (!elem.isJsonArray) return
            val arr = elem.asJsonArray
            if (arr.size() >= 2 && arr[0].isJsonPrimitive && arr[1].isJsonPrimitive) {
                val lon = runCatchingPreservingCancellation { arr[0].asDouble }.getOrNull()
                val lat = runCatchingPreservingCancellation { arr[1].asDouble }.getOrNull()
                if (lon != null && lat != null && lon.isFinite() && lat.isFinite() && lon in -180.0..180.0 && lat in -90.0..90.0) {
                    out.add(lon to lat)
                }
            } else {
                for (child in arr) collectLonLatPoints(child, out)
            }
        }
    }
}
