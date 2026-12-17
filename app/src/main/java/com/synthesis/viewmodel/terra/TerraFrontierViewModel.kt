package com.synthesis.viewmodel.terra

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.synthesis.data.remote.api.NasaEonetApi
import com.synthesis.data.remote.api.NoaaSwpcApi
import com.synthesis.data.remote.api.OpenMeteoMarineApi
import com.synthesis.data.remote.api.UsgsApi
import com.synthesis.domain.model.terra.*
import com.synthesis.engine.terra.TerraFrontierEngine
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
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
    val summary: String = ""
)

data class TerraLiveSpaceWeather(
    val kpIndex: Double? = null,
    val solarWindKms: Double? = null,
    val alertsCount: Int? = null,
    val kpTimestampUtc: String? = null,
    val plasmaTimestampUtc: String? = null,
    val alertsStatusNote: String? = null,
    val statusLabel: String = "Neinterogat (NOAA SWPC)"
)

data class EonetLiveEvent(
    val title: String,
    val category: String,
    val date: String,
    val url: String
)

data class TrenchMarineTelemetry(
    val trenchName: String = "",
    val waveHeightM: Double? = null,
    val wavePeriodS: Double? = null,
    val sstCelsius: Double? = null,
    val currentVelocityMs: Double? = null,
    val status: String = "Neinterogat (Open-Meteo Marine)"
)

@HiltViewModel
class TerraFrontierViewModel @Inject constructor(
    private val engine: TerraFrontierEngine,
    private val usgsApi: UsgsApi,
    private val noaaSwpcApi: NoaaSwpcApi,
    private val nasaEonetApi: NasaEonetApi,
    private val openMeteoMarineApi: OpenMeteoMarineApi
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
        _polarAltimetry.value = "${polar.radarPenetrationDepthMeters}m (SLE ${polar.seaLevelEquivalentTotalMeters}m)"

        val rebound = engine.computeIsostaticRebound(_iceMeltFraction.value.toFloat())
        _isostaticReboundSimulation.value = rebound
        _isostaticRebound.value = rebound.crustalReboundMaxMeters
    }

    private fun fetchLivePlanetaryFeeds() {
        viewModelScope.launch {
            _isSynthesizing.value = true
            try {
                coroutineScope {
                    val usgsJob = async(Dispatchers.IO) {
                        runCatching {
                            val response = usgsApi.getEarthquakes(minMagnitude = 4.5, limit = 100)
                            val features = response.getAsJsonArray("features") ?: error("USGS payload missing features")
                            var deepCount = 0
                            var missingDepthCount = 0
                            for (elem in features) {
                                val coords = elem.asJsonObject
                                    .getAsJsonObject("geometry")
                                    ?.getAsJsonArray("coordinates")
                                // SYN-258: Never coerce missing/null USGS depth to 0.0 km; track missing depths explicitly
                                val depthKm = coords
                                    ?.takeIf { it.size() >= 3 }
                                    ?.get(2)
                                    ?.takeIf { !it.isJsonNull }
                                    ?.let { runCatching { it.asDouble }.getOrNull() }
                                    ?.takeIf { it.isFinite() }
                                if (depthKm == null) {
                                    missingDepthCount++
                                } else if (depthKm >= 300.0) {
                                    deepCount++
                                }
                            }
                            Pair(deepCount, missingDepthCount)
                        }.getOrNull()
                    }

                    val swpcJob = async(Dispatchers.IO) {
                        runCatching {
                            val kpArr = noaaSwpcApi.getPlanetaryKpIndex()
                            var latestKp: Double? = null
                            var latestKpTimestamp: String? = null
                            if (kpArr.size() > 1) {
                                val lastRow = kpArr.get(kpArr.size() - 1).asJsonArray
                                if (lastRow.size() >= 2) {
                                    latestKpTimestamp = lastRow.get(0)?.takeIf { !it.isJsonNull }?.asString?.trim()
                                    latestKp = lastRow.get(1)?.takeIf { !it.isJsonNull }?.asString?.toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..9.0 }
                                }
                            }
                            val plasmaArr = runCatching { noaaSwpcApi.getSolarWindPlasma() }.getOrNull()
                            var latestSpeed: Double? = null
                            var latestPlasmaTimestamp: String? = null
                            if (plasmaArr != null && plasmaArr.size() > 1) {
                                for (i in plasmaArr.size() - 1 downTo 1) {
                                    val row = plasmaArr.get(i).asJsonArray
                                    val spd = if (row.size() >= 3) row.get(2)?.takeIf { !it.isJsonNull }?.asString?.toDoubleOrNull() else null
                                    if (spd != null && spd.isFinite() && spd > 0.0) {
                                        latestSpeed = spd
                                        latestPlasmaTimestamp = row.get(0)?.takeIf { !it.isJsonNull }?.asString?.trim()
                                        break
                                    }
                                }
                            }
                            val alertsResult = runCatching { noaaSwpcApi.getSpaceWeatherAlerts() }
                            val alertsCount: Int? = alertsResult.getOrNull()?.size()
                            val alertsNote = if (alertsResult.isFailure) {
                                "Endpoint alerte NOAA indisponibil (nu 0)"
                            } else null
                            TerraLiveSpaceWeather(
                                kpIndex = latestKp,
                                solarWindKms = latestSpeed,
                                alertsCount = alertsCount,
                                kpTimestampUtc = latestKpTimestamp,
                                plasmaTimestampUtc = latestPlasmaTimestamp,
                                alertsStatusNote = alertsNote,
                                statusLabel = if (latestKp != null || latestSpeed != null || alertsCount != null) "NOAA SWPC: răspuns API (verificați epocile)" else "NOAA SWPC: fără date valide"
                            )
                        }.getOrNull()
                    }

                    val eonetJob = async(Dispatchers.IO) {
                        runCatching {
                            val res = nasaEonetApi.getOpenEvents(status = "open", limit = 8)
                            val arr = res.getAsJsonArray("events")
                                ?: throw IllegalStateException("NASA EONET payload missing 'events' array")
                            arr.mapNotNull { el ->
                                val obj = el.asJsonObject
                                val title = obj.get("title")?.takeIf { !it.isJsonNull }?.asString ?: return@mapNotNull null
                                val cat = obj.getAsJsonArray("categories")?.firstOrNull()?.asJsonObject?.get("title")?.takeIf { !it.isJsonNull }?.asString ?: "Geofizică"
                                val date = obj.getAsJsonArray("geometry")?.firstOrNull()?.asJsonObject?.get("date")?.takeIf { !it.isJsonNull }?.asString?.take(10) ?: "Dată necunoscută"
                                val link = obj.get("link")?.takeIf { !it.isJsonNull }?.asString ?: "https://eonet.gsfc.nasa.gov/"
                                EonetLiveEvent(title = title, category = cat, date = date, url = link)
                            }
                        }.getOrNull()
                    }

                    val usgsStats = usgsJob.await()
                    val deepCount = usgsStats?.first
                    val missingDepthCount = usgsStats?.second
                    val swpc = swpcJob.await()
                    val eonet = eonetJob.await()

                    if (deepCount != null) {
                        _deepSubductionEventsCount.value = deepCount
                        _missingDepthEarthquakesCount.value = missingDepthCount
                        _usgsLastUpdatedUtc.value = java.time.Instant.now().toString()
                        _usgsIsStale.value = false
                    } else if (_deepSubductionEventsCount.value != null) {
                        _usgsIsStale.value = true
                    }
                    _liveSwpcSummary.value = swpc ?: TerraLiveSpaceWeather(statusLabel = "NOAA SWPC indisponibil")
                    _liveEonetEvents.value = eonet.orEmpty()

                    val liveFeeds = buildList {
                        val missingSuffix = if ((missingDepthCount ?: 0) > 0) " ($missingDepthCount fără adâncime raportată — excluse din prag)" else ""
                        val staleSuffix = if (_usgsIsStale.value && _usgsLastUpdatedUtc.value != null) " [DATE VECHI de la ${_usgsLastUpdatedUtc.value}]" else ""
                        add(
                            TerraTelemetryFeed(
                                feedName = "USGS Seisme Adânci (subset top 100): ${deepCount ?: "Offline"}",
                                isConnected = deepCount != null,
                                isLiveApi = true,
                                sourceUrl = "https://earthquake.usgs.gov/earthquakes/map/",
                                summary = if (deepCount != null) "$deepCount cutremure de mare adâncime (≥300 km) în subsetul USGS top 100 cu M≥4.5$missingSuffix$staleSuffix" else "Serviciu USGS indisponibil$staleSuffix"
                            )
                        )
                        add(
                            TerraTelemetryFeed(
                                feedName = "NOAA SWPC Geomagnetic: Kp=${swpc?.kpIndex?.let { String.format(Locale.US, "%.1f", it) } ?: "N/A"}",
                                isConnected = swpc != null && (swpc.kpIndex != null || swpc.solarWindKms != null || swpc.alertsCount != null),
                                isLiveApi = true,
                                sourceUrl = "https://www.swpc.noaa.gov/",
                                summary = if (swpc != null) {
                                    val alertsText = swpc.alertsCount?.let { "$it alerte" } ?: "alerte indisponibile"
                                    val tsSuffix = listOfNotNull(
                                        swpc.kpTimestampUtc?.let { "Kp@$it" },
                                        swpc.plasmaTimestampUtc?.let { "DSCOVR@$it" }
                                    ).takeIf { it.isNotEmpty() }?.joinToString(" | ", prefix = " [", postfix = "]").orEmpty()
                                    "Vânt solar DSCOVR: ${swpc.solarWindKms?.toInt()?.toString() ?: "N/A"} km/s • $alertsText$tsSuffix"
                                } else {
                                    "Serviciu NOAA SWPC indisponibil"
                                }
                            )
                        )
                        add(
                            TerraTelemetryFeed(
                                feedName = "NASA EONET Evenimente: ${eonet?.size ?: "Offline"}",
                                isConnected = eonet != null,
                                isLiveApi = true,
                                sourceUrl = "https://eonet.gsfc.nasa.gov/",
                                summary = when {
                                    eonet == null -> "Flux NASA EONET indisponibil (eroare rețea sau schemă)"
                                    eonet.isEmpty() -> "Conexiune NASA EONET activă: 0 evenimente deschise raportate"
                                    else -> eonet.first().let { "${it.category}: ${it.title} (${it.date})" }
                                }
                            )
                        )
                        addAll(
                            engine.getRealtimeTelemetryFeeds().map {
                                val url = when {
                                    it.sourceName.contains("GEBCO", ignoreCase = true) -> "https://www.gebco.net/"
                                    it.sourceName.contains("Swarm", ignoreCase = true) -> "https://www.esa.int/Applications/Observing_the_Earth/FutureEO/Swarm"
                                    it.sourceName.contains("Pearson", ignoreCase = true) -> "https://www.nature.com/articles/nature13080"
                                    else -> "https://www.nature.com/articles/s41586-023-06589-1"
                                }
                                TerraTelemetryFeed(
                                    feedName = "${it.sourceName}: ${it.formulaBadge}",
                                    isConnected = false,
                                    isLiveApi = false,
                                    sourceUrl = url,
                                    summary = it.eventMessage
                                )
                            }
                        )
                    }
                    _telemetryFeeds.value = liveFeeds

                    val statusParts = buildList {
                        if (deepCount != null) add("USGS: $deepCount seisme adânci (top 100)")
                        swpc?.kpIndex?.let { add("Kp=${String.format(Locale.US, "%.1f", it)}") }
                        if (eonet != null) add("EONET: ${eonet.size} evenimente")
                    }
                    _pipelineOverview.value = if (statusParts.isNotEmpty()) {
                        "Telemetrie Live: ${statusParts.joinToString(" • ")}"
                    } else {
                        "Modele geofizice locale (API-uri offline)"
                    }
                }
            } finally {
                _isSynthesizing.value = false
            }

            _selectedTrench.value?.let { fetchMarineForTrench(it) }
        }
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
            val telemetry = withContext(Dispatchers.IO) {
                runCatching {
                    val obj = openMeteoMarineApi.getMarineConditions(latitude = lat, longitude = lon)
                    val cur = obj.get("current")?.takeIf { it.isJsonObject }?.asJsonObject
                    if (cur == null) {
                        TrenchMarineTelemetry(
                            trenchName = trench.name,
                            status = "Open-Meteo Marine: lipsă câmp 'current' în răspuns"
                        )
                    } else {
                        val waveH = cur.get("wave_height")?.takeIf { !it.isJsonNull }?.let { runCatching { it.asDouble }.getOrNull() }?.takeIf { it.isFinite() }
                        val waveP = cur.get("wave_period")?.takeIf { !it.isJsonNull }?.let { runCatching { it.asDouble }.getOrNull() }?.takeIf { it.isFinite() }
                        val sst = cur.get("sea_surface_temperature")?.takeIf { !it.isJsonNull }?.let { runCatching { it.asDouble }.getOrNull() }?.takeIf { it.isFinite() }
                        val vel = cur.get("ocean_current_velocity")?.takeIf { !it.isJsonNull }?.let { runCatching { it.asDouble }.getOrNull() }?.takeIf { it.isFinite() }
                        val hasAnyValidMetric = listOf(waveH?.takeIf { it >= 0 }, waveP?.takeIf { it > 0 }, sst, vel?.takeIf { it >= 0 }).any { it != null }
                        TrenchMarineTelemetry(
                            trenchName = trench.name,
                            waveHeightM = waveH?.takeIf { it >= 0 },
                            wavePeriodS = waveP?.takeIf { it > 0 },
                            sstCelsius = sst,
                            currentVelocityMs = vel?.takeIf { it >= 0 },
                            status = if (hasAnyValidMetric) {
                                "Open-Meteo Marine: model de suprafață (${String.format(Locale.US, "%.2f, %.2f", lat, lon)})"
                            } else {
                                "Open-Meteo Marine: fără metrici valide în răspuns"
                            }
                        )
                    }
                }.getOrElse {
                    TrenchMarineTelemetry(
                        trenchName = trench.name,
                        status = "Open-Meteo Marine indisponibil offline"
                    )
                }
            }
            if (marineRequestGeneration.get() == requestGeneration) {
                _liveTrenchMarine.value = telemetry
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
