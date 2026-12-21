package com.synthesis.data.repository

import com.synthesis.data.local.UserApiKeysStore
import com.synthesis.data.remote.api.*
import com.synthesis.domain.model.DataSource
import com.synthesis.domain.model.SourceStatus
import com.synthesis.domain.model.SourceType
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SourceOrchestrator @Inject constructor(
    private val userApiKeysStore: UserApiKeysStore,
    private val nasaApi: NasaApi,
    private val nasaPowerApi: NasaPowerApi,
    private val usgsApi: UsgsApi,
    private val openMeteoApi: OpenMeteoApi,
    private val pubMedApi: PubMedApi,
    private val noaaApi: NoaaApi,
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
    private val mastPortalApi: MastPortalApi,
    private val simbadTapApi: SimbadTapApi,
    private val vizieRTapApi: VizieRTapApi,
    private val noaaSwpcApi: NoaaSwpcApi,
    private val nasaEonetApi: NasaEonetApi,
    private val openMeteoMarineApi: OpenMeteoMarineApi,
    private val jplCadApi: JplCadApi,
    private val crossRefApi: CrossRefApi,
    private val openAlexApi: OpenAlexApi,
    private val okHttpClient: okhttp3.OkHttpClient
) {
    private val healthCheckMutex = Mutex()
    private val _sources = MutableStateFlow<List<DataSource>>(emptyList())
    val sources: StateFlow<List<DataSource>> = _sources.asStateFlow()

    private val sourceConfigs = listOf(
        SourceConfig("nasa", "NASA NEO & DONKI", SourceType.NASA, "https://api.nasa.gov", "Solar System / Heliosphere", "NASA Open Data (Public Domain)"),
        SourceConfig("exoplanet_archive", "NASA Exoplanet Archive TAP", SourceType.ASTRONOMICAL_CATALOG, "https://exoplanetarchive.ipac.caltech.edu/", "All-Sky Confirmed & TOI Catalogs", "NASA/IPAC Open Archive"),
        SourceConfig("mast_exo", "STScI MAST Exoplanet TCE", SourceType.ASTRONOMICAL_CATALOG, "https://exo.mast.stsci.edu/", "TESS/Kepler Observed Sectors", "MAST / STScI Open Data"),
        SourceConfig("mast_portal", "STScI MAST Archive Portal", SourceType.ASTRONOMICAL_CATALOG, "https://mast.stsci.edu/", "Space Telescope Missions", "MAST / STScI Open Data"),
        SourceConfig("gaia", "ESA Gaia DR3 TAP", SourceType.ESA, "https://gea.esac.esa.int/tap-server/tap", "All-Sky Astrometry (J2016.0)", "ESA Gaia Open Data"),
        SourceConfig("gaia_dr4", "ESA Gaia DR4 TAP", SourceType.ESA, "https://gea.esac.esa.int/tap-server/tap", "All-Sky Astrometry", "ESA Gaia Open Data"),
        SourceConfig("simbad", "CDS SIMBAD Astronomical DB", SourceType.ASTRONOMICAL_CATALOG, "https://simbad.cds.unistra.fr/simbad/", "All-Sky Cross-Identifications", "CDS Strasbourg (CC-BY)"),
        SourceConfig("vizier", "CDS VizieR Catalogs (TIC)", SourceType.ASTRONOMICAL_CATALOG, "https://vizier.cds.unistra.fr/viz-bin/VizieR", "Published Astronomical Catalogs", "CDS Strasbourg (Catalog-specific)"),
        SourceConfig("jpl", "NASA JPL Horizons", SourceType.ASTRONOMICAL_CATALOG, "https://ssd.jpl.nasa.gov/horizons/", "Solar System Ephemerides", "NASA/JPL Public Domain"),
        SourceConfig("jpl_cad", "NASA JPL SBDB Close Approaches", SourceType.ASTRONOMICAL_CATALOG, "https://cneos.jpl.nasa.gov/ca/", "Near-Earth Objects", "NASA/JPL Public Domain"),
        SourceConfig("noaa_swpc", "NOAA SWPC Space Weather", SourceType.SPACE_WEATHER, "https://www.swpc.noaa.gov/", "L1 Solar Wind / Planetary Kp", "US Gov Public Domain"),
        SourceConfig("nasa_eonet", "NASA EONET Earth Events", SourceType.NASA, "https://eonet.gsfc.nasa.gov/", "Global Natural Hazard Feeds", "NASA Open Data"),
        SourceConfig("nasa_power", "NASA POWER Climate", SourceType.NASA, "https://power.larc.nasa.gov/", "Global 0.5°×0.625° Reanalysis Grid", "NASA LaRC Open Data"),
        SourceConfig("usgs", "USGS Earthquake Catalog", SourceType.USGS, "https://earthquake.usgs.gov/earthquakes/map/", "Global Seismic Networks (ANSS/ComCat)", "US Gov Public Domain"),
        SourceConfig("open_meteo", "Open-Meteo Atmosphere", SourceType.OPEN_METEO, "https://open-meteo.com/", "Global NWP Model Forecast Grid", "CC BY 4.0 (Non-Commercial/API Terms)"),
        SourceConfig("open_meteo_marine", "Open-Meteo Marine Ocean", SourceType.OCEANOGRAPHIC, "https://open-meteo.com/en/docs/marine-api", "Global Marine NWP Model Grid", "CC BY 4.0"),
        SourceConfig("noaa", "NOAA / NWS Active Alerts", SourceType.NOAA, "https://www.weather.gov/", "United States & Territories (NWS)", "US Gov Public Domain"),
        SourceConfig("copernicus", "Copernicus Data Space", SourceType.COPERNICUS, "https://dataspace.copernicus.eu/", "Global Sentinel Earth Observation", "Copernicus Open Access"),
        SourceConfig("sentinel", "Copernicus Sentinel OData", SourceType.SATELLITE_CATALOG, "https://catalogue.dataspace.copernicus.eu/odata/v1", "Global Sentinel Missions", "Copernicus Open Access"),
        SourceConfig("cern", "CERN Open Data Portal", SourceType.CERN, "https://opendata.cern.ch/", "LHC Experimental Releases", "CC0 / CERN Open Data Policy"),
        SourceConfig("arxiv", "arXiv Preprint Archive", SourceType.ARXIV, "https://arxiv.org/", "Scholarly Preprints (Non-Peer-Reviewed)", "Author-Selected License (arXiv)"),
        SourceConfig("pubmed", "PubMed / NCBI Literature", SourceType.PUBMED, "https://pubmed.ncbi.nlm.nih.gov/", "Biomedical Citations", "NLM / Publisher-Specific"),
        SourceConfig("crossref", "CrossRef DOI Registry", SourceType.LITERATURE, "https://api.crossref.org/", "Global DOI Metadata", "CrossRef Public Metadata"),
        SourceConfig("openalex", "OpenAlex Research Graph", SourceType.LITERATURE, "https://openalex.org/", "Global Scholarly Graph", "CC0"),
        SourceConfig("gbif", "GBIF Global Biodiversity", SourceType.BIOLOGICAL, "https://www.gbif.org/", "Global Occurrence Records (Uneven Sampling)", "Dataset-Specific (CC0/CC-BY/CC-BY-NC)"),
        SourceConfig("ncbi_virus", "NCBI Virus Genomes", SourceType.BIOLOGICAL, "https://www.ncbi.nlm.nih.gov/nuccore", "GenBank Viral Sequences", "NLM / INSDC Public"),
        SourceConfig("worldbank", "World Bank Open Data", SourceType.GEOLOGICAL, "https://data.worldbank.org/", "National Annual Indicators", "CC BY 4.0")
    )

    init {
        _sources.value = sourceConfigs.map { it.toDataSource(SourceStatus.MAINTENANCE, 0, Float.NaN, 0L) }
    }

    suspend fun runHealthChecks() = healthCheckMutex.withLock {
        val results = coroutineScope {
            sourceConfigs.map { config ->
                async(Dispatchers.IO) {
                    val startTime = System.nanoTime()
                    val status = when (config.id) {
                        "nasa" -> checkNasaHealth()
                        "exoplanet_archive" -> checkExoplanetArchiveHealth()
                        "mast_exo" -> checkMastExoHealth()
                        "mast_portal" -> checkMastPortalHealth()
                        "gaia" -> checkGaiaHealth()
                        "gaia_dr4" -> safeCheck { gaiaApi.queryGaiaTap(query = "SELECT TOP 1 source_id FROM gaiadr4.gaia_source").hasTapProbeRow() }
                        "simbad" -> checkSimbadHealth()
                        "vizier" -> checkVizieRHealth()
                        "jpl" -> checkJplHealth()
                        "jpl_cad" -> checkJplCadHealth()
                        "noaa_swpc" -> checkNoaaSwpcHealth()
                        "nasa_eonet" -> checkNasaEonetHealth()
                        "nasa_power" -> checkNasaPowerHealth()
                        "usgs" -> checkUsgsHealth()
                        "open_meteo" -> checkOpenMeteoHealth()
                        "open_meteo_marine" -> checkOpenMeteoMarineHealth()
                        "noaa" -> checkNoaaHealth()
                        "copernicus" -> checkCopernicusHealth()
                        "sentinel" -> checkSentinelHealth()
                        "cern" -> checkCernHealth()
                        "arxiv" -> checkArxivHealth()
                        "pubmed" -> checkPubMedHealth()
                        "crossref" -> checkCrossRefHealth()
                        "openalex" -> checkOpenAlexHealth()
                        "gbif" -> checkGbifHealth()
                        "ncbi_virus" -> checkNcbiVirusHealth()
                        "worldbank" -> checkWorldBankHealth()
                        else -> SourceStatus.OFFLINE
                    }
                    val latency = ((System.nanoTime() - startTime) / 1_000_000L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                    // SYN-312: Connectivity ping does NOT measure scientific data quality; report 1.0f only for reachability/0f otherwise, or NaN if unassessed
                    val reachabilityScore = Float.NaN // Scientific quality is not measured by connectivity.
                    config.toDataSource(status, latency, reachabilityScore, System.currentTimeMillis())
                }
            }.awaitAll()
        }
        _sources.value = results
    }

    fun getOnlineSources(): List<DataSource> = _sources.value.filter { it.status == SourceStatus.ONLINE }
    fun getSourceByType(type: SourceType): DataSource? = _sources.value.find { it.type == type && it.status == SourceStatus.ONLINE }

    private suspend fun checkNasaHealth(): SourceStatus = safeCheck {
        val todayUtc = LocalDate.now(ZoneOffset.UTC)
        val startIso = todayUtc.minusDays(5).format(DateTimeFormatter.ISO_LOCAL_DATE)
        val endIso = todayUtc.format(DateTimeFormatter.ISO_LOCAL_DATE)
        val nasaKey = userApiKeysStore.getNasaApiKey()
        if (nasaKey.isNotBlank()) {
            val primaryOk = runCatchingPreservingCancellation {
                nasaApi.getNeoFeed(startDate = todayUtc.minusDays(1).format(DateTimeFormatter.ISO_LOCAL_DATE), endDate = endIso, apiKey = nasaKey).probeObject("near_earth_objects")
            }.getOrDefault(false)
            if (primaryOk) return@safeCheck true
        }
        // Keyless official NASA Goddard CCMC DONKI mirror (no DEMO_KEY)
        val request = okhttp3.Request.Builder()
            .url("https://kauai.ccmc.gsfc.nasa.gov/DONKI/WS/get/FLR?startDate=$startIso&endDate=$endIso")
            .get()
            .build()
        okHttpClient.newCall(request).execute().use { resp ->
            resp.isSuccessful && donkiProbe(resp.body?.string().orEmpty())
        }
    }
    private suspend fun checkExoplanetArchiveHealth(): SourceStatus = safeCheck { exoplanetArchiveApi.queryConfirmedTable("select top 1 pl_name from pscomppars where pl_name is not null").let { rows -> rows.size == 1 && !rows[0].plName.isNullOrBlank() } }
    private suspend fun checkMastExoHealth(): SourceStatus = safeCheck { mastExoApi.getTces("388104525").probeArray("TCE") }
    private suspend fun checkMastPortalHealth(): SourceStatus = safeCheck {
        val req = """{"service":"Mast.Catalogs.Tic.Cone","params":{"ra":97.0957,"dec":-65.5786,"radius":0.01},"format":"json","pagesize":1,"page":1}"""
        mastPortalApi.invokePortalQuery(req).let { response ->
            val status = response.get("status")
            val data = response.get("data")
            status?.isJsonPrimitive == true && status.asString == "COMPLETE" &&
                data?.isJsonArray == true && data.asJsonArray.any { row ->
                    row.isJsonObject && row.asJsonObject.get("ID")?.let { id ->
                        id.isJsonPrimitive && (id.asString.toLongOrNull() ?: 0L) > 0L
                    } == true
                }
        }
    }
    private suspend fun checkGaiaHealth(): SourceStatus = safeCheck {
        gaiaApi.queryGaiaTap(query = "SELECT TOP 1 source_id FROM gaiadr3.gaia_source").hasTapProbeRow()
    }
    private suspend fun checkSimbadHealth(): SourceStatus = safeCheck { simbadTapApi.querySimbadTap(query = "SELECT TOP 1 main_id FROM basic").hasTapProbeRow() }
    private suspend fun checkVizieRHealth(): SourceStatus = safeCheck { vizieRTapApi.queryVizieRTap(query = "SELECT TOP 1 TIC FROM \"IV/39/tic82\"").hasTapProbeRow() }
    private suspend fun checkJplHealth(): SourceStatus = safeCheck { jplHorizonsApi.getEphemeris(
        command = "'499'", startTime = "'2024-01-01'", stopTime = "'2024-01-02'", stepSize = "'1d'",
        objData = "NO", csvFormat = "YES",
    ).horizonsProbe() }
    private suspend fun checkJplCadHealth(): SourceStatus = safeCheck { jplCadApi.getCloseApproaches(limit = 1).probeArray("data") }
    private suspend fun checkNoaaSwpcHealth(): SourceStatus = safeCheck { noaaSwpcApi.getPlanetaryKpIndex().size() > 1 }
    // SYN-313: Valid HTTP 200 payloads with zero active events/alerts are ONLINE, not DEGRADED
    private suspend fun checkNasaEonetHealth(): SourceStatus = safeCheck { nasaEonetApi.getOpenEvents(limit = 1).probeArray("events") }
    private suspend fun checkNasaPowerHealth(): SourceStatus = safeCheck {
        val fmt = DateTimeFormatter.BASIC_ISO_DATE
        val endUtc = LocalDate.now(ZoneOffset.UTC).minusDays(4)
        val startUtc = endUtc.minusDays(2)
        nasaPowerApi.getPointData(
            latitude = 0.0,
            longitude = 0.0,
            start = startUtc.format(fmt),
            end = endUtc.format(fmt)
        ).probeObject("properties")
    }
    private suspend fun checkUsgsHealth(): SourceStatus = safeCheck { usgsApi.getEarthquakes(limit = 1).probeArray("features") }
    private suspend fun checkOpenMeteoHealth(): SourceStatus = safeCheck { openMeteoApi.getForecast(latitude = 52.52, longitude = 13.41, forecastDays = 1).current != null }
    private suspend fun checkOpenMeteoMarineHealth(): SourceStatus = safeCheck { openMeteoMarineApi.getMarineConditions(latitude = 11.37, longitude = 142.59).probeObject("current") }
    private suspend fun checkNoaaHealth(): SourceStatus = safeCheck { noaaApi.getActiveAlerts(limit = 1).probeArray("features") }
    private suspend fun checkCopernicusHealth(): SourceStatus = safeCheck { copernicusApi.searchProducts(maxRecords = 1).probeArray("features") }
    private suspend fun checkSentinelHealth(): SourceStatus = safeCheck { sentinelApi.getProducts(top = 1).probeArray("value") }
    private suspend fun checkCernHealth(): SourceStatus = safeCheck { cernApi.searchRecords(query = "CMS", size = 1).hits != null }
    private suspend fun checkArxivHealth(): SourceStatus = safeCheck {
        arxivApi.searchPapers(query = "all:physics", maxResults = 1).use { body ->
            body.string().contains("<feed", ignoreCase = true)
        }
    }
    private suspend fun checkPubMedHealth(): SourceStatus = safeCheck { pubMedApi.searchPubMed(term = "test", retmax = 1).esearchResult != null }
    private suspend fun checkCrossRefHealth(): SourceStatus = safeCheck { crossRefApi.searchWorks(query = "exoplanet", rows = 1).probeObject("message") }
    private suspend fun checkOpenAlexHealth(): SourceStatus = safeCheck { openAlexApi.searchWorks(search = "exoplanet", perPage = 1).probeArray("results") }
    private suspend fun checkGbifHealth(): SourceStatus = safeCheck { gbifApi.searchOccurrences(query = "Panthera leo", limit = 1).probeArray("results") }
    private suspend fun checkNcbiVirusHealth(): SourceStatus = safeCheck {
        // Stagger slightly behind PubMed so NCBI's 3 req/s rate limit is respected
        delay(650)
        ncbiVirusApi.searchVirusData(retmax = 1).probeObject("esearchresult")
    }
    private suspend fun checkWorldBankHealth(): SourceStatus = safeCheck { worldBankApi.getIndicator(country = "USA", indicator = "SP.POP.TOTL", perPage = 1).size() > 0 }

    private suspend inline fun safeCheck(crossinline check: suspend () -> Boolean): SourceStatus {
        var lastException: Exception? = null
        repeat(2) { attempt ->
            try {
                if (check()) return SourceStatus.ONLINE
                if (attempt == 0) delay(700)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastException = e
                if (attempt == 0) delay(800)
            }
        }
        return when (lastException) {
            is UnknownHostException, is SocketTimeoutException -> SourceStatus.OFFLINE
            else -> SourceStatus.DEGRADED
        }
    }

    private data class SourceConfig(
        val id: String,
        val name: String,
        val type: SourceType,
        val endpoint: String,
        val coverage: String,
        val license: String
    ) {
        // SYN-314, SYN-315: lastUpdate records health-check timestamp (distinct from remote dataset publication time)
        fun toDataSource(status: SourceStatus, latency: Int, quality: Float, checkedAt: Long) = DataSource(
            id = id,
            name = name,
            type = type,
            status = status,
            lastUpdate = checkedAt,
            apiLatency = latency,
            dataQuality = quality,
            coverage = coverage,
            license = license,
            endpoint = endpoint
        )
    }
}
