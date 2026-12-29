package com.synthesis.domain.model.exoplanet

/**
 * Domain models for the 5 advanced discovery engines:
 * 1. Biosignatures & Technosignatures (Chemical disequilibrium & Dyson megastructure light curve asymmetry)
 * 2. False-Positive Rescuer (Gaia DR3 dilution de-blender recovering rocky planets mislabeled as grazing binaries)
 * 3. Multi-Sector Harmonic Stitcher (Cross-sector multi-year ephemeris stitcher)
 * 4. 1D Planetary Climate Simulator (Budyko-Sellers energy balance & runaway greenhouse bifurcation)
 * 5. Live Transit Sky Radar (Ephemeris countdown & observation planner)
 */

// 1. Astrobiology & Biosignature Models
data class AtmosphericMolecule(
    val formula: String,
    val name: String,
    val abundancePpm: Double,
    val detectionSigma: Double,
    val isBiosignatureCandidate: Boolean,
    val isTechnosignatureCandidate: Boolean
)

data class BiosignatureAssessment(
    val planetName: String,
    val hostStar: String,
    val equilibriumTempK: Double,
    val thermodynamicDisequilibriumMetric: Double, // Single-reaction energy proxy (J/mol atmosphere), NaN if unavailable
    val detectedMolecules: List<AtmosphericMolecule>,
    val biosignatureScore: Double, // Heuristic screening score (0 - 100), not a calibrated biological probability
    val biologicalExplanation: String,
    val abioticAlternativeRisk: String,
    val isThermodynamicEnergyFromO3Proxy: Boolean = false,
    val thermodynamicAssumptions: String = "Gaz ideal 1 bar, ΔG°(T) = ΔH° - T·ΔS° pentru CH4(g)+2O2(g)->CO2(g)+2H2O(g); energie disponibilă, nu echilibru chimic complet",
    val retrievalAssumptionsNote: String = ""
)

data class TechnosignatureCandidate(
    val candidateName: String,
    val hostStar: String,
    val transitAsymmetryIndex: Double, // Ingress vs Egress slope difference
    val ingressDurationHours: Double,
    val egressDurationHours: Double,
    val depthVariancePpm: Double,
    val cfcPollutionSigma: Double?, // e.g. CFC-11 or CFC-12 absorption bands
    val artificialMegastructureProbability: Double, // Legacy field retained for compatibility; no calibrated probability available, NOT calibrated probability
    val physicalDescription: String,
    val naturalPhenomenaHypothesis: String,
    val heuristicAnomalyIndex: Double = Double.NaN,
    val eventSegmentAndVarianceDefinition: String = ""
)

// 2. Dilution De-Blender Models (False Positive Rescuer)
data class DilutionRescueCandidate(
    val candidateName: String,
    val ticId: String,
    val originalNasaStatus: String, // e.g. "False Positive (FP - Grazing EB)"
    val observedTransitDepthPpm: Double,
    val targetStarMagGaia: Double,
    val blendingStarMagGaia: Double,
    val angularSeparationArcsec: Double,
    val stellarRadiusSun: Double,
    // De-blended true astrophysical properties
    val dilutionCorrectionFactor: Double,
    val trueTransitDepthPpm: Double,
    val apparentRadiusEarth: Double,
    val trueCorrectedRadiusEarth: Double,
    val isRescuedToRockyPlanet: Boolean,
    val rescueVerdict: String
)

// 3. Multi-Sector Harmonic Stitcher Models
data class HarmonicPeriodHypothesis(
    val harmonicIndexK: Int,
    val periodDays: Double,
    val semiMajorAxisAu: Double,
    val isHabitableZone: Boolean,
    val isRuledOutBySurveyCoverage: Boolean,
    val ruleOutReason: String?,
    val timingResidualsMinutes: Map<Int, Double> = emptyMap()
)

/** Shared FITS timing provenance; alias pages are recomputable from these inputs. */
data class HarmonicObservedRecipe(
    val first: Triple<Int, Double, String>,
    val second: Triple<Int, Double, String>,
    val epochs: List<Triple<Int, Double, String>>,
)

data class HarmonicStitchCandidate(
    val candidateName: String,
    val ticId: String,
    val epoch1Btjd: Double,
    val sector1: String,
    val epoch2Btjd: Double,
    val sector2: String,
    val deltaDays: Double,
    val candidateHarmonics: List<HarmonicPeriodHypothesis>,
    val referenceAliasPeriodDays: Double, // k=1, not a measured period or a unique solution
    val referenceSemiMajorAxisAu: Double, // conditional on the reference period and an assumed stellar mass
    val stellarTeffK: Double,
    val isHabitableZone: Boolean,
    val coverageStatus: String = "UNKNOWN_NO_VERIFIED_FITS_COVERAGE",
    val maxHarmonicKChecked: Int = 25,
    val preconfiguredWindowsNote: String = "",
    val observedRecipe: HarmonicObservedRecipe? = null,
)

// 4. 1D Energy Balance Climate Simulator Models
enum class ClimateRegime(val title: String, val description: String) {
    RUNAWAY_GREENHOUSE("Runaway Greenhouse (Venusian Hell)", "Heuristic high-temperature regime; atmospheric composition and oceans not established."),
    TROPICAL_SUPER_HABITABLE("Warm maritime model regime", "Model predicts warm conditions; biodiversity and oceans are not established."),
    TEMPERATE_EARTH_LIKE("Temperate (Earth-Analog)", "Model temperate regime; circulation and liquid oceans are not established."),
    SNOWBALL_GLACIATED("Snowball Glaciation", "Modeled ice-albedo regime, not observed surface ice."),
    AIRLESS_RADIATIVE_REFERENCE("Airless radiative reference", "Effective blackbody emission temperature; no atmosphere, surface temperature map, or ice inference.")
}

data class ClimateSimulationResult(
    val planetName: String,
    val stellarInsolationSolar: Double,
    val co2LevelBar: Double,
    val surfacePressureBar: Double,
    val bondAlbedo: Double,
    val greenhouseWarmingK: Double,
    val meanSurfaceTempC: Double,
    val polarIceLatitudeDeg: Double, // 90° = ice-free, 0° = completely frozen snowball
    val liquidOceanCoveragePercent: Double, // Conditional model estimate; NaN when unavailable
    val climateRegime: ClimateRegime,
    val runawayThresholdInsolation: Double,
    val snowballThresholdInsolation: Double,
    val climateSummary: String,
    val iceFreeSurfaceFractionPercent: Double = liquidOceanCoveragePercent,
    val converged: Boolean = false,
    val iterationsUsed: Int = 0,
    val convergenceResidualK: Double = Double.NaN,
    val effectiveRadiativeTemperatureK: Double? = null
)

// 5. Live Transit Sky Radar Models
data class LiveTransitTarget(
    val candidateName: String,
    val ticId: String,
    val constellation: String,
    val rightAscension: String,
    val declination: String,
    val apparentVisualMag: Double?,
    val periodDays: Double,
    val transitDurationHours: Double?,
    val nextTransitEpochBtjd: Double?,
    val hoursUntilIngress: Double?,
    val transitDepthPpm: Double?,
    val amateurTelescopeFeasibility: String, // e.g. "Feasible (8-inch SCT + CMOS)"
    val isInProgress: Boolean = false,
    val timeScale: String = "BTJD",
    val ephemerisReferenceDate: String = "Referință statică din literatură (neactualizată live)",
    val ephemerisUncertaintyNote: String = "Efemeridă statică de referință; propagarea pe mai mulți ani acumulează incertitudine — verificați NASA ExoFOP/ETD live.",
    val isLiveEphemeris: Boolean = false
)

// ==================== 2026 ADVANCED MODULES ====================

// 6. Smart Scope Direct-Sync Models (ZWO Seestar S50/S30, DWARF 3, Vaonis Vespera, Unistellar, Celestron Origin, ASCOM Alpaca)
enum class SmartScopeModel(
    val label: String,
    val defaultPort: Int,
    val protocol: String,
    val defaultIp: String = "192.168.1.100"
) {
    ZWO_SEESTAR_S50("ZWO Seestar S50 / S30", 4700, "Seestar TCP/JSON-RPC API", "192.168.110.1"),
    DWARF_3("DwarfLab DWARF II / 3", 9988, "DwarfLab WebSocket/REST", "192.168.88.1"),
    VAONIS_VESPERA("Vaonis Vespera / Stellina", 8080, "Vaonis Native REST", "192.168.42.1"),
    UNISTELLAR_EVSCOPE("Unistellar eVscope 2 / Odyssey", 5000, "Unistellar Socket Protocol", "192.168.14.1"),
    CELESTRON_ORIGIN("Celestron Origin Smart Scope", 4030, "Celestron Origin Aux/REST", "192.168.4.1"),
    ASCOM_ALPACA("ASCOM Alpaca (N.I.N.A. / ASIAIR)", 11112, "ASCOM Standard REST", "192.168.1.100")
}

data class SmartTelescopeTelemetry(
    val model: SmartScopeModel = SmartScopeModel.ZWO_SEESTAR_S50,
    val ipAddress: String = "192.168.110.1",
    val port: Int = 4700,
    val isConnected: Boolean = false,
    val isSlewing: Boolean = false,
    val slewProgressPercent: Int = 0,
    val batteryPercent: Int = 0,
    val sensorTempC: Double = 0.0,
    val isTracking: Boolean = false,
    val isStacking: Boolean = false,
    val exposureTimeSec: Double = 10.0,
    val stackedFramesCount: Int = 0,
    val targetName: String? = null,
    val targetRa: String? = null,
    val targetDec: String? = null,
    val currentRaHours: Double? = null,
    val currentDecDegrees: Double? = null,
    val liveLog: List<String> = emptyList()
)

// 7. PLATO Asteroseismology & Age Solver Models (ESA 2026)
data class PlatoAsteroseismicResult(
    val starName: String,
    val ticId: String,
    val nuMaxMicroHz: Double, // Frequency of maximum oscillation power
    val deltaNuMicroHz: Double, // Large frequency separation of p-modes
    val teffK: Double,
    val metallicityFeH: Double,
    val observedTransitDepthPpm: Double,
    // Asteroseismically solved stellar parameters (scaling relation estimates)
    val stellarMassSun: Double,
    val stellarRadiusSun: Double,
    val meanStellarDensitySun: Double,
    val surfaceGravityLogG: Double,
    val stellarAgeGyr: Double?, // Null when the scaling proxy is outside its reportable range.
    val mainSequenceLifetimeGyr: Double,
    // Exoplanet radius from scaling relation
    val planetRadiusEarth: Double,
    val planetRadiusErrorPercent: Double,
    val isOldEnoughForLife: Boolean,
    val habitabilityVerdict: String,
    val asteroseismicMethodSummary: String,
    val isAgeFromZamsScalingApproximation: Boolean = true,
    val isUncertaintyNominalScenario: Boolean = true,
    val uncertaintyProvenanceNote: String = "Incertitudine nominală de scenariu PLATO (2% R*, 1.5% adâncime), nu erori măsurate individual.",
    val literatureProvenance: String = "",
    val isHistoricalBenchmark: Boolean = true
)

// 8. JWST Atmospheric Transmission Synthesizer Models (Cycle 4/5)
data class SpectralBandPoint(
    val wavelengthMicrons: Double,
    val transitDepthPpm: Double,
    val absorbingMolecule: String?,
    val instrumentalErrorPpm: Double
)

data class JwstTransmissionSpectrumResult(
    val planetName: String,
    val hostStar: String,
    val equilibriumTempK: Double,
    val surfaceGravityMs2: Double,
    val scaleHeightKm: Double,
    val transmissionSpectroscopyMetric: Double, // TSM (Kempton et al. 2018)
    val emissionSpectroscopyMetric: Double, // ESM (Kempton et al. 2018)
    val jwstFollowUpPriority: String, // Screening tier (requires ETC/PandExo validation)
    val detectedAbsorptionFeatures: List<String>, // Legacy alias; see modeledAbsorptionFeatures
    val spectrumPoints: List<SpectralBandPoint>,
    val photochemistryDetected: Boolean, // Legacy alias; see photochemistryModeled
    val atmosphericSummary: String,
    val id: String = planetName,
    val targetName: String = planetName,
    val ticId: String = hostStar,
    val instrumentFacility: String = "JWST / NIRSpec PRISM (Model Teoretic)",
    val planetRadiusEarth: Double = 0.0,
    val noveltyIndexPercent: Double = 0.0,
    val scientificVerdict: String = "Necomparat cu registrul public",
    val maxDeviationSigma: Double = 0.0,
    val reducedChiSquared: Double = 0.0,
    val totalDataPointsAnalyzed: Int = 0,
    val anomaliesCount: Int = 0,
    val publicArchiveStatus: String = "Model teoretic (necomparat)",
    val identifiedAnomalies: List<Any> = emptyList(),
    val modeledAbsorptionFeatures: List<String> = detectedAbsorptionFeatures,
    val photochemistryModeled: Boolean = photochemistryDetected,
    val assumedMeanMolecularWeightAmu: Double = 2.3,
    val hasMeasuredMagnitudes: Boolean = true,
    val isScenarioModel: Boolean = true,
    val instrumentalNoiseModelNote: String = "Eroare euristică de zgomot fotonic (nu simulare oficială JWST ETC / PandExo).",
    val scaleHeightToRadiusRatio: Double = 0.0,
    val isThinAtmosphereApproxValid: Boolean = true,
    val thinAtmosphereWarning: String? = null
) {
    val spectralPoints get() = spectrumPoints
}

// 9. Exomoon Inversion & Tidal Heating Ocean Models
enum class TidalOceanRegime(val title: String, val description: String) {
    SUSTAINED_SUB_SURFACE_OCEAN("Scenariu Ocean Subglaciar (Analog Europa/Enceladus)", "Modelul termic mareic indică condiții compatibile cu un strat lichid sub calota de gheață (scenariu ipotetic, nu apă confirmată)."),
    HYPER_VOLCANIC_MAGMA_OCEAN("Scenariu Vulcanism Mareic Extrem (Analog Io)", "Disiparea mareică modelată depășește pragul de topire silicat."),
    FROZEN_SOLID_ICE("Scenariu Înghețat (Disipare Mareică Insuficientă)", "Fluxul mareic modelat este insuficient pentru menținerea unui ocean subglaciar."),
    TIDALLY_LOCKED_DRY_ROCK("Scenariu Rocă Uscată", "Modelul sugerează pierdere severă de volatili.")
}

data class ExomoonTidalOceanResult(
    val moonName: String,
    val hostPlanet: String,
    val hostStar: String,
    val planetMassJupiter: Double,
    val moonMassEarth: Double,
    val moonRadiusEarth: Double,
    val semiMajorAxisMoonKm: Double,
    val orbitalEccentricity: Double, // Moon orbital eccentricity e_moon (tidal heating)
    // Orbital perturbation observables
    val hillRadiusKm: Double,
    val isDynamicallyStable: Boolean,
    val ttvAmplitudeSeconds: Double, // Transit Timing Variation
    val tdvAmplitudeSeconds: Double, // Transit Duration Variation
    val ttvTdvPhaseShiftRad: Double, // Classic pi/2 signature for moon confirmation
    // Geophysics & Tidal Ocean
    val tidalHeatFluxWattsM2: Double, // W / m^2
    val estimatedIceShellThicknessKm: Double,
    val oceanVolumeEarthOceans: Double,
    val oceanRegime: TidalOceanRegime,
    val astrobiologicalPotential: String,
    val planetOrbitalEccentricity: Double = 0.0, // Planet eccentricity e_planet (Domingos et al. 2006 Hill stability)
    val isWaterPresenceScenarioOnly: Boolean = true,
    val oceanModelAssumptions: String = "Scenariu termic teoretic (k2/Q = 1.5e-3, strat exterior ipotetic 8% apă-gheață din raza lunii, volum calculat ca înveliș sferic exact); nu confirmă prezența apei."
)

// 10. Space Weather Magnetospheric Shielding Models (M-Dwarf Flares & CMEs)
enum class ShieldingVerdict(val title: String, val description: String) {
    MODELED_LOW_EROSION_RISK("Risc Modelat Scăzut de Erodare (Scenariu Retenție)", "În scenariul modelat, magnetopauza depășește 2 R_p și durata de retenție depășește 4 Gyr (nu confirmă locuibilitatea)."),
    CRITICAL_STRIPPING_WARNING("Risc Modelat Moderat/Ridicat de Compresie", "Presiunea dinamică a vântului stelar comprimă magnetopauza și accelerează pierderea non-termică modelată."),
    MODELED_SEVERE_EROSION_RISK("Risc Modelat Sever de Erodare Atmosferică", "În scenariul instantaneu modelat, compresia magnetosferei și rata de pierdere sugerează risc sever de eroziune (nu confirmă absența atmosferei).")
}

data class MagnetosphereShieldingResult(
    val planetName: String,
    val hostStar: String,
    val semiMajorAxisAu: Double,
    val stellarWindVelocityKms: Double,
    val stellarWindDensityProtonsCm3: Double,
    val stellarXuvFluxEarthUnits: Double,
    val coreMassFraction: Double,
    val rotationPeriodHours: Double,
    // Derived magnetic properties
    val dipoleMagneticMomentEarthUnits: Double,
    val surfaceMagneticFieldGauss: Double,
    val solarWindRamPressureNanoPa: Double,
    val magnetopauseStandoffRadiusRp: Double, // algebraic pressure-balance solution, in planetary radii
    val atmosphericMassLossRateKgS: Double, // Total = thermal XUV + non-thermal ion pickup
    val estimatedAtmosphericLifetimeGyr: Double,
    val shieldingVerdict: ShieldingVerdict,
    val spaceWeatherAnalysis: String,
    val thermalXuvLossRateKgS: Double = atmosphericMassLossRateKgS,
    val nonThermalIonLossRateKgS: Double = 0.0,
    val rawAtmosphericLifetimeGyr: Double = estimatedAtmosphericLifetimeGyr,
    val isEarthScaledAtmosphereScenario: Boolean = true,
    val modelAssumptionsNote: String = "Scenariu modelat: pierderea termică XUV (Owen & Wu 2013, ε=0.12) este separată de eroziunea non-termică modulată magnetic; masă atmosferică inițială scalată după Pământ.",
    val assumedScenarioInputsNote: String = "Rotația, structura nucleului, vântul și fluxul XUV sunt intrări de scenariu; furnizarea unei valori nu dovedește măsurarea ei."
) {
    val exteriorMagnetopauseRp: Double? get() =
        magnetopauseStandoffRadiusRp.takeIf { it.isFinite() && it > 1.0 }

    val scenarioInputValues: String get() =
        "P_rot=$rotationPeriodHours h; f_core=$coreMassFraction; v_wind=$stellarWindVelocityKms km/s; " +
            "n_p=$stellarWindDensityProtonsCm3 cm⁻³; F_XUV=$stellarXuvFluxEarthUnits × 4.5 mW/m²."
    val interpretationLimit: String get() =
        "Scenariu instantaneu, nu observație. Timpul M_atm / (dM/dt) nu este evoluție integrată și nu confirmă absența atmosferei. " +
            "Vântul și XUV sunt intrări locale la orbită, fără rescalare după distanță."
}
