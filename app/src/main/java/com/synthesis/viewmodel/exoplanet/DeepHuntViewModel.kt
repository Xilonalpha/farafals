package com.synthesis.viewmodel.exoplanet

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.synthesis.data.repository.exoplanet.UnvettedHuntRepository
import com.synthesis.domain.model.exoplanet.*
import com.synthesis.service.worker.TessSurveyWorkManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

enum class DeepHuntTab(val title: String) {
    MONO_TRANSITS("Mono-Transits (27d Blindspot)"),
    TESS_SURVEY_SCOUT("TESS Survey Scout (WorkManager)"),
    TTV_INVERSION("TTV Gravitational Inversion"),
    ATMOSPHERIC_TSM("JWST Atmospheric TSM"),
    NEGLECTED_JEWELS("TFOP Follow-Up & Backlog")
}

enum class TsmDataSource(val label: String) {
    CURATED("Ținte Curate (Gems)"),
    LIVE_NASA_ARCHIVE("NASA Exoplanet Archive (Live TAP)"),
    LIVE_TESS_TOI("Candidati TESS TOI (Live)")
}

enum class TsmTierFilter(val label: String) {
    ALL("Toate"),
    TIER_1_GOLD("Tier 1 Gold (≥90)"),
    TIER_2_SILVER("Tier 2 Silver (45–90)"),
    TIER_3_BRONZE("Tier 3 Bronze (20–45)")
}

@HiltViewModel
class DeepHuntViewModel @Inject constructor(
    private val repository: UnvettedHuntRepository,
    private val synthesizedResearchRepository: com.synthesis.data.repository.SynthesizedResearchRepository,
    private val tessSurveyWorkManager: TessSurveyWorkManager
) : ViewModel() {

    private val _selectedTab = MutableStateFlow(DeepHuntTab.MONO_TRANSITS)
    val selectedTab: StateFlow<DeepHuntTab> = _selectedTab.asStateFlow()

    private val _monoTransits = MutableStateFlow<List<MonoTransitCandidate>>(emptyList())
    val monoTransits: StateFlow<List<MonoTransitCandidate>> = _monoTransits.asStateFlow()

    private val _ttvSystems = MutableStateFlow<List<TtvCompanionAnalysis>>(emptyList())
    val ttvSystems: StateFlow<List<TtvCompanionAnalysis>> = _ttvSystems.asStateFlow()

    private val _atmosphericScores = MutableStateFlow<List<AtmosphericCharacterizationScore>>(emptyList())
    val atmosphericScores: StateFlow<List<AtmosphericCharacterizationScore>> = _atmosphericScores.asStateFlow()

    private val _neglectedJewels = MutableStateFlow<List<NeglectedJewelTarget>>(emptyList())
    val neglectedJewels: StateFlow<List<NeglectedJewelTarget>> = _neglectedJewels.asStateFlow()

    // WorkManager TESS Survey Scout State
    private val _scoutStatus = MutableStateFlow<TessSurveyScoutStatus?>(null)
    val scoutStatus: StateFlow<TessSurveyScoutStatus?> = _scoutStatus.asStateFlow()

    private val _surveyCriteria = MutableStateFlow<TessSurveyCriteria>(TessSurveyCriteria())
    val surveyCriteria: StateFlow<TessSurveyCriteria> = _surveyCriteria.asStateFlow()

    // Interactive custom single-transit inversion solver state
    private val _customCandidate = MutableStateFlow<MonoTransitCandidate?>(null)
    val customCandidate: StateFlow<MonoTransitCandidate?> = _customCandidate.asStateFlow()

    // JWST Atmospheric TSM State
    private val _tsmDataSource = MutableStateFlow(TsmDataSource.CURATED)
    val tsmDataSource: StateFlow<TsmDataSource> = _tsmDataSource.asStateFlow()

    private val _tsmTierFilter = MutableStateFlow(TsmTierFilter.ALL)
    val tsmTierFilter: StateFlow<TsmTierFilter> = _tsmTierFilter.asStateFlow()

    private val _tsmSearchQuery = MutableStateFlow("")
    val tsmSearchQuery: StateFlow<String> = _tsmSearchQuery.asStateFlow()

    private val _isLoadingLiveTsm = MutableStateFlow(false)
    val isLoadingLiveTsm: StateFlow<Boolean> = _isLoadingLiveTsm.asStateFlow()

    private val _liveTsmError = MutableStateFlow<String?>(null)
    val liveTsmError: StateFlow<String?> = _liveTsmError.asStateFlow()

    private val _customTsmScore = MutableStateFlow<AtmosphericCharacterizationScore?>(null)
    val customTsmScore: StateFlow<AtmosphericCharacterizationScore?> = _customTsmScore.asStateFlow()

    private var tsmFetchJob: Job? = null
    private val gson = Gson()

    init {
        loadData()
    }

    fun selectTab(tab: DeepHuntTab) {
        _selectedTab.value = tab
    }

    fun loadData() {
        val manual = _monoTransits.value.filter { it.enteredManually }
        _monoTransits.value = manual + repository.getCuratedMonoTransits().filter { row -> manual.none { it.ticId == row.ticId } }
        _ttvSystems.value = repository.getCuratedTtvSystems()
        refreshTsmData()
        _neglectedJewels.value = repository.getNeglectedJewels()
    }

    fun setTsmDataSource(source: TsmDataSource) {
        // SYN-347: Cancel any previous in-flight request so stale responses never overwrite newly selected catalog
        tsmFetchJob?.cancel()
        tsmFetchJob = null
        _isLoadingLiveTsm.value = false
        _tsmDataSource.value = source
        _liveTsmError.value = null
        when (source) {
            TsmDataSource.CURATED -> {
                _atmosphericScores.value = repository.getTopAtmosphericTsmScores()
            }
            TsmDataSource.LIVE_NASA_ARCHIVE -> {
                fetchLiveConfirmedTsm()
            }
            TsmDataSource.LIVE_TESS_TOI -> {
                fetchLiveToiTsm()
            }
        }
    }

    fun setTsmTierFilter(filter: TsmTierFilter) {
        _tsmTierFilter.value = filter
    }

    fun setTsmSearchQuery(query: String) {
        _tsmSearchQuery.value = query
    }

    fun refreshTsmData() {
        setTsmDataSource(_tsmDataSource.value)
    }

    fun fetchLiveConfirmedTsm() {
        tsmFetchJob?.cancel()
        val expectedSource = TsmDataSource.LIVE_NASA_ARCHIVE
        _atmosphericScores.value = emptyList()
        tsmFetchJob = viewModelScope.launch {
            _isLoadingLiveTsm.value = true
            _liveTsmError.value = null
            val result = repository.fetchLiveConfirmedTsmScores()
            if (!kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]!!.isActive || _tsmDataSource.value != expectedSource) return@launch
            _isLoadingLiveTsm.value = false
            result.onSuccess { scores ->
                if (_tsmDataSource.value == expectedSource) {
                    _atmosphericScores.value = scores
                }
            }.onFailure { err ->
                if (_tsmDataSource.value == expectedSource) {
                    _liveTsmError.value = "NASA Archive TAP: ${err.message ?: "Eroare de conexiune"}. Fără rezultate live."
                    _atmosphericScores.value = emptyList()
                }
            }
        }
    }

    fun fetchLiveToiTsm() {
        tsmFetchJob?.cancel()
        val expectedSource = TsmDataSource.LIVE_TESS_TOI
        _atmosphericScores.value = emptyList()
        tsmFetchJob = viewModelScope.launch {
            _isLoadingLiveTsm.value = true
            _liveTsmError.value = null
            val result = repository.fetchLiveToiTsmScores()
            if (!kotlin.coroutines.coroutineContext[kotlinx.coroutines.Job]!!.isActive || _tsmDataSource.value != expectedSource) return@launch
            _isLoadingLiveTsm.value = false
            result.onSuccess { scores ->
                if (_tsmDataSource.value == expectedSource) {
                    _atmosphericScores.value = scores
                }
            }.onFailure { err ->
                if (_tsmDataSource.value == expectedSource) {
                    _liveTsmError.value = "NASA TOI Archive: ${err.message ?: "Eroare de conexiune"}. Fără rezultate live."
                    _atmosphericScores.value = emptyList()
                }
            }
        }
    }

    fun simulateCustomAtmosphericTarget(
        candidateName: String,
        ticId: String,
        planetRadiusEarth: Double,
        measuredMassEarth: Double?,
        equilibriumTempK: Double,
        stellarRadiusSun: Double,
        jMagnitude: Double,
        kMagnitude: Double?
    ) {
        val score = repository.calculateCustomAtmosphericScore(
            candidateName = candidateName.ifBlank { "Planetă Simulată" },
            ticId = ticId.ifBlank { "SIM-TSM" },
            planetRadiusEarth = planetRadiusEarth,
            measuredMassEarth = measuredMassEarth,
            equilibriumTempK = equilibriumTempK,
            stellarRadiusSun = stellarRadiusSun,
            jMagnitude = jMagnitude,
            kMagnitude = kMagnitude
        )
        _customTsmScore.value = score
    }

    fun clearCustomTsmScore() {
        _customTsmScore.value = null
    }

    private fun finiteOrNull(value: Double?): Double? =
        value?.takeIf { it.isFinite() }

    fun saveAtmosphericScoreToArchive(score: AtmosphericCharacterizationScore, onSaved: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            try {
            // SYN-348..351: Preserve simulation provenance, do not map TSM priority score to statistical confidence,
            // derive sourceCount from actual identifiable source, and serialize JSON safely via Gson.
            val isSimulated = score.ticId.equals("SIM-TSM", ignoreCase = true) ||
                score == _customTsmScore.value ||
                score.candidateName.contains("Simulat", ignoreCase = true)
            if (!isSimulated && _atmosphericScores.value.none { it === score }) {
                onSaved(false)
                return@launch
            }
            val provenance = if (isSimulated) "USER_SIMULATION" else _tsmDataSource.value.name
            val payload = linkedMapOf<String, Any?>(
                "tic" to score.ticId,
                "provenance" to provenance,
                "is_simulated" to isSimulated,
                "tsm_priority_metric" to finiteOrNull(score.tsmScore),
                "esm_priority_metric" to finiteOrNull(score.esmScore),
                "scale_height_km" to finiteOrNull(score.atmosphericScaleHeightKm),
                "feature_ppm" to finiteOrNull(score.transitFeatureAmplitudePpm),
                "radius_earth" to finiteOrNull(score.planetRadiusEarth),
                "teq_k" to finiteOrNull(score.equilibriumTempK),
                "jmag" to finiteOrNull(score.jMagnitude)
            )
            val simPrefix = if (isSimulated) "[SIMULARE] " else ""
            val tsmLabel = finiteOrNull(score.tsmScore)?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "N/A"
            val scaleHLabel = finiteOrNull(score.atmosphericScaleHeightKm)?.toInt()?.toString() ?: "N/A"
            val featureLabel = finiteOrNull(score.transitFeatureAmplitudePpm)?.toInt()?.toString() ?: "N/A"
            val entity = com.synthesis.data.local.entity.SynthesizedResearchEntity(
                id = java.util.UUID.randomUUID().toString(),
                title = "${simPrefix}Țintă JWST TSM: ${score.candidateName}",
                targetName = score.candidateName,
                researchCategory = "EXOPLANET",
                summary = "${simPrefix}Metrică prioritate TSM (Kempton 2018): $tsmLabel. " +
                        "Înălțime de scară atmosferică: $scaleHLabel km. " +
                        "Amplitudine semnal tranzit: $featureLabel ppm. ${score.jwstRecommendation}",
                synthesizedDataJson = gson.toJson(payload),
                confidenceScore = 0.0f,
                sourceCount = if (isSimulated || provenance == "CURATED") 0 else 1,
                observerNotes = if (isSimulated) {
                    "Scenariu simulat de utilizator în DeepHunt TSM (nu reprezintă măsurătoare observațională)."
                } else {
                    "Candidat evaluat pentru prioritizare JWST NIRSpec/NIRISS/MIRI (sursă: $provenance)."
                },
                timestamp = System.currentTimeMillis(),
                isVerified = false,
                isBookmarked = true
            )
            synthesizedResearchRepository.saveResearch(entity)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                onSaved(false)
                return@launch
            }
            onSaved(true)
        }
    }

    fun loadScoutStatus(context: Context) {
        _surveyCriteria.value = tessSurveyWorkManager.loadCriteria(context)
        viewModelScope.launch {
            _scoutStatus.value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                tessSurveyWorkManager.getScoutStatus(context.applicationContext)
            }
        }
    }

    fun triggerImmediateSurvey(context: Context) {
        tessSurveyWorkManager.triggerImmediateSurvey(context, _surveyCriteria.value)
        loadScoutStatus(context)
    }

    fun updateSurveyCriteria(context: Context, criteria: TessSurveyCriteria) {
        _surveyCriteria.value = criteria
        tessSurveyWorkManager.saveCriteria(context, criteria)
        loadScoutStatus(context)
    }

    fun togglePeriodicScout(context: Context, enabled: Boolean) {
        if (enabled) {
            tessSurveyWorkManager.schedulePeriodicSurvey(context, repeatHours = 6, criteria = _surveyCriteria.value)
        } else {
            tessSurveyWorkManager.cancelPeriodicSurvey(context)
        }
        loadScoutStatus(context)
    }

    fun solveCustomSingleTransit(
        ticId: String,
        candidateName: String,
        sector: String,
        epochBtjd: Double?,
        durationHours: Double,
        depthPpm: Double,
        teffK: Double,
        radSun: Double,
        massSun: Double,
        distPc: Double?,
        vMag: Double?,
        impactB: Double = 0.0,
        onFinished: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = try {
                repository.analyzeCustomSingleTransit(
                    ticId = ticId,
                    candidateName = candidateName,
                    sector = sector,
                    epochBtjd = epochBtjd,
                    durationHours = durationHours,
                    depthPpm = depthPpm,
                    teffK = teffK,
                    radSun = radSun,
                    massSun = massSun,
                    distPc = distPc,
                    vMag = vMag,
                    impactB = impactB
                ).copy(enteredManually = true)
            } catch (_: IllegalArgumentException) {
                onFinished(false)
                return@launch
            }
            _customCandidate.value = result
            // Prepend to list
            _monoTransits.value = listOf(result) + _monoTransits.value.filterNot {
                it.enteredManually && it.ticId == result.ticId && it.candidateName == result.candidateName &&
                    it.epochBtjd == result.epochBtjd && it.transitDurationHours == result.transitDurationHours &&
                    it.transitDepthPpm == result.transitDepthPpm
            }
            onFinished(true)
        }
    }

    fun saveCandidateToResearchArchive(candidate: MonoTransitCandidate, onSaved: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            try {
            // SYN-350..352: Distinguish manual single-transit inversions from curated TESS backlog candidates
            val isManualInversion = candidate.enteredManually ||
                candidate.sector.contains("Manual", ignoreCase = true) ||
                candidate.sector.contains("Custom", ignoreCase = true) ||
                candidate.ticId.startsWith("SIM", ignoreCase = true)
            val provenance = if (isManualInversion) "MANUAL_ANALYTICAL_INVERSION" else "PUBLISHED_MONO_TRANSIT_INPUTS"
            val payload = linkedMapOf<String, Any?>(
                "tic" to candidate.ticId,
                "provenance" to provenance,
                "is_manual_input" to isManualInversion,
                "sector" to candidate.sector.takeIf { it.isNotBlank() },
                "epoch_btjd_tdb" to candidate.epochBtjd,
                "time_reference_bjd_tdb" to candidate.epochBtjd?.let { 2457000.0 },
                "source_citation" to candidate.sourceCitation,
                "source_url" to candidate.sourceUrl,
                "period_is_observed" to false,
                "uncertainty_status" to candidate.uncertaintyStatus,
                "circular_geometry_duration_relative_difference" to candidate.circularGeometryDurationRelativeDifference,
                "impact_parameter_assumed" to candidate.impactParameter,
                "duration_h" to finiteOrNull(candidate.transitDurationHours),
                "depth_ppm" to finiteOrNull(candidate.transitDepthPpm),
                "conditional_apoastron_model_period_d" to finiteOrNull(candidate.minimumPeriodDays).takeIf { candidate.apoastronScenarioClearsPhotosphere },
                "period_min_assumptions" to candidate.lowerPeriodBoundAssumptions,
                "period_circ_is_upper_bound" to false,
                "period_circ_d" to finiteOrNull(candidate.circularEstimatedPeriodDays),
                "radius_earth" to finiteOrNull(candidate.planetRadiusEarth),
                "conditional_hz_screening" to candidate.habitableZoneScreeningStatus
            )
            val originSummary = if (isManualInversion) {
                "Inversiune analitică mono-tranzit introdusă manual (parametri utilizator, neconfirmată observațional în backlog TESS)."
            } else {
                "Exemplu cu parametri din literatură; fotometria FITS nu a fost verificată în această analiză. ${candidate.sourceCitation.orEmpty()}"
            }
            val periodMinLabel = finiteOrNull(candidate.minimumPeriodDays).takeIf { candidate.apoastronScenarioClearsPhotosphere }?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "N/A"
            val periodCircLabel = finiteOrNull(candidate.circularEstimatedPeriodDays)?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "N/A"
            val radiusLabel = finiteOrNull(candidate.planetRadiusEarth)?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "N/A"
            val entity = com.synthesis.data.local.entity.SynthesizedResearchEntity(
                id = java.util.UUID.randomUUID().toString(),
                title = if (isManualInversion) "Inversiune Mono-Tranzit (Manual): ${candidate.candidateName}" else "Exemplu local mono-tranzit: ${candidate.candidateName}",
                targetName = candidate.candidateName,
                researchCategory = "EXOPLANET",
                summary = "$originSummary " +
                        "Estimare inferioară condiționată (apoastru): $periodMinLabel zile; referință circulară: $periodCircLabel zile (nu limită superioară). " +
                        "Rază planetară estimată: $radiusLabel R⊕. Screening orbital HZ, condiționat de model: ${candidate.habitableZoneScreeningStatus}.",
                synthesizedDataJson = gson.toJson(payload),
                // Single-transit inversions have no multi-transit periodicity verification yet; do not assign an arbitrary confidence score
                confidenceScore = 0.0f,
                sourceCount = if (candidate.sourceUrl == null) 0 else 1,
                observerNotes = if (isManualInversion) {
                    "Calcul analitic manual pe parametri de intrare (sector indicat: ${candidate.sector.ifBlank { "nespecificat" }}). Nu este detecție automată TESS."
                } else {
                    "Sector TESS ${candidate.sector}. Necesar follow-up fotometric și spectroscopic."
                },
                timestamp = System.currentTimeMillis(),
                isVerified = false,
                isBookmarked = false
            )
            synthesizedResearchRepository.saveResearch(entity)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                onSaved(false)
                return@launch
            }
            onSaved(true)
        }
    }
}
