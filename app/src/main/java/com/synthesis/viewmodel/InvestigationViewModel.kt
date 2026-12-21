package com.synthesis.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.synthesis.data.repository.ScholarlyIdentity
import com.synthesis.data.repository.SourceOrchestrator
import com.synthesis.data.repository.SynthesisRepository
import com.synthesis.data.service.ai.AstrophysicsAiService
import com.synthesis.domain.model.*
import com.synthesis.engine.anomaly.AnomalyDetector
import com.synthesis.engine.correlation.CorrelationEngine
import com.synthesis.engine.hypothesis.HypothesisEngine
import com.synthesis.engine.hypothesis.ImpactIpEngine
import com.synthesis.engine.discovery.DiscoveryEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*
import javax.inject.Inject

import com.synthesis.data.local.mapper.*

@HiltViewModel
class InvestigationViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: SynthesisRepository,
    private val sourceOrchestrator: SourceOrchestrator,
    private val anomalyDetector: AnomalyDetector,
    private val correlationEngine: CorrelationEngine,
    private val hypothesisEngine: HypothesisEngine,
    private val impactIpEngine: ImpactIpEngine,
    private val discoveryEngine: DiscoveryEngine,
    private val aiService: AstrophysicsAiService
) : ViewModel() {

    private val investigationId: String = checkNotNull(savedStateHandle["investigationId"])

    val investigation: StateFlow<Investigation?> = flow {
        emit(repository.getInvestigationById(investigationId)?.toDomain())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val observations: StateFlow<List<Observation>> = repository.getObservations(investigationId)
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val anomalies: StateFlow<List<Anomaly>> = repository.getAnomalies(investigationId)
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _correlations = MutableStateFlow<List<Correlation>>(emptyList())
    val correlations: StateFlow<List<Correlation>> = _correlations.asStateFlow()

    val hypotheses: StateFlow<List<Hypothesis>> = repository.getHypotheses(investigationId)
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val evidenceNodes: StateFlow<List<EvidenceNode>> = repository.getEvidenceNodes(investigationId)
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val dataSources: StateFlow<List<DataSource>> = sourceOrchestrator.sources
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _analysisState = MutableStateFlow(AnalysisState.IDLE)
    val analysisState: StateFlow<AnalysisState> = _analysisState.asStateFlow()

    private val _progress = MutableStateFlow(0f)
    val progress: StateFlow<Float> = _progress.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    private val _impactAssessment = MutableStateFlow<ImpactIpEngine.ImpactAssessment?>(null)
    val impactAssessment: StateFlow<ImpactIpEngine.ImpactAssessment?> = _impactAssessment.asStateFlow()

    // Reactive Flow stream from Room database, persisting discoveries locally
    val discoveries: StateFlow<List<Discovery>> = repository.getDiscoveries(investigationId)
        .map { list -> list.map { it.toDomain() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _catalogArchives =
        MutableStateFlow<List<com.synthesis.data.repository.InvestigationArchiveListing>>(emptyList())
    internal val catalogArchives = _catalogArchives.asStateFlow()

    private suspend fun refreshCatalogArchives() {
        _catalogArchives.value = repository.listInvestigationArchives(investigationId)
    }

    fun exportCatalogArchive(name: String, destination: android.net.Uri) {
        viewModelScope.launch {
            val result = repository.exportInvestigationArchive(investigationId, name, destination)
            _logs.value = _logs.value + if (result.isSuccess) "Catalog archive exported"
                else "Catalog archive export failed"
        }
    }

    init {
        viewModelScope.launch { sourceOrchestrator.runHealthChecks() }
        viewModelScope.launch { refreshCatalogArchives() }
    }

    fun startAnalysis() {
        viewModelScope.launch {
            _analysisState.value = AnalysisState.HEALTH_CHECK
            _progress.value = 0.03f
            _logs.value = listOf("Running source health checks...")

            sourceOrchestrator.runHealthChecks()
            val onlineSources = sourceOrchestrator.getOnlineSources()
            val totalSources = sourceOrchestrator.sources.value.size
            _logs.value = _logs.value + "Online sources: ${onlineSources.size}/$totalSources — ${onlineSources.joinToString { it.name }}"

            _analysisState.value = AnalysisState.FETCHING
            _progress.value = 0.05f
            repository.updateInvestigationStatus(investigationId, InvestigationStatus.ACTIVE.name)

            val allObservations = mutableListOf<Observation>()
            // SYN-386: Scope observation primary keys per investigation so shared external events (e.g. USGS)
            // are never overwritten/reassigned across concurrent or sequential investigations in Room.
            fun scopeObs(entity: com.synthesis.data.local.entity.ObservationEntity): Observation {
                val domain = entity.toDomain()
                val scopedId = if (domain.id.startsWith("${investigationId}_")) domain.id else "${investigationId}_${domain.id}"
                return domain.copy(id = scopedId, investigationId = investigationId)
            }
            val query = investigation.value?.query ?: ""
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val endDate = sdf.format(Date())
            val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
            cal.add(Calendar.DAY_OF_YEAR, -7)
            val startDate = sdf.format(cal.time)

            // 1. NASA NEO & DONKI
            if (onlineSources.any { it.id == "nasa" }) {
                _logs.value = _logs.value + "Fetching NASA NEO & DONKI solar flare data..."
                repository.fetchNasaNeoData(startDate = startDate, endDate = endDate).getOrNull()?.let {
                    allObservations.addAll(it.map { o -> scopeObs(o) })
                    _logs.value = _logs.value + "NASA NEO: ${it.size} asteroids"
                }
                repository.fetchNasaDonkiFlares(startDate = startDate, endDate = endDate).getOrNull()?.let {
                    allObservations.addAll(it.map { o -> scopeObs(o) })
                    _logs.value = _logs.value + "NASA DONKI: ${it.size} solar flares"
                }
            }
            _progress.value = 0.10f

            // 2. NASA Exoplanet Archive, SIMBAD, VizieR, MAST Exo
            if (onlineSources.any { it.id == "exoplanet_archive" }) {
                _logs.value = _logs.value + "Querying NASA Exoplanet Archive TAP..."
                repository.fetchExoplanetArchiveData(query = query).getOrNull()?.let {
                    allObservations.addAll(it.map { o -> scopeObs(o) })
                    _logs.value = _logs.value + "Exoplanet Archive: ${it.size} systems"
                }
            }
            com.synthesis.data.repository.dispatchInvestigationSimbad(query,
                onPrimaryTapUnavailable = {
                    _logs.value = _logs.value + "CDS SIMBAD primary TAP not verified; trying official mirrors and scoped resolver"
                },
                primaryTapOnline = onlineSources.any { it.id == "simbad" },
            ) { target ->
                repository.archiveSimbadInvestigation(investigationId, target)
            }?.onFailure {
                _logs.value = _logs.value + (it.message ?: "CDS SIMBAD: coverage unavailable")
            }?.getOrNull()?.let { result ->
                if (result.simbadNamedPositionOnly) {
                    _logs.value = _logs.value + (result.providerNote ?: "Sesame named position only; TAP not verified")
                } else {
                    allObservations.addAll(result.analysisRows.map { o -> scopeObs(o) })
                    _logs.value = _logs.value + "CDS SIMBAD TAP: ${result.archive.rows} archived objects for this name query; " +
                        "${result.reusedPages} resumed pages; ${result.providerNote ?: "provider scope unknown"}; " +
                        (if (result.analysisDeferred) "full archive exceeds legacy analysis window, not analyzed" else
                            "${result.analysisRows.size} included in analysis")
                }
                refreshCatalogArchives()
            }
            if (onlineSources.any { it.id == "vizier" }) {
                repository.fetchVizieRData(query = query).getOrNull()?.let {
                    allObservations.addAll(it.map { o -> scopeObs(o) })
                    _logs.value = _logs.value + "CDS VizieR TICv8.2: ${it.size} stars"
                }
            }
            if (onlineSources.any { it.id == "mast_exo" }) {
                repository.fetchMastTceData(query).getOrNull()?.let {
                    allObservations.addAll(it.map { o -> scopeObs(o) })
                    _logs.value = _logs.value + "STScI MAST Exo: ${it.size} TCEs"
                }
            }
            _progress.value = 0.18f

            // 3. NOAA SWPC Space Weather & JPL CAD
            if (onlineSources.any { it.id == "noaa_swpc" }) {
                _logs.value = _logs.value + "Fetching NOAA SWPC live Kp, solar wind & GOES X-ray..."
                repository.fetchNoaaSwpcSpaceWeather().getOrNull()?.let {
                    allObservations.addAll(it.map { o -> scopeObs(o) })
                    _logs.value = _logs.value + "NOAA SWPC: ${it.size} live measurements"
                }
            }
            if (onlineSources.any { it.id == "jpl_cad" }) {
                repository.fetchJplCloseApproaches().getOrNull()?.let {
                    allObservations.addAll(it.map { o -> scopeObs(o) })
                    _logs.value = _logs.value + "JPL SBDB CAD: ${it.size} close approaches"
                }
            }
            _progress.value = 0.24f

            // 4. NASA EONET & USGS
            if (onlineSources.any { it.id == "nasa_eonet" }) {
                _logs.value = _logs.value + "Fetching NASA EONET live Earth natural events..."
                repository.fetchNasaEonetEvents().onFailure {
                    _logs.value = _logs.value + "NASA EONET: coverage unavailable (${it.javaClass.simpleName})"
                }.getOrNull()?.let {
                    allObservations.addAll(it.map { o -> scopeObs(o) })
                    _logs.value = _logs.value + "NASA EONET: ${it.size} open events in the requested 30 UTC dates"
                }
            }
            if (onlineSources.any { it.id == "usgs" }) {
                _logs.value = _logs.value + "Fetching USGS earthquakes..."
                repository.fetchUsgsData(minMagnitude = 4.0).onFailure {
                    _logs.value = _logs.value + "USGS: coverage unavailable (${it.javaClass.simpleName})"
                }.getOrNull()?.let {
                    allObservations.addAll(it.map { o -> scopeObs(o) })
                    _logs.value = _logs.value + "USGS: ${it.size} earthquakes in the latest 30 days (M ≥ 4.0)"
                }
            }
            _progress.value = 0.30f

            // 5. Open-Meteo Atmosphere & Marine (strictly terrestrial geographic coordinates, never celestial RA/Dec)
            val terrestrialLoc = allObservations.firstOrNull {
                it.location != null && it.observationType != ObservationType.ASTRONOMICAL
            }?.location
            if (onlineSources.any { it.id == "open_meteo" }) {
                if (terrestrialLoc != null) {
                    _logs.value = _logs.value + "Fetching Open-Meteo weather..."
                    repository.fetchOpenMeteoData(latitude = terrestrialLoc.latitude, longitude = terrestrialLoc.longitude).getOrNull()?.let {
                        allObservations.addAll(it.map { o -> scopeObs(o) })
                        _logs.value = _logs.value + "Open-Meteo: ${it.size} records"
                    }
                } else {
                    _logs.value = _logs.value + "Open-Meteo omis: nu există coordonate geografice terestre reale (nu se substituie coordonate celeste sau implicite)."
                }
            }
            if (onlineSources.any { it.id == "open_meteo_marine" }) {
                if (terrestrialLoc != null) {
                    repository.fetchOpenMeteoMarineData(latitude = terrestrialLoc.latitude, longitude = terrestrialLoc.longitude).getOrNull()?.let {
                        allObservations.addAll(it.map { o -> scopeObs(o) })
                        _logs.value = _logs.value + "Open-Meteo Marine: ${it.size} ocean records"
                    }
                }
            }
            _progress.value = 0.36f

            // 6. NASA POWER (strictly terrestrial geographic coordinates)
            if (onlineSources.any { it.id == "nasa_power" }) {
                if (terrestrialLoc != null) {
                    _logs.value = _logs.value + "Fetching NASA POWER climate..."
                    repository.fetchNasaPowerData(latitude = terrestrialLoc.latitude, longitude = terrestrialLoc.longitude).getOrNull()?.let {
                        allObservations.addAll(it.map { o -> scopeObs(o) })
                        _logs.value = _logs.value + "NASA POWER: ${it.size} climate records"
                    }
                } else {
                    _logs.value = _logs.value + "NASA POWER omis: nu există coordonate geografice terestre reale (fără fallback 0,0)."
                }
            }
            _progress.value = 0.42f

            // 7. Literature: PubMed, arXiv, CrossRef, OpenAlex
            if (onlineSources.any { it.id == "pubmed" }) {
                _logs.value = _logs.value + "Fetching PubMed papers..."
                repository.fetchPubMedPapers(query = query).getOrNull()?.let {
                    allObservations.addAll(it.map { o -> scopeObs(o) })
                    _logs.value = _logs.value + "PubMed: ${it.size} papers"
                }
            }
            if (onlineSources.any { it.id == "arxiv" }) {
                _logs.value = _logs.value + "Fetching arXiv papers..."
                repository.fetchArxivPapers(query = query).getOrNull()?.let {
                    allObservations.addAll(it.map { o -> scopeObs(o) })
                    _logs.value = _logs.value + "arXiv: ${it.size} papers"
                }
            }
            if (onlineSources.any { it.id == "crossref" }) {
                repository.fetchCrossRefWorks(query = query).getOrNull()?.let {
                    allObservations.addAll(it.map { o -> scopeObs(o) })
                    _logs.value = _logs.value + "CrossRef DOI: ${it.size} works"
                }
            }
            if (onlineSources.any { it.id == "openalex" }) {
                repository.fetchOpenAlexWorks(query = query).getOrNull()?.let {
                    allObservations.addAll(it.map { o -> scopeObs(o) })
                    _logs.value = _logs.value + "OpenAlex: ${it.size} works"
                }
            }
            _progress.value = 0.54f

            // 8. ESA Gaia DR3 (strictly celestial ICRS RA/Dec coordinates, never Earth Lat/Lon)
            if (onlineSources.any { it.id == "gaia" || it.id == "gaia_dr4" }) {
                val celestialLoc = allObservations.firstOrNull {
                    it.location?.coordinateFrame == "ICRS" && it.observationType == ObservationType.ASTRONOMICAL
                }?.location
                if (celestialLoc != null) {
                    val useDr4 = onlineSources.any { it.id == "gaia_dr4" }
                    _logs.value = _logs.value + if (useDr4) "Fetching ESA Gaia DR4..." else "Fetching ESA Gaia DR3..."
                    repository.archiveGaiaInvestigation(investigationId, celestialLoc.latitude,
                        celestialLoc.longitude, useDr4).onFailure {
                        _logs.value = _logs.value + "ESA Gaia: coverage unavailable (${it.javaClass.simpleName})"
                    }.getOrNull()?.let { result ->
                        allObservations.addAll(result.analysisRows.map { scopeObs(it) })
                        _logs.value = _logs.value + "ESA Gaia: ${result.archive.rows} archived in the requested 0.25° ICRS cone; " +
                            (if (result.analysisDeferred) "all archived; scope too large for legacy analysis, not analyzed" else
                                "${result.analysisRows.size} included in analysis") +
                            "; ${result.coverage.finiteMeasurements} finite G magnitudes, ${result.coverage.verifiedEventTimes} verified event times; " +
                            "${result.reusedPages} resumed Gaia pages"
                        refreshCatalogArchives()
                    }
                } else {
                    _logs.value = _logs.value + "ESA Gaia omis: lipsesc coordonate celeste ICRS (nu se folosesc coordonate terestre)."
                }
            }
            _progress.value = 0.60f

            // 9. CERN
            if (onlineSources.any { it.id == "cern" }) {
                _logs.value = _logs.value + "Fetching CERN Open Data..."
                repository.fetchCernData(query = query).getOrNull()?.let {
                    allObservations.addAll(it.map { o -> scopeObs(o) })
                    _logs.value = _logs.value + "CERN: ${it.size} records"
                }
            }
            _progress.value = 0.66f

            // 10. Copernicus & Sentinel Hub (strictly terrestrial geographic coordinates)
            if (onlineSources.any { it.id == "copernicus" }) {
                if (terrestrialLoc != null) {
                    _logs.value = _logs.value + "Fetching Copernicus satellite data..."
                    repository.fetchCopernicusData(latitude = terrestrialLoc.latitude, longitude = terrestrialLoc.longitude).getOrNull()?.let {
                        allObservations.addAll(it.map { o -> scopeObs(o) })
                        _logs.value = _logs.value + "Copernicus: ${it.size} products"
                    }
                } else {
                    _logs.value = _logs.value + "Copernicus omis: nu există coordonate geografice terestre reale (fără fallback 0,0)."
                }
            }
            if (onlineSources.any { it.id == "sentinel" }) {
                if (terrestrialLoc != null) {
                    _logs.value = _logs.value + "Fetching Sentinel Hub imagery..."
                    repository.fetchSentinelData(latitude = terrestrialLoc.latitude, longitude = terrestrialLoc.longitude).onFailure {
                        _logs.value = _logs.value + "Sentinel-2: coverage unavailable (${it.javaClass.simpleName})"
                    }.getOrNull()?.let {
                        allObservations.addAll(it.map { o -> scopeObs(o) })
                        _logs.value = _logs.value + "Sentinel-2: ${it.size} products intersecting the requested point, latest 7 days"
                    }
                } else {
                    _logs.value = _logs.value + "Sentinel Hub omis: nu există coordonate geografice terestre reale (fără fallback 0,0)."
                }
            }
            _progress.value = 0.74f

            // 11. GBIF, NCBI Virus, World Bank, JPL Horizons
            if (onlineSources.any { it.id == "gbif" }) {
                _logs.value = _logs.value + "Fetching GBIF biodiversity..."
                repository.fetchGbifData(query = query).getOrNull()?.let {
                    allObservations.addAll(it.map { o -> scopeObs(o) })
                    _logs.value = _logs.value + "GBIF: ${it.size} occurrences"
                }
            }
            if (onlineSources.any { it.id == "ncbi_virus" }) {
                _logs.value = _logs.value + "Fetching NCBI Virus genomes..."
                repository.fetchNcbiVirusData(query = query).getOrNull()?.let {
                    allObservations.addAll(it.map { o -> scopeObs(o) })
                    _logs.value = _logs.value + "NCBI Virus: ${it.size} genomes"
                }
            }
            if (onlineSources.any { it.id == "worldbank" }) {
                _logs.value = _logs.value + "Fetching World Bank indicators..."
                repository.fetchWorldBankData(country = "RO", indicator = "SP.POP.TOTL").getOrNull()?.let {
                    allObservations.addAll(it.map { o -> scopeObs(o) })
                    _logs.value = _logs.value + "World Bank: ${it.size} indicators"
                }
            }
            if (onlineSources.any { it.id == "jpl" }) {
                _logs.value = _logs.value + "Fetching JPL Horizons ephemeris..."
                val today = java.time.LocalDate.now(java.time.ZoneOffset.UTC)
                repository.archiveHorizonsInvestigation(investigationId, "499", today.toString(),
                    today.plusDays(14).toString(), "1d").onFailure {
                    _logs.value = _logs.value + "JPL Horizons: ephemeris unavailable (${it.javaClass.simpleName})"
                }.getOrNull()?.let { result ->
                    allObservations.addAll(result.analysisRows.map { scopeObs(it) })
                    _logs.value = _logs.value + "JPL Horizons: ${result.archive.rows} archived ephemeris rows; " +
                        (if (result.analysisDeferred) "all archived; scope too large for legacy analysis, not analyzed" else
                                "${result.analysisRows.size} included in analysis") +
                        "; ${result.coverage.finiteMeasurements} calibrated scalar observations and " +
                        "${result.coverage.verifiedEventTimes} verified observation event times from these raw ephemeris rows; " +
                        "${result.reusedPages} resumed Horizons date windows"
                    refreshCatalogArchives()
                }
            }
            _progress.value = 0.86f

            // Keep source records in storage, but do not count identical DOI works twice in analysis.
            // Crossref and OpenAlex citation counts are not independent measurements.
            val seenDoi = mutableSetOf<String>()
            val uniqueAnalysis = allObservations.filter { observation ->
                val doi = if (observation.sourceId in setOf("crossref", "openalex"))
                    ScholarlyIdentity.doi(observation.rawData) else null
                doi == null || seenDoi.add(doi)
            }.distinctBy { it.id }
            // Save observations in batch
            repository.saveObservations(allObservations.map { it.toEntity() })
            _logs.value = _logs.value + "Source records: ${allObservations.size}; analysis records: ${uniqueAnalysis.size}"

            // Anomaly Detection (real Z-score / distribution-based detector)
            _analysisState.value = AnalysisState.ANALYZING
            _progress.value = 0.89f
            val detectedAnomalies = anomalyDetector.detectAnomalies(uniqueAnalysis)
            detectedAnomalies.forEach { repository.saveAnomaly(it.toEntity()) }
            _logs.value = _logs.value + "Anomalies (≥2.0σ): ${detectedAnomalies.size}"

            // Correlation
            _analysisState.value = AnalysisState.CORRELATING
            _progress.value = 0.92f
            val detectedCorrelations = correlationEngine.findCorrelations(uniqueAnalysis)
            _correlations.value = detectedCorrelations
            _logs.value = _logs.value + "Correlations: ${detectedCorrelations.size}"

            // Hypotheses
            _progress.value = 0.95f
            _logs.value = _logs.value + "Synthesizing scientific hypotheses..."
            val aiHypotheses = aiService.generateScientificHypotheses(query, uniqueAnalysis, detectedAnomalies)
            val generatedHypotheses = if (aiHypotheses.isNotEmpty()) {
                _logs.value = _logs.value + "External AI generated ${aiHypotheses.size} physical hypotheses!"
                aiHypotheses
            } else {
                hypothesisEngine.generateHypotheses(uniqueAnalysis, detectedAnomalies, detectedCorrelations)
            }
            generatedHypotheses.forEach { repository.saveHypothesis(it.toEntity()) }
            _logs.value = _logs.value + "Hypotheses: ${generatedHypotheses.size}"

            // Impact IP Assessment
            _progress.value = 0.97f
            _logs.value = _logs.value + "Running Impact IP assessment..."
            val impact = impactIpEngine.assessDiscovery(
                investigationId = investigationId,
                observations = uniqueAnalysis,
                anomalies = detectedAnomalies,
                correlations = detectedCorrelations,
                hypotheses = generatedHypotheses
            )
            _impactAssessment.value = impact
            _logs.value = _logs.value + "Impact Score: ${(impact.overallScore * 100).toInt()}%"

            // Discovery Engine (real evidence-driven discovery candidates, zero fabricated USD values)
            _logs.value = _logs.value + "Scanning for statistically significant cross-domain patterns..."
            val generatedDiscoveries = discoveryEngine.generateDiscoveries(
                investigationId = investigationId,
                observations = uniqueAnalysis
            )
            if (generatedDiscoveries.isNotEmpty()) {
                repository.saveDiscoveries(generatedDiscoveries.map { it.toEntity() })
            }
            _logs.value = _logs.value + "Discoveries: ${generatedDiscoveries.size}"

            // Evidence Graph
            generateEvidenceNodes(uniqueAnalysis, detectedCorrelations, generatedHypotheses)

            // SYN-245: Aggregate confidence across all hypotheses rather than copying only firstOrNull()
            // Exploratory hypothesis scores are not calibrated investigation confidence.
            val aggregatedConfidence = 0f

            // Update stats
            repository.updateInvestigationStats(
                id = investigationId,
                sourcesCount = onlineSources.size,
                anomaliesCount = detectedAnomalies.size,
                confidence = aggregatedConfidence
            )

            _progress.value = 1.0f
            _analysisState.value = AnalysisState.COMPLETED
            repository.updateInvestigationStatus(investigationId, InvestigationStatus.COMPLETED.name)
            _logs.value = _logs.value + "Analysis completed."
        }
    }

    private suspend fun generateEvidenceNodes(observations: List<Observation>, correlations: List<Correlation>, hypotheses: List<Hypothesis>) {
        val nodes = mutableListOf<EvidenceNode>()
        // SYN-246: Prefix all evidence node IDs with investigationId so Room REPLACE never overwrites other investigations
        observations.forEachIndexed { index, obs ->
            nodes.add(
                EvidenceNode(
                    id = "${investigationId}_node_obs_$index",
                    investigationId = investigationId,
                    label = obs.entity.take(20),
                    type = when (obs.observationType) {
                        ObservationType.ASTRONOMICAL -> NodeType.OBSERVATION
                        ObservationType.SATELLITE -> NodeType.SATELLITE
                        ObservationType.ATMOSPHERIC -> NodeType.DATABASE
                        ObservationType.GEOLOGICAL -> NodeType.OBSERVATION
                        ObservationType.BIOLOGICAL -> NodeType.OBSERVATION
                        ObservationType.HISTORICAL -> NodeType.PAPER
                    },
                    source = obs.sourceName,
                    // SYN-247: Do not auto-mark ingested records as CONFIRMED without independent verification
                    relationship = RelationshipType.UNVERIFIED,
                    description = obs.normalizedData,
                    timestamp = obs.timestamp,
                    x = (100 + index * 80).toFloat(),
                    y = (200 + (index % 3) * 120).toFloat()
                )
            )
        }
        correlations.forEachIndexed { index, corr ->
            nodes.add(
                EvidenceNode(
                    id = "${investigationId}_node_corr_$index",
                    investigationId = investigationId,
                    label = "CORR ${(corr.strength * 100).toInt()}%",
                    type = NodeType.DATABASE,
                    source = "${corr.sourceA} ↔ ${corr.sourceB}",
                    // SYN-248: Correlation strength is not independent confirmation
                    relationship = if (corr.strength > 0.5f) RelationshipType.CORRELATED_WITH else RelationshipType.WEAK,
                    description = corr.description,
                    timestamp = System.currentTimeMillis(),
                    x = (300 + index * 100).toFloat(),
                    y = (400 + (index % 2) * 100).toFloat()
                )
            )
        }
        hypotheses.forEachIndexed { index, hyp ->
            nodes.add(
                EvidenceNode(
                    id = "${investigationId}_node_hyp_$index",
                    investigationId = investigationId,
                    label = hyp.title.take(15),
                    type = NodeType.HYPOTHESIS,
                    source = "HYPOTHESIS ENGINE",
                    // SYN-249: Heuristic/AI hypothesis scores are never CONFIRMED without empirical proof
                    relationship = when {
                        hyp.confidence > 40f -> RelationshipType.DERIVED_FROM
                        else -> RelationshipType.UNVERIFIED
                    },
                    description = hyp.description,
                    timestamp = System.currentTimeMillis(),
                    x = (500 + index * 90).toFloat(),
                    y = (150 + (index % 3) * 130).toFloat()
                )
            )
        }
        nodes.forEach { repository.saveEvidenceNode(it.toEntity()) }
    }

    enum class AnalysisState { IDLE, HEALTH_CHECK, FETCHING, ANALYZING, CORRELATING, COMPLETED, FAILED }
}
