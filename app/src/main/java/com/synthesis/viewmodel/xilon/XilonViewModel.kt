package com.synthesis.viewmodel.xilon

import com.synthesis.data.repository.xilon.MastEventChoice
import com.synthesis.data.repository.xilon.MastEventSelectionRequired
import androidx.lifecycle.ViewModel
import com.synthesis.engine.xilon.vettingTic
import androidx.lifecycle.viewModelScope
import com.synthesis.data.local.UserApiKeysState
import com.synthesis.data.local.UserApiKeysStore
import com.synthesis.data.local.entity.XilonDiscoveryEntity
import com.synthesis.data.repository.xilon.XilonRepository
import com.synthesis.data.repository.xilon.TicPage
import com.synthesis.data.repository.xilon.TicFilter
import com.synthesis.data.service.ai.AiAnalysisResult
import com.synthesis.data.service.ai.AiModelSpec
import com.synthesis.data.service.ai.AstrophysicsAiService
import com.synthesis.domain.model.exoplanet.DetectedDipSignal
import com.synthesis.domain.model.exoplanet.TransitDipScanReport
import com.synthesis.engine.exoplanet.TransitDipScannerUtility
import com.synthesis.domain.model.xilon.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class XilonViewModel @Inject constructor(
    private val xilonRepository: XilonRepository,
    val aiService: AstrophysicsAiService,
    private val userApiKeysStore: UserApiKeysStore,
    private val synthesizedResearchRepository: com.synthesis.data.repository.SynthesizedResearchRepository,
    private val transitDipScannerUtility: TransitDipScannerUtility,
    private val synthesisSparkEngine: com.synthesis.engine.spark.SynthesisSparkEngine,
    val nasaExoFopExporter: com.synthesis.service.NasaExoFopExporter,
    val missionFlightBenchmarkEngine: com.synthesis.engine.flight.MissionFlightBenchmarkEngine,
    val flightReadinessDossierExporter: com.synthesis.service.FlightReadinessDossierExporter,
    val validationEngine: com.synthesis.engine.validation.TessHeasarcValidationEngine,
    private val tessMastPollingWorkManager: com.synthesis.service.worker.TessMastPollingWorkManager,
    private val tessFitsLightCurveEngine: com.synthesis.engine.xilon.TessFitsLightCurveEngine,
    private val realVettingEngine: com.synthesis.engine.xilon.RealVettingEngine,
    private val realSkyCutoutService: com.synthesis.service.RealSkyCutoutService,
    private val realTransitPlannerEngine: com.synthesis.engine.exoplanet.RealTransitPlannerEngine,
    val realVettingPdfExporter: com.synthesis.service.RealVettingPdfExporter,
    @dagger.hilt.android.qualifiers.ApplicationContext private val appContext: android.content.Context
) : ViewModel() {

    private val _uiState = MutableStateFlow<XilonUiState>(
        XilonUiState.Idle(curatedTargets = xilonRepository.getCuratedTargets())
    )
    val uiState: StateFlow<XilonUiState> = _uiState.asStateFlow()

    val savedDiscoveries: StateFlow<List<XilonDiscoveryEntity>> = xilonRepository.getSavedDiscoveries().stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    val curatedTargets: List<TargetStarCandidate> = xilonRepository.getCuratedTargets()
    private val _isLiveStreamActive = MutableStateFlow<Boolean>(false)
    val isLiveStreamActive: StateFlow<Boolean> = _isLiveStreamActive.asStateFlow()

    private val _liveScanSector = MutableStateFlow<String>("Standby")
    val liveScanSector: StateFlow<String> = _liveScanSector.asStateFlow()

    private val _livePhotonsPerSec = MutableStateFlow<Long>(0L)
    val livePhotonsPerSec: StateFlow<Long> = _livePhotonsPerSec.asStateFlow()

    private val _lastDiscoveredCandidate = MutableStateFlow<PureTicCandidate?>(null)
    val lastDiscoveredCandidate: StateFlow<PureTicCandidate?> = _lastDiscoveredCandidate.asStateFlow()

    private val _sessionDetectionsCount = MutableStateFlow<Int>(0)
    val sessionDetectionsCount: StateFlow<Int> = _sessionDetectionsCount.asStateFlow()

    private val _ticSearchQuery = MutableStateFlow<String>("")
    val ticSearchQuery: StateFlow<String> = _ticSearchQuery.asStateFlow()

    private val _ticHabitableOnly = MutableStateFlow<Boolean>(false)
    val ticHabitableOnly: StateFlow<Boolean> = _ticHabitableOnly.asStateFlow()

    private val _ticTypeFilter = MutableStateFlow<String>("ALL")
    val ticTypeFilter: StateFlow<String> = _ticTypeFilter.asStateFlow()

    private val _ticSortOption = MutableStateFlow<TicSortOption>(TicSortOption.LIVE_NEWEST)
    val ticSortOption: StateFlow<TicSortOption> = _ticSortOption.asStateFlow()

    private val ticOffset = MutableStateFlow(0L)
    private val ticRetry = MutableStateFlow(0L)
    internal val ticPage = xilonRepository.browse(
        combine(_ticSearchQuery, _ticHabitableOnly, _ticTypeFilter, _ticSortOption, ::TicFilter),
        ticOffset, ticRetry
    ).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TicPage(loading = true))

    fun retryTicPage() { ticRetry.value++ }

    private fun navigableTicPage(): TicPage? {
        val current = TicFilter(_ticSearchQuery.value, _ticHabitableOnly.value, _ticTypeFilter.value, _ticSortOption.value)
        return ticPage.value.takeIf { it.isNavigableFor(current) }
    }

    fun nextTicPage() {
        val page = navigableTicPage() ?: return
        if (page.end < page.total) ticOffset.value = page.end
    }

    fun previousTicPage() {
        val page = navigableTicPage() ?: return
        ticOffset.value = (page.offset - TicPage.SIZE).coerceAtLeast(0L)
    }

    private var analysisJob: Job? = null
    private var chatJob: Job? = null
    private var fitsJob: Job? = null
    private var vettingJob: Job? = null
    private var skyJob: Job? = null
    private var sparkJob: Job? = null
    private var dipJob: Job? = null
    private val sparkFence = XilonPhotometryFence()
    private val dipFence = XilonPhotometryFence()

    private fun cancelPhotometryTasks() {
        sparkFence.invalidate()
        dipFence.invalidate()
        sparkJob?.cancel()
        dipJob?.cancel()
        _isSparkRunning.value = false
        _sparkReport.value = null
        _sparkFailed.value = false
        _dipScanReport.value = null
        _selectedDip.value = null
    }
    private fun cancelTargetTasks() {
        cancelPhotometryTasks()
        listOf(analysisJob, chatJob, fitsJob, vettingJob, skyJob).forEach { it?.cancel() }
        _isAnalyzingWithAi.value = false
        _isChatResponding.value = false
        _isFitsBlsRunning.value = false
        _isRealVettingLoading.value = false
        _isSkyCutoutLoading.value = false
    }

    private var scanJob: Job? = null
    var selectedCandidateKey: String? = null
        private set
    private var liveStreamJob: Job? = null
    private var nextSectorCursor: Int = 1
    private val seenSessionCandidateKeys = LinkedHashSet<String>()
    private val archiveGson = com.google.gson.Gson()

    private val _dipScanReport = MutableStateFlow<TransitDipScanReport?>(null)
    val dipScanReport: StateFlow<TransitDipScanReport?> = _dipScanReport.asStateFlow()

    private val _selectedDip = MutableStateFlow<DetectedDipSignal?>(null)
    val selectedDip: StateFlow<DetectedDipSignal?> = _selectedDip.asStateFlow()

    private val _dipSensitivitySigma = MutableStateFlow<Double>(3.5)
    val dipSensitivitySigma: StateFlow<Double> = _dipSensitivitySigma.asStateFlow()

    private val _isDipHighlightActive = MutableStateFlow<Boolean>(true)
    val isDipHighlightActive: StateFlow<Boolean> = _isDipHighlightActive.asStateFlow()

    private val _aiAnalysis = MutableStateFlow<AiAnalysisResult?>(null)
    val aiAnalysis: StateFlow<AiAnalysisResult?> = _aiAnalysis.asStateFlow()

    private val _isAnalyzingWithAi = MutableStateFlow<Boolean>(false)
    val isAnalyzingWithAi: StateFlow<Boolean> = _isAnalyzingWithAi.asStateFlow()

    private val _chatMessages = MutableStateFlow<List<XilonAiChatMessage>>(emptyList())
    val chatMessages: StateFlow<List<XilonAiChatMessage>> = _chatMessages.asStateFlow()

    private val _isChatResponding = MutableStateFlow<Boolean>(false)
    val isChatResponding: StateFlow<Boolean> = _isChatResponding.asStateFlow()

    val apiKeysState: StateFlow<UserApiKeysState> = userApiKeysStore.keysState

    val isGroqConfigured: StateFlow<Boolean> = userApiKeysStore.keysState
        .map { it.isGroqConfigured }
        .stateIn(viewModelScope, SharingStarted.Eagerly, userApiKeysStore.isGroqConfigured())

    val isMistralConfigured: StateFlow<Boolean> = userApiKeysStore.keysState
        .map { it.isMistralConfigured }
        .stateIn(viewModelScope, SharingStarted.Eagerly, userApiKeysStore.isMistralConfigured())

    val isApiKeySet: StateFlow<Boolean> = userApiKeysStore.keysState
        .map { it.isGroqConfigured || it.isMistralConfigured }
        .stateIn(viewModelScope, SharingStarted.Eagerly, userApiKeysStore.isGroqConfigured() || userApiKeysStore.isMistralConfigured())

    val activeAiModel: StateFlow<String> = aiService.getActiveModelFlow()
        .stateIn(viewModelScope, SharingStarted.Lazily, AstrophysicsAiService.MODEL_POLLINATIONS_OPENAI)

    val availableAiModels: List<AiModelSpec> = AstrophysicsAiService.MODEL_SPECS

    private val _sparkReport = MutableStateFlow<com.synthesis.domain.model.spark.SparkExecutionReport?>(null)
    val sparkReport: StateFlow<com.synthesis.domain.model.spark.SparkExecutionReport?> = _sparkReport.asStateFlow()

    private val _isSparkRunning = MutableStateFlow<Boolean>(false)
    val isSparkRunning: StateFlow<Boolean> = _isSparkRunning.asStateFlow()
    private val _sparkFailed = MutableStateFlow(false)
    val sparkFailed: StateFlow<Boolean> = _sparkFailed.asStateFlow()

    // Real TESS FITS Light Curve + BLS State
    private val _fitsBlsResult = MutableStateFlow<com.synthesis.engine.xilon.RealFitsBlsResult?>(null)
    val fitsBlsResult: StateFlow<com.synthesis.engine.xilon.RealFitsBlsResult?> = _fitsBlsResult.asStateFlow()

    private val _isFitsBlsRunning = MutableStateFlow<Boolean>(false)
    val isFitsBlsRunning: StateFlow<Boolean> = _isFitsBlsRunning.asStateFlow()

    private val _fitsBlsError = MutableStateFlow<String?>(null)
    val fitsBlsError: StateFlow<String?> = _fitsBlsError.asStateFlow()

    // Real Anti-False-Positive Vetting + CDS HiPS2FITS Sky Cutout State
    private val _realVettingAudit = MutableStateFlow<com.synthesis.engine.xilon.RealVettingAuditReport?>(null)
    val realVettingAudit: StateFlow<com.synthesis.engine.xilon.RealVettingAuditReport?> = _realVettingAudit.asStateFlow()

    private val _isRealVettingLoading = MutableStateFlow<Boolean>(false)
    val isRealVettingLoading: StateFlow<Boolean> = _isRealVettingLoading.asStateFlow()

    private val _skyCutout = MutableStateFlow<com.synthesis.service.RealSkyCutout?>(null)
    val skyCutout: StateFlow<com.synthesis.service.RealSkyCutout?> = _skyCutout.asStateFlow()

    private val _isSkyCutoutLoading = MutableStateFlow<Boolean>(false)
    val isSkyCutoutLoading: StateFlow<Boolean> = _isSkyCutoutLoading.asStateFlow()

    private val _activeSkySurvey = MutableStateFlow(com.synthesis.service.SkySurveyLayer.DSS2_COLOR)
    val activeSkySurvey: StateFlow<com.synthesis.service.SkySurveyLayer> = _activeSkySurvey.asStateFlow()

    // Real Transit Observation Planner State
    private val _transitPlannerSnapshot = MutableStateFlow<com.synthesis.engine.exoplanet.TransitPlannerSnapshot?>(null)
    val transitPlannerSnapshot: StateFlow<com.synthesis.engine.exoplanet.TransitPlannerSnapshot?> = _transitPlannerSnapshot.asStateFlow()

    private val _isTransitPlannerLoading = MutableStateFlow<Boolean>(false)
    val isTransitPlannerLoading: StateFlow<Boolean> = _isTransitPlannerLoading.asStateFlow()

    private val _transitPlannerError = MutableStateFlow<String?>(null)
    val transitPlannerError: StateFlow<String?> = _transitPlannerError.asStateFlow()

    fun saveApiKeys(
        groq: String,
        mistral: String,
        nasa: String,
        onComplete: ((Boolean) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val committed = kotlinx.coroutines.withContext(Dispatchers.IO) {
                userApiKeysStore.saveKeys(groq, mistral, nasa)
            }
            onComplete?.invoke(committed)
        }
    }

    fun clearApiKeys(onComplete: ((Boolean) -> Unit)? = null) {
        viewModelScope.launch {
            val committed = kotlinx.coroutines.withContext(Dispatchers.IO) {
                userApiKeysStore.clearAllKeys()
            }
            onComplete?.invoke(committed)
        }
    }

    fun selectAiModel(modelId: String) {
        viewModelScope.launch {
            aiService.setActiveModel(modelId)
            val current = _uiState.value
            if (current is XilonUiState.Success) {
                runAiAnalysis(current.result)
            }
        }
    }

    fun runSparkAnalysis() {
        val current = _uiState.value as? XilonUiState.Success ?: return
        val series = current.result.foldedPhotometry ?: return
        if (series.points.isEmpty()) return
        val ticket = sparkFence.renew()
        sparkJob?.cancel()
        _sparkReport.value = null
        _sparkFailed.value = false
        _isSparkRunning.value = true
        sparkJob = viewModelScope.launch {
            try {
                val report = synthesisSparkEngine.fitFolded(current.result.star.ticId, series)
                if (isActive && sparkFence.accepts(ticket)) _sparkReport.value = report
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (isActive && sparkFence.accepts(ticket)) _sparkFailed.value = true
            } finally {
                if (sparkFence.accepts(ticket)) _isSparkRunning.value = false
            }
        }
    }

    fun runAiAnalysis(detection: XilonDetectionResult) {
        analysisJob?.cancel()
        analysisJob = viewModelScope.launch {
            _isAnalyzingWithAi.value = true
            try {
                val analysis = aiService.analyzeCandidate(detection)
                if (!isActive) return@launch
                _aiAnalysis.value = analysis


                if (_chatMessages.value.isEmpty()) {
                    val radiusLabel = detection.derivedPlanetRadiusEarth?.let {
                        String.format(java.util.Locale.US, "%.2f R⊕", it)
                    } ?: "rază nedeterminată (lipsă R*)"
                    val modelLabel = analysis.modelName
                    _chatMessages.value = listOf(
                        XilonAiChatMessage(
                            sender = "XILON AI ($modelLabel)",
                            text = "Salut! Sunt asistentul tău astrofizician neuronal alimentat de $modelLabel. Contextul local pentru TIC ${detection.star.ticId}: ${detection.verdictSummary} (rază derivată: $radiusLabel).",
                            isUser = false
                        )
                    )
                }
            } finally {
                if (isActive) _isAnalyzingWithAi.value = false
            }
        }
    }

    fun askAi(question: String) {
        val trimmed = question.trim()
        if (trimmed.isBlank() || _isChatResponding.value) return

        val current = _uiState.value
        val contextSummary = if (current is XilonUiState.Success) {
            val result = current.result
            buildString {
                appendLine("TIC: ${result.star.ticId}; sector: ${result.sector}")
                appendLine("Verdict determinist: ${result.verdict}; ${result.verdictSummary}")
                appendLine("Perioadă (zile): ${result.orbitalPeriodDays ?: "N/A"}")
                appendLine("Rază derivată (R_Earth): ${result.derivedPlanetRadiusEarth ?: "N/A"}")
                appendLine("Temperatură de echilibru estimată (K): ${result.derivedEquilibriumTempK ?: "N/A"}")
                appendLine("SNR: ${result.signalToNoiseRatio}")
                appendLine("Diagnosticul local are prioritate; semnalul marginal nu înseamnă planetă neconfirmată.")
            }
        } else {
            "Context exoplanete general."
        }

        val updated = _chatMessages.value + XilonAiChatMessage(sender = "Tu", text = trimmed, isUser = true)
        _chatMessages.value = updated

        chatJob?.cancel()
        chatJob = viewModelScope.launch {
            _isChatResponding.value = true
            try {
                val history = updated.map { Pair(it.isUser, it.text) }
                val reply = aiService.askAstrophysicist(contextSummary, trimmed, history)
                if (!isActive) return@launch
                _chatMessages.value = _chatMessages.value + XilonAiChatMessage(
                    sender = "XILON AI (${reply.modelLabel})",
                    text = reply.text,
                    isUser = false
                )
            } finally {
                if (isActive) _isChatResponding.value = false
            }
        }
    }

    fun saveCurrentResult(notes: String? = null) {
        val current = _uiState.value
        if (current is XilonUiState.Success) {
            saveCurrentDetectionToDatabase(current.result, notes)
        }
    }

    fun deleteSaved(id: Int) {
        viewModelScope.launch {
            xilonRepository.deleteDiscovery(id)
        }
    }

    suspend fun exportAllDiscoveriesExoFopJson(): String = nasaExoFopExporter.exportAllDiscoveriesJson()
    suspend fun exportAllDiscoveriesExoFopCsv(): String = nasaExoFopExporter.exportAllDiscoveriesCsv()
    suspend fun exportSingleDiscoveryExoFopJson(id: Int): String? = nasaExoFopExporter.exportSingleDiscoveryJson(id)
    suspend fun exportSingleDiscoveryExoFopCsv(id: Int): String? = nasaExoFopExporter.exportSingleDiscoveryCsv(id)
    suspend fun exportCurrentDetectionJson(res: XilonDetectionResult): String = nasaExoFopExporter.exportDetectionResultJson(res)
    suspend fun exportCurrentDetectionCsv(res: XilonDetectionResult): String = nasaExoFopExporter.exportDetectionResultCsv(res)

    fun validateCandidate(res: XilonDetectionResult): com.synthesis.domain.model.validation.PreReportValidationDossier {
        return validationEngine.validateCandidate(res)
    }

    fun runScan(ticIdInput: String, periodDaysInput: Double? = null, selected: PureTicCandidate? = null, selectedEvent: MastEventChoice? = null) {
        cancelTargetTasks()
        scanJob?.cancel()
        selectedCandidateKey = null
        _aiAnalysis.value = null
        _chatMessages.value = emptyList()
        _fitsBlsResult.value = null
        _fitsBlsError.value = null
        _realVettingAudit.value = null
        _skyCutout.value = null

        val cleanTic = com.synthesis.data.repository.xilon.PureTicCatalogRepository.extractStrictTicDigits(ticIdInput)
        if (cleanTic == null || cleanTic.toLong() <= 0L) {
            _uiState.value = XilonUiState.Error(
                message = "Invalid TIC identifier",
                curatedTargets = curatedTargets
            )
            return
        }
        selectedCandidateKey = selected?.candidateKey

        scanJob = viewModelScope.launch {
            _uiState.value = XilonUiState.Scanning(
                ticId = cleanTic,
                stage = "Interrogating STScI MAST, VizieR TIC v8.2, NASA Archive, Gaia DR3 & SIMBAD...",
                stageIndex = 2,
                totalStages = 4
            )

            val scanStartNs = System.nanoTime()
            val scanResult = xilonRepository.runAutonomousDetection(cleanTic, periodDaysInput, selected, selectedEvent)
            if (!isActive) return@launch
            val elapsedNs = (System.nanoTime() - scanStartNs).coerceAtLeast(1L)

            _uiState.value = XilonUiState.Scanning(
                ticId = cleanTic,
                stage = "Finalizing photometric vetting and diagnostic dossier...",
                stageIndex = 4,
                totalStages = 4
            )

            scanResult.fold(
                onSuccess = { detection ->
                    _liveScanSector.value = detection.sector
                    _livePhotonsPerSec.value = computeProcessingThroughputPtsPerSec(
                        pointsProcessed = detection.photometricCadencesAnalyzed,
                        elapsedNs = elapsedNs
                    )
                    _uiState.value = XilonUiState.Success(
                        result = detection,
                        curatedTargets = curatedTargets
                    )
                    runDipScanInternal(detection, _dipSensitivitySigma.value)
                    runRealVetting(detection, null)
                    loadSkyCutoutFor(detection, _activeSkySurvey.value)
                    runAiAnalysis(detection)
                },
                onFailure = { err ->
                    _livePhotonsPerSec.value = 0L
                    _uiState.value = XilonUiState.Error(
                        message = err.message ?: "Failed to perform autonomous scan on TIC $cleanTic",
                        curatedTargets = curatedTargets,
                        eventChoices = (err as? MastEventSelectionRequired)?.choices.orEmpty()
                    )
                }
            )
        }
    }

    fun runDipScan(sigmaThreshold: Double = _dipSensitivitySigma.value) {
        val current = _uiState.value
        if (current is XilonUiState.Success) {
            _dipSensitivitySigma.value = sigmaThreshold
            runDipScanInternal(current.result, sigmaThreshold)
        }
    }

    private fun runDipScanInternal(detection: XilonDetectionResult, sigma: Double) {
        val ticket = dipFence.renew()
        dipJob?.cancel()
        dipJob = viewModelScope.launch {
            val report = withContext(Dispatchers.Default) {
                val context = currentCoroutineContext()
                transitDipScannerUtility.scanDvResiduals(detection, sigma) { context.ensureActive() }
            }
            if (isActive && dipFence.accepts(ticket)) {
                _dipScanReport.value = report
                _selectedDip.value = report.primaryDip
                _isDipHighlightActive.value = true
            }
        }
    }

    fun selectDip(dip: DetectedDipSignal?) {
        _selectedDip.value = if (_selectedDip.value == dip) null else dip
    }

    fun toggleDipHighlight() {
        _isDipHighlightActive.value = !_isDipHighlightActive.value
    }

    fun setDipSensitivity(sigma: Double) {
        _dipSensitivitySigma.value = sigma
        runDipScan(sigma)
    }

    fun resetToIdle() {
        cancelPhotometryTasks()
        scanJob?.cancel()
        val current = _uiState.value
        val lastResult = if (current is XilonUiState.Success) current.result else null
        _uiState.value = XilonUiState.Idle(curatedTargets = curatedTargets, lastResult = lastResult)
    }

    fun saveXilonToResearchArchive(discovery: XilonDetectionResult, onSaved: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            try {
            val radius = discovery.derivedPlanetRadiusEarth?.takeIf { it.isFinite() && it > 0.0 }
            val radiusSummaryText = radius?.let { "${String.format(java.util.Locale.US, "%.2f", it)} R⊕" } ?: "N/A"
            val photometry = discovery.matchedDvtPhotometryProvenance()
            val sourceStatus = when {
                photometry != null -> "MAST_DV_FOLDED_EVENT_MATCH"
                discovery.photometricCadencesAnalyzed > 0 -> "UNVERIFIED_PROVENANCE"
                else -> "PHOTOMETRY_UNAVAILABLE"
            }
            val validPeriod = discovery.orbitalPeriodDays.takeIf { it.isFinite() && it > 0.0 }
            val periodSummaryText = validPeriod?.let {
                "${String.format(java.util.Locale.US, "%.3f", it)} zile"
            } ?: "N/A"
            val validDepth = discovery.transitDepthPpm.takeIf { discovery.verdict != XilonDiscoveryVerdict.NO_SIGNIFICANT_TRANSIT && it.isFinite() && it in 0.0..<1_000_000.0 }
            val validSnr = discovery.signalToNoiseRatio.takeIf { discovery.verdict != XilonDiscoveryVerdict.NO_SIGNIFICANT_TRANSIT && it.isFinite() && it >= 0.0 }

            // SYN-358: Derive sourceCount from identifiable contributing data sources
            val contributingSources = buildSet {
                
                if (photometry != null) add("MAST_PHOTOMETRY")
                if (discovery.archivalCrossMatch.isPresentInNasaArchive && discovery.archivalCrossMatch.status != ArchivalCatalogStatus.UNKNOWN_DISPOSITION) add("ARCHIVE_CROSSMATCH")

            }

            // SYN-359: Serialize JSON via Gson with finite value checks (no manual string interpolation)
            val payload = linkedMapOf<String, Any?>(
                "tic" to discovery.star.ticId,
                "points" to discovery.photometricCadencesAnalyzed,
                "photometry_source_status" to sourceStatus,
                "photometry_is_chronological_time_series" to false,
                "photometry_provenance" to photometry?.let {
                    mapOf("tic" to it.tic, "sectors" to it.sectors, "tce" to it.tce,
                        "table_url" to it.tableUrl, "archive_phase_unit" to it.archivePhaseUnit,
                        "flux_column" to it.fluxColumn,
                        "epoch_btjd" to it.epochBtjd?.takeIf(Double::isFinite),
                        "time_reference" to it.timeReference)
                },
                "period_d" to validPeriod,
                "depth_ppm" to validDepth,
                "radius_earth" to radius,
                "radius_provenance" to discovery.radiusProvenance,
                "profile_asymmetry_sigma" to discovery.oddEvenTransitDeltaSigma.takeIf { it.isFinite() && it >= 0.0 },
                "secondary_eclipse_tested" to discovery.secondaryEclipseTested,
                "secondary_eclipse_depth_ppm" to discovery.secondaryEclipseDepthPpm.takeIf { discovery.secondaryEclipseTested && it.isFinite() },
                "snr_sigma" to validSnr,
                "disposition" to discovery.verdict.name,
                "sources" to contributingSources.toList()
            )
            // SYN-357: Do not convert SNR linearly into a calibrated probability / confidenceScore
            val entity = com.synthesis.data.local.entity.SynthesizedResearchEntity(
                id = java.util.UUID.randomUUID().toString(),
                title = "Xilon Fotometrie: TIC ${discovery.star.ticId} (${discovery.tceName})",
                targetName = discovery.archivalCrossMatch.canonicalName,
                researchCategory = "EXOPLANET",
                summary = "Analiză fotometrică pe ${discovery.photometricCadencesAnalyzed} cadențe. Sursă: $sourceStatus. Verdict: ${discovery.verdictTitle}. Perioadă: $periodSummaryText, Adâncime: ${validDepth?.toInt()?.toString() ?: "N/A"} ppm, SNR: ${validSnr?.let { String.format(java.util.Locale.US, "%.2fσ", it) } ?: "N/A"}, Rază: $radiusSummaryText.",
                synthesizedDataJson = archiveGson.toJson(payload),
                confidenceScore = 0.0f,
                sourceCount = contributingSources.size,
                observerNotes = discovery.verdictSummary,
                timestamp = System.currentTimeMillis(),
                isVerified = false, // A catalogue match is not independent validation of this analysis.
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

    private fun recordSessionCandidate(cand: PureTicCandidate) {
        _liveScanSector.value = cand.sector
        _lastDiscoveredCandidate.value = cand
        // SYN-361: Deduplicate candidates in session counter so repeated repository hits are not double-counted
        val dedupKey = cand.candidateKey
        if (seenSessionCandidateKeys.add(dedupKey)) {
            _sessionDetectionsCount.value = seenSessionCandidateKeys.size
        }
    }

    fun toggleLiveStream() {
        val newState = !_isLiveStreamActive.value
        _isLiveStreamActive.value = newState
        if (newState) {
            startLiveStreamJob()
        } else {
            liveStreamJob?.cancel()
            liveStreamJob = null
            if (_liveScanSector.value.contains("Conectare") || _liveScanSector.value.contains("Reîncercare")) {
                _liveScanSector.value = "Standby"
            }
        }
    }

    private fun startLiveStreamJob() {
        liveStreamJob?.cancel()
        liveStreamJob = viewModelScope.launch {
            _liveScanSector.value = "ExoFOP / NASA • Conectare..."
            while (isActive && _isLiveStreamActive.value) {
                // SYN-360: Advance cursor monotonically without hardcoding a 1..111 sector ceiling
                val requestedCursor = nextSectorCursor
                val newCand = try {
                    xilonRepository.fetchNextLiveCandidate(requestedCursor)
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
                if (!isActive || !_isLiveStreamActive.value) break

                nextSectorCursor = requestedCursor + 1
                if (newCand != null) {
                    recordSessionCandidate(newCand)
                    delay(4_500)
                } else {
                    _liveScanSector.value = "ExoFOP / NASA • Reîncercare..."
                    delay(5_000)
                }
            }
        }
    }

    fun triggerManualSectorScan(sectorHint: Int? = null) {
        viewModelScope.launch {
            // SYN-360: Accept any positive sector number (including >111) without silent clamping
            if (sectorHint != null && sectorHint < 1) {
                _liveScanSector.value = "Sector invalid ($sectorHint)"
                return@launch
            }
            val sNum = sectorHint ?: nextSectorCursor.also { nextSectorCursor += 1 }
            _liveScanSector.value = "S$sNum • Scanare..."
            val newCand = try {
                xilonRepository.fetchNextLiveCandidate(sNum)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (newCand != null) {
                recordSessionCandidate(newCand)
            } else if (!_isLiveStreamActive.value) {
                _liveScanSector.value = "Standby"
            }
        }
    }

    fun setTicSearchQuery(query: String) {
        ticOffset.value = 0L
        _ticSearchQuery.value = query
    }

    fun setTicHabitableOnly(enabled: Boolean) {
        ticOffset.value = 0L
        _ticHabitableOnly.value = enabled
    }

    fun setTicTypeFilter(filter: String) {
        ticOffset.value = 0L
        _ticTypeFilter.value = filter
    }

    fun setTicSortOption(option: TicSortOption) {
        ticOffset.value = 0L
        _ticSortOption.value = option
    }

    private val _mastWorkManagerStatus = MutableStateFlow(com.synthesis.service.worker.TessMastPollingStatus(lastRunStatus = "STARE NECONFIRMATĂ"))
    val mastWorkManagerStatus: StateFlow<com.synthesis.service.worker.TessMastPollingStatus> = _mastWorkManagerStatus.asStateFlow()

    init { refreshWorkManagerStatus() }

    fun triggerMastPollNow() {
        tessMastPollingWorkManager.triggerImmediatePoll(appContext)
        refreshWorkManagerStatus()
        viewModelScope.launch {
            delay(2000)
            refreshWorkManagerStatus()
        }
    }

    fun refreshWorkManagerStatus() {
        viewModelScope.launch {
            _mastWorkManagerStatus.value = kotlinx.coroutines.withContext(Dispatchers.IO) {
                tessMastPollingWorkManager.getPollingStatus(appContext)
            }
        }
    }

    private val _trl9Dossier = MutableStateFlow<com.synthesis.domain.model.flight.FlightReadinessDossier?>(null)
    val trl9Dossier: StateFlow<com.synthesis.domain.model.flight.FlightReadinessDossier?> = _trl9Dossier.asStateFlow()

    private val _isTrl9Running = MutableStateFlow<Boolean>(false)
    val isTrl9Running: StateFlow<Boolean> = _isTrl9Running.asStateFlow()

    fun runTrl9Qualification() {
        if (_isTrl9Running.value) return
        viewModelScope.launch(Dispatchers.Default) {
            _isTrl9Running.value = true
            try {
                val dossier = missionFlightBenchmarkEngine.runFullFlightQualificationSuite()
                _trl9Dossier.value = dossier
            } finally {
                _isTrl9Running.value = false
            }
        }
    }

    fun exportTrl9DossierMarkdown(): String {
        val dossier = _trl9Dossier.value ?: missionFlightBenchmarkEngine.runFullFlightQualificationSuite()
        return flightReadinessDossierExporter.generateMarkdownDossier(dossier)
    }

    fun exportTrl9DossierJson(): String {
        val dossier = _trl9Dossier.value ?: missionFlightBenchmarkEngine.runFullFlightQualificationSuite()
        return flightReadinessDossierExporter.generateJsonDossier(dossier)
    }

    fun scanCustomTicTarget(ticId: String) = runScan(ticId)
    fun scanPresetTarget(candidate: TargetStarCandidate) = runScan(candidate.ticId)
    // SYN-362: Persist the explicitly passed result instead of silently saving UI state
    fun saveCurrentDetectionToDatabase(result: XilonDetectionResult, notes: String? = "Autosaved from scan") {
        viewModelScope.launch {
            val sanitizedSector = xilonRepository.sanitizeSectorForResult(result)
            val sanitizedResult = result.copy(sector = sanitizedSector)
            val current = _uiState.value
            if (current is XilonUiState.Success && current.result === result) {
                _uiState.value = current.copy(result = sanitizedResult)
            }
            xilonRepository.saveDiscovery(sanitizedResult, notes)
        }
    }
    fun updateTicSearchQuery(query: String) = setTicSearchQuery(query)
    fun deleteSavedDiscovery(id: Int) = deleteSaved(id)
    fun deleteSavedDiscovery(id: String) {
        val intId = id.toIntOrNull()
        if (intId != null) deleteSaved(intId)
    }
    fun sendChatMessage(text: String) = askAi(text)

    fun runRawFitsBlsForCurrent(sector: Int? = null, cadenceSeconds: Int? = null) {
        val current = _uiState.value
        val detection = when (current) {
            is XilonUiState.Success -> current.result
            is XilonUiState.Idle -> current.lastResult
            else -> null
        } ?: return
        if (_isFitsBlsRunning.value) return

        val eventRange = if (detection.tceName.startsWith("TCE_"))
            com.synthesis.engine.xilon.tessSectorRange(detection.sector) else null
        val eventSector = eventRange?.let { if (it.first == it.last) it.first else null }
        fitsJob?.cancel()
        vettingJob?.cancel()
        _isRealVettingLoading.value = false
        _realVettingAudit.value = null
        _fitsBlsResult.value = null
        if (eventRange != null && sector != null && sector !in eventRange) {
            _fitsBlsError.value = "TCE / SECTOR_MISMATCH"
            return
        }
        fitsJob = viewModelScope.launch {
            _isFitsBlsRunning.value = true
            try {
                _fitsBlsError.value = null
                val res = tessFitsLightCurveEngine.downloadAndRunBls(
                    ticId = detection.star.ticId,
                    raDeg = detection.star.ra ?: detection.astrometry?.raDeg,
                    decDeg = detection.star.dec ?: detection.astrometry?.decDeg,
                    requestedSector = eventSector ?: sector,
                    requestedCadenceSeconds = cadenceSeconds,
                    searchResiduals = true,
                    allowedSectors = eventRange,
                    preserveNativeSampling = true
                )
                if (!isActive) return@launch
                res.fold(
                    onSuccess = { bls ->
                        if (vettingTic(bls.ticId) != vettingTic(detection.star.ticId) || vettingTic(bls.ticId) == null) {
                            _fitsBlsError.value = "Fișierul FITS nu corespunde țintei selectate."
                            return@launch
                        }
                        _fitsBlsResult.value = bls
                        runRealVetting(detection, bls)
                    },
                    onFailure = { err ->
                        _fitsBlsError.value = err.message ?: "Eroare la descărcarea sau parsarea fișierului FITS."
                    }
                )
            } finally {
                if (isActive) _isFitsBlsRunning.value = false
            }
        }
    }

    fun auditCurrentPixels() {
        val detection = when (val state = _uiState.value) {
            is XilonUiState.Success -> state.result
            is XilonUiState.Idle -> state.lastResult
            else -> null
        } ?: return
        val first = _fitsBlsResult.value ?: return
        if (_isFitsBlsRunning.value || vettingTic(first.ticId) != vettingTic(detection.star.ticId)) return
        fitsJob?.cancel()
        fitsJob = viewModelScope.launch {
            _isFitsBlsRunning.value = true
            try {
                val audit = tessFitsLightCurveEngine.auditPixels(first)
                if (!isActive || _fitsBlsResult.value !== first) return@launch
                val result = first.copy(pixelAudit = audit)
                _realVettingAudit.value = null
                _fitsBlsResult.value = result
                runRealVetting(detection, result)
            } finally {
                if (isActive) _isFitsBlsRunning.value = false
            }
        }
    }

    fun runRealVetting(
        detection: XilonDetectionResult,
        fitsOverride: com.synthesis.engine.xilon.RealFitsBlsResult? = _fitsBlsResult.value
    ) {
        val tic = vettingTic(detection.star.ticId) ?: return
        if (fitsOverride != null && vettingTic(fitsOverride.ticId) != tic) return
        vettingJob?.cancel()
        vettingJob = viewModelScope.launch {
            _isRealVettingLoading.value = true
            try {
                _realVettingAudit.value = null
                val report = if (fitsOverride == null) realVettingEngine.runFullVettingAudit(detection)
                else realVettingEngine.runIndependentVettingAudit(fitsOverride,
                    detection.star.ra ?: detection.astrometry?.raDeg, detection.star.dec ?: detection.astrometry?.decDeg)
                if (!isActive) return@launch
                _realVettingAudit.value = report
            } finally {
                if (isActive) _isRealVettingLoading.value = false
            }
        }
    }

    fun selectSkySurvey(layer: com.synthesis.service.SkySurveyLayer) {
        _activeSkySurvey.value = layer
        val detection = when (val st = _uiState.value) {
            is XilonUiState.Success -> st.result
            is XilonUiState.Idle -> st.lastResult
            else -> null
        } ?: return
        loadSkyCutoutFor(detection, layer)
    }

    private fun loadSkyCutoutFor(
        detection: XilonDetectionResult,
        layer: com.synthesis.service.SkySurveyLayer
    ) {
        val ra = detection.star.ra ?: detection.astrometry?.raDeg ?: return
        val dec = detection.star.dec ?: detection.astrometry?.decDeg ?: return
        skyJob?.cancel()
        skyJob = viewModelScope.launch {
            _isSkyCutoutLoading.value = true
            try {
                _skyCutout.value = null
                val res = realSkyCutoutService.fetchSkyCutout(raDeg = ra, decDeg = dec, survey = layer)
                if (!isActive) return@launch
            res.onSuccess { _skyCutout.value = it }
            } finally {
                if (isActive) _isSkyCutoutLoading.value = false
            }
        }
    }

    private var transitPlannerJob: Job? = null
    private val transitPlannerGeneration = java.util.concurrent.atomic.AtomicLong(0L)

    fun computeUpcomingTransits(latDeg: Double, lonDeg: Double, label: String,
        filter: com.synthesis.engine.exoplanet.TransitPlannerFilter = com.synthesis.engine.exoplanet.TransitPlannerFilter(),
        observerZoneId: String? = null) {
        transitPlannerJob?.cancel()
        val requestGeneration = transitPlannerGeneration.incrementAndGet()
        transitPlannerJob = viewModelScope.launch {
            _isTransitPlannerLoading.value = true
            _transitPlannerError.value = null
            val res = realTransitPlannerEngine.computeUpcomingObservableTransits(
                observerLatDeg = latDeg,
                observerLonDeg = lonDeg,
                observerLabel = label,
                filter = filter,
                observerZoneId = observerZoneId
            )
            if (transitPlannerGeneration.get() != requestGeneration) return@launch
            res.fold(
                onSuccess = { _transitPlannerSnapshot.value = it },
                onFailure = { _transitPlannerError.value = it.message ?: "Nu s-au putut calcula tranziturile." }
            )
            _isTransitPlannerLoading.value = false
        }
    }

    fun exportAndShareVettingFile(context: android.content.Context, sharePdf: Boolean) {
        val detection = when (val st = _uiState.value) {
            is XilonUiState.Success -> st.result
            is XilonUiState.Idle -> st.lastResult
            else -> null
        } ?: return
        val reportSnapshot = _realVettingAudit.value
        val fitsSnapshot = _fitsBlsResult.value
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val bundle = realVettingPdfExporter.exportVettingBundle(
                    context = context,
                    detection = detection,
                    vetting = reportSnapshot,
                    fitsBls = fitsSnapshot
                )
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    if (sharePdf) {
                        realVettingPdfExporter.shareFile(context, bundle.pdfFile, "application/pdf", "Distribuie Fișa Vetting ExoFOP PDF")
                    } else {
                        realVettingPdfExporter.shareFile(context, bundle.csvFile, "text/csv", "Distribuie Datele Vetting CSV")
                    }
                }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        liveStreamJob?.cancel()
        transitPlannerJob?.cancel()
    }
}

sealed class XilonUiState {
    data class Idle(
        val curatedTargets: List<TargetStarCandidate>,
        val lastResult: XilonDetectionResult? = null
    ) : XilonUiState()

    data class Scanning(
        val ticId: String,
        val stage: String,
        val stageIndex: Int,
        val totalStages: Int
    ) : XilonUiState() {
        val targetTicId: String get() = ticId
    }

    data class Success(
        val result: XilonDetectionResult,
        val curatedTargets: List<TargetStarCandidate>
    ) : XilonUiState()

    data class Error(
        val message: String,
        val curatedTargets: List<TargetStarCandidate>,
        val eventChoices: List<MastEventChoice> = emptyList()
    ) : XilonUiState()
}

data class XilonAiChatMessage(
    val sender: String,
    val text: String,
    val isUser: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * SYN-517: Computes local processing throughput in points/second (pct/s) — NOT instrumental photon flux.
 */
fun computeProcessingThroughputPtsPerSec(pointsProcessed: Int, elapsedNs: Long): Long {
    if (pointsProcessed <= 0 || elapsedNs <= 0L) return 0L
    return ((pointsProcessed.toDouble() * 1_000_000_000.0) / elapsedNs.toDouble()).toLong().coerceAtLeast(1L)
}
