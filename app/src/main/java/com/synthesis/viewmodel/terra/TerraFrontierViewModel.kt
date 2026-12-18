package com.synthesis.viewmodel.terra

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.synthesis.data.repository.terra.TerraTelemetryRepository
import com.synthesis.domain.model.terra.*
import com.synthesis.engine.terra.TerraFrontierEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

data class TerraPipelineStage(
    val stageName: String = "",
    val status: String = "ACTIVE",
    val subtitle: String = "",
    val primaryMetric: String = ""
)

data class TerraTelemetryFeed(
    val feedName: String = "",
    val isConnected: Boolean = false,
    val isLiveApi: Boolean = true,
    val sourceUrl: String = "",
    val summary: String = "",
    val origin: TerraFeedOrigin = if (isLiveApi) TerraFeedOrigin.UNAVAILABLE else TerraFeedOrigin.LITERATURE
)

data class TerraLiveSpaceWeather(
    val kpIndex: Double? = null,
    val solarWindKms: Double? = null,
    val alertsCount: Int? = null,
    val kpTimestampUtc: String? = null,
    val plasmaTimestampUtc: String? = null,
    val alertsStatusNote: String? = null,
    val statusLabel: String = "Neinterogat (NOAA SWPC)",
    val solarWindSource: String? = null,
    val kpOrigin: TerraFeedOrigin = TerraFeedOrigin.UNAVAILABLE,
    val plasmaOrigin: TerraFeedOrigin = TerraFeedOrigin.UNAVAILABLE,
    val alertsOrigin: TerraFeedOrigin = TerraFeedOrigin.UNAVAILABLE,
    val alertsLatestIssueUtc: String? = null
)

typealias EonetLiveEvent = EonetEvent

data class TrenchMarineTelemetry(
    val trenchName: String = "",
    val waveHeightM: Double? = null,
    val wavePeriodS: Double? = null,
    val sstCelsius: Double? = null,
    val currentVelocityMs: Double? = null,
    val status: String = "Neinterogat (Open-Meteo Marine)",
    val modelTimestampUtc: String? = null,
    val modelLatitude: Double? = null,
    val modelLongitude: Double? = null,
    val origin: TerraFeedOrigin = TerraFeedOrigin.UNAVAILABLE
)

@HiltViewModel
class TerraFrontierViewModel @Inject constructor(
    private val engine: TerraFrontierEngine,
    private val telemetry: TerraTelemetryRepository
) : ViewModel() {

    private val _selectedDomain = MutableStateFlow(TerraDomain.HADAL_OCEANS)
    val selectedDomain: StateFlow<TerraDomain> = _selectedDomain.asStateFlow()

    private val _allMysteries = MutableStateFlow<List<TerraFrontierMystery>>(emptyList())
    val allMysteries: StateFlow<List<TerraFrontierMystery>> = _allMysteries.asStateFlow()

    private val _filteredMysteries = MutableStateFlow<List<TerraFrontierMystery>>(emptyList())
    val filteredMysteries: StateFlow<List<TerraFrontierMystery>> = _filteredMysteries.asStateFlow()

    private val _hadalTrenches = MutableStateFlow<List<HadalTrenchProfile>>(emptyList())
    val hadalTrenches: StateFlow<List<HadalTrenchProfile>> = _hadalTrenches.asStateFlow()

    private val _selectedTrench = MutableStateFlow<HadalTrenchProfile?>(null)
    val selectedTrench: StateFlow<HadalTrenchProfile?> = _selectedTrench.asStateFlow()

    private val _mantleWaterWtPercent = MutableStateFlow(1.5)
    val mantleWaterWtPercent: StateFlow<Double> = _mantleWaterWtPercent.asStateFlow()

    private val _mantleHydrationState = MutableStateFlow<MantleWaterHydrationState?>(null)
    val mantleHydrationState: StateFlow<MantleWaterHydrationState?> = _mantleHydrationState.asStateFlow()

    private val _simulationYear = MutableStateFlow(2026)
    val simulationYear: StateFlow<Int> = _simulationYear.asStateFlow()

    private val _geomagneticState = MutableStateFlow<GeomagneticAnomalousState?>(null)
    val geomagneticState: StateFlow<GeomagneticAnomalousState?> = _geomagneticState.asStateFlow()

    private val _deepSubductionEventsCount = MutableStateFlow<Int?>(null)
    val deepSubductionEventsCount: StateFlow<Int?> = _deepSubductionEventsCount.asStateFlow()

    private val _missingDepthEarthquakesCount = MutableStateFlow<Int?>(null)
    val missingDepthEarthquakesCount: StateFlow<Int?> = _missingDepthEarthquakesCount.asStateFlow()

    private val _usgsLastUpdatedUtc = MutableStateFlow<String?>(null)
    val usgsLastUpdatedUtc: StateFlow<String?> = _usgsLastUpdatedUtc.asStateFlow()

    private val _usgsIsStale = MutableStateFlow(false)
    val usgsIsStale: StateFlow<Boolean> = _usgsIsStale.asStateFlow()

    private var marineJob: kotlinx.coroutines.Job? = null
    private val marineRequestGeneration = java.util.concurrent.atomic.AtomicLong(0L)

    private val _pipelineStages = MutableStateFlow<List<TerraPipelineStage>>(emptyList())
    val pipelineStages: StateFlow<List<TerraPipelineStage>> = _pipelineStages.asStateFlow()

    private val _telemetryFeeds = MutableStateFlow<List<TerraTelemetryFeed>>(emptyList())
    val telemetryFeeds: StateFlow<List<TerraTelemetryFeed>> = _telemetryFeeds.asStateFlow()

    private val _frontierMetrics = MutableStateFlow("")
    val frontierMetrics: StateFlow<String> = _frontierMetrics.asStateFlow()

    private val _frontierProgressList = MutableStateFlow<List<FrontierProgressMetric>>(emptyList())
    val frontierProgressList: StateFlow<List<FrontierProgressMetric>> = _frontierProgressList.asStateFlow()

    private val _pipelineOverview = MutableStateFlow("Modele geofizice deterministe active")
    val pipelineOverview: StateFlow<String> = _pipelineOverview.asStateFlow()

    private val _isSynthesizing = MutableStateFlow(false)
    val isSynthesizing: StateFlow<Boolean> = _isSynthesizing.asStateFlow()

    private val _liveSwpcSummary = MutableStateFlow(TerraLiveSpaceWeather())
    val liveSwpcSummary: StateFlow<TerraLiveSpaceWeather> = _liveSwpcSummary.asStateFlow()

    private val _usgsFeedCoverage=MutableStateFlow(TerraFeedCoverage())
    val usgsFeedCoverage=_usgsFeedCoverage.asStateFlow()
    private val _eonetFeedCoverage=MutableStateFlow(TerraFeedCoverage())
    val eonetFeedCoverage=_eonetFeedCoverage.asStateFlow()
    private val _usgsRecentEvents=MutableStateFlow<List<TerraEarthquake>>(emptyList())
    val usgsRecentEvents=_usgsRecentEvents.asStateFlow()

    private val _liveEonetEvents = MutableStateFlow<List<EonetLiveEvent>>(emptyList())
    val liveEonetEvents: StateFlow<List<EonetLiveEvent>> = _liveEonetEvents.asStateFlow()

    private val _liveTrenchMarine = MutableStateFlow(TrenchMarineTelemetry())
    val liveTrenchMarine: StateFlow<TrenchMarineTelemetry> = _liveTrenchMarine.asStateFlow()

    private val _subglacialLakes = MutableStateFlow<List<AntarcticSubglacialLake>>(emptyList())
    val subglacialLakes: StateFlow<List<AntarcticSubglacialLake>> = _subglacialLakes.asStateFlow()

    private val _selectedSubglacialLake = MutableStateFlow<AntarcticSubglacialLake?>(null)
    val selectedSubglacialLake: StateFlow<AntarcticSubglacialLake?> = _selectedSubglacialLake.asStateFlow()

    private val _bedrockFeatures = MutableStateFlow<List<AntarcticBedrockFeature>>(emptyList())
    val bedrockFeatures: StateFlow<List<AntarcticBedrockFeature>> = _bedrockFeatures.asStateFlow()

    private val _selectedBedrockFeature = MutableStateFlow<AntarcticBedrockFeature?>(null)
    val selectedBedrockFeature: StateFlow<AntarcticBedrockFeature?> = _selectedBedrockFeature.asStateFlow()

    private val _polarAltimetry = MutableStateFlow("")
    val polarAltimetry: StateFlow<String> = _polarAltimetry.asStateFlow()

    private val _polarAltimetryState = MutableStateFlow<PolarAltimetryState?>(null)
    val polarAltimetryState: StateFlow<PolarAltimetryState?> = _polarAltimetryState.asStateFlow()

    private val _iceMeltFraction = MutableStateFlow(0.0)
    val iceMeltFraction: StateFlow<Double> = _iceMeltFraction.asStateFlow()

    private val _isostaticRebound = MutableStateFlow(0.0)
    val isostaticRebound: StateFlow<Double> = _isostaticRebound.asStateFlow()

    private val _isostaticReboundSimulation = MutableStateFlow<IsostaticReboundSimulation?>(null)
    val isostaticReboundSimulation: StateFlow<IsostaticReboundSimulation?> = _isostaticReboundSimulation.asStateFlow()

    init {
        loadGeophysicalModels()
        fetchLivePlanetaryFeeds()
    }

    private fun loadGeophysicalModels() {
        val mysteries = engine.getFrontierMysteries()
        _allMysteries.value = mysteries
        _filteredMysteries.value = mysteries.filter { it.domain == _selectedDomain.value }

        val trenches = engine.getHadalTrenchCatalog()
        _hadalTrenches.value = trenches
        if (_selectedTrench.value == null) {
            _selectedTrench.value = trenches.firstOrNull()
        }

        _mantleHydrationState.value = engine.computeMantleHydrationBudget(_mantleWaterWtPercent.value)
        _geomagneticState.value = engine.simulateGeomagneticDecayAndDrift(_simulationYear.value)

        val stages = engine.getInitialPipelineStages()
        _pipelineStages.value = stages.map {
            TerraPipelineStage(
                stageName = it.title,
                status = it.status.name,
                subtitle = it.subtitle,
                primaryMetric = it.primaryMetric
            )
        }

        val feeds = engine.getRealtimeTelemetryFeeds()
        _telemetryFeeds.value = feeds.map {
            val url = when {
                it.sourceName.contains("GEBCO", ignoreCase = true) -> "https://www.gebco.net/"
                it.sourceName.contains("Swarm", ignoreCase = true) -> "https://www.esa.int/Applications/Observing_the_Earth/FutureEO/Swarm"
                it.sourceName.contains("Pearson", ignoreCase = true) -> "https://www.nature.com/articles/nature13080"
                it.sourceName.contains("Yuan", ignoreCase = true) -> "https://www.nature.com/articles/s41586-023-06589-1"
                else -> "https://earthquake.usgs.gov/earthquakes/map/"
            }
            TerraTelemetryFeed(
                feedName = "${it.sourceName}: ${it.formulaBadge}",
                isConnected = false,
                isLiveApi = false,
                sourceUrl = url,
                summary = it.eventMessage
            )
        }

        val metrics = engine.getFrontierProgressMetrics()
        _frontierProgressList.value = metrics
        _frontierMetrics.value = metrics.joinToString(" • ") { "${it.title}: ${it.targetLabel}" }

        val lakes = engine.getAntarcticSubglacialLakes()
        _subglacialLakes.value = lakes
        if (_selectedSubglacialLake.value == null) {
            _selectedSubglacialLake.value = lakes.firstOrNull()
        }

        val features = engine.getAntarcticBedrockFeatures()
        _bedrockFeatures.value = features
        if (_selectedBedrockFeature.value == null) {
            _selectedBedrockFeature.value = features.firstOrNull()
        }

        val polar = engine.getPolarAltimetryState()
        _polarAltimetryState.value = polar
        _polarAltimetry.value = "SLE ${polar.seaLevelEquivalentTotalMeters} m • referință istorică"

        val rebound = engine.computeIsostaticRebound(_iceMeltFraction.value.toFloat())
        _isostaticReboundSimulation.value = rebound
        _isostaticRebound.value = rebound.crustalReboundMaxMeters
    }

    private var feedJob: kotlinx.coroutines.Job? = null
    private var restoredFeedCache=false

    private fun fetchLivePlanetaryFeeds() {
        if (feedJob?.isActive==true) return
        _isSynthesizing.value=true
        feedJob=viewModelScope.launch {
            try {
                if(!restoredFeedCache) {
                    applyFeedBatch(telemetry.readCached())
                    restoredFeedCache=true
                }
                applyFeedBatch(telemetry.refresh())
            } finally {
                _isSynthesizing.value=false
            }
            _selectedTrench.value?.let(::fetchMarineForTrench)
        }
    }

    private fun applyFeedBatch(feeds: TerraFeedBatch) {
        val usgs=feeds.usgs.value
        val eonet=feeds.eonet.value
        val kp=feeds.kp.value
        val plasma=feeds.plasma.value
        val alerts=feeds.alerts.value
        val shownUsgs=usgs?.events.orEmpty().take(5)
        val shownEonet=eonet?.events.orEmpty().take(8)
        _usgsRecentEvents.value=shownUsgs
        _usgsFeedCoverage.value=TerraFeedCoverage(
            total=usgs?.events?.size,shown=shownUsgs.size,origin=feeds.usgs.origin,acquiredAtUtc=feeds.usgs.acquiredAtUtc,
            scopeStartUtc=usgs?.fromUtc,scopeEndUtc=usgs?.toUtc
        )
        _eonetFeedCoverage.value=TerraFeedCoverage(
            total=eonet?.events?.size,shown=shownEonet.size,origin=feeds.eonet.origin,acquiredAtUtc=feeds.eonet.acquiredAtUtc,
            scopeStartUtc=eonet?.fromUtcDay,scopeEndUtc=eonet?.toUtcDay,
            invalidGeometryCount=eonet?.events?.sumOf { it.invalidGeometryCount } ?: 0
        )
        _deepSubductionEventsCount.value=usgs?.deepCount
        _missingDepthEarthquakesCount.value=usgs?.missingDepth
        _usgsLastUpdatedUtc.value=feeds.usgs.acquiredAtUtc
        _usgsIsStale.value=feeds.usgs.origin==TerraFeedOrigin.CACHE
        val swpcOrigins=listOf(feeds.kp.origin,feeds.plasma.origin,feeds.alerts.origin)
        val swpcOrigin=when {
            TerraFeedOrigin.LIVE in swpcOrigins -> TerraFeedOrigin.LIVE
            TerraFeedOrigin.CACHE in swpcOrigins -> TerraFeedOrigin.CACHE
            else -> TerraFeedOrigin.UNAVAILABLE
        }
        _liveSwpcSummary.value=TerraLiveSpaceWeather(
            kpIndex=kp?.value,solarWindKms=plasma?.value,alertsCount=alerts?.bulletinCount,
            kpTimestampUtc=kp?.observedAtUtc,plasmaTimestampUtc=plasma?.observedAtUtc,
            alertsStatusNote=if(alerts==null) "Buletine NOAA: N/A" else "Buletine din flux, nu alerte active",
            statusLabel=if(swpcOrigin==TerraFeedOrigin.UNAVAILABLE) "NOAA SWPC: N/A" else "NOAA SWPC: verifică proveniența fiecărui indicator",
            solarWindSource=plasma?.platform,kpOrigin=feeds.kp.origin,plasmaOrigin=feeds.plasma.origin,
            alertsOrigin=feeds.alerts.origin,alertsLatestIssueUtc=alerts?.latestIssuedAtUtc
        )
        _liveEonetEvents.value=shownEonet
        val newRows=listOf(
            TerraTelemetryFeed(feedName="USGS • M ≥ 4.5 / 30 zile",
                isConnected=feeds.usgs.origin==TerraFeedOrigin.LIVE,
                sourceUrl="https://earthquake.usgs.gov/fdsnws/event/1/",
                summary=usgs?.let { "${it.events.size} în fereastra interogată; ${shownUsgs.size} detaliate • ${it.deepCount} ≥300 km • ${it.missingDepth} fără adâncime" } ?: "N/A",
                origin=feeds.usgs.origin),
            TerraTelemetryFeed(feedName="NOAA SWPC",
                isConnected=swpcOrigin==TerraFeedOrigin.LIVE,
                sourceUrl="https://www.swpc.noaa.gov/",
                summary=if(swpcOrigin==TerraFeedOrigin.UNAVAILABLE) "N/A" else
                    "Kp ${kp?.value ?: "N/A"} (${feeds.kp.origin}) • ${plasma?.platform ?: "RTSW"} ${plasma?.value ?: "N/A"} km/s (${feeds.plasma.origin})",
                origin=swpcOrigin),
            TerraTelemetryFeed(feedName="NASA EONET • 30 zile UTC",
                isConnected=feeds.eonet.origin==TerraFeedOrigin.LIVE,
                sourceUrl="https://eonet.gsfc.nasa.gov/docs/v3",
                summary=eonet?.let { "${it.events.size} în răspunsul NASA (deschise și închise); ${shownEonet.size} afișate" } ?: "N/A",
                origin=feeds.eonet.origin)
        )
        _telemetryFeeds.value=newRows + _telemetryFeeds.value.filter { !it.isLiveApi }
        val live=3-listOf(feeds.usgs.origin,swpcOrigin,feeds.eonet.origin).count { it!=TerraFeedOrigin.LIVE }
        _pipelineOverview.value=if(live==0) "Nicio sursă live verificată; vezi cache-ul și modelele disponibile"
            else "$live/3 servicii cu date live verificate; vezi proveniența fiecărui indicator"
    }

    private fun resolveTrenchCoordinates(trenchName: String): Pair<Double, Double>? {
        return when {
            trenchName.contains("Marianelor", ignoreCase = true) -> 11.37 to 142.59
            trenchName.contains("Tonga", ignoreCase = true) -> -23.25 to -174.73
            trenchName.contains("Kermadec", ignoreCase = true) -> -31.50 to -177.20
            trenchName.contains("Kuril", ignoreCase = true) -> 47.50 to 154.50
            trenchName.contains("Puerto Rico", ignoreCase = true) -> 19.70 to -67.30
            trenchName.contains("Java", ignoreCase = true) -> -10.30 to 109.90
            else -> null
        }
    }

    private fun fetchMarineForTrench(trench: HadalTrenchProfile) {
        marineJob?.cancel()
        val requestGeneration = marineRequestGeneration.incrementAndGet()
        marineJob = viewModelScope.launch {
            val coords = resolveTrenchCoordinates(trench.name)
            if (coords == null) {
                if (marineRequestGeneration.get() == requestGeneration) {
                    _liveTrenchMarine.value = TrenchMarineTelemetry(
                        trenchName = trench.name,
                        status = "Coordonate geografice indisponibile pentru Open-Meteo Marine"
                    )
                }
                return@launch
            }
            val (lat, lon) = coords
            val sample=telemetry.marineAt(lat,lon)
            val result=if(sample==null) {
                TrenchMarineTelemetry(trenchName=trench.name,status="Open-Meteo Marine: N/A")
            } else TrenchMarineTelemetry(
                trenchName=trench.name,waveHeightM=sample.waveHeightM,wavePeriodS=sample.wavePeriodS,
                sstCelsius=sample.sstCelsius,currentVelocityMs=sample.currentVelocityMs,
                status="Open-Meteo Marine: model de suprafață, nu măsurătoare in situ",
                modelTimestampUtc=sample.modelTimestampUtc,modelLatitude=sample.latitude,modelLongitude=sample.longitude,
                origin=TerraFeedOrigin.MODEL
            )
            if (marineRequestGeneration.get() == requestGeneration) {
                _liveTrenchMarine.value = result
            }
        }
    }

    fun selectDomain(domain: TerraDomain) {
        _selectedDomain.value = domain
        _filteredMysteries.value = _allMysteries.value.filter { it.domain == domain }
    }

    fun selectTrench(trench: HadalTrenchProfile) {
        _selectedTrench.value = trench
        fetchMarineForTrench(trench)
    }

    fun updateMantleWaterSlider(value: Double) {
        val clamped = value.coerceIn(0.1, 3.0)
        _mantleWaterWtPercent.value = clamped
        _mantleHydrationState.value = engine.computeMantleHydrationBudget(clamped)
    }

    fun runGeomagneticSimulation(year: Int) {
        updateSimulationYear(year)
    }

    fun updateSimulationYear(year: Int) {
        val clamped = year.coerceIn(1976, 2076)
        _simulationYear.value = clamped
        _geomagneticState.value = engine.simulateGeomagneticDecayAndDrift(clamped)
    }

    fun selectSubglacialLake(lake: Any?) {
        _selectedSubglacialLake.value = lake as? AntarcticSubglacialLake
    }

    fun selectBedrockFeature(feature: Any?) {
        _selectedBedrockFeature.value = feature as? AntarcticBedrockFeature
    }

    fun updateIceMeltSlider(value: Double) {
        val clamped = value.coerceIn(0.0, 1.0)
        _iceMeltFraction.value = clamped
        val rebound = engine.computeIsostaticRebound(clamped.toFloat())
        _isostaticReboundSimulation.value = rebound
        _isostaticRebound.value = rebound.crustalReboundMaxMeters
    }

    fun refreshData() {
        loadGeophysicalModels()
        fetchLivePlanetaryFeeds()
    }

    fun triggerSynthesisScan() {
        _pipelineOverview.value = "Interogare USGS, NOAA SWPC, NASA EONET & Open-Meteo Marine..."
        refreshData()
    }
}
