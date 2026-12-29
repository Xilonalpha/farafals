package com.synthesis.viewmodel.exoplanet

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.synthesis.data.billing.SubscriptionManager
import com.synthesis.data.local.entity.SynthesizedResearchEntity
import com.synthesis.data.remote.api.ExoplanetArchiveApi
import com.synthesis.data.remote.api.NoaaSwpcApi
import com.synthesis.data.repository.SynthesizedResearchRepository
import com.synthesis.data.repository.exoplanet.AdvancedDiscoveryRepository
import com.synthesis.data.repository.terra.*
import java.time.Instant
import kotlinx.coroutines.CancellationException
import com.synthesis.domain.model.exoplanet.*
import com.synthesis.domain.model.xilon.*
import com.synthesis.engine.cosmology.BigBangCosmologyEngine
import com.synthesis.engine.cosmology.BlackHoleRelativityEngine
import com.synthesis.engine.exoplanet.ExoplanetCandidateFinder
import com.synthesis.engine.physics.AstrophysicsConstants
import com.synthesis.engine.exoplanet.PeriodicTransitAnalysisEngine
import com.synthesis.service.*
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt

data class LiveNoaaSpaceWeatherState(
    val kpIndex: Double? = null,
    val solarWindSpeedKms: Double? = null,
    val goesXrayFluxWm2: String? = null,
    val bulletinCount: Int? = null,
    val statusLabel: String = "Neinterogat (NOAA SWPC)"
)

internal fun AdvancedTab.inputNote(): String? = when (this) {
    AdvancedTab.PLATO_SEISMOLOGY, AdvancedTab.PLATO_ASTEROSEISMOLOGY ->
        "Exemple locale • parametri stelari introduși în model, fără serii noi de observații."
    AdvancedTab.JWST_SPECTRA, AdvancedTab.JWST_SPECTROSCOPY ->
        "Spectre sintetizate local. Verificarea numelui la NASA nu validează spectrul."
    AdvancedTab.SKY_RADAR, AdvancedTab.LIVE_SKY_RADAR ->
        "Predicții din efemeride locale. Verificați ora tranzitului înainte de observare."
    AdvancedTab.DILUTION_RESCUE, AdvancedTab.FALSE_POSITIVE_RESCUE ->
        "Exemple locale de diluție. Acest calcul nu interoghează Gaia DR3."
    AdvancedTab.TECHNOSIGNATURES ->
        "Exemple locale de asimetrie fotometrică. Nu indică o detecție tehnologică."
    AdvancedTab.BIOSIGNATURES, AdvancedTab.EXTRATERRESTRIAL_LIFE ->
        "Repere locale din literatură. Sincronizarea NASA verifică date de catalog, nu existența vieții."
    AdvancedTab.EXOMOON_OCEANS -> "Modele locale de încălzire mareică, fără confirmare observațională."
    AdvancedTab.SPACE_WEATHER -> "Modele locale de ecranare. Datele NOAA sunt afișate separat."
    AdvancedTab.ROMAN_MICROLENSING -> "Model local de microlentilă, fără observații Roman."
    AdvancedTab.BLACK_HOLES, AdvancedTab.BIG_BANG_COSMOLOGY, AdvancedTab.CLIMATE_SIMULATOR ->
        "Calcule de model cu parametri prestabiliți sau editați."
    else -> null
}

data class PublicSpectralBenchmark(
    val benchmarkId: String,
    val targetName: String
)

data class SpectralComparisonResult(
    val candidateName: String = ""
)

class SmartTelescopeSyncService(
    private val onSlewDispatch: (String, Double, Double) -> Unit = { _, _, _ -> }
) {
    fun slewToCoordinates(targetName: String, raHours: Double, decDeg: Double) {
        onSlewDispatch(targetName, raHours, decDeg)
    }
}

@HiltViewModel
class AdvancedDiscoveryViewModel @Inject constructor(
    private val repository: AdvancedDiscoveryRepository,
    val bigBangCosmologyEngine: BigBangCosmologyEngine,
    val blackHoleRelativityEngine: BlackHoleRelativityEngine,
    val arSkyTrackerService: ArSkyTrackerService,
    val telescopeMotorControlService: TelescopeMotorControlService,
    val celestronNexStarDriverService: CelestronNexStarDriverService,
    private val alpacaTelescopeService: AlpacaTelescopeService,
    private val planetarySpectralAnomalyService: PlanetarySpectralAnomalyService,
    private val fitsImageParser: FitsImageParser,
    private val periodicTransitAnalysisEngine: PeriodicTransitAnalysisEngine,
    private val aavsoEtdReportGenerator: AavsoEtdReportGenerator,
    private val agencyReportProtocolService: AgencyReportProtocolService,
    private val noaaSwpcApi: NoaaSwpcApi,
    private val exoplanetArchiveApi: ExoplanetArchiveApi,
    private val exoplanetCandidateFinder: ExoplanetCandidateFinder,
    private val gpsTransitNotifier: GpsTransitNotifier,
    private val synthesizedResearchRepository: SynthesizedResearchRepository,
    val subscriptionManager: SubscriptionManager,
    private val stellarTemplateLibraryService: StellarTemplateLibraryService,
    private val harmonicFits: com.synthesis.engine.xilon.TessFitsLightCurveEngine,
    private val mastBatchSignalReviewer: MastBatchSignalReviewer,
    private val hunterBatchRoster: com.synthesis.service.worker.HunterBatchRoster
) : ViewModel() {

    private val fitsIngestMutex = Mutex()
    private val fitsPhotometryDetector = TelescopeVisionPhotometryEngine(periodicTransitAnalysisEngine)

    val smartTelescopeSyncService = SmartTelescopeSyncService { name, raHours, decDeg ->
        viewModelScope.launch(Dispatchers.IO) {
            val scope = _smartScopeTelemetry.value
            if (!scope.isConnected || scope.model != SmartScopeModel.ASCOM_ALPACA) return@launch
            val accepted = try {
                alpacaTelescopeService.slewToCoordinates(
                    host = scope.ipAddress,
                    port = scope.port,
                    raHours = raHours,
                    decDegrees = decDeg
                )
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            _smartScopeTelemetry.update {
                if (!it.isConnected || it.ipAddress != scope.ipAddress || it.port != scope.port) it else
                    it.copy(
                        targetName = if (accepted) name else it.targetName,
                        targetRa = if (accepted) String.format(Locale.US, "%.4fh", raHours) else it.targetRa,
                        targetDec = if (accepted) String.format(Locale.US, "%+.3f°", decDeg) else it.targetDec,
                        liveLog = (it.liveLog + if (accepted)
                            "GoTo $name: acceptat de driver; mișcarea nu a fost verificată."
                        else "GoTo $name: driverul nu a confirmat comanda.").takeLast(25)
                    )
            }
        }
    }

    private val _selectedTab = MutableStateFlow(AdvancedTab.PLATO_ASTEROSEISMOLOGY)
    val selectedTab: StateFlow<AdvancedTab> = _selectedTab.asStateFlow()

    private val _biosignatures = MutableStateFlow<List<BiosignatureAssessment>>(emptyList())
    val biosignatures: StateFlow<List<BiosignatureAssessment>> = _biosignatures.asStateFlow()

    private val _technosignatures = MutableStateFlow<List<TechnosignatureCandidate>>(emptyList())
    val technosignatures: StateFlow<List<TechnosignatureCandidate>> = _technosignatures.asStateFlow()

    private val _dilutionRescues = MutableStateFlow<List<DilutionRescueCandidate>>(emptyList())
    val dilutionRescues: StateFlow<List<DilutionRescueCandidate>> = _dilutionRescues.asStateFlow()

    private val _harmonicStitches = MutableStateFlow<List<HarmonicStitchCandidate>>(emptyList())
    val harmonicStitches: StateFlow<List<HarmonicStitchCandidate>> = _harmonicStitches.asStateFlow()

    private val _platoTargets = MutableStateFlow<List<PlatoAsteroseismicResult>>(emptyList())
    val platoTargets: StateFlow<List<PlatoAsteroseismicResult>> = _platoTargets.asStateFlow()

    private val _jwstSpectra = MutableStateFlow<List<JwstTransmissionSpectrumResult>>(emptyList())
    val jwstSpectra: StateFlow<List<JwstTransmissionSpectrumResult>> = _jwstSpectra.asStateFlow()

    private val _exomoons = MutableStateFlow<List<ExomoonTidalOceanResult>>(emptyList())
    val exomoons: StateFlow<List<ExomoonTidalOceanResult>> = _exomoons.asStateFlow()

    private val _spaceWeatherAssessments = MutableStateFlow<List<MagnetosphereShieldingResult>>(emptyList())
    val spaceWeatherAssessments: StateFlow<List<MagnetosphereShieldingResult>> = _spaceWeatherAssessments.asStateFlow()

    private val _liveSpaceWeather = MutableStateFlow(LiveNoaaSpaceWeatherState())
    val liveSpaceWeather: StateFlow<LiveNoaaSpaceWeatherState> = _liveSpaceWeather.asStateFlow()

    private val _liveTransits = MutableStateFlow<List<LiveTransitTarget>>(emptyList())
    val liveTransits: StateFlow<List<LiveTransitTarget>> = _liveTransits.asStateFlow()

    private val _climateResult = MutableStateFlow<ClimateSimulationResult?>(null)
    val climateResult: StateFlow<ClimateSimulationResult?> = _climateResult.asStateFlow()

    val isPro: StateFlow<Boolean> = subscriptionManager.isPro
    val hasProAccess: StateFlow<Boolean> = subscriptionManager.hasProAccess
    val remainingTrialSeconds: StateFlow<Long> = subscriptionManager.remainingTrialSeconds

    private val _exportModalContent = MutableStateFlow<String?>(null)
    val exportModalContent: StateFlow<String?> = _exportModalContent.asStateFlow()

    private val _alertSuccessMessage = MutableStateFlow<String?>(null)
    val alertSuccessMessage: StateFlow<String?> = _alertSuccessMessage.asStateFlow()

    // Directly wired to real hardware/driver telemetry
    val mountTelemetry: StateFlow<MountTelemetry> = telescopeMotorControlService.telemetry

    private val _liveSession = MutableStateFlow(LiveObservationSession())
    val liveSession: StateFlow<LiveObservationSession> = _liveSession.asStateFlow()

    private val _smartScopeTelemetry = MutableStateFlow(SmartTelescopeTelemetry())
    val smartScopeTelemetry: StateFlow<SmartTelescopeTelemetry> = _smartScopeTelemetry.asStateFlow()

    private val _telescopeVisionState = MutableStateFlow(TelescopeVisionState())
    val telescopeVisionState: StateFlow<TelescopeVisionState> = _telescopeVisionState.asStateFlow()

    private val _telescopeViewfinderBitmap = MutableStateFlow<android.graphics.Bitmap?>(null)
    val telescopeViewfinderBitmap: StateFlow<android.graphics.Bitmap?> = _telescopeViewfinderBitmap.asStateFlow()

    private val _periodicTransitResult = MutableStateFlow<PeriodicTransitDetectionResult?>(null)
    val periodicTransitResult: StateFlow<PeriodicTransitDetectionResult?> = _periodicTransitResult.asStateFlow()

    private val _exportedPdfFile = MutableStateFlow<String?>(null)
    val exportedPdfFile: StateFlow<String?> = _exportedPdfFile.asStateFlow()

    private val _templates = MutableStateFlow(stellarTemplateLibraryService.getAllTemplates())
    val templates: StateFlow<List<StellarLightCurveTemplate>> = _templates.asStateFlow()

    private val _selectedTemplate = MutableStateFlow(stellarTemplateLibraryService.getAllTemplates().firstOrNull())
    val selectedTemplate: StateFlow<StellarLightCurveTemplate?> = _selectedTemplate.asStateFlow()

    private val _templateMatchScores = MutableStateFlow<List<TemplateMatchScore>>(emptyList())
    val templateMatchScores: StateFlow<List<TemplateMatchScore>> = _templateMatchScores.asStateFlow()

    private val _isTemplateOverlayActive = MutableStateFlow(false)
    val isTemplateOverlayActive: StateFlow<Boolean> = _isTemplateOverlayActive.asStateFlow()

    private val _mastSyncState = MutableStateFlow("IDLE")
    val mastSyncState: StateFlow<String> = _mastSyncState.asStateFlow()

    private val _lastMastResult = MutableStateFlow<String?>(null)
    val lastMastResult: StateFlow<String?> = _lastMastResult.asStateFlow()

    val curatedMastTargets = listOf("TOI-700", "WASP-39 b", "K2-18 b")

    private val _batchJobs = MutableStateFlow<List<MastBatchJob>>(emptyList())
    val batchJobs: StateFlow<List<MastBatchJob>> = _batchJobs.asStateFlow()

    private val _batchSummary = MutableStateFlow(MastBatchQueueSummary())
    val batchSummary: StateFlow<MastBatchQueueSummary> = _batchSummary.asStateFlow()

    private val _isBatchRunning = MutableStateFlow(false)
    val isBatchRunning: StateFlow<Boolean> = _isBatchRunning.asStateFlow()

    private var campaignJob: Job? = null
    private var batchRosterKey: String? = null
    private var batchRosterCursor = 0L
    val batchCampaigns = listOf(
        BatchPresetCampaign("mast_roster", "TESS • Hunter SPOC", "MAST • index verificat • următoarea pagină TIC", emptyList()),
        BatchPresetCampaign("c1", "TESS • Control NASA TAP", "pscomppars • 0.25–2 S⊕ • 0.5–2 R⊕ • ≤40", emptyList()),
        BatchPresetCampaign("multi", "TESS • Sisteme cunoscute N ≥ 2", "pscomppars • sy_pnum ≥ 2 • ≤40", emptyList())
    )

    private val _extraterrestrialTargets = MutableStateFlow<List<ExtraterrestrialTarget>>(emptyList())
    val extraterrestrialTargets: StateFlow<List<ExtraterrestrialTarget>> = _extraterrestrialTargets.asStateFlow()

    private val _activeTelescopeFeeds = MutableStateFlow<List<ActiveTelescopeTelemetry>>(emptyList())
    val activeTelescopeFeeds: StateFlow<List<ActiveTelescopeTelemetry>> = _activeTelescopeFeeds.asStateFlow()

    private val _liveAstrobiologySyncResult = MutableStateFlow(LiveAstrobiologySyncResult())
    val liveAstrobiologySyncResult: StateFlow<LiveAstrobiologySyncResult> = _liveAstrobiologySyncResult.asStateFlow()

    private val _isSyncingAstrobiology = MutableStateFlow(false)
    val isSyncingAstrobiology: StateFlow<Boolean> = _isSyncingAstrobiology.asStateFlow()

    val curatedRetrievedSpectra: StateFlow<List<JwstTransmissionSpectrumResult>> = _jwstSpectra.asStateFlow()

    private val _selectedRetrievedSpectrum = MutableStateFlow<JwstTransmissionSpectrumResult?>(null)
    val selectedRetrievedSpectrum: StateFlow<JwstTransmissionSpectrumResult?> = _selectedRetrievedSpectrum.asStateFlow()

    private val _publicRegistryBenchmarks = MutableStateFlow<List<PublicSpectralBenchmark>>(emptyList())
    val publicRegistryBenchmarks: StateFlow<List<PublicSpectralBenchmark>> = _publicRegistryBenchmarks.asStateFlow()

    private val _selectedBenchmarkId = MutableStateFlow<String?>(null)
    val selectedBenchmarkId: StateFlow<String?> = _selectedBenchmarkId.asStateFlow()

    private val _spectralComparisonResult = MutableStateFlow<PublicRegistryComparisonResult?>(null)
    val spectralComparisonResult: StateFlow<PublicRegistryComparisonResult?> = _spectralComparisonResult.asStateFlow()

    private val _isComparingSpectra = MutableStateFlow(false)
    val isComparingSpectra: StateFlow<Boolean> = _isComparingSpectra.asStateFlow()

    private val _nasaArchiveDisposition = MutableStateFlow<Map<String, Any>>(
        mapOf("isPresentInNasaArchive" to false, "archiveNotes" to "Neinterogat")
    )
    val nasaArchiveDisposition: StateFlow<Map<String, Any>> = _nasaArchiveDisposition.asStateFlow()

    private val _isQueryingNasaArchive = MutableStateFlow(false)
    val isQueryingNasaArchive: StateFlow<Boolean> = _isQueryingNasaArchive.asStateFlow()

    val exportTargetFormat = MutableStateFlow("PDF").asStateFlow()
    val isYear2026 = MutableStateFlow(true).asStateFlow()

    val romanMicrolensingEngine: Any? = null

    init {
        refreshAllEngineData()
    }

    private fun refreshAllEngineData() {
        _biosignatures.value = repository.getCuratedBiosignatures()
        _technosignatures.value = repository.getCuratedTechnosignatures()
        _dilutionRescues.value = repository.getCuratedDilutionRescues()
        // Live harmonic results are populated only by an explicit FITS scan.
        _platoTargets.value = repository.getCuratedPlatoAsteroseismicTargets()
        val spectra = repository.getCuratedJwstSpectra()
        _jwstSpectra.value = spectra
        if (_selectedRetrievedSpectrum.value == null) {
            _selectedRetrievedSpectrum.value = spectra.firstOrNull()
        }
        val benchmarks = planetarySpectralAnomalyService.registry.getAllBenchmarks().map {
            PublicSpectralBenchmark(it.benchmarkId, it.targetName + if (it.primaryTableVerified) "" else " (referință numerică nevalidată)")
        }
        _publicRegistryBenchmarks.value = benchmarks
        if (_selectedBenchmarkId.value == null) {
            _selectedBenchmarkId.value = benchmarks.firstOrNull()?.benchmarkId
        }
        _exomoons.value = repository.getCuratedExomoons()
        _spaceWeatherAssessments.value = repository.getCuratedSpaceWeatherAssessments()
        _liveTransits.value = repository.getCuratedLiveTransits()
        _climateResult.value = repository.simulateClimate("TRAPPIST-1 e", 0.66, 0.0004, 1.0)
        populateRealAstrobiologyTargetsAndArchives()
        fetchLiveSpaceWeather()
    }

    private fun fetchLiveSpaceWeather() {
        viewModelScope.launch {
            val state = withContext(Dispatchers.IO) {
                val now = Instant.now()
                suspend fun <T> readFeed(fetch: suspend () -> T): T? = try {
                    fetch()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                val kp = readFeed { parseTerraKp(noaaSwpcApi.getPlanetaryKpIndex(), now) }
                val wind = readFeed { parseTerraWind(noaaSwpcApi.getRtswSolarWind(), now) }
                val flux = readFeed { parsePrimaryGoesLongBand(noaaSwpcApi.getGoesXrayFlux(), now) }
                val bulletins = readFeed { parseTerraBulletins(noaaSwpcApi.getSpaceWeatherAlerts(), now) }
                LiveNoaaSpaceWeatherState(
                    kpIndex = kp?.value,
                    solarWindSpeedKms = wind?.value,
                    goesXrayFluxWm2 = flux?.value?.let { String.format(Locale.US, "%.2e W/m²", it) },
                    bulletinCount = bulletins?.bulletinCount,
                    statusLabel = if (kp == null && wind == null && flux == null && bulletins == null)
                        "NOAA SWPC indisponibil"
                    else "NOAA SWPC: cele mai recente date disponibile"
                )
            }
            _liveSpaceWeather.value = state
        }
    }

    private fun populateRealAstrobiologyTargetsAndArchives() {
        _activeTelescopeFeeds.value = listOf(
            ActiveTelescopeTelemetry(
                telescopeName = "JWST (NIRSpec / NIRISS)",
                primaryAstrobiologyInstrument = "Spectroscopie Transmisie 0.6–5.3 μm",
                currentTarget = "K2-18 b & WASP-39 b",
                status = "Arhivă Publică STScI MAST (Referință)",
                isLiveConnected = false
            ),
            ActiveTelescopeTelemetry(
                telescopeName = "TESS (NASA GSFC / MIT)",
                primaryAstrobiologyInstrument = "Fotometrie Tranzit Bandă Largă",
                currentTarget = "TOI-700 e & TOI-4633 c",
                status = "Catalog Public TESS (Interogare TAP)",
                isLiveConnected = false
            ),
            ActiveTelescopeTelemetry(
                telescopeName = "Mars 2020 Perseverance",
                primaryAstrobiologyInstrument = "SHERLOC / PIXL / SuperCam",
                currentTarget = "Crater Jezero (Cheyava Falls)",
                status = "Arhivă Științifică NASA PDS",
                isLiveConnected = false
            ),
            ActiveTelescopeTelemetry(
                telescopeName = "NASA Exoplanet Archive",
                primaryAstrobiologyInstrument = "Serviciu ADQL TAP Caltech IPAC",
                currentTarget = "pscomppars • Zona Habitabilă",
                status = "Nesincronizat (Apasă Sincronizează)",
                isLiveConnected = false
            ),
            ActiveTelescopeTelemetry(
                telescopeName = "ESA Gaia DR3",
                primaryAstrobiologyInstrument = "Astrometrie & De-blending G-band",
                currentTarget = "Binaritate & Diluție Fotometrică",
                status = "Catalog Astrometric Public",
                isLiveConnected = false
            )
        )

        _extraterrestrialTargets.value = listOf(
            ExtraterrestrialTarget(
                id = "k2_18_b_jwst",
                targetName = "K2-18 b (Sub-Neptun Hycean Candidat)",
                domain = LifeDetectionDomain.EXTRASOLAR_HABITABLE,
                missionFacility = "JWST NIRISS SOSS + NIRSpec G395H",
                locationOrCoordinates = "Leo • 38.1 pc (124 al) • Teq ≈ 255 K",
                currentColdLevel = ColdLevel.LEVEL_2,
                primaryCandidateSignal = "CH4 (~1%, 5σ) și CO2 (~1%, 3σ) fără NH3 detectabil (Madhusudhan et al. 2023)",
                detectedMolecules = listOf(
                    AtmosphericMolecule("CH4", "Metan", 10000.0, 5.0, isBiosignatureCandidate = false, isTechnosignatureCandidate = false),
                    AtmosphericMolecule("CO2", "Dioxid de Carbon", 10000.0, 3.0, isBiosignatureCandidate = false, isTechnosignatureCandidate = false)
                ),
                scientificExplanation = "Spectrul JWST arată o atmosferă bogată în H2 cu metan și CO2 abundente și lipsa amoniacului, compatibilă cu un potențial ocean sub o atmosferă de hidrogen, dar și cu modele mini-Neptun fierbinți.",
                whyConfirmationsNeeded = "Posibila urmă de DMS/DMDS raportată în datele JWST MIRI rămâne puternic disputată și neconfirmată; reduceri independente (incl. analize NASA) arată zgomot instrumental și explicații abiotice alternative.",
                nextConfirmationStep = "Observații JWST mai profunde cu SNR ridicat și consens între pipeline-uri independente de reducere a datelor MAST.",
                spectralAxisUnit = "μm",
                spectralIntensityUnit = "ppm (Rp/R*)²",
                spectralProvenanceNote = "Profil schematic local; valorile nu sunt verificate față de tabelul primar.",
                spectralDataOrigin = TelemetryDataOrigin.UNSPECIFIED,
                spectralProfile = emptyList(),
                coldSteps = listOf(
                    ColdLevelStep(1, "Mediu Fizic", true, "Insolație ~1.0 S⊕", "Masă 8.6 M⊕, rază 2.61 R⊕ în zona temperată."),
                    ColdLevelStep(2, "Habitabilitate / Compuși", true, "CH4 + CO2 5σ/3σ", "Publicat în ApJL 956, L13 (2023)."),
                    ColdLevelStep(3, "Excludere Abiotică", false, "Nedemonstrat", "Reacțiile fotochimice abiotice și modelele mini-Neptun explică parțial semnalul.")
                ),
                officialNasaSourceDoi = "https://doi.org/10.3847/2041-8213/acf577"
            ),
            ExtraterrestrialTarget(
                id = "mars_cheyava_falls",
                targetName = "Marte • Râpa Cheyava Falls (Crater Jezero)",
                domain = LifeDetectionDomain.SOLAR_SYSTEM_OCEAN,
                missionFacility = "NASA Perseverance (SHERLOC, PIXL, WATSON)",
                locationOrCoordinates = "Neretva Vallis • Sol 1215 (18.4°N, 77.5°E)",
                currentColdLevel = ColdLevel.LEVEL_2,
                primaryCandidateSignal = "Compuși organici de carbon + 'pete de leopard' cu vivianit (fosfat de Fe) și sulfat de calciu",
                detectedMolecules = listOf(
                    AtmosphericMolecule("C-org", "Carbon Organic (G-band)", Double.NaN, Double.NaN, isBiosignatureCandidate = true, isTechnosignatureCandidate = false),
                    AtmosphericMolecule("Fe3(PO4)2", "Vivianit / Redox Fe", Double.NaN, Double.NaN, isBiosignatureCandidate = false, isTechnosignatureCandidate = false)
                ),
                scientificExplanation = "SHERLOC a detectat fluorescență organică în interiorul unei roci cu vinișoare de hematit și halo-uri decolorate bogate în fier și fosfat reduse chimic.",
                whyConfirmationsNeeded = "Reacțiile hidrotermale abiotice sau reducerea chimică non-biologică la temperaturi ridicate pot produce vivianit și minerale similare fără microbi.",
                nextConfirmationStep = "Analiză izotopică și microstructurală pe Pământ a carotei 'Sapphire Canyon' via Mars Sample Return.",
                spectralAxisUnit = "Raman cm⁻¹",
                spectralIntensityUnit = "Raman intensity (a.u.)",
                spectralProvenanceNote = "Profil schematic local; valorile nu sunt verificate față de tabelul primar.",
                spectralDataOrigin = TelemetryDataOrigin.UNSPECIFIED,
                spectralProfile = emptyList(),
                coldSteps = listOf(
                    ColdLevelStep(1, "Potențial De Mediu", true, "Apă lichidă veche", "Sedimente lacustre din Neretva Vallis confirmate."),
                    ColdLevelStep(2, "Biosignatură Potențială", true, "SHERLOC & PIXL (Nature 2025)", "Carota #25 'Sapphire Canyon' colectată pe 21 iulie 2024 și publicată în Nature pe 10 septembrie 2025 (Hurowitz et al., Nature 2025)."),
                    ColdLevelStep(3, "Confirmare Biologică", false, "Necesită izotopi", "Neconfirmat până la analiza laboratorului terestru (Mars Sample Return).")
                ),
                officialNasaSourceDoi = "https://science.nasa.gov/mission/mars-2020-perseverance/"
            ),
            ExtraterrestrialTarget(
                id = "enceladus_plumes",
                targetName = "Enceladus (Satelit Saturn • Jeturi Criovulcanice)",
                domain = LifeDetectionDomain.SOLAR_SYSTEM_OCEAN,
                missionFacility = "NASA/ESA Cassini INMS & CDA (Zbor E21)",
                locationOrCoordinates = "Polul Sud (Tiger Stripes) • Saturn",
                currentColdLevel = ColdLevel.LEVEL_2,
                primaryCandidateSignal = "H2 molecular (0.4–1.4%) + CH4 + CO2 + NH3 + fosfor + compuși organici macromoleculari >200 u",
                detectedMolecules = listOf(
                    AtmosphericMolecule("H2", "Hidrogen Hidrotermal", Double.NaN, Double.NaN, isBiosignatureCandidate = true, isTechnosignatureCandidate = false),
                    AtmosphericMolecule("CH4", "Metan", Double.NaN, Double.NaN, isBiosignatureCandidate = false, isTechnosignatureCandidate = false),
                    AtmosphericMolecule("PO4", "Fosfați dizolvați", Double.NaN, Double.NaN, isBiosignatureCandidate = false, isTechnosignatureCandidate = false)
                ),
                scientificExplanation = "Dezechilibrul chimic H2/CO2 în jeturile oceanului subglaciar indică reacții hidrotermale active pe fundul stâncos, oferind o sursă reală de energie pentru metanogeneză.",
                whyConfirmationsNeeded = "Cassini nu avea spectrometru de masă cu rezoluție izotopică/chiralitate suficientă pentru a separa aminoacizii biologici de sinteza hidrotermală abiotică.",
                nextConfirmationStep = "Misiune viitoare de traversare a jeturilor la viteză redusă (Spectrometrie de masă HR + polarimetrie).",
                spectralAxisUnit = "u (m/z)",
                spectralIntensityUnit = "INMS relative counts (a.u.)",
                spectralProvenanceNote = "Profil schematic local; valorile nu sunt verificate față de tabelul primar.",
                spectralDataOrigin = TelemetryDataOrigin.UNSPECIFIED,
                spectralProfile = emptyList(),
                coldSteps = listOf(
                    ColdLevelStep(1, "Ocean Subglaciar", true, "Confirmare gravimetrică", "Ocean global lichid sub 20–30 km de gheață."),
                    ColdLevelStep(2, "Elemente CHNOPS + H2", true, "Cassini INMS & CDA", "Waite et al. 2017 & Postberg et al. 2023 (Nature)."),
                    ColdLevelStep(3, "Izotopi & Chiralitate", false, "În așteptare", "Necesită misiune nouă cu instrumentație astrobiologică dedicată.")
                ),
                officialNasaSourceDoi = "https://doi.org/10.1038/s41586-023-06143-z"
            ),
            ExtraterrestrialTarget(
                id = "kic_8462852_boyajian",
                targetName = "KIC 8462852 (Steaua lui Boyajian • Anomalie Fotometrică)",
                domain = LifeDetectionDomain.TECHNOSIGNATURE_SETI,
                missionFacility = "NASA Kepler + Las Cumbres + Breakthrough Listen",
                locationOrCoordinates = "Cygnus • 451 pc • F3V",
                currentColdLevel = ColdLevel.LEVEL_1,
                primaryCandidateSignal = "Scăderi fotometrice aperiodice și asimetrice până la 22% (Boyajian et al. 2016)",
                detectedMolecules = emptyList(),
                scientificExplanation = "Observațiile multi-bandă arată o extincție dependentă de lungimea de undă (mai puternică în albastru decât în infraroșu), compatibilă cu nori de praf optic sub-micrometric.",
                whyConfirmationsNeeded = "Lipsesc complet emisiile în infraroșu termic (WISE) și semnalele radio (Green Bank / Allen Telescope Array) așteptate pentru structuri opace artificiale.",
                nextConfirmationStep = "Monitorizare spectro-polarimetrică continuă în timpul viitoarelor episoade de întunecare.",
                spectralAxisUnit = "Zile Kepler",
                spectralIntensityUnit = "Normalized flux (%)",
                spectralProvenanceNote = "Profil schematic local; valorile nu sunt verificate față de tabelul primar.",
                spectralDataOrigin = TelemetryDataOrigin.UNSPECIFIED,
                spectralProfile = emptyList(),
                coldSteps = listOf(
                    ColdLevelStep(1, "Anomalie Confirmată", true, "Date Kepler Q8/Q16", "Publicat în MNRAS 457 (2016)."),
                    ColdLevelStep(2, "Test Tehnosemnătură", false, "Respins preliminar", "Absorbția cromatică favorizează praful natural circumstellar.")
                ),
                officialNasaSourceDoi = "https://doi.org/10.1093/mnras/stw218"
            )
        )
    }

    private val _harmonicStatus = MutableStateFlow("Enter a TIC identifier to scan real FITS data.")
    val harmonicStatus = _harmonicStatus.asStateFlow()
    private var harmonicJob: Job? = null

    fun scanHarmonicTarget(tic: String) {
        harmonicJob?.cancel()
        _harmonicStitches.value = emptyList()
        _harmonicStatus.value = "Scanning MAST FITS..."
        harmonicJob = viewModelScope.launch {
            try {
                val results = repository.scanHarmonicTarget(tic.trim(), harmonicFits)
                _harmonicStitches.value = results
                _harmonicStatus.value = if (results.isEmpty()) "No supported dip pair in the products examined; inconclusive."
                    else "${results.size} observed dip pairs; orbital identity unconfirmed."
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { _harmonicStatus.value = "Scan incomplete: ${e.message ?: "unavailable"}" }
        }
    }

    fun selectTab(tab: AdvancedTab) {
        _selectedTab.value = tab.canonicalModule()
    }

    fun triggerGpsTransitNotification(target: LiveTransitTarget) {
        // SYN-316: Pass validated observer GPS coordinates to GpsTransitNotifier for real local altitude check
        val orientation = arSkyTrackerService.deviceOrientation.value
        val obsLat = if (orientation.hasObserverLocation) orientation.observerLatitude else null
        val obsLon = if (orientation.hasObserverLocation) orientation.observerLongitude else null
        val (_, message) = gpsTransitNotifier.sendGpsTransitAlert(
            target = target,
            userLatitude = obsLat,
            userLongitude = obsLon
        )
        _alertSuccessMessage.value = message
    }

    fun exportTargetFormat(target: Any?, format: String) {
        val transit = target as? LiveTransitTarget ?: return
        _exportModalContent.value = buildString {
            appendLine("# Synthesis Transit Ephemeris Export ($format)")
            appendLine("Target: ${transit.candidateName} (TIC ${transit.ticId})")
            appendLine("RA: ${transit.rightAscension} | Dec: ${transit.declination} (${transit.constellation})")
            val duration = transit.transitDurationHours?.let { String.format(Locale.US, "%.2f h", it) } ?: "unavailable"
            appendLine("Period: ${String.format(Locale.US, "%.6f", transit.periodDays)} d | Duration: $duration")
            appendLine("Ephemeris reference: ${transit.ephemerisReferenceDate}")
            val depth = transit.transitDepthPpm?.let { String.format(Locale.US, "%.1f ppm", it) } ?: "unavailable"
            appendLine("Depth: $depth | Vmag: ${transit.apparentVisualMag ?: "unavailable"}")
            if (transit.timeScale == "BTJD" && transit.nextTransitEpochBtjd != null) {
                appendLine("Predicted Mid-Transit (BTJD, linear ephemeris; approximate observer clock): ${String.format(Locale.US, "%.5f", transit.nextTransitEpochBtjd)}")
            } else {
                appendLine("Predicted Mid-Transit: unavailable (unverified time scale ${transit.timeScale})")
            }
            appendLine(transit.ephemerisUncertaintyNote)
            val countdown = transit.hoursUntilIngress?.let { String.format(Locale.US, "%.2f h", it) } ?: "unavailable"
            appendLine("Hours Until Ingress: $countdown")
        }
    }

    fun updateClimate(planetName: String, insolation: Double, co2: Double, pressure: Double) {
        _climateResult.value = repository.simulateClimate(planetName, insolation, co2, pressure)
    }

    fun refreshActiveModuleData() {
        refreshAllEngineData()
    }

    fun saveCurrentModuleToResearchArchive(moduleName: String = "ALL") {
        saveModuleReferenceToResearchArchive(_selectedTab.value,moduleName)
    }

    private fun saveModuleReferenceToResearchArchive(activeTab:AdvancedTab,moduleName:String) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val summaryText = when (activeTab) {
                AdvancedTab.LIVE_PHOTOMETRY -> {
                    val s = _liveSession.value
                    val targetNote = if (s.sourceIdentity.isUnverifiedVision)
                        "UNVERIFIED_VISION_SOURCE (FITS OBJECT: ${s.sourceIdentity.intendedFitsObject ?: "N/A"}; intended target only)"
                    else s.reportedCandidateName.ifBlank { "Nespecificat" }
                    "Sesiune fotometrică '$targetNote': ${s.dataPoints.size} puncte, adâncime ${if (s.measuredDepthPpm > 0.0) "${String.format(Locale.US, "%.1f", s.measuredDepthPpm)} ppm" else "N/A"}, SNR ${if (s.signalToNoiseRatio > 0.0) "${String.format(Locale.US, "%.2f", s.signalToNoiseRatio)}σ" else "N/A"}."
                }
                AdvancedTab.SKY_RADAR, AdvancedTab.LIVE_SKY_RADAR ->
                    "Predicții din efemeride locale: ${_liveTransits.value.size} (următoarea: ${_liveTransits.value.firstOrNull()?.candidateName ?: "N/A"})."
                AdvancedTab.FALSE_POSITIVE_RESCUE, AdvancedTab.DILUTION_RESCUE ->
                    "Exemple locale de corecție a diluției: ${_dilutionRescues.value.size}."
                AdvancedTab.HARMONIC_STITCHER, AdvancedTab.HARMONIC_STITCH ->
                    "Perechi de scăderi fotometrice analizate: ${_harmonicStitches.value.size}. Aliasuri temporale, fără confirmarea perioadei, fără excluderi sau FAP."
                AdvancedTab.JWST_SPECTROSCOPY, AdvancedTab.JWST_SPECTRA ->
                    "Modele de transmisie JWST: ${_jwstSpectra.value.size}."
                AdvancedTab.PLATO_ASTEROSEISMOLOGY, AdvancedTab.PLATO_SEISMOLOGY -> {
                    val primary = _platoTargets.value.firstOrNull()
                    if (primary != null) {
                        val age = primary.stellarAgeGyr?.let { "~${String.format(Locale.US, "%.1f", it)} Gyr" } ?: "N/A"
                        "Asteroseismologie (${_platoTargets.value.size} ținte Kepler/TESS): ${primary.starName} (M=${String.format(Locale.US, "%.2f", primary.stellarMassSun)} M☉, R=${String.format(Locale.US, "%.2f", primary.stellarRadiusSun)} R☉, vârstă $age)."
                    } else {
                        "Ținte asteroseismice Kepler/TESS (benchmark PLATO): 0."
                    }
                }
                AdvancedTab.EXTRATERRESTRIAL_LIFE, AdvancedTab.BIOSIGNATURES ->
                    "Ținte astrobiologie evaluate: ${_extraterrestrialTargets.value.size}; ținte NASA HZ live: ${_liveAstrobiologySyncResult.value.totalLiveTargetsQueried}."
                AdvancedTab.TECHNOSIGNATURES ->
                    "Exemple de asimetrie fotometrică (fără inferență tehnologică): ${_technosignatures.value.size}."
                AdvancedTab.CLIMATE_SIMULATOR -> {
                    val c = _climateResult.value
                    if (c != null) {
                        val temperature = c.effectiveRadiativeTemperatureK?.let { String.format(Locale.US, "T_eff radiativă=%.1f K", it) }
                            ?: c.meanSurfaceTempC.takeIf { it.isFinite() }?.let { String.format(Locale.US, "T_medie modelată=%.1f °C", it) }
                            ?: "temperatură indisponibilă"
                        "Scenariu climatic euristic (${c.planetName}): ramură internă ${c.climateRegime.name}, $temperature, S=${String.format(Locale.US, "%.2f", c.stellarInsolationSolar)} S⊕, CO₂=${String.format(Locale.US, "%.4f", c.co2LevelBar)} bar."
                    } else {
                        "Simulator climatic 1D pregătit fără rulare activă."
                    }
                }
                AdvancedTab.BIG_BANG_COSMOLOGY -> {
                    "Sinteză de referință FLRW ΛCDM (Planck 2018, z=0; nu scenariul selectat): H₀=${BigBangCosmologyEngine.H0_KM_S_MPC} km/s/Mpc, vârstă curentă ${String.format(Locale.US, "%.2f", bigBangCosmologyEngine.currentUniverseAgeGyr)} Gyr, ${bigBangCosmologyEngine.epochs.size} epoci de referință."
                }
                AdvancedTab.BLACK_HOLES -> {
                    val bhBenchmarks = blackHoleRelativityEngine.getBenchmarkBlackHoles()
                    val bhCount = bhBenchmarks.size
                    val primaryBh = bhBenchmarks.firstOrNull()?.name ?: "Sgr A* / M87*"
                    "Sinteză catalog relativitate generală ($bhCount sisteme de referință, ex. $primaryBh; nu ținta selectată)."
                }
                AdvancedTab.SPACE_WEATHER -> {
                    val swCount = _spaceWeatherAssessments.value.size
                    val noaa = _liveSpaceWeather.value
                    "Protecție magnetosferică: $swCount scenarii evaluate; telemetrie NOAA SWPC: Kp=${noaa.kpIndex ?: "N/A"}, vânt solar=${noaa.solarWindSpeedKms?.toInt() ?: "N/A"} km/s (${noaa.statusLabel})."
                }
                AdvancedTab.ROMAN_MICROLENSING ->
                    "Microlentilă gravitațională OGLE / MOA / KMTNet (simulări morfologice & evaluare sensibilă fără date FITS brute)."
                AdvancedTab.EXOMOON_OCEANS -> {
                    val primaryMoon = _exomoons.value.firstOrNull()
                    if (primaryMoon != null) {
                        "Exoluni & încălzire mareică (${_exomoons.value.size} scenarii): ${primaryMoon.moonName} — regim ${primaryMoon.oceanRegime.title}, flux ${String.format(Locale.US, "%.3f", primaryMoon.tidalHeatFluxWattsM2)} W/m²."
                    } else {
                        "Analiză mareică exoluni: 0 scenarii active."
                    }
                }
                AdvancedTab.TELESCOPE_CONTROL -> {
                    val mt = mountTelemetry.value
                    "Control montură telescop (${mt.protocol.displayName}): ${if (mt.isConnected) "Conectat" else "Deconectat"}, țintă ${mt.targetName ?: "nespecificată"}."
                }
                AdvancedTab.SMART_SCOPE -> {
                    val sc = _smartScopeTelemetry.value
                    "Telescop Smart (${sc.model.label} @ ${sc.ipAddress}:${sc.port}): ${if (sc.isConnected) "Conectat" else "Offline"}, cadre stivuite ${sc.stackedFramesCount}, țintă ${sc.targetName ?: "nespecificată"}."
                }
                AdvancedTab.AR_SKY_CAMERA ->
                    "Cameră Cer AR & aliniere orientare (${arSkyTrackerService.deviceOrientation.value.compassAzimuthDeg.toInt()}° azimut)."
                AdvancedTab.MAST_SYNC ->
                    "Sincronizare NASA/MAST (${_mastSyncState.value}): ${_lastMastResult.value ?: "Niciun rezultat interogat"}."
                AdvancedTab.MAST_BATCH ->
                    "Procesare MAST Batch: ${_batchSummary.value.completedCount}/${_batchSummary.value.totalJobs} finalizate, ${_batchSummary.value.signalsForReview} semnale de verificat."
                AdvancedTab.FITS_SUMMARY, AdvancedTab.TELESCOPE_VISION ->
                    "FITS Vision: ${_telescopeVisionState.value.totalFramesProcessed} cadre analizate; identitatea sursei nu este verificată. FITS OBJECT (țintă intenționată): ${_telescopeVisionState.value.lastLoadedFitsHeader?.targetObject?.ifBlank { "N/A" } ?: "N/A"}."
            }

            val resolvedTargetName = when (activeTab) {
                AdvancedTab.LIVE_PHOTOMETRY -> if (_liveSession.value.sourceIdentity.isUnverifiedVision) "UNVERIFIED_VISION_SOURCE" else _liveSession.value.reportedCandidateName.ifBlank { moduleName }
                AdvancedTab.SKY_RADAR, AdvancedTab.LIVE_SKY_RADAR -> _liveTransits.value.firstOrNull()?.candidateName ?: moduleName
                AdvancedTab.FALSE_POSITIVE_RESCUE, AdvancedTab.DILUTION_RESCUE -> _dilutionRescues.value.firstOrNull()?.candidateName ?: moduleName
                AdvancedTab.HARMONIC_STITCHER, AdvancedTab.HARMONIC_STITCH -> _harmonicStitches.value.firstOrNull()?.candidateName ?: moduleName
                AdvancedTab.JWST_SPECTROSCOPY, AdvancedTab.JWST_SPECTRA -> _selectedRetrievedSpectrum.value?.planetName ?: _jwstSpectra.value.firstOrNull()?.planetName ?: moduleName
                AdvancedTab.PLATO_ASTEROSEISMOLOGY, AdvancedTab.PLATO_SEISMOLOGY -> _platoTargets.value.firstOrNull()?.starName ?: moduleName
                AdvancedTab.CLIMATE_SIMULATOR -> _climateResult.value?.planetName ?: moduleName
                AdvancedTab.BIG_BANG_COSMOLOGY -> "FLRW ΛCDM model reference (z=0)"
                AdvancedTab.BLACK_HOLES -> "Kerr/Schwarzschild benchmark catalogue"
                AdvancedTab.SPACE_WEATHER -> _spaceWeatherAssessments.value.firstOrNull()?.planetName ?: "NOAA SWPC / Magnetosphere"
                AdvancedTab.ROMAN_MICROLENSING -> "OGLE / MOA Microlensing Catalog"
                AdvancedTab.EXOMOON_OCEANS -> _exomoons.value.firstOrNull()?.moonName ?: moduleName
                AdvancedTab.TELESCOPE_CONTROL -> mountTelemetry.value.targetName?.takeIf { it.isNotBlank() } ?: mountTelemetry.value.protocol.displayName
                AdvancedTab.SMART_SCOPE -> _smartScopeTelemetry.value.targetName?.takeIf { it.isNotBlank() } ?: _smartScopeTelemetry.value.model.label
                AdvancedTab.AR_SKY_CAMERA -> "AR Sky Alignment"
                AdvancedTab.EXTRATERRESTRIAL_LIFE ->
                    _liveAstrobiologySyncResult.value.liveQueriedExoplanets.firstOrNull()?.toiId
                        ?: _extraterrestrialTargets.value.firstOrNull()?.targetName
                        ?: moduleName
                AdvancedTab.BIOSIGNATURES -> _biosignatures.value.firstOrNull()?.planetName ?: moduleName
                AdvancedTab.TECHNOSIGNATURES -> _technosignatures.value.firstOrNull()?.candidateName ?: moduleName
                AdvancedTab.MAST_SYNC -> _lastMastResult.value?.substringBefore(":")?.takeIf { it.isNotBlank() } ?: moduleName
                AdvancedTab.MAST_BATCH -> "MAST Batch (${_batchSummary.value.completedCount}/${_batchSummary.value.totalJobs})"
                AdvancedTab.FITS_SUMMARY, AdvancedTab.TELESCOPE_VISION -> "UNVERIFIED_VISION_SOURCE"
            }

            // SYN-236..238: Never conflate SNR, TSM priority metric, or batch completion progress with calibrated confidence
            val resolvedConfidence = 0.0f

            // SYN-239..242: Only mark isVerified=true when an authoritative external archive verification succeeded
            val resolvedVerified = when (activeTab) {
                AdvancedTab.MAST_SYNC -> _mastSyncState.value == "VERIFIED"
                else -> false
            }

            // SYN-243: Derive sourceCount from identifiable contributing datasets rather than hardcoding 1
            val resolvedSources: List<String> = when (activeTab) {
                AdvancedTab.LIVE_PHOTOMETRY ->
                    if (_liveSession.value.dataPoints.isNotEmpty() && _liveSession.value.isRealImportedData) listOf(if (_liveSession.value.archiveDataUri != null) "VERIFIED_TESS_ARCHIVE_PHOTOMETRY" else "USER_IMPORTED_PHOTOMETRY") else emptyList()
                AdvancedTab.SKY_RADAR, AdvancedTab.LIVE_SKY_RADAR ->
                    if (_liveTransits.value.isNotEmpty()) listOf("BUNDLED_EPHEMERIS") else emptyList()
                AdvancedTab.FALSE_POSITIVE_RESCUE, AdvancedTab.DILUTION_RESCUE ->
                    if (_dilutionRescues.value.isNotEmpty()) listOf("BUNDLED_DILUTION_MODEL") else emptyList()
                AdvancedTab.HARMONIC_STITCHER, AdvancedTab.HARMONIC_STITCH ->
                    if (_harmonicStitches.value.isNotEmpty()) listOf("TESS_MULTI_SECTOR") else emptyList()
                AdvancedTab.JWST_SPECTROSCOPY, AdvancedTab.JWST_SPECTRA -> buildList {
                    if (_jwstSpectra.value.isNotEmpty() || _selectedRetrievedSpectrum.value != null) add("JWST_SPECTRAL_MODEL")
                    if (_nasaArchiveDisposition.value?.get("isPresentInNasaArchive") == true) add("NASA_EXOPLANET_ARCHIVE")
                }
                AdvancedTab.PLATO_ASTEROSEISMOLOGY, AdvancedTab.PLATO_SEISMOLOGY ->
                    if (_platoTargets.value.isNotEmpty()) listOf("KEPLER_TESS_ASTEROSEISMOLOGY_SCALING") else emptyList()
                AdvancedTab.CLIMATE_SIMULATOR ->
                    if (_climateResult.value != null) listOf("HEURISTIC_ENERGY_BALANCE_SCENARIO") else emptyList()
                AdvancedTab.BIG_BANG_COSMOLOGY ->
                    listOf("PLANCK_2018_PR4_FLRW_MODEL")
                AdvancedTab.BLACK_HOLES ->
                    if (blackHoleRelativityEngine.getBenchmarkBlackHoles().isNotEmpty()) listOf("EHT_KERR_SCHWARZSCHILD_SOLVER") else emptyList()
                AdvancedTab.SPACE_WEATHER -> buildList {
                    if (_spaceWeatherAssessments.value.isNotEmpty()) add("MAGNETOSPHERE_SHIELDING_MODEL")
                    if (_liveSpaceWeather.value.kpIndex != null || _liveSpaceWeather.value.solarWindSpeedKms != null) add("NOAA_SWPC_LIVE")
                }
                AdvancedTab.ROMAN_MICROLENSING ->
                    listOf("OGLE_MOA_MICROLENSING_MODEL")
                AdvancedTab.EXOMOON_OCEANS ->
                    if (_exomoons.value.isNotEmpty()) listOf("TIDAL_HEATING_EXOMOON_MODEL") else emptyList()
                AdvancedTab.TELESCOPE_CONTROL ->
                    if (mountTelemetry.value.isConnected) listOf("MOUNT_HARDWARE_TELEMETRY") else listOf("MOUNT_CONTROLLER_IDLE")
                AdvancedTab.SMART_SCOPE ->
                    if (_smartScopeTelemetry.value.isConnected) listOf("SMART_SCOPE_NETWORK_API") else emptyList()
                AdvancedTab.AR_SKY_CAMERA ->
                    if (arSkyTrackerService.deviceOrientation.value.hasObserverLocation) listOf("DEVICE_SENSORS_GPS") else listOf("DEVICE_ORIENTATION_SENSORS")
                AdvancedTab.EXTRATERRESTRIAL_LIFE, AdvancedTab.BIOSIGNATURES -> buildList {
                    if (_liveAstrobiologySyncResult.value.totalLiveTargetsQueried > 0) add("NASA_EXOPLANET_ARCHIVE_TAP")
                    if (_extraterrestrialTargets.value.isNotEmpty()) add("LITERATURE_REFERENCE_CATALOG")
                }
                AdvancedTab.TECHNOSIGNATURES ->
                    if (_technosignatures.value.isNotEmpty()) listOf("PHOTOMETRIC_ASYMMETRY_MODEL") else emptyList()
                AdvancedTab.MAST_SYNC ->
                    if (_mastSyncState.value == "FITS_ANALYZED") listOf("NASA_MAST_ARCHIVE") else emptyList()
                AdvancedTab.MAST_BATCH ->
                    if (_batchSummary.value.completedCount > 0) listOf("MAST_TESS_FITS_BATCH") else emptyList()
                AdvancedTab.FITS_SUMMARY, AdvancedTab.TELESCOPE_VISION ->
                    if (_telescopeVisionState.value.totalFramesProcessed > 0) listOf("LOCAL_FITS_FRAMES") else emptyList()
            }

            val observedInputs = resolvedSources.filter { it in setOf(
                "USER_IMPORTED_PHOTOMETRY", "TESS_MULTI_SECTOR", "NASA_EXOPLANET_ARCHIVE",
                "NOAA_SWPC_LIVE", "MOUNT_HARDWARE_TELEMETRY", "SMART_SCOPE_NETWORK_API",
                "DEVICE_SENSORS_GPS", "NASA_EXOPLANET_ARCHIVE_TAP", "NASA_MAST_ARCHIVE",
                "MAST_TESS_FITS_BATCH", "LOCAL_FITS_FRAMES"
            ) }
            val note = if (activeTab == AdvancedTab.LIVE_PHOTOMETRY &&
                _liveSession.value.timeScale == PhotometricTimeScale.SYNTHETIC_BENCHMARK)
                "Model fotometric sintetic." else activeTab.inputNote()
            val documentedSummary = listOfNotNull(note, summaryText).joinToString(" ")
            val safeId = "adv_${activeTab.name.lowercase()}_$now"
            // SYN-244: Serialize structured JSON safely via Gson (full escaping + finite metric fields)
            val payloadMap = linkedMapOf<String, Any?>(
                "module" to moduleName,
                "tab" to activeTab.name,
                "summary" to documentedSummary,
                "saved_at_ms" to now,
                "sources" to observedInputs,
                "models_and_context" to (resolvedSources - observedInputs.toSet()),
                "is_verified" to resolvedVerified
            )
            when (activeTab) {
                AdvancedTab.LIVE_PHOTOMETRY -> {
                    val s = _liveSession.value
                    payloadMap["is_real_imported"] = s.isRealImportedData
                    payloadMap["archive_data_uri"] = s.archiveDataUri
                    payloadMap["observation_origin"] = s.effectivePhotometricOrigin.name
                    payloadMap["source_identity_status"] = s.sourceIdentity.effectiveStatus.name
                    payloadMap["fits_object_intended_target"] = s.sourceIdentity.intendedFitsObject
                    payloadMap["time_origin"] = s.timeOriginNote
                    payloadMap["points_count"] = s.dataPoints.size
                    payloadMap["measured_depth_ppm"] = s.measuredDepthPpm.takeIf { s.isTransitDetected && it.isFinite() && it in 0.0..<1_000_000.0 }
                    payloadMap["snr_sigma"] = s.signalToNoiseRatio.takeIf { s.isTransitDetected && it.isFinite() && it >= 0.0 }
                }
                AdvancedTab.JWST_SPECTROSCOPY, AdvancedTab.JWST_SPECTRA -> {
                    payloadMap["tsm_priority_metric"] = _jwstSpectra.value.firstOrNull()?.transmissionSpectroscopyMetric?.takeIf { it.isFinite() }
                }
                AdvancedTab.PLATO_ASTEROSEISMOLOGY, AdvancedTab.PLATO_SEISMOLOGY -> {
                    val p = _platoTargets.value.firstOrNull()
                    payloadMap["plato_targets_count"] = _platoTargets.value.size
                    payloadMap["primary_star"] = p?.starName
                    payloadMap["stellar_mass_sun"] = p?.stellarMassSun?.takeIf { it.isFinite() }
                    payloadMap["stellar_age_gyr"] = p?.stellarAgeGyr?.takeIf { it.isFinite() }
                    payloadMap["stellar_age_provenance"] = when {
                        p == null -> null
                        p.stellarAgeGyr == null -> "ZAMS_PROXY_OUTSIDE_REPORTABLE_RANGE"
                        else -> "ZAMS_PROXY_NOT_MEASURED"
                    }
                }
                AdvancedTab.CLIMATE_SIMULATOR -> {
                    val c = _climateResult.value
                    payloadMap["planet"] = c?.planetName
                    payloadMap["scenario_regime"] = c?.climateRegime?.name
                    payloadMap["scenario_converged"] = c?.converged
                    payloadMap["observational_result"] = false
                    payloadMap["mean_surface_temp_c"] = c?.meanSurfaceTempC?.takeIf { it.isFinite() }
                    payloadMap["effective_radiative_temperature_k"] = c?.effectiveRadiativeTemperatureK?.takeIf { it.isFinite() }
                    payloadMap["insolation_solar"] = c?.stellarInsolationSolar?.takeIf { it.isFinite() }
                }
                AdvancedTab.BIG_BANG_COSMOLOGY -> {
                    payloadMap["h0_km_s_mpc"] = BigBangCosmologyEngine.H0_KM_S_MPC
                    payloadMap["payload_scope"] = "MODULE_REFERENCE_SUMMARY_NOT_ACTIVE_SCENARIO"
                    payloadMap["reference_redshift_z"] = 0.0
                    payloadMap["present_day_model_age_gyr"] = bigBangCosmologyEngine.currentUniverseAgeGyr.takeIf { it.isFinite() }
                    payloadMap["observational_result"] = false
                    payloadMap["epochs_count"] = bigBangCosmologyEngine.epochs.size
                }
                AdvancedTab.BLACK_HOLES -> {
                    val bhBenchmarks = blackHoleRelativityEngine.getBenchmarkBlackHoles()
                    payloadMap["black_hole_presets_count"] = bhBenchmarks.size
                    payloadMap["payload_scope"] = "MODULE_REFERENCE_SUMMARY_NOT_ACTIVE_SCENARIO"
                    payloadMap["reference_catalogue_names"] = bhBenchmarks.map { it.name }
                    payloadMap["observational_result"] = false
                }
                AdvancedTab.SPACE_WEATHER -> {
                    payloadMap["scenarios_count"] = _spaceWeatherAssessments.value.size
                    payloadMap["exoplanet_scenarios_observational"] = false
                    payloadMap["exoplanet_scenarios"] = _spaceWeatherAssessments.value.map { scenario ->
                        mapOf(
                            "planet" to scenario.planetName,
                            "verdict" to scenario.shieldingVerdict.name,
                            "scenario_input_values" to scenario.scenarioInputValues,
                            "input_provenance" to scenario.assumedScenarioInputsNote,
                            "model_assumptions" to scenario.modelAssumptionsNote,
                            "modeled_exterior_magnetopause_rp" to scenario.exteriorMagnetopauseRp,
                            "interpretation_limit" to scenario.interpretationLimit
                        )
                    }
                    payloadMap["noaa_kp"] = _liveSpaceWeather.value.kpIndex?.takeIf { it.isFinite() }
                    payloadMap["noaa_solar_wind_kms"] = _liveSpaceWeather.value.solarWindSpeedKms?.takeIf { it.isFinite() }
                }
                AdvancedTab.EXOMOON_OCEANS -> {
                    val m = _exomoons.value.firstOrNull()
                    payloadMap["exomoons_count"] = _exomoons.value.size
                    payloadMap["primary_moon"] = m?.moonName
                    payloadMap["tidal_heat_flux_w_m2"] = m?.tidalHeatFluxWattsM2?.takeIf { it.isFinite() }
                }
                AdvancedTab.TELESCOPE_CONTROL -> {
                    val mt = mountTelemetry.value
                    payloadMap["protocol"] = mt.protocol.name
                    payloadMap["is_connected"] = mt.isConnected
                    payloadMap["target"] = mt.targetName
                }
                AdvancedTab.SMART_SCOPE -> {
                    val sc = _smartScopeTelemetry.value
                    payloadMap["model"] = sc.model.name
                    payloadMap["is_connected"] = sc.isConnected
                    payloadMap["stacked_frames"] = sc.stackedFramesCount
                }
                AdvancedTab.ROMAN_MICROLENSING -> {
                    payloadMap["mode"] = "SYNTHETIC_MICROLENSING_MODEL"
                }
                AdvancedTab.MAST_BATCH -> {
                    val b = _batchSummary.value
                    payloadMap["batch_completed"] = b.completedCount
                    payloadMap["batch_total"] = b.totalJobs
                    payloadMap["batch_progress_fraction"] = if (b.totalJobs > 0) b.completedCount.toDouble() / b.totalJobs.toDouble() else null
                }
                AdvancedTab.FITS_SUMMARY, AdvancedTab.TELESCOPE_VISION -> {
                    val tv = _telescopeVisionState.value
                    payloadMap["frames_processed"] = tv.totalFramesProcessed
                    payloadMap["source_identity_status"] = PhotometricSourceIdentityStatus.VISION_SOURCE_UNVERIFIED.name
                    payloadMap["fits_object_intended_target"] = tv.activeTargetObjectName ?: tv.lastLoadedFitsHeader?.targetObject
                    payloadMap["transit_snr_sigma"] = tv.transitSnr.takeIf { it.isFinite() }
                }
                else -> Unit
            }
            val payloadJson = Gson().toJson(payloadMap)
            val entity = SynthesizedResearchEntity(
                id = safeId,
                title = "Raport Laborator: $moduleName",
                targetName = resolvedTargetName,
                researchCategory = activeTab.name,
                summary = documentedSummary,
                synthesizedDataJson = payloadJson,
                confidenceScore = resolvedConfidence,
                sourceCount = observedInputs.size,
                observerNotes = "Salvat direct din modulul $moduleName",
                timestamp = now,
                isVerified = resolvedVerified
            )
            synthesizedResearchRepository.saveResearch(entity)
            _alertSuccessMessage.value = if (activeTab == AdvancedTab.BIG_BANG_COSMOLOGY ||
                activeTab == AdvancedTab.BLACK_HOLES)
                "Sinteza de referință a fost salvată în arhivă, nu scenariul activ."
            else "Sinteza modulului '$moduleName' a fost salvată real în Baza de Date Room!"
        }
    }

    fun saveCurrentModuleToResearchArchive(tab: AdvancedTab) {
        saveModuleReferenceToResearchArchive(tab,tab.title)
    }

    fun triggerLiveNasaAstrobiologySync() {
        viewModelScope.launch {
            _isSyncingAstrobiology.value = true
            try {
                val queryTargets = listOf("K2-18 b", "TRAPPIST-1 e", "WASP-39 b")
                var confirmedHits = 0
                for (t in queryTargets) {
                    val info = planetarySpectralAnomalyService.queryNasaArchiveForTarget(t)
                    if (info.isPresentInNasaArchive) confirmedHits += info.confirmedPlanetsCount
                }

                val adql = "select top 15 ${com.synthesis.data.repository.exoplanet.PS_FIELDS} from pscomppars where pl_insol between 0.25 and 1.8 and pl_rade <= 2.5 and pl_eqt > 0 order by pl_eqt asc"
                val rawHzPlanets = withContext(Dispatchers.IO) {
                    exoplanetArchiveApi.queryConfirmedTable(adql)
                }
                val candidates = exoplanetCandidateFinder.transformConfirmedPlanets(rawHzPlanets)
                _liveAstrobiologySyncResult.value = LiveAstrobiologySyncResult(
                    totalLiveTargetsQueried = candidates.size,
                    statusMessage = "NASA TAP Live (${confirmedHits} planete confirmate în catalog (nu spectre) • ${candidates.size} ținte filtrate din pscomppars)",
                    liveQueriedExoplanets = candidates
                )
                _activeTelescopeFeeds.update { feeds ->
                    feeds.map { feed ->
                        if (feed.telescopeName == "NASA Exoplanet Archive") {
                            feed.copy(
                                isLiveConnected = true,
                                status = "TAP Conectat Live (${candidates.size} ținte filtrate)"
                            )
                        } else feed
                    }
                }
                _alertSuccessMessage.value = "Sincronizare NASA TAP finalizată: ${candidates.size} ținte preluate live după filtrul de flux și rază; locuibilitatea nu este confirmată."
            } catch (e: Exception) {
                _liveAstrobiologySyncResult.update {
                    it.copy(statusMessage = "Eroare sincronizare NASA TAP: ${e.message ?: "rețea indisponibilă"}")
                }
                _alertSuccessMessage.value = "Eroare sincronizare NASA TAP: ${e.message ?: "rețea indisponibilă"}"
            } finally {
                _isSyncingAstrobiology.value = false
            }
        }
    }

    private var batchProcessingJob: Job? = null

    fun startBatchProcessing(options: Any? = null) {
        if (_batchJobs.value.isEmpty()) return
        batchProcessingJob?.cancel()
        batchProcessingJob = viewModelScope.launch(start = kotlinx.coroutines.CoroutineStart.LAZY) {
            _isBatchRunning.value = true
            try {
                val jobIdsToProcess = _batchJobs.value
                    .filter { it.status != MastBatchJobStatus.COMPLETED }
                    .map { it.id }
                for (jobId in jobIdsToProcess) {
                    if (!_isBatchRunning.value) break
                    val currentJob = _batchJobs.value.firstOrNull { it.id == jobId } ?: continue
                    if (currentJob.status == MastBatchJobStatus.COMPLETED) continue
                    _batchJobs.update { list ->
                        list.map {
                            if (it.id == jobId) {
                                it.copy(
                                    status = MastBatchJobStatus.CATALOG_LOOKUP,
                                    progressFraction = 0f,
                                    statusMessage = "TIC / NASA TAP • ${it.targetName}…"
                                )
                            } else it
                        }
                    }
                    updateBatchSummary()
                    var failure = "FITS_UNVERIFIED"
                    val fits = try {
                        if (!currentJob.mission.equals("TESS", true)) {
                            val archive = planetarySpectralAnomalyService.queryNasaArchiveForTarget(currentJob.targetName)
                            error("${archive.archiveNotes} • ${currentJob.mission} FITS_UNVERIFIED")
                        }
                        val tic = resolveTessTic(currentJob.targetName) ?: error("TIC_UNRESOLVED")
                        if (_batchJobs.value.none { it.id == jobId }) continue
                        _batchJobs.update { jobs -> jobs.map {
                            if (it.id == jobId) it.copy(status = MastBatchJobStatus.DOWNLOADING,
                                statusMessage = "TIC $tic • MAST FITS / BLS") else it
                        } }
                        harmonicFits.downloadAndRunBls(tic, requestedSector = currentJob.requestedSpoCSector,
                            requestedCadenceSeconds = currentJob.requestedSpoCSector?.let { 120 },
                            searchResiduals = true, preserveNativeSampling = true).getOrThrow()
                    } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: Exception) {
                        failure = e.message ?: failure
                        null
                    }
                    if (!_isBatchRunning.value || batchProcessingJob != coroutineContext[Job]) break
                    val reviews = if (fits != null) {
                        _batchJobs.update { jobs -> jobs.map {
                            if (it.id == jobId) it.copy(status = MastBatchJobStatus.ANALYZING,
                                statusMessage = "Exo.MAST TCE / NASA TAP") else it
                        } }
                        updateBatchSummary()
                        mastBatchSignalReviewer.review(fits)
                    } else emptyList()
                    if (!_isBatchRunning.value || batchProcessingJob != coroutineContext[Job]) break
                    val preview = fits?.cadences?.let { rows ->
                        // Actual observations only, evenly spaced indices for bounded queue memory.
                        rows.filterIndexed { index, _ -> index % ((rows.size + 999) / 1000).coerceAtLeast(1) == 0 }
                            .map { it.btjd to it.detrendedFlux }
                    }.orEmpty()
                    _batchJobs.update { jobs -> jobs.map { job ->
                        when {
                            job.id != jobId -> job
                            fits == null -> job.copy(status = MastBatchJobStatus.FAILED,
                                statusMessage = failure, progressFraction = 0f)
                            else -> job.copy(status = MastBatchJobStatus.COMPLETED,
                                progressFraction = 1f, sectorOrQuarter = fits.sectorLabel,
                                statusMessage = "${fits.dataUri} • ${fits.detectionStatus}",
                                hasLightCurveProduct = true, measuredCadences = fits.validCadences,
                                previewBtjdFlux = preview, signalReviews = reviews,
                                fluxColumnUsed = fits.fluxColumnUsed, fitsSha256 = fits.fitsSha256,
                                blsSde = fits.blsSde.takeIf { it.isFinite() },
                                candidatePeriodDays = fits.bestPeriodDays.takeIf { fits.hasUsableTransit },
                                candidateDepthPpm = fits.transitDepthPpm.takeIf { fits.hasUsableTransit })
                        }
                    } }
                    updateBatchSummary()
                }
            } finally {
                if (batchProcessingJob == coroutineContext[Job]) _isBatchRunning.value = false
            }
        }
        batchProcessingJob?.start()
    }

    fun pauseBatchProcessing() {
        _isBatchRunning.value = false
        batchProcessingJob?.cancel()
        batchProcessingJob = null
        _batchJobs.update { jobs -> jobs.map {
            if (it.status in setOf(MastBatchJobStatus.CATALOG_LOOKUP, MastBatchJobStatus.DOWNLOADING,
                    MastBatchJobStatus.ANALYZING)) it.copy(status = MastBatchJobStatus.QUEUED,
                statusMessage = "Pauză") else it
        } }
        updateBatchSummary()
    }

    fun enqueueBatchCampaign(campaign: BatchPresetCampaign) {
        campaignJob?.cancel()
        campaignJob = viewModelScope.launch {
            try {
                if (campaign.id == "mast_roster") {
                    val page = withContext(Dispatchers.IO) { hunterBatchRoster.page(batchRosterKey, batchRosterCursor, 40) }
                    val prior = _batchJobs.value.mapTo(hashSetOf()) { it.targetName to it.requestedSpoCSector }
                    val incoming = page.ids.filterNot { ("TIC $it" to page.discoverySector) in prior }.map { tic ->
                        MastBatchJob(id = "spoc_${page.discoverySector}_${tic}_${System.currentTimeMillis()}",
                            targetName = "TIC $tic", requestedSpoCSector = page.discoverySector,
                            verifiedRosterKey = page.rosterKey)
                    }
                    _batchJobs.update { it + incoming }
                    batchRosterKey = page.rosterKey
                    batchRosterCursor = page.nextAfter
                    updateBatchSummary()
                    _alertSuccessMessage.value = "Hunter SPOC S${page.discoverySector} • +${incoming.size}" +
                        if (page.hasMore) " • selectează din nou pentru pagina următoare" else " • index selectat parcurs"
                    return@launch
                }
                val query = when (campaign.id) {
                    "c1" -> "select top 40 pl_name,hostname,tic_id from pscomppars where tic_id is not null and pl_insol between 0.25 and 2 and pl_rade between 0.5 and 2 order by pl_name"
                    "multi" -> "select top 40 pl_name,hostname,tic_id from pscomppars where tic_id is not null and sy_pnum >= 2 order by pl_name"
                    else -> error("UNKNOWN_CAMPAIGN")
                }
                val targets = exoplanetArchiveApi.queryConfirmedTable(query).mapNotNull { row ->
                    row.ticId?.trim()?.removePrefix("TIC ")?.trim()?.toLongOrNull()?.takeIf { it > 0 }
                }.distinct().map { "TIC $it" }
                if (targets.isEmpty()) error("NO_TIC")
                val queued = _batchJobs.value.map { it.targetName }.toSet()
                val added = targets.filterNot { it in queued }
                enqueueBulkByText(added.joinToString(","), "TESS")
                _alertSuccessMessage.value = "NASA TAP • +${added.size} TIC"
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { _alertSuccessMessage.value = "NASA TAP • ${e.message}" }
        }
    }

    fun enqueueBulkByText(text: String, label: String) {
        val targets = text.split(',', '\n', ';').map { it.trim() }.filter { it.isNotEmpty() }
        val added = targets.mapIndexed { idx, target ->
            MastBatchJob(
                id = "job_${target}_${System.currentTimeMillis()}_$idx",
                targetName = target,
                mission = label.ifBlank { "TESS" },
                status = MastBatchJobStatus.QUEUED
            )
        }
        _batchJobs.update { it + added }
        updateBatchSummary()
    }

    fun cancelBatchJob(id: String) {
        _batchJobs.update { list -> list.filterNot { it.id == id } }
        updateBatchSummary()
    }

    fun clearBatchQueue() {
        campaignJob?.cancel()
        _isBatchRunning.value = false
        batchProcessingJob?.cancel()
        batchProcessingJob = null
        _batchJobs.value = emptyList()
        updateBatchSummary()
    }

    fun retryFailedBatchJobs() {
        _batchJobs.update { list ->
            list.map { if (it.status == MastBatchJobStatus.FAILED) it.copy(status = MastBatchJobStatus.QUEUED) else it }
        }
        updateBatchSummary()
    }

    fun inspectBatchJobInLightCurve(job: MastBatchJob) {
        if (!job.hasLightCurveProduct) {
            val msg = "Nu există produs FITS / curbă de lumină încărcată pentru ${job.targetName}."
            _lastMastResult.value = msg
            _alertSuccessMessage.value = msg
            return
        }
        _lastMastResult.value = "${job.targetName}: ${job.statusMessage}"
    }

    private fun updateBatchSummary() {
        val jobs = _batchJobs.value
        _batchSummary.value = MastBatchQueueSummary(
            totalJobs = jobs.size,
            totalPhotometricPointsAnalyzed = jobs.sumOf { it.measuredCadences.toLong() },
            queuedCount = jobs.count { it.status == MastBatchJobStatus.QUEUED },
            inProgressCount = jobs.count {
                it.status == MastBatchJobStatus.CATALOG_LOOKUP ||
                    it.status == MastBatchJobStatus.DOWNLOADING ||
                    it.status == MastBatchJobStatus.ANALYZING
            },
            completedCount = jobs.count { it.status == MastBatchJobStatus.COMPLETED },
            failedCount = jobs.count { it.status == MastBatchJobStatus.FAILED },
            candidatesDiscoveredCount = jobs.count { it.isCandidateDiscovered },
            signalsForReview = jobs.sumOf { job -> job.signalReviews.count { it.status.requiresReview } },
            redetectedSignals = jobs.sumOf { job -> job.signalReviews.count { !it.status.requiresReview } }
        )
    }

    fun selectStellarTemplate(template: StellarLightCurveTemplate) {
        _selectedTemplate.value = template
    }

    fun toggleTemplateOverlay() {
        _isTemplateOverlayActive.update { !it }
    }

    fun runStellarTemplateFit() {
        val points = _liveSession.value.dataPoints
        if (points.size < 10) {
            _alertSuccessMessage.value = "Încarcă cel puțin 10 puncte fotometrice reale pentru analiza de potrivire."
            return
        }
        viewModelScope.launch(Dispatchers.Default) {
            val bls = _periodicTransitResult.value
            val scores = stellarTemplateLibraryService.matchObservedLightCurve(
                points = points,
                periodDays = bls?.detectedPeriodDays?.takeIf { it > 0.0 },
                durationHours = bls?.transitDurationHours?.takeIf { it > 0.0 }
            )
            _templateMatchScores.value = scores
            scores.firstOrNull { it.isBestMatch }?.let { best ->
                best.template?.let { _selectedTemplate.value = it }
                _isTemplateOverlayActive.value = true
                val label = best.template?.name ?: best.templateName
                _alertSuccessMessage.value = "Potrivire șablon: $label (${String.format(Locale.US, "%.1f", best.confidencePercent)}%, χ²_red=${String.format(Locale.US, "%.2f", best.reducedChiSquared)})."
            }
        }
    }

    private var mastSyncJob: Job? = null

    private suspend fun resolveTessTic(target: String): String? {
        val name = target.trim()
        Regex("(?i)^(?:TIC\\s+)?([0-9]+)$").matchEntire(name)?.let { return it.groupValues[1] }
        val safe = name.replace("'", "''")
        val rows = exoplanetArchiveApi.queryConfirmedTable("select pl_name,hostname,tic_id from pscomppars where pl_name='$safe' or hostname='$safe'")
        val ids = rows.mapNotNull { it.ticId?.trim()?.removePrefix("TIC ")?.trim()?.takeIf { id -> id.matches(Regex("[0-9]+")) } }.distinct()
        return ids.singleOrNull()
    }

    fun syncMastData(target: String, sector: String, cadence: String) {
        mastSyncJob?.cancel()
        mastSyncJob = viewModelScope.launch {
            _mastSyncState.value = "SYNCING"
            _lastMastResult.value = null
            try {
                val requested = sector.takeUnless { it.equals("All", true) || it.isBlank() }?.let {
                    com.synthesis.engine.xilon.singleTessSector(it) ?: error("INVALID_SECTOR")
                }
                val seconds = when (cadence.trim().lowercase()) {
                    "", "auto" -> null
                    "2min" -> 120
                    else -> cadence.removeSuffix("s").trim().toIntOrNull()?.takeIf { it > 0 }
                        ?: error("INVALID_TIMEDEL")
                }
                val tic = resolveTessTic(target) ?: error("TIC_UNRESOLVED")
                val fits = harmonicFits.downloadAndRunBls(tic, requestedSector = requested,
                    requestedCadenceSeconds = seconds).getOrThrow()
                _mastSyncState.value = "FITS_ANALYZED"
                _lastMastResult.value = "TIC $tic • ${fits.dataUri} • ${fits.sectorLabel} • TIMEDEL = ${fits.nativeCadenceSeconds ?: "?"} s • Δt₅₀ (BLS) = " +
                    "${fits.analyzedMedianSpacingSeconds?.let { String.format(Locale.US, "%.1f", it) } ?: "N/A"} s • " +
                    "N = ${fits.validCadences} • ${fits.detectionStatus}"
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) {
                _mastSyncState.value = "ERROR"
                _lastMastResult.value = e.message ?: "Archive query incomplete"
            }
        }
    }

    fun startTelescopeVision(source: TelescopeCameraSource = TelescopeCameraSource.PHONE_EYEPIECE_CAMERA) {
        // SYN-457: Arm pipeline honestly without claiming live capture until a real frame source confirms frames.
        _telescopeVisionState.update {
            it.copy(
                isRunning = false,
                isArmedAwaitingFrames = true,
                hasActiveFrameSource = false,
                fps = 0f,
                source = source,
                statusMessage = "Pipeline armat (${source.label}) — în așteptarea primului cadru confirmat de la cameră/stream sau import FITS."
            )
        }
    }

    fun stopTelescopeVision() {
        _telescopeVisionState.update {
            it.copy(
                isRunning = false,
                isArmedAwaitingFrames = false,
                hasActiveFrameSource = false,
                fps = 0f,
                statusMessage = "Achiziție cadre oprită."
            )
        }
    }

    fun resetTelescopeVisionPhotometry() {
        _telescopeVisionState.value = TelescopeVisionState()
    }

    fun selectTelescopeVisionStar(x: Float, y: Float, isTarget: Boolean = true) {
        // SYN-459: Select ONLY the single closest star within 20 px; when assigning target, deselect any prior target.
        _telescopeVisionState.update { state ->
            val nearestStar = state.detectedStars
                .map { star -> star to sqrt((star.x - x).pow(2) + (star.y - y).pow(2)) }
                .filter { (_, dist) -> dist <= 20f }
                .minByOrNull { (_, dist) -> dist }
                ?.first ?: return@update state

            val updated = state.detectedStars.map { star ->
                when {
                    star.id == nearestStar.id && isTarget -> star.copy(isTarget = true, isComparison = false)
                    star.id == nearestStar.id && !isTarget -> star.copy(isTarget = false, isComparison = !star.isComparison)
                    isTarget && star.isTarget -> star.copy(isTarget = false)
                    else -> star
                }
            }
            state.copy(
                detectedStars = updated,
                targetStar = updated.firstOrNull { it.isTarget },
                photometrySamples = if (isTarget && state.targetStar?.id != nearestStar.id) emptyList() else state.photometrySamples,
                comparisonStars = updated.filter { it.isComparison }
            )
        }
    }

    fun ingestTelescopeFitsBytes(bytes: ByteArray) {
        viewModelScope.launch(Dispatchers.Default) {
            ingestTelescopeFitsBytesSuspending(bytes)
        }
    }

    /**
     * SYN-458, SYN-460, SYN-461, SYN-463: Serialized FITS ingest with star centroid targeting,
     * OBJECT identity isolation, full-series baseline renormalization, and chronological BJD ordering.
     */
    internal suspend fun ingestTelescopeFitsBytesSuspending(bytes: ByteArray) =
        ingestTelescopeFits { fitsImageParser.parseFitsImage(bytes, applySnrFilter = false) }

    internal suspend fun ingestTelescopeFitsFileSuspending(file: java.io.File) =
        ingestTelescopeFits { fitsImageParser.parseFitsImage(file, applySnrFilter = false) }

    private suspend fun ingestTelescopeFits(readImage: () -> com.synthesis.service.FitsImageData) {
        fitsIngestMutex.withLock {
            try {
                val image = readImage()
                val meta = image.metadata
                val state = _telescopeVisionState.value

                // SYN-461: Reject/isolate frames belonging to a different FITS OBJECT target
                val incomingObject = meta.targetObject.trim()
                val activeObject = state.activeTargetObjectName?.trim()?.takeIf { it.isNotEmpty() }
                if (activeObject != null && incomingObject.isNotEmpty() && !activeObject.equals(incomingObject, ignoreCase = true)) {
                    _telescopeVisionState.update {
                        it.copy(
                            statusMessage = "Cadru FITS respins: OBJECT='$incomingObject' diferă de ținta sesiunii active '$activeObject'. Resetați curba pentru o sesiune nouă."
                        )
                    }
                    return@withLock
                }

                // SYN-458: Use validated targetStar selection or detected star centroid instead of blindly measuring frame center
                val detected = fitsPhotometryDetector.detectStars(
                    pixels = image.pixels,
                    width = meta.width,
                    height = meta.height,
                    sigmaThreshold = state.snrFilterThreshold
                )
                // The selected comparison ensemble is not equivalent to raw
                // target photometry. Field registration/identity preservation
                // is not yet validated across FITS frames. Preserve the
                // existing curve instead of silently appending raw flux.
                if (state.comparisonStars.isNotEmpty()) {
                    _telescopeVisionState.update {
                        it.copy(statusMessage = "Fotometria diferențială FITS necesită aliniere validată; cadrele existente rămân păstrate. Pentru flux brut, deselectați stelele de comparație.")
                    }
                    return@withLock
                }
                val existingTarget = state.targetStar?.takeIf {
                    it.x.isFinite() && it.y.isFinite() &&
                        it.x >= 0f && it.x < meta.width &&
                        it.y >= 0f && it.y < meta.height
                }
                val trackedTarget = existingTarget?.let { prev ->
                    fitsPhotometryDetector.trackStarCentroid(
                        previousStar = prev,
                        pixels = image.pixels,
                        width = meta.width,
                        height = meta.height,
                        searchRadiusPix = 15f
                    )
                }
                val chosenStar = trackedTarget
                if (chosenStar == null) {
                    _telescopeVisionState.update { it.copy(detectedStars = detected, statusMessage = "Selectați explicit steaua țintă; dacă urmărirea a eșuat, selectați din nou ținta.") }
                    return@withLock
                }
                val cx = chosenStar.x
                val cy = chosenStar.y
                val usedCenterFallback = false

                val updatedDetectedStars = if (detected.isNotEmpty()) {
                    val targetId = chosenStar.id
                    detected.map { s ->
                        if (s.id == targetId) s.copy(isTarget = true, isComparison = false) else s
                    }
                } else {
                    state.detectedStars
                }
                val resolvedTargetStar = chosenStar.copy(isTarget = true, isComparison = false)

                val ap = fitsImageParser.computeAperturePhotometry(
                    imageData = image,
                    targetX = cx,
                    targetY = cy,
                    apRadius = state.apertureRadiusPix,
                    skyInRadius = state.skyInnerRadiusPix,
                    skyOutRadius = state.skyOuterRadiusPix
                )
                // Compute real MAD sky noise across frame pixels
                val samplePix = if (image.pixels.size > 4096) {
                    val step = image.pixels.size / 4096
                    (0 until image.pixels.size step step).map { image.pixels[it].toDouble() }.sorted()
                } else {
                    image.pixels.map { it.toDouble() }.sorted()
                }
                val med = if (samplePix.isNotEmpty()) samplePix[samplePix.size / 2] else 0.0
                val mad = if (samplePix.isNotEmpty()) {
                    val devs = samplePix.map { abs(it - med) }.sorted()
                    1.4826 * devs[devs.size / 2]
                } else 0.0

                val nowMs = System.currentTimeMillis()
                val parsedFitsJdTt = parseFitsMidExposureJdTt(meta)
                val bjdNow = parsedFitsJdTt ?: Double.NaN
                val computedFluxErrNullable = if (ap.isSnrCalibrated && ap.signalToNoiseRatio.isFinite() && ap.signalToNoiseRatio > 0.0) {
                    ap.netSourceFlux / ap.signalToNoiseRatio
                } else {
                    null
                }

                val provisionalSample = FramePhotometrySample(
                    frameIndex = state.totalFramesProcessed + 1,
                    timestampMs = nowMs,
                    timeMinutes = state.totalFramesProcessed.toDouble(),
                    bjd = bjdNow,
                    targetFlux = ap.netSourceFlux,
                    comparisonFlux = 0.0,
                    relativeFlux = ap.netSourceFlux,
                    normalizedFlux = Double.NaN,
                    fluxError = computedFluxErrNullable ?: Double.NaN,
                    targetX = cx,
                    targetY = cy,
                    driftXPix = Float.NaN,
                    driftYPix = Float.NaN,
                    seeingFwhmPix = resolvedTargetStar?.fwhmPix ?: Float.NaN,
                    skyBackgroundAdu = ap.skyBackgroundPerPix,
                    fluxErrorNullable = computedFluxErrNullable,
                    driftMeasured = false,
                    seeingMeasured = resolvedTargetStar?.fwhmPix?.let { it.isFinite() && it > 0f } == true,
                    hasAbsoluteEpoch = parsedFitsJdTt != null,
                    isNormalizedFluxValid = false
                )

                // SYN-463: Sort chronologically by valid BJD when all frames have absolute epochs
                if (parsedFitsJdTt != null && state.photometrySamples.any { it.hasAbsoluteEpoch && it.bjd == parsedFitsJdTt }) {
                    _telescopeVisionState.update { it.copy(statusMessage = "Epocă FITS duplicată; cadrul nu a fost adăugat.") }
                    return@withLock
                }
                val combinedRaw = state.photometrySamples + provisionalSample
                val allHaveAbsoluteEpoch = combinedRaw.all { it.hasAbsoluteEpoch && it.bjd > 2_400_000.0 }
                val ordered = if (allHaveAbsoluteEpoch) {
                    val sorted = combinedRaw.sortedBy { it.bjd }
                    val t0 = sorted.first().bjd
                    sorted.mapIndexed { idx, s ->
                        s.copy(
                            frameIndex = (idx + 1).toLong(),
                            timeMinutes = (s.bjd - t0) * 1440.0
                        )
                    }
                } else {
                    combinedRaw.mapIndexed { idx, s ->
                        s.copy(
                            frameIndex = (idx + 1).toLong(),
                            timeMinutes = idx.toDouble()
                        )
                    }
                }

                // SYN-460: Renormalize the ENTIRE series against one unified median baseline
                val renormalized = renormalizePhotometrySamples(ordered)
                val uncalibratedCount = renormalized.count { !it.hasAbsoluteEpoch }

                val snrStatus = if (ap.isSnrCalibrated && ap.signalToNoiseRatio.isFinite()) {
                    "SNR=${String.format(Locale.US, "%.1f", ap.signalToNoiseRatio)}"
                } else {
                    "SNR=N/A (lipsă GAIN/RDNOISE)"
                }
                val centroidNote = if (usedCenterFallback) {
                    "centroid=centru (nicio stea detectată)"
                } else {
                    "centroid=(${String.format(Locale.US, "%.1f", cx)}, ${String.format(Locale.US, "%.1f", cy)})"
                }

                _telescopeVisionState.update {
                    if (it.comparisonStars.isNotEmpty() || it.targetStar != state.targetStar ||
                        it.photometrySamples != state.photometrySamples || it.apertureRadiusPix != state.apertureRadiusPix ||
                        it.skyInnerRadiusPix != state.skyInnerRadiusPix || it.skyOuterRadiusPix != state.skyOuterRadiusPix) {
                        return@update it.copy(statusMessage = "Selecția fotometrică s-a modificat; cadrul nu a fost adăugat la seria existentă.")
                    }
                    it.copy(
                        frameWidth = meta.width,
                        frameHeight = meta.height,
                        exposureTimeMs = meta.expTimeSeconds * 1000.0,
                        detectedStars = updatedDetectedStars,
                        targetStar = resolvedTargetStar,
                        totalFramesProcessed = renormalized.size.toLong(),
                        photometrySamples = renormalized,
                        lastLoadedFitsHeader = meta,
                        activeTargetObjectName = activeObject ?: incomingObject.ifEmpty { null },
                        uncalibratedEpochFrameCount = uncalibratedCount,
                        atmosphericNoiseSigmaMad = mad.toFloat(),
                        statusMessage = "FITS ${meta.width}x${meta.height} (BITPIX=${meta.bitPix}) analizat: $centroidNote, $snrStatus, MAD=${String.format(Locale.US, "%.1f", mad)} ADU"
                    )
                }
            } catch (e: Exception) {
                _telescopeVisionState.update {
                    it.copy(statusMessage = "Eroare parsare FITS: ${e.message ?: "format invalid"}")
                }
            }
        }
    }

    fun updateTelescopeApertureRadii(r1: Float, r2: Float, r3: Float) {
        _telescopeVisionState.update {
            it.copy(
                apertureRadiusPix = r1.coerceAtLeast(1.5f),
                skyInnerRadiusPix = r2.coerceAtLeast(r1 + 2f),
                skyOuterRadiusPix = r3.coerceAtLeast(r2 + 2f)
            )
        }
    }

    fun transferVisionDataToOfficialSession() {
        val state = _telescopeVisionState.value
        val samples = state.photometrySamples
            .filter { it.relativeFlux.isFinite() && it.relativeFlux > 0.0 }
        if (samples.isEmpty()) {
            _alertSuccessMessage.value = "Nu există cadre fotometrice valide (flux > 0) de transferat."
            return
        }
        val baseFlux = samples.map { it.relativeFlux }.sorted().let { it[it.size / 2] }
        // SYN-462: Require ALL frames to have valid absolute epochs before claiming JD_TT_APPROX;
        // never assign JD_TT_APPROX to a mixed series containing bjd == 0.0 frames.
        val allHaveAbsoluteEpoch = samples.all { it.hasAbsoluteEpoch && it.bjd > 2_400_000.0 }
        val anyHasAbsoluteEpoch = samples.any { it.hasAbsoluteEpoch && it.bjd > 2_400_000.0 }
        if (!allHaveAbsoluteEpoch || samples.map { it.isDifferentialMode }.distinct().size != 1) {
            _alertSuccessMessage.value = "Transferul necesită epoci observaționale valide și un singur mod fotometric. Cadrele originale sunt păstrate."
            return
        }

        val pts = samples.mapIndexed { idx, it ->
            PhotometricDataPoint(
                minuteOffset = (it.bjd - samples.minOf { sample -> sample.bjd }) * 1440.0,
                bjdTime = if (it.hasAbsoluteEpoch && it.bjd > 2_400_000.0) it.bjd else 0.0,
                relativeFlux = it.relativeFlux / baseFlux,
                fluxError = it.fluxErrorNullable?.let { error -> error / baseFlux } ?: Double.NaN
            )
        }
        val header = state.lastLoadedFitsHeader
        // The selected pixel source is not tied to a verified sky position. Keep the
        // intended FITS OBJECT as provenance only, never as the measured host.
        val sourceIdentity = PhotometricSourceIdentity.fromVision(state.activeTargetObjectName, header?.targetObject)
        val hasFitsObservationTime = header?.let { parseFitsMidExposureJdTt(it) != null } == true
        val missingEpochCount = samples.count { !it.hasAbsoluteEpoch || it.bjd <= 2_400_000.0 }
        updateSessionWithPhotometry(
            points = pts,
            targetName = "",
            hostStar = "",
            sourceIdentity = sourceIdentity,
            isRealData = true,
            timeScale = if (allHaveAbsoluteEpoch) PhotometricTimeScale.JD_TT_APPROX else PhotometricTimeScale.RELATIVE_MINUTES,
            // Last FITS header can establish a TESS marker, never ownership of the complete frame series.
            photometricOrigin = if (header?.telescope?.trim()?.equals("TESS", ignoreCase = true) == true)
                PhotometricOrigin.TESS_MARKED_IMPORT else PhotometricOrigin.UNKNOWN,
            timeOriginNote = when {
                allHaveAbsoluteEpoch && hasFitsObservationTime ->
                    "Derived from FITS observation-start time + EXPTIME/2 for all ${samples.size} frames (JD_TT mid-exposure, no target Roemer BJD correction)"
                allHaveAbsoluteEpoch ->
                    "Derived from live frame capture UTC timestamps for all ${samples.size} frames converted to JD_TT (no target Roemer BJD correction)"
                anyHasAbsoluteEpoch ->
                    "Mixed epochs: $missingEpochCount of ${samples.size} frames lack usable observation timestamps; exported on RELATIVE_MINUTES scale so missing-epoch points are never assigned fabricated BJD"
                else ->
                    "FITS observation time missing/unverified; sequential frame indices only (no absolute JD/BJD fabricated)"
            }
        )
    }

    /**
     * SYN-460: Renormalizes all samples in the session against a single consistent median baseline
     * across all valid finite positive fluxes (e.g. [100, 200, 200] -> [0.5, 1.0, 1.0]).
     */
    internal fun renormalizePhotometrySamples(samples: List<FramePhotometrySample>): List<FramePhotometrySample> {
        val validFluxes = samples
            .map { it.relativeFlux }
            .filter { it.isFinite() && it > 0.0 }
            .sorted()
        val baseline = if (validFluxes.isNotEmpty()) validFluxes[validFluxes.size / 2] / 2.0 + validFluxes[(validFluxes.size - 1) / 2] / 2.0 else Double.NaN
        return samples.map { sample ->
            val norm = if (sample.relativeFlux.isFinite() && sample.relativeFlux > 0.0 && baseline.isFinite() && baseline > 0.0) {
                sample.relativeFlux / baseline
            } else {
                Double.NaN
            }
            sample.copy(
                normalizedFlux = norm,
                isNormalizedFluxValid = norm.isFinite() && norm > 0.0
            )
        }
    }

    fun runPeriodicBlsScanOnVision(pMin: Double = 0.5, pMax: Double = 30.0, rStar: Double? = null, mStar: Double? = null) {
        viewModelScope.launch(Dispatchers.Default) {
            val samples = _telescopeVisionState.value.photometrySamples
            val knownScale = calibratedVisionTimeScale(samples)
            // Missing/uncalibrated frame epochs are not orbital timestamps.
            // An index-only dip diagnostic preserves observations without creating
            // a spurious multi-million-day baseline from mixed zero/JD entries.
            val res = if (knownScale == null) periodicTransitAnalysisEngine.analyzePeriodicity(
                samples.map { it.relativeFlux }
            ) else periodicTransitAnalysisEngine.analyzeSamples(
                samples = samples,
                minPeriodDays = pMin,
                maxPeriodDays = pMax,
                hostStarRadiusSolar = rStar,
                hostStarMassSolar = mStar,
                timeScale = knownScale
            )
            _periodicTransitResult.value = res
            _telescopeVisionState.update {
                it.copy(
                    periodicDetectionResult = res,
                    measuredTransitDepthPpm = res.transitDepthPpm,
                    transitSnr = res.signalToNoiseRatio,
                    chiSquared = res.chiSquaredNu,
                    isTransitDetected = knownScale != null && (res.isPeriodicCandidate || res.isSingleEventDetected)
                )
            }
        }
    }

    fun updateSnrFilterThreshold(snr: Double) {
        _telescopeVisionState.update { it.copy(snrFilterThreshold = snr.toFloat().coerceIn(0.5f, 20f)) }
    }

    fun exportFitsSummaryPdf(context: android.content.Context, destination: android.net.Uri) {
        val metadata = _telescopeVisionState.value.lastLoadedFitsHeader ?: return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    requireNotNull(context.contentResolver.openOutputStream(destination, "w")).use {
                        writeFitsSummaryPdf(metadata, it)
                    }
                }
                _alertSuccessMessage.value = "Raportul PDF cu antetul FITS a fost salvat."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _alertSuccessMessage.value = "Raportul FITS nu a putut fi salvat: ${e.message ?: "destinație indisponibilă"}"
            }
        }
    }

    fun shareFitsSummaryPdf(context: android.content.Context) = presentFitsSummaryPdf(context, share = true)
    fun openFitsSummaryPdf(context: android.content.Context) = presentFitsSummaryPdf(context, share = false)

    private fun presentFitsSummaryPdf(context: android.content.Context, share: Boolean) {
        val metadata = _telescopeVisionState.value.lastLoadedFitsHeader ?: return
        viewModelScope.launch {
            try {
                val file = withContext(Dispatchers.IO) {
                    val dir = java.io.File(context.cacheDir, "vetting_exports").apply { mkdirs() }
                    java.io.File.createTempFile("fits-summary-", ".pdf", dir).apply {
                        outputStream().use { writeFitsSummaryPdf(metadata, it) }
                    }
                }
                val uri = androidx.core.content.FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                val intent = if (share) {
                    android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                        type = "application/pdf"
                        putExtra(android.content.Intent.EXTRA_STREAM, uri)
                    }
                } else {
                    android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri, "application/pdf")
                }
                intent.clipData = android.content.ClipData.newRawUri("FITS PDF", uri)
                intent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(if (share) android.content.Intent.createChooser(intent, "Partajează FITS PDF") else intent)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _alertSuccessMessage.value = "Raportul PDF nu a putut fi deschis sau partajat."
            }
        }
    }

    // ==================== TELESCOPE MOUNT CONTROLS (WIRED TO REAL DRIVERS) ====================

    fun connectMountUsb() {
        telescopeMotorControlService.connectUsbOtg()
    }

    fun connectMountWifi(ip: String, port: Int) {
        telescopeMotorControlService.connectWifi(ip, port)
    }

    fun connectMountSim() {
        telescopeMotorControlService.connectSimulation()
    }

    fun disconnectMount() {
        telescopeMotorControlService.disconnect()
        celestronNexStarDriverService.disconnect()
    }

    fun setMountProtocol(protocol: String) {
        val parsed = runCatching { MountProtocol.valueOf(protocol) }.getOrNull() ?: return
        telescopeMotorControlService.setMountProtocol(parsed)
    }

    fun slewMountToTarget(ra: String, dec: String? = null) {
        val liveMatch = _liveTransits.value.firstOrNull {
            it.candidateName.equals(ra, ignoreCase = true)
        }
        if (liveMatch != null) {
            val coords = com.synthesis.engine.exoplanet.TransitSkyRadarEngine()
                .parseTargetCoordinates(liveMatch.rightAscension, liveMatch.declination)
            if (coords == null) {
                _alertSuccessMessage.value = "Ținta '$ra' nu are coordonate RA/Dec validate pentru orientare GoTo."
                return
            }
            telescopeMotorControlService.slewToTargetCoordinates(
                targetName = liveMatch.candidateName,
                raHours = coords.raDegrees / 15.0,
                decDeg = coords.decDegrees
            )
        } else if (dec != null) {
            telescopeMotorControlService.slewToTarget(
                targetName = ra,
                raHoursStr = ra,
                decDegStr = dec
            )
        } else {
            _alertSuccessMessage.value = "Ținta '$ra' nu are coordonate RA/Dec validate pentru orientare GoTo."
        }
    }

    fun jogMount(direction: String, speed: Float) {
        val dir = runCatching { SlewDirection.valueOf(direction) }.getOrNull() ?: return
        if (!speed.isFinite() || speed <= 0f) return
        val rate = when {
            speed >= 400f -> SlewRate.MAX_SLEW
            speed >= 32f -> SlewRate.FIND_64X
            speed >= 4f -> SlewRate.CENTER_8X
            else -> SlewRate.GUIDE_1X
        }
        telescopeMotorControlService.pulseManualJog(dir, rate)
    }

    fun emergencyStopMount() {
        telescopeMotorControlService.emergencyStop()
        celestronNexStarDriverService.emergencyStop()
        viewModelScope.launch(Dispatchers.IO) {
            val scope = _smartScopeTelemetry.value
            if (scope.isConnected) {
                alpacaTelescopeService.abortSlew(scope.ipAddress, scope.port)
            }
        }
    }

    fun parkMount() {
        telescopeMotorControlService.parkMount()
    }

    fun toggleMountTracking() {
        telescopeMotorControlService.toggleTracking()
    }

    // ==================== PHOTOMETRY & OFFICIAL SCIENTIFIC REPORTS ====================

    private var wasp12ArchiveJob: Job? = null

    fun loadWasp12ArchivePhotometry() {
        wasp12ArchiveJob?.cancel()
        wasp12ArchiveJob = viewModelScope.launch {
            try {
                val data = harmonicFits.loadWasp12ArchivePhotometry()
                updateSessionWithPhotometry(
                    points = data.points,
                    targetName = "WASP-12 b (TIC ${data.tic})",
                    hostStar = "WASP-12",
                    isRealData = true,
                    timeScale = PhotometricTimeScale.BJD_TDB,
                    timeOriginNote = "Arhivă MAST/TESS • S${data.sector} • ${data.cadenceSeconds} s • ${data.fluxColumn} • QUALITY=0 • BTJD + 2457000 → BJD_TDB; flux / mediana seriei; ${data.dataUri}; ${data.sourceUrl}; SHA-256 ${data.fitsSha256}",
                    archiveDataUri = data.dataUri,
                    photometricOrigin = PhotometricOrigin.TESS_ARCHIVE
                )
                _alertSuccessMessage.value = "Arhivă TESS verificată: ${data.points.size} puncte WASP-12 b. Nu reprezintă o observație de la sol ori o confirmare nouă."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _alertSuccessMessage.value = e.message ?: "Arhiva MAST nu a putut fi verificată. Sesiunea existentă a rămas neschimbată."
            }
        }
    }

    fun importRealPhotometricFile(
        path: String = "",
        target: String = "",
        host: String = "",
        timeUnit: ImportTimeUnit = ImportTimeUnit.BJD_TDB,
        declaresOwnGround: Boolean = false
    ) {
        val rawText = path.trim()
        if (rawText.isEmpty()) {
            _alertSuccessMessage.value = "Date fotometrice goale. Lipește coloane BJD/BTJD/Minute și Flux Relativ (CSV/TSV/JSON)."
            return
        }
        val parsed = parsePhotometricImportLines(rawText, timeUnit)
        if (parsed.points.size < 5) {
            _alertSuccessMessage.value = "Nu s-au putut extrage cel puțin 5 puncte valide pentru scara ${timeUnit.label} (format: timp, flux [, eroare]). ${parsed.timeOriginNote}"
            return
        }
        wasp12ArchiveJob?.cancel()
        updateSessionWithPhotometry(
            points = parsed.points,
            targetName = target.ifBlank { "Imported Target" },
            hostStar = host.ifBlank { target.ifBlank { "User Photometry" } },
            isRealData = true,
            stellarRadiusSun = null,
            timeScale = parsed.timeScale,
            timeOriginNote = parsed.timeOriginNote,
            photometricOrigin = PhotometryOriginPolicy.fromTabularImport(rawText, timeUnit, declaresOwnGround)
        )
    }

    /**
     * Loads a deterministic synthetic trapezoidal transit model parametrized from
     * WASP-12 b; 13,800 ppm depth, 180 min duration, and plotted epoch are
     * illustrative scenario parameters, not a reconstruction of any published observation.
     * Explicitly marked as non-observational (isRealImportedData = false) and blocked from scientific exports.
     */
    fun loadSyntheticWasp12bBenchmark() {
        wasp12ArchiveJob?.cancel()
        val midBjd = 2457000.5
        val durationMin = 180.0
        val halfDur = durationMin / 2.0
        val ingressMin = 24.0
        val depthFrac = 0.0138 // 13,800 ppm (Rp/R* = 0.1175)
        val points = (-150..150 step 5).map { min ->
            val m = min.toDouble()
            val absM = abs(m)
            val flux = when {
                absM >= halfDur -> 1.0
                absM <= halfDur - ingressMin -> 1.0 - depthFrac
                else -> {
                    val frac = (halfDur - absM) / ingressMin
                    1.0 - depthFrac * frac
                }
            }
            PhotometricDataPoint(
                minuteOffset = m,
                bjdTime = midBjd + m / 1440.0,
                relativeFlux = flux,
                fluxError = 0.0008
            )
        }
        updateSessionWithPhotometry(
            points = points,
            targetName = "WASP-12 b (model sintetic ilustrativ)",
            hostStar = "WASP-12 (G0V, R*=1.657 R☉)",
            isRealData = false,
            stellarRadiusSun = 1.657,
            timeScale = PhotometricTimeScale.SYNTHETIC_BENCHMARK,
            photometricOrigin = PhotometricOrigin.SYNTHETIC_MODEL,
            timeOriginNote = "Model sintetic trapezoidal inspirat de WASP-12 b (adâncime, durată și epocă de scenariu; NU este observație reală)"
        )
    }

    private fun updateSessionWithPhotometry(
        points: List<PhotometricDataPoint>,
        targetName: String,
        hostStar: String,
        isRealData: Boolean,
        stellarRadiusSun: Double? = null,
        timeScale: PhotometricTimeScale = PhotometricTimeScale.BJD_TDB,
        timeOriginNote: String = "",
        archiveDataUri: String? = null,
        photometricOrigin: PhotometricOrigin = PhotometricOrigin.UNKNOWN,
        sourceIdentity: PhotometricSourceIdentity = PhotometricSourceIdentity()
    ) {
        val validPoints = points.filter { it.relativeFlux.isFinite() && it.relativeFlux > 0.0 && it.minuteOffset.isFinite() &&
            (timeScale == PhotometricTimeScale.RELATIVE_MINUTES || timeScale == PhotometricTimeScale.SYNTHETIC_BENCHMARK || (it.bjdTime.isFinite() && it.bjdTime > 2_400_000.0)) }
        val ordered = if (timeScale == PhotometricTimeScale.RELATIVE_MINUTES || timeScale == PhotometricTimeScale.SYNTHETIC_BENCHMARK) {
            validPoints.groupBy { it.minuteOffset }.values.filter { it.size == 1 }.map { it.single() }.sortedBy { it.minuteOffset }
        } else {
            validPoints.groupBy { it.bjdTime }.values.filter { it.size == 1 }.map { it.single() }.sortedBy { it.bjdTime }
        }
        val sortedFlux = ordered.map { it.relativeFlux }.sorted()
        val positiveErrors = ordered.map { it.fluxError }.filter { it.isFinite() && it > 0.0 }.sorted()
        val medianErr = if (positiveErrors.isNotEmpty()) positiveErrors[positiveErrors.size / 2] else 0.0

        var depthFrac = 0.0
        var depthPpm = 0.0
        // Do NOT default midBjd to the mean timestamp of the entire series when no transit dip is detected.
        var midBjd = 0.0
        var midMin = 0.0
        var durationMin = 0.0
        var snr = 0.0
        var ootMean = if (sortedFlux.isNotEmpty()) sortedFlux[sortedFlux.size / 2] else 1.0
        var effectiveSigma = medianErr

        if (ordered.size >= 5) {
            val medianFlux = sortedFlux[sortedFlux.size / 2]
            val absDevs = sortedFlux.map { abs(it - medianFlux) }.sorted()
            val empiricalMadSigma = 1.4826 * absDevs[absDevs.size / 2]
            val noiseScale = maxOf(empiricalMadSigma, medianErr)

            // Require a genuine contiguous dip below baseline - 2.0*noiseScale (>= 3 cadences, or >= 2 cadences below -3.0*noiseScale)
            // to prevent fabricating false transit SNR from isolated Gaussian noise tails.
            val softThreshold = medianFlux - 2.0 * noiseScale
            val deepThreshold = medianFlux - 3.0 * noiseScale
            var bestRange: IntRange? = null
            var bestIntegratedDepth = 0.0
            var runStart = -1

            fun evaluateRun(start: Int, endInclusive: Int) {
                val len = endInclusive - start + 1
                val qualifies = len >= 3 || (len >= 2 && (start..endInclusive).all { ordered[it].relativeFlux < deepThreshold })
                if (!qualifies) return
                val integrated = (start..endInclusive).sumOf { (medianFlux - ordered[it].relativeFlux).coerceAtLeast(0.0) }
                if (integrated > bestIntegratedDepth) {
                    bestIntegratedDepth = integrated
                    bestRange = start..endInclusive
                }
            }

            // SYN-254: Compute median positive cadence and segment contiguous dip runs across temporal gaps
            val positiveDts = (1 until ordered.size)
                .map { ordered[it].minuteOffset - ordered[it - 1].minuteOffset }
                .filter { it.isFinite() && it > 0.0 }
                .sorted()
            val gapThresholdMin = if (positiveDts.isNotEmpty()) positiveDts[positiveDts.size / 2] * 3.5 else Double.POSITIVE_INFINITY

            for (i in ordered.indices) {
                val hasTemporalGap = i > 0 && (ordered[i].minuteOffset - ordered[i - 1].minuteOffset) > gapThresholdMin
                if (hasTemporalGap && runStart >= 0) {
                    evaluateRun(runStart, i - 1)
                    runStart = -1
                }
                if (noiseScale.isFinite() && noiseScale > 0.0 && ordered[i].relativeFlux < softThreshold) {
                    if (runStart < 0) runStart = i
                } else if (runStart >= 0) {
                    evaluateRun(runStart, i - 1)
                    runStart = -1
                }
            }
            if (runStart >= 0) {
                evaluateRun(runStart, ordered.lastIndex)
            }

            val dipRange = bestRange
            if (dipRange != null) {
                val inTransit = dipRange.map { ordered[it] }
                val outOfTransit = ordered.indices.filter { it !in dipRange }.map { ordered[it] }
                if (inTransit.size >= 2 && outOfTransit.size >= 3) {
                    ootMean = outOfTransit.map { it.relativeFlux }.average()
                    val ootVar = outOfTransit.sumOf { (it.relativeFlux - ootMean) * (it.relativeFlux - ootMean) } / (outOfTransit.size - 1).toDouble()
                    val ootStd = sqrt(ootVar)
                    effectiveSigma = maxOf(medianErr, ootStd)

                    val inTransitMean = inTransit.map { it.relativeFlux }.average()
                    val absDrop = (ootMean - inTransitMean).coerceAtLeast(0.0)
                    // SYN-255: Relative fractional transit depth = (F_out - F_in) / F_out
                    depthFrac = if (ootMean.isFinite() && ootMean > 0.0) absDrop / ootMean else 0.0
                    depthPpm = depthFrac * 1e6
                    midMin = inTransit.map { it.minuteOffset }.average()
                    midBjd = if (timeScale != PhotometricTimeScale.RELATIVE_MINUTES) {
                        inTransit.map { it.bjdTime }.average()
                    } else {
                        0.0
                    }
                    durationMin = (inTransit.maxOf { it.minuteOffset } - inTransit.minOf { it.minuteOffset }).coerceAtLeast(0.0)

                    val se = effectiveSigma * sqrt(1.0 / inTransit.size.toDouble() + 1.0 / outOfTransit.size.toDouble())
                    snr = if (se > 0.0) absDrop / se else 0.0
                }
            } else {
                val allMean = ordered.map { it.relativeFlux }.average()
                val allVar = ordered.sumOf { (it.relativeFlux - allMean) * (it.relativeFlux - allMean) } / (ordered.size - 1).toDouble()
                ootMean = allMean
                effectiveSigma = maxOf(medianErr, sqrt(allVar))
            }
        }

        val rpEarth = if (depthFrac > 0.0 && stellarRadiusSun != null && stellarRadiusSun > 0.0) {
            sqrt(depthFrac) * stellarRadiusSun * AstrophysicsConstants.SOLAR_TO_EARTH_RADIUS
        } else null

        // SYN-256: Compute reduced chi-squared with actual fitted parameter count (4 for transit box, 1 for flat baseline)
        // and leave nullable/NaN when uncertainty or DOF is unavailable (never report 0.0 as a perfect fit).
        val fittedParams = if (depthFrac > 0.0 && durationMin > 0.0) 4 else 1
        val dof = ordered.size - fittedParams
        val chi2PerDofNullable = if (dof > 0 && effectiveSigma.isFinite() && effectiveSigma > 0.0) {
            val halfDur = (durationMin / 2.0).coerceAtLeast(0.0)
            val absDepth = depthFrac * ootMean
            var sumChi2 = 0.0
            for (pt in ordered) {
                val model = if (depthFrac > 0.0 && halfDur > 0.0 && abs(pt.minuteOffset - midMin) <= halfDur) ootMean - absDepth else ootMean
                val sigma = maxOf(pt.fluxError.takeIf { it.isFinite() && it > 0.0 } ?: 0.0, effectiveSigma)
                val r = (pt.relativeFlux - model) / sigma
                sumChi2 += r * r
            }
            (sumChi2 / dof.toDouble()).takeIf { it.isFinite() }
        } else {
            null
        }

        _periodicTransitResult.value = null
        _liveSession.update {
            it.copy(
                candidateName = if (sourceIdentity.isUnverifiedVision) "" else targetName,
                hostStar = if (sourceIdentity.isUnverifiedVision) "" else hostStar,
                sourceIdentity = sourceIdentity,
                isRealImportedData = isRealData,
                archiveDataUri = archiveDataUri,
                photometricOrigin = photometricOrigin,
                timeScale = timeScale,
                timeOriginNote = timeOriginNote,
                stellarRadiusSun = stellarRadiusSun,
                dataPoints = ordered,
                isTransitDetected = false,
                isInstrumentalFluxRatioCalibrated = false,
                measuredDepthPpm = depthPpm,
                measuredRadiusEarth = rpEarth,
                signalToNoiseRatio = snr,
                calculatedMidTransitBjd = midBjd,
                expectedDurationMinutes = durationMin,
                chiSquaredPerDof = chi2PerDofNullable ?: Double.NaN,
                chiSquaredPerDofNullable = chi2PerDofNullable,
                chiSquaredDegreesOfFreedom = dof.coerceAtLeast(0),
                currentPhase = if (archiveDataUri != null) {
                    "Observații de arhivă TESS (${ordered.size} puncte)"
                } else if (isRealData) {
                    "Date reale importate (${ordered.size} puncte, ${timeScale.label})"
                } else {
                    "Model sintetic neobservațional (${ordered.size} puncte — nu se exportă)"
                }
            )
        }
    }

    fun updateObserverSettings(
        name: String = "",
        code: String = "",
        loc: String = "",
        telescope: String = "",
        camera: String = "",
        filter: String = "",
        cStar: String = "",
        cMag: Double? = null,
        kStar: String = "",
        kMag: Double? = null
    ) {
        _liveSession.update {
            it.copy(
                observerName = name.ifBlank { it.observerName },
                aavsoObserverCode = code.ifBlank { it.aavsoObserverCode },
                observatoryLocation = loc.ifBlank { it.observatoryLocation },
                telescopeSpecs = telescope.ifBlank { it.telescopeSpecs },
                cameraModel = camera.ifBlank { it.cameraModel },
                filterBand = filter.ifBlank { it.filterBand },
                comparisonStarName = cStar.ifBlank { it.comparisonStarName },
                comparisonStarMag = cMag ?: it.comparisonStarMag,
                checkStarName = kStar.ifBlank { it.checkStarName },
                checkStarMag = kMag ?: it.checkStarMag
            )
        }
    }

    fun resetPhotometrySession() {
        wasp12ArchiveJob?.cancel()
        _liveSession.value = LiveObservationSession()
        _periodicTransitResult.value = null
    }

    private fun ownGroundSessionForExport(): LiveObservationSession? {
        _exportModalContent.value = null
        val session = _liveSession.value
        if (session.isGroundSubmissionEligible) return session
        _alertSuccessMessage.value = when {
            session.sourceIdentity.isUnverifiedVision -> "Ground export blocked: measured source identity is unverified."
            session.isTessPhotometry -> "Arhiva TESS se exportă cu proveniență în VOTable, nu ca observație proprie de la sol."
            else -> "Export blocat: declară la import observația proprie de la sol și completează observatorul, locația, telescopul și camera."
        }
        return null
    }

    fun generateOfficialEtdReport() {
        val session = ownGroundSessionForExport() ?: return
        _exportModalContent.value = aavsoEtdReportGenerator.generateEtdGroundReport(session)
    }

    fun generateAavsoExoplanetReport(metadata: com.synthesis.service.AavsoExoplanetMetadata) {
        val session = ownGroundSessionForExport() ?: return
        try {
            _exportModalContent.value = aavsoEtdReportGenerator.generateExoplanetReport(session, metadata)
        } catch (e: IllegalArgumentException) {
            _alertSuccessMessage.value = "Export AAVSO invalid: ${e.message ?: "verificați metadatele și observațiile"}"
        }
    }

    fun generateOfficialAavsoReport() {
        val session = ownGroundSessionForExport() ?: return
        _exportModalContent.value = aavsoEtdReportGenerator.generateAavsoGroundDiagnostic(session)
        _alertSuccessMessage.value = "Raport diagnostic AAVSO: epoca JD UTC și calibrarea observațională nu sunt certificate pentru WebObs."
    }

    fun generateOfficialNasaTfopReport() {
        val session = ownGroundSessionForExport() ?: return
        _exportModalContent.value = agencyReportProtocolService.generateGroundTfopDiagnostic(session)
    }

    fun generateOfficialVoTableXml() {
        val session = _liveSession.value
        if (session.dataPoints.isEmpty()) {
            _alertSuccessMessage.value = "Încarcă mai întâi date fotometrice reale pentru a genera VOTable XML."
            return
        }
        if (!session.isRealImportedData) {
            _alertSuccessMessage.value = "Export blocat: modelul sintetic de referință nu poate fi exportat ca fișier VOTable observațional."
            return
        }
        _exportModalContent.value = agencyReportProtocolService.generateVoTableXml(session)
    }

    fun runBlsAnalysisOnCurrentData(pMin: Double = 0.5, pMax: Double = 30.0, rStar: Double? = null, mStar: Double? = null) {
        viewModelScope.launch(Dispatchers.Default) {
            val session = _liveSession.value
            val pts = session.dataPoints
            if (pts.isEmpty()) {
                _periodicTransitResult.value = PeriodicTransitDetectionResult()
                return@launch
            }
            val isRelativeMinutes = session.timeScale == PhotometricTimeScale.RELATIVE_MINUTES
            val samples = pts.mapIndexed { idx, p ->
                FramePhotometrySample(
                    frameIndex = idx.toLong(),
                    timestampMs = 0L,
                    timeMinutes = p.minuteOffset,
                    bjd = if (isRelativeMinutes) p.minuteOffset / 1440.0 else p.bjdTime,
                    targetFlux = p.relativeFlux,
                    comparisonFlux = 0.0,
                    relativeFlux = p.relativeFlux,
                    normalizedFlux = p.relativeFlux,
                    fluxError = p.fluxError,
                    targetX = 0f,
                    targetY = 0f,
                    driftXPix = 0f,
                    driftYPix = 0f,
                    seeingFwhmPix = 0f,
                    skyBackgroundAdu = 0.0
                )
            }
            val result = periodicTransitAnalysisEngine.analyzeSamples(
                samples = samples,
                minPeriodDays = pMin,
                maxPeriodDays = pMax,
                hostStarRadiusSolar = rStar,
                hostStarMassSolar = mStar,
                timeScale = session.timeScale
            )
            if (_liveSession.value.dataPoints === pts) _periodicTransitResult.value = result
        }
    }

    // ==================== SMART SCOPE (ASCOM ALPACA) ====================

    fun connectSmartScope(model: String, ip: String, port: Int) {
        val parsedModel = runCatching { SmartScopeModel.valueOf(model) }.getOrNull()
        val endpoint = runCatching { AlpacaTelescopeService.telescopeEndpoint(ip, port, 0) }.getOrNull()
        if (parsedModel != SmartScopeModel.ASCOM_ALPACA || endpoint == null) {
            _smartScopeTelemetry.update {
                it.copy(liveLog = (it.liveLog + "Conexiune refuzată: driver Alpaca, gazdă sau https://gazdă și port separat necesare.").takeLast(25))
            }
            return
        }
        if (endpoint.scheme == "http" &&
            !android.security.NetworkSecurityPolicy.getInstance().isCleartextTrafficPermitted(endpoint.host)
        ) {
            _smartScopeTelemetry.update {
                it.copy(liveLog = (it.liveLog + "Android blochează conexiunile HTTP necriptate. Folosește o adresă https://gazdă cu certificat valid.").takeLast(25))
            }
            return
        }
        if (_smartScopeTelemetry.value.isConnected) return
        viewModelScope.launch(Dispatchers.IO) {
            val acknowledged = try {
                alpacaTelescopeService.setConnected(ip, port, 0, true)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            val status = if (acknowledged) alpacaTelescopeService.getStatus(ip, port, 0) else null
            val connected = status?.isConnected == true
            _smartScopeTelemetry.update {
                it.copy(
                    model = parsedModel,
                    ipAddress = ip,
                    port = port,
                    isConnected = connected,
                    isTracking = status?.isTracking ?: false,
                    isSlewing = status?.isSlewing ?: false,
                    currentRaHours = status?.rightAscensionHours,
                    currentDecDegrees = status?.declinationDegrees,
                    liveLog = (it.liveLog + if (connected) "Conectat la $ip:$port (${parsedModel.label})" else "Conexiune eșuată la $ip:$port").takeLast(25)
                )
            }
        }
    }

    fun disconnectSmartScope() {
        viewModelScope.launch(Dispatchers.IO) {
            val scope = _smartScopeTelemetry.value
            if (!scope.isConnected || scope.model != SmartScopeModel.ASCOM_ALPACA) return@launch
            runCatching { alpacaTelescopeService.setConnected(scope.ipAddress, scope.port, 0, false) }
            _smartScopeTelemetry.update {
                it.copy(isConnected = false, isSlewing = false, isStacking = false, isTracking = false)
            }
        }
    }

    fun selectSmartScopeModel(model: String) {
        val parsed = runCatching { SmartScopeModel.valueOf(model) }.getOrNull() ?: return
        _smartScopeTelemetry.update {
            if (it.isConnected) it else it.copy(model = parsed, ipAddress = parsed.defaultIp, port = parsed.defaultPort)
        }
    }

    fun requestSkyGoto(id: String): String {
        val target = arSkyTrackerService.getFamousTargets().singleOrNull { it.id == id }
            ?: return "GoTo • UNKNOWN_TARGET"
        if (!ArSkyTrackerService.shouldDispatchExternalMountSlew(target))
            return "GoTo • ALT_AZ_UNAVAILABLE"
        if (arSkyTrackerService.deviceOrientation.value.locationSource == ObserverLocationSource.GPS_CACHED)
            return "GoTo • Only cached GPS available"
        val hours = target.raDeg / 15.0
        if (!(hours >= 0.0 && hours < 24.0) || target.decDeg !in -90.0..90.0)
            return "GoTo • INVALID_RA_DEC"
        if (id !in GaiaHost.catalog && target.horizonsEpochMillis == null)
            return "AR • ${target.name} • GoTo UNVERIFIED"
        val mount = mountTelemetry.value
        val nex = celestronNexStarDriverService.telemetry.value
        val smart = _smartScopeTelemetry.value
        val alpaca = smart.isConnected && smart.model == SmartScopeModel.ASCOM_ALPACA
        val count = listOf(mount.isConnected, nex.isConnected, alpaca).count { it }
        if (count == 0) return "AR • ${target.name} • GoTo OFFLINE"
        if (count > 1) return "AR • Multiple mounts connected"
        when {
            mount.isConnected -> {
                if (mount.isParked || mount.isSlewing) return "GoTo • Parked or busy"
                telescopeMotorControlService.slewToTargetCoordinates(target.name, hours, target.decDeg)
                if (mount.connectionMode == MountConnectionMode.SIMULATION_MODE) return "GoTo • SIMULATION"
            }
            nex.isConnected -> {
                if (nex.isSlewing) return "GoTo • BUSY"
                if (nex.connectionMode != NexStarConnectionMode.SIMULATION &&
                    (!nex.isAligned || !nex.isAlignmentVerified)) return "GoTo • Alignment unverified"
                celestronNexStarDriverService.slewToCoordinatesPrecise(hours, target.decDeg, target.name)
                if (nex.connectionMode == NexStarConnectionMode.SIMULATION) return "GoTo • SIMULATION"
            }
            alpaca -> smartTelescopeSyncService.slewToCoordinates(target.name, hours, target.decDeg)
        }
        return "GoTo • ${target.name} • GoTo request sent to driver, awaiting confirmation"
    }

    fun slewSmartScopeToTarget(target: String) {
        val smart = _smartScopeTelemetry.value
        if (!smart.isConnected || smart.model != SmartScopeModel.ASCOM_ALPACA ||
            mountTelemetry.value.isConnected || celestronNexStarDriverService.telemetry.value.isConnected) {
            _smartScopeTelemetry.update {
                it.copy(liveLog = (it.liveLog + "GoTo Smart Scope indisponibil: necesită un singur driver Alpaca conectat.").takeLast(25))
            }
            return
        }
        val famous = arSkyTrackerService.getFamousTargets().singleOrNull {
            target.isNotBlank() && it.name.contains(target, ignoreCase = true)
        }
        if (famous != null) {
            _alertSuccessMessage.value = requestSkyGoto(famous.id)
        } else {
            _smartScopeTelemetry.update {
                it.copy(targetName = target, liveLog = (it.liveLog + "Țintă selectată: $target").takeLast(25))
            }
        }
    }

    fun startSmartScopeSequence(expSec: Double, count: Int, filter: String) {
        _smartScopeTelemetry.update {
            val valid = expSec.isFinite() && expSec > 0.0 && count > 0
            val note = if (valid) "Achiziția automată nu este implementată; nicio expunere nu a fost pornită."
                else "Secvență invalidă; nicio expunere nu a fost pornită."
            it.copy(isStacking = false, liveLog = (it.liveLog + note).takeLast(25))
        }
    }

    fun stopSmartScopeSequence() {
        _smartScopeTelemetry.update { it.copy(isStacking = false) }
    }

    // ==================== SPECTRAL COMPARATOR & NASA ARCHIVE ====================

    fun selectRetrievedSpectrum(spectrum: JwstTransmissionSpectrumResult) {
        _selectedRetrievedSpectrum.value = spectrum
        _spectralComparisonResult.value = null
    }

    fun selectBenchmarkId(id: String) {
        _selectedBenchmarkId.value = id.ifBlank { null }
    }

    fun runSpectralAnomalyComparison() {
        val selected = _selectedRetrievedSpectrum.value ?: return
        viewModelScope.launch(Dispatchers.Default) {
            _isComparingSpectra.value = true
            try {
                val retrieved = RetrievedPlanetarySpectrum(
                    id = selected.id,
                    targetName = selected.planetName,
                    hostStar = selected.hostStar,
                    instrumentFacility = selected.instrumentFacility,
                    equilibriumTempK = selected.equilibriumTempK,
                    planetRadiusEarth = selected.planetRadiusEarth.takeIf { it > 0.0 } ?: 0.0,
                    planetMassEarth = 0.0,
                    stellarRadiusSun = 0.0,
                    scaleHeightKm = selected.scaleHeightKm,
                    spectralPoints = selected.spectrumPoints.map {
                        SpectralDataPoint(
                            wavelengthMicrons = it.wavelengthMicrons,
                            fluxOrDepthPpm = it.transitDepthPpm,
                            uncertaintyPpm = it.instrumentalErrorPpm,
                            resolutionR = null,
                            candidateMolecule = it.absorbingMolecule
                        )
                    },
                    dataOrigin = if (selected.isScenarioModel) {
                        SpectralDataOrigin.SYNTHETIC_MODEL
                    } else {
                        SpectralDataOrigin.UNSPECIFIED
                    },
                    observableType = SpectralObservableType.TRANSMISSION_DEPTH_PPM,
                    observableUnit = "ppm (Rp/R*)²",
                    provenanceSource = selected.instrumentFacility
                )
                val result = planetarySpectralAnomalyService.compareAgainstPublicRegistry(
                    retrievedSpectrum = retrieved,
                    requestedBenchmarkId = _selectedBenchmarkId.value
                )
                _spectralComparisonResult.value = result
            } finally {
                _isComparingSpectra.value = false
            }
        }
    }

    fun queryNasaArchiveForCurrentTarget() {
        val target = _selectedRetrievedSpectrum.value?.planetName?.substringBefore(" (")?.trim() ?: return
        viewModelScope.launch {
            _isQueryingNasaArchive.value = true
            try {
                val info = planetarySpectralAnomalyService.queryNasaArchiveForTarget(target)
                _nasaArchiveDisposition.value = mapOf(
                    "isPresentInNasaArchive" to info.isPresentInNasaArchive,
                    "confirmedPlanetsCount" to info.confirmedPlanetsCount,
                    "archiveQuerySucceeded" to info.archiveQuerySucceeded,
                    "discoveryFacility" to (info.discoveryFacility ?: "N/A"),
                    "archiveNotes" to info.archiveNotes
                )
            } finally {
                _isQueryingNasaArchive.value = false
            }
        }
    }

    fun rescueCustomCandidate(
        name: String = "",
        ticId: String = "",
        status: String = "",
        depthPpm: Double = 0.0,
        targetMag: Double = 0.0,
        neighborMag: Double = 0.0,
        sepArcsec: Double = 0.0,
        radSun: Double = 0.0
    ) {
        viewModelScope.launch {
            if (depthPpm <= 0.0 || radSun <= 0.0) {
                _alertSuccessMessage.value = "Parametri fizici invalizi: introdu adâncimea tranzitului (>0 ppm) și raza stelei gazdă (>0 R☉)."
                return@launch
            }
            val result = repository.runCustomDilutionDeblend(
                candidateName = name.ifBlank { "Custom TIC $ticId" },
                ticId = ticId,
                status = status.ifBlank { "Blended Candidate" },
                depthPpm = depthPpm,
                targetMag = targetMag,
                neighborMag = neighborMag,
                sepArcsec = sepArcsec,
                radSun = radSun
            )
            _dilutionRescues.update { listOf(result) + it }
            _alertSuccessMessage.value = "De-blending Gaia finalizat pentru ${result.candidateName}: R_true = ${String.format(Locale.US, "%.2f", result.trueCorrectedRadiusEarth)} R⊕."
        }
    }

    fun dismissExportModal() {
        _exportModalContent.value = null
    }

    fun clearAlertMessage() {
        _alertSuccessMessage.value = null
    }

    data class ParsedPhotometricImport(
        val points: List<PhotometricDataPoint>,
        val timeScale: PhotometricTimeScale,
        val timeOriginNote: String
    )

    companion object {
        internal fun calibratedVisionTimeScale(samples: List<FramePhotometrySample>): PhotometricTimeScale? =
            PhotometricTimeScale.JD_TT_APPROX.takeIf {
                samples.isNotEmpty() && samples.all { sample -> sample.hasAbsoluteEpoch && sample.bjd.isFinite() && sample.bjd > 2_400_000.0 }
            }

        private val ISO_DATE_OBS_REGEX = Regex(
            """^(\d{4})-(\d{2})-(\d{2})[Tt\s](\d{2}):(\d{2}):(\d{2})(?:\.(\d+))?([Zz]|[+-]\d{2}:?\d{2}|\s+[Uu][Tt][Cc])?$"""
        )

        // Reuse the astrometry engine's historical TAI-UTC table; Bulletin C 72
        // confirms no leap at the end of 2026. A later unknown UTC step must
        // not be silently extrapolated beyond the next possible insertion.
        // https://maia.usno.navy.mil/ser7/tai-utc.dat
        // https://datacenter.iers.org/data/html/bulletinc-072.html
        private val utcKnownUntil = java.time.LocalDate.of(2027, 7, 1).toEpochDay() * 86400
        private val timingAstrometry = com.synthesis.engine.astrometry.AstrometryEngine()
        private fun knownTtMinusUtc(unix: Long): Double? =
            if (unix >= utcKnownUntil) null else runCatching { timingAstrometry.ttMinusUtcSeconds(unix * 1000) }.getOrNull()

        /**
         * Convert a declared start time to mid-exposure JD_TT (no target
         * light-travel or barycentric correction). FITS 4.0 defaults TIMESYS
         * to UTC. Explicit ISO zone offsets are a compatibility extension
         * for local-time camera headers, not standard FITS datetime syntax.
         * Unknown exposure, calendar, time scale or UTC leap history stays unknown.
         */
        fun parseIsoDateObsToJdTt(
            dateObs: String, expTimeSeconds: Double = 0.0, timeSystem: String = ""
        ): Double? {
            if (!expTimeSeconds.isFinite() || expTimeSeconds < 0.0) return null
            val match = ISO_DATE_OBS_REGEX.matchEntire(dateObs.trim().trim('\'', '"')) ?: return null
            val scale = timeSystem.trim().uppercase(java.util.Locale.ROOT).ifBlank { "UTC" }
            if (scale !in setOf("UTC", "TAI", "TT")) return null
            val year = match.groupValues[1].toInt()
            val month = match.groupValues[2].toInt()
            val day = match.groupValues[3].toInt()
            val hour = match.groupValues[4].toInt()
            val minute = match.groupValues[5].toInt()
            val second = match.groupValues[6].toInt()
            val fraction = match.groupValues[7]
            val subsecond = if (fraction.isEmpty()) 0.0 else ("0." + fraction).toDouble()
            val zone = match.groupValues[8].trim()
            if (year == 0 || second > 60 || (scale != "UTC" && (zone.isNotEmpty() || second == 60))) return null
            // RFC 3339 -00:00 means the local offset is unknown, not UTC.
            if (zone == "-0000" || zone == "-00:00") return null
            val offset = try {
                if (zone.isEmpty() || zone.equals("Z", true) || zone.equals("UTC", true)) java.time.ZoneOffset.UTC
                else java.time.ZoneOffset.of(zone)
            } catch (_: java.time.DateTimeException) { return null }
            val unix = try {
                java.time.LocalDateTime.of(year, month, day, hour, minute, minOf(second, 59))
                    .toEpochSecond(offset)
            } catch (_: java.time.DateTimeException) { return null }
            var leapExtra = 0.0
            val ttOffset = when (scale) {
                "TT" -> 0.0
                "TAI" -> 32.184
                else -> {
                    val halfExposure = expTimeSeconds / 2.0
                    if (unix.toDouble() + subsecond + halfExposure >= utcKnownUntil) return null
                    val offsetAtStart = knownTtMinusUtc(unix) ?: return null
                    // Accept :60 only at a positive leap boundary established by the same table.
                    if (second == 60) {
                        val after = knownTtMinusUtc(unix + 1L) ?: return null
                        if (after - offsetAtStart != 1.0) return null
                        leapExtra = 1.0
                    }
                    offsetAtStart
                }
            }
            // Add half exposure in continuous TT, including an exposure crossing a leap.
            val result = 2440587.5 + (unix.toDouble() + subsecond + leapExtra + ttOffset + expTimeSeconds / 2.0) / 86400.0
            return result.takeIf { it.isFinite() }
        }

        /**
         * Ground-image route only. Numeric JD/MJD-OBS describe observation
         * start; bare JD and BJD_TDB have no guaranteed start/mid convention.
         * They remain metadata, never silently relabeled or shifted as JD_TT.
         */
        fun parseFitsMidExposureJdTt(meta: com.synthesis.service.FitsMetadata): Double? {
            if (meta.timeMetadataConflict || !meta.expTimeSeconds.isFinite() || meta.expTimeSeconds < 0.0) return null
            val allowedReference = setOf("", "LOCAL", "TOPOCENT", "TOPOCENTER", "GEOCENTR", "GEOCENTER")
            if (listOf(meta.timeReferencePosition, meta.legacyTimeReference).any {
                    it.trim().uppercase(java.util.Locale.ROOT) !in allowedReference
                }) return null
            val scale = meta.timeSystem.trim().uppercase(java.util.Locale.ROOT).ifBlank { "UTC" }
            fun numericStart(text: String, mjd: Boolean): Pair<Double, Double>? {
                val value = text.trim().replace('D','E').replace('d','e').toBigDecimalOrNull() ?: return null
                val jd = if (mjd) value.add(java.math.BigDecimal("2400000.5")) else value
                val epochSeconds = jd.subtract(java.math.BigDecimal("2440587.5"))
                    .multiply(java.math.BigDecimal("86400")).toDouble()
                if (!epochSeconds.isFinite() || jd.toDouble() <= 2400000.0) return null
                val offset = when (scale) {
                    "TT" -> 0.0
                    "TAI" -> 32.184
                    "UTC" -> {
                        if (epochSeconds >= utcKnownUntil || epochSeconds < 63072000.0) return null
                        val day = kotlin.math.floor(epochSeconds / 86400.0).toLong() * 86400
                        // Numeric UTC JD conventions on leap days require explicit
                        // quasi-JD semantics; the ISO path can resolve :60 exactly.
                        val before = knownTtMinusUtc(day) ?: return null
                        val after = knownTtMinusUtc(day + 86400L) ?: return null
                        if (before != after || epochSeconds + meta.expTimeSeconds/2 >= utcKnownUntil) return null
                        before
                    }
                    else -> return null
                }
                val resolution = value.ulp().abs().toDouble()
                if (!resolution.isFinite() || resolution <= 0.0) return null
                val middle = 2440587.5 + (epochSeconds + offset + meta.expTimeSeconds/2) / 86400
                return middle.takeIf { it.isFinite() }?.let { it to resolution/2 }
            }
            val iso = meta.dateObs.takeIf { it.isNotBlank() }?.let {
                parseIsoDateObsToJdTt(it, meta.expTimeSeconds, meta.timeSystem) ?: return null
            }
            val numeric = mutableListOf<Pair<Double,Double>>()
            if (meta.mjdObsText.isNotBlank()) numeric.add(numericStart(meta.mjdObsText,true) ?: return null)
            if (meta.jdObsText.isNotBlank()) numeric.add(numericStart(meta.jdObsText,false) ?: return null)
            val chosen = iso ?: numeric.minByOrNull { it.second }?.first ?: return null
            val chosenUncertainty = if (iso != null) 0.0 else numeric.minOf { it.second }
            if (numeric.any { (value, halfUnit) ->
                    kotlin.math.abs(value-chosen) > halfUnit+chosenUncertainty+4*Math.ulp(chosen)
                }) return null
            return chosen
        }

        // A public Exoplanet Watch data export is a table-shaped JSON array.
        // Its own-ground acquisition is not established by its contents.
        fun isArchivePhotometryJson(text: String): Boolean =
            PhotometryOriginPolicy.isArchivePhotometryJson(text)

        /**
         * Accept only the observed BJD_TDB, RNFLUX and ERROR columns of the
         * Exoplanet Watch JSON table. Extra airmass, model, phase or UTC
         * columns are not substituted for the declared observations. No
         * airmass correction is inferred from this JSON's auxiliary columns.
         * Use the same normalizer, duplicate policy and detector as CSV/AAVSO.
         */
        private fun parseArchivePhotometryJson(
            rawText: String, timeUnit: ImportTimeUnit
        ): ParsedPhotometricImport {
            fun failure(reason: String) = ParsedPhotometricImport(emptyList(),
                PhotometricTimeScale.BJD_TDB, reason)
            if (timeUnit != ImportTimeUnit.BJD_TDB)
                return failure("JSON BJD_TDB conflicts with selected time unit")
            val csv = StringBuilder("BJD_TDB,RNFLUX,ERROR\n")
            var malformed = 0
            try {
                com.google.gson.stream.JsonReader(java.io.StringReader(rawText.trimStart('\uFEFF'))).use { r ->
                    r.strictness = com.google.gson.Strictness.STRICT
                    r.beginArray()
                    if (!r.hasNext() || r.peek() != com.google.gson.stream.JsonToken.BEGIN_ARRAY)
                        return failure("JSON photometry requires a header row")
                    r.beginArray()
                    val header = mutableListOf<String>()
                    while (r.hasNext()) {
                        if (r.peek() != com.google.gson.stream.JsonToken.STRING)
                            return failure("JSON photometry header must contain names")
                        header.add(r.nextString().trim().lowercase(java.util.Locale.ROOT).replace(Regex("[^a-z0-9]"), ""))
                    }
                    r.endArray()
                    val indices = listOf("bjdtdb", "rnflux", "error").map { name ->
                        header.indices.filter { header[it] == name }.singleOrNull()
                            ?: return failure("JSON requires unique BJD_TDB, RNFLUX and ERROR columns")
                    }
                    while (r.hasNext()) {
                        if (r.peek() != com.google.gson.stream.JsonToken.BEGIN_ARRAY) {
                            r.skipValue(); malformed++; continue
                        }
                        r.beginArray()
                        val selected = arrayOfNulls<String>(3)
                        var col = 0
                        var invalid = false
                        while (r.hasNext()) {
                            val i = indices.indexOf(col)
                            if (i < 0) r.skipValue()
                            else when (r.peek()) {
                                com.google.gson.stream.JsonToken.STRING, com.google.gson.stream.JsonToken.NUMBER -> {
                                    val v = r.nextString().trim()
                                    // Only numeric text or a missing-value marker can enter
                                    // the existing CSV core; do not allow row/header injection.
                                    if (v.isEmpty() || v.lowercase(java.util.Locale.ROOT) in setOf("nan","na","null") ||
                                        v.toDoubleOrNull() != null) selected[i] = v else invalid = true
                                }
                                com.google.gson.stream.JsonToken.NULL -> { r.nextNull(); selected[i] = "" }
                                else -> { r.skipValue(); invalid = true }
                            }
                            col++
                        }
                        r.endArray()
                        if (invalid || col != header.size || selected.any { it == null }) malformed++
                        else csv.appendLine(selected.joinToString(",") { it.orEmpty() })
                    }
                    r.endArray()
                    if (r.peek() != com.google.gson.stream.JsonToken.END_DOCUMENT)
                        return failure("Trailing content after JSON photometry")
                }
            } catch (_: java.io.IOException) { return failure("Malformed JSON photometry") }
              catch (_: IllegalStateException) { return failure("Malformed JSON photometry") }
            val parsed = parsePhotometricImportLines(csv.toString(), timeUnit)
            return parsed.copy(timeOriginNote = "Exoplanet Watch JSON observed RNFLUX/ERROR; auxiliary fields not used; invalid JSON rows=$malformed; " + parsed.timeOriginNote)
        }

        /**
         * Resolve the table schema before reading measurements. Only the documented
         * headerless 2/3-column legacy format and typed AAVSO records may use a
         * positional schema; a phase/model column must never be treated as flux.
         */
        fun parsePhotometricImportLines(
            rawText: String,
            timeUnit: ImportTimeUnit
        ): ParsedPhotometricImport {
            if (isArchivePhotometryJson(rawText)) return parseArchivePhotometryJson(rawText,timeUnit)
            val (timeScale, originNote) = when (timeUnit) {
                ImportTimeUnit.BJD_TDB -> PhotometricTimeScale.BJD_TDB to "User-supplied BJD_TDB timestamps"
                ImportTimeUnit.BTJD -> PhotometricTimeScale.BTJD_APPROX to "User-supplied TESS BTJD (BJD - 2457000.0)"
                ImportTimeUnit.RELATIVE_MINUTES -> PhotometricTimeScale.RELATIVE_MINUTES to
                    "Relative elapsed minutes (no absolute BJD_TDB epoch supplied)"
            }
            fun failure(reason: String) = ParsedPhotometricImport(emptyList(), timeScale, reason)
            fun canonical(s: String) = s.trim().lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
            val lines = rawText.trimStart('\uFEFF').lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
            val metadata = mutableMapOf<String, String>()
            for (line in lines) {
                if (!line.startsWith("#") || '=' !in line) continue
                val key = line.substringBefore('=').drop(1).trim().uppercase(Locale.ROOT)
                if (key !in setOf("TYPE", "DATE_TYPE", "MEASUREMENT_TYPE", "DELIM", "SOFTWARE", "DETREND_PARAMETERS")) continue
                val value = line.substringAfter('=').trim()
                val old = metadata.put(key, value)
                if (old != null && old != value) return failure("Conflicting metadata: $key")
            }
            val aavso = metadata["TYPE"]?.equals("EXOPLANET", ignoreCase = true) == true
            if (metadata.containsKey("TYPE") && !aavso) return failure("Unsupported observation format")
            val explicitScale = metadata["DATE_TYPE"]?.let {
                when (canonical(it)) {
                    "bjdtdb" -> ImportTimeUnit.BJD_TDB
                    "btjd" -> ImportTimeUnit.BTJD
                    "relativeminutes", "relativemin", "minutes" -> ImportTimeUnit.RELATIVE_MINUTES
                    else -> return failure("Unsupported DATE_TYPE; cannot convert to BJD_TDB")
                }
            }
            if (explicitScale != null && explicitScale != timeUnit) return failure("DATE_TYPE conflicts with selected time unit")
            if (aavso && explicitScale == null) return failure("AAVSO DATE_TYPE is required")
            val measurement = metadata["MEASUREMENT_TYPE"]?.let(::canonical)
            if (measurement != null && measurement !in setOf("rnflux", "rflux")) return failure("Measurement is not relative flux")
            if (aavso && measurement == null) return failure("AAVSO MEASUREMENT_TYPE is required")
            val declaredDelimiter = metadata["DELIM"]?.let {
                when (it.lowercase(Locale.ROOT)) {
                    "," -> ','
                    ";" -> ';'
                    "\t", "tab", "\\t" -> '\t'
                    "space", "whitespace" -> ' '
                    else -> return failure("Unsupported delimiter")
                }
            }
            fun delimiter(s: String) = declaredDelimiter ?: when {
                ',' in s -> ','
                '\t' in s -> '\t'
                ';' in s -> ';'
                else -> ' '
            }
            // Delimited formats retain empty fields and quoted commas. Do not
            // shift later numerical fields into an invalid time/flux/error cell.
            fun cells(s: String, sep: Char): List<String>? {
                if (sep == ' ') return s.trim().split(Regex("\\s+"))
                val fields = mutableListOf<String>()
                val field = StringBuilder()
                var quoted = false
                var i = 0
                while (i < s.length) {
                    val c = s[i]
                    if (c == '"') {
                        if (quoted && i + 1 < s.length && s[i+1] == '"') {
                            field.append('"'); i++
                        } else quoted = !quoted
                    } else if (c == sep && !quoted) {
                        fields.add(field.toString().trim()); field.clear()
                    } else field.append(c)
                    i++
                }
                if (quoted) return null
                fields.add(field.toString().trim())
                return fields
            }

            val timeNames = setOf("bjdtdb", "bjd", "btjd", "time", "timemin", "timeminutes",
                "relativeminutes", "relativemin", "minutes", "timestamp")
            val fluxNames = setOf("flux", "relativeflux", "relflux", "relnormflux", "normalizedflux",
                "rnflux", "rflux", "relfluxt1", "relfluxc1", "pdcsapflux", "sapflux", "kspsapflux", "corrflux", "relativefluxnormalized")
            val errorNames = setOf("err", "error", "uncertainty", "fluxerr", "fluxerror", "fluxuncertainty",
                "relativefluxerr", "relativefluxerror", "relfluxerr", "relfluxerrt1", "relfluxerrc1", "relnormfluxerr", "normalizedfluxerr",
                "pdcsapfluxerr", "sapfluxerr", "kspsapfluxerr", "corrfluxerr")
            val data = lines.filterNot { it.startsWith("#") }
            if (data.isEmpty()) return failure("No measurements")
            val first = data.first()
            val candidateHeaders = lines.takeWhile { it.startsWith("#") }
                .filterNot { '=' in it }
                .map { it.drop(1).trim() }
                .filter { line -> cells(line, delimiter(line))?.any { canonical(it) in timeNames || canonical(it) in fluxNames } == true }
            val firstCells = cells(first, delimiter(first)) ?: return failure("Invalid table row")
            val actualHeader = firstCells.any { canonical(it) in timeNames } ||
                firstCells.any { canonical(it) in fluxNames }
            val headerCandidates = candidateHeaders + if (actualHeader) listOf(first) else emptyList()
            if (headerCandidates.distinct().size > 1) return failure("Ambiguous table headers")
            val headerLine = headerCandidates.firstOrNull()
            val sep = delimiter(headerLine ?: first)
            val header = headerLine?.let { cells(it, sep)?.map(::canonical) }
            val firstData = if (actualHeader) data.drop(1) else data
            var timeCol = 0
            var fluxCol = 1
            var errorCol: Int? = 2
            var correctionCol: Int? = null
            val exoticAavso = aavso && metadata["SOFTWARE"]?.startsWith("EXOTIC", ignoreCase = true) == true &&
                metadata["DETREND_PARAMETERS"]?.split(',')?.map(::canonical) ==
                listOf("airmass", "airmasscorrectionfunction")
            if (header != null) {
                val times = header.indices.filter { header[it] in timeNames }
                val fluxes = header.indices.filter { header[it] in fluxNames }
                if (times.size != 1 || fluxes.size != 1) return failure("Ambiguous or missing time/observational flux columns")
                timeCol = times.single(); fluxCol = fluxes.single()
                val namedScale = when (header[timeCol]) {
                    "bjdtdb" -> ImportTimeUnit.BJD_TDB
                    "btjd" -> ImportTimeUnit.BTJD
                    "timemin", "timeminutes", "relativeminutes", "relativemin", "minutes" -> ImportTimeUnit.RELATIVE_MINUTES
                    else -> null // generic time/BJD uses the explicit user declaration
                }
                if (namedScale != null && namedScale != timeUnit) return failure("Header time unit conflicts with selected time unit")
                val family = header[fluxCol]
                val errors = header.indices.filter {
                    header[it] in errorNames && (header[it] !in setOf("pdcsapfluxerr", "sapfluxerr", "kspsapfluxerr", "corrfluxerr") ||
                        header[it] == family + "err")
                }
                if (errors.size > 1) return failure("Ambiguous flux uncertainty columns")
                errorCol = errors.singleOrNull()
                // EXOTIC finalized CSV already contains detrended Flux. Apply the
                // documented airmass factor only for declared EXOTIC AAVSO raw records.
                if (exoticAavso) {
                    val corrections = header.indices.filter { header[it] == "airmasscorrectionfunction" }
                    if (corrections.size != 1) return failure("Missing or ambiguous AAVSO airmass correction")
                    correctionCol = corrections.single()
                }
            } else if (aavso) {
                if (exoticAavso) correctionCol = 4
                // AAVSO declares the first three columns; additional declared
                // detrending columns cannot change their meaning.
            } else {
                // A first non-numeric row without a recognized header cannot be
                // interpreted from positional guesses.
                if (firstCells.size !in 2..3 || firstCells[0].toDoubleOrNull() == null)
                    return failure("Unrecognized table schema")
            }

            val rawPoints = mutableListOf<PhotometricDataPoint>()
            var firstTime: Double? = null
            var rejectedRows = 0
            for (line in firstData) {
                val cols = cells(line, sep)
                if (cols == null || (header != null && cols.size != header.size) ||
                    (!aavso && header == null && cols.size !in 2..3) ||
                    (header == null && exoticAavso && cols.size != 5)) {
                    rejectedRows++; continue
                }
                val tVal = cols.getOrNull(timeCol)?.toDoubleOrNull()
                val fluxVal = cols.getOrNull(fluxCol)?.toDoubleOrNull()
                if (tVal == null || fluxVal == null || !tVal.isFinite() || !fluxVal.isFinite() || fluxVal <= 0.0) {
                    rejectedRows++; continue
                }
                val errorText = errorCol?.let { cols.getOrNull(it) }
                val missingError = errorText == null || errorText.trim().lowercase(Locale.ROOT) in setOf("", "na", "nan", "null")
                val errVal = if (missingError) Double.NaN else errorText?.toDoubleOrNull()
                if (!missingError && (errVal == null || !errVal.isFinite() || errVal <= 0.0)) {
                    rejectedRows++; continue
                }
                val correction = correctionCol?.let { cols.getOrNull(it)?.toDoubleOrNull() } ?: if (correctionCol == null) 1.0 else Double.NaN
                if (!correction.isFinite() || correction <= 0.0) { rejectedRows++; continue }
                if (when (timeUnit) {
                    ImportTimeUnit.BJD_TDB -> tVal <= 2_400_000.0
                    ImportTimeUnit.BTJD -> tVal !in 0.0..100_000.0
                    ImportTimeUnit.RELATIVE_MINUTES -> false
                }) { rejectedRows++; continue }
                if (firstTime == null) firstTime = tVal
                val t0 = firstTime ?: tVal
                val (bjd, minutes) = when (timeUnit) {
                    ImportTimeUnit.BJD_TDB -> tVal to (tVal - t0) * 1440.0
                    ImportTimeUnit.BTJD -> (2457000.0 + tVal) to (tVal - t0) * 1440.0
                    ImportTimeUnit.RELATIVE_MINUTES -> 0.0 to (tVal - t0)
                }
                val flux = fluxVal / correction
                val error = (errVal ?: Double.NaN) / correction
                if (!flux.isFinite() || flux <= 0 || !minutes.isFinite() ||
                    (!missingError && (!error.isFinite() || error <= 0))) { rejectedRows++; continue }
                rawPoints.add(PhotometricDataPoint(minutes, bjd, flux, error))
            }
            // Identical repeated measurements are one observation, not more
            // evidence. Conflicting measurements at one epoch are ambiguous:
            // discard the entire group instead of choosing a favorable value.
            val unique = rawPoints.groupBy { it.minuteOffset }.values.mapNotNull { it.distinct().singleOrNull() }
            rejectedRows += rawPoints.size - unique.size
            if (unique.isEmpty()) return failure("No valid measurements for resolved schema; rejected rows=$rejectedRows")
            val sortedFlux = unique.map { it.relativeFlux }.sorted()
            val baseline = sortedFlux[(sortedFlux.size * 0.75).toInt().coerceIn(0, sortedFlux.lastIndex)]
            val normalized = unique.map { pt ->
                pt.copy(relativeFlux = pt.relativeFlux / baseline, fluxError = pt.fluxError / baseline)
            }.filter { it.relativeFlux.isFinite() && it.relativeFlux > 0 && (it.fluxError.isNaN() || (it.fluxError.isFinite() && it.fluxError > 0)) }
            rejectedRows += unique.size - normalized.size
            val schemaNote = if (header != null) "Named columns" else if (aavso) "AAVSO relative flux" else "Legacy time, flux[, uncertainty]"
            val correctionNote = if (correctionCol != null) "; EXOTIC AAVSO flux and uncertainty divided by declared airmass correction" else "; no extra detrending"
            return ParsedPhotometricImport(normalized, timeScale,
                "$originNote; $schemaNote$correctionNote; rejected rows=$rejectedRows; missing uncertainty remains unknown")
        }
    }
}
