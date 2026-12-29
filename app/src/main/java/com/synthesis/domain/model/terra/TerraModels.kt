package com.synthesis.domain.model.terra

/**
 * Universal domain models for the Terra Incognita Frontier Engine.
 * Represents cutting-edge geophysical, abyssal oceanographic, and deep-mantle frontiers.
 */
enum class TerraDomain(val displayName: String, val badgeColorHex: Long) {
    HADAL_OCEANS("Oceane Hadale & Abisale", 0xFF00E5FF),
    DEEP_MANTLE_WATER("Apă Legată în Mineralele Mantalei", 0xFF00E676),
    THEIA_LLSVP("Reminiscențe Theia & LLSVP", 0xFFFF9100),
    GEOMAGNETIC_SAA("Anomalia Atlanticului de Sud", 0xFFFF5252),
    DEEP_BIOSPHERE("Biosfera Profundă & Radioliză", 0xFFE040FB),
    ABYSSAL_HEAT_ENGINE("Transportorul Termic Abisal", 0xFF448AFF),
    ANTARCTIC_SUBGLACIAL("Antarctica Subglaciară (BedMachine)", 0xFF80DEEA)
}

data class TerraFrontierMystery(
    val id: String,
    val title: String,
    val domain: TerraDomain,
    val misconception: String,           // Percepție eronată comună
    val scientificDiscovery: String,      // Descoperire & Realitate științifică
    val physicalPrinciple: String,       // Formula / Principiul fizic
    val keyMetricLabel: String,
    val keyMetricValue: String,
    val implicationsForLife: String
)

data class HadalTrenchProfile(
    val name: String,
    val location: String,
    val maxDepthMeters: Int,
    val pressureAtmospheres: Double,
    val unmappedFloorPercent: Double?,
    val temperatureCelsius: Double,
    val chemicalEnergySource: String,
    val primaryEndemicOrganisms: List<String>,
    val mappingCoverageProvenance: String = "GEBCO Seabed 2030, GEBCO_2026 (27 aprilie 2026): 28,7% la standarde moderne global; fără procent local validat pentru fiecare fosă.",
    val depthUncertaintyMeters: Int? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val depthReference: String? = null
)

data class MantleWaterHydrationState(
    val mineralPhase: String,            // e.g. "Ringwoodite (γ-olivine)"
    val depthRangeKm: String,            // e.g. "520 - 660 km"
    val hydrationCapacityWeightPercent: Double, // e.g. 1.5%
    val estimatedWaterMassKg: Double,    // e.g. 2.1e21 kg
    val ratioToSurfaceOceans: Double,    // e.g. 1.5x all oceans
    val subductionWaterPumpRateMtYear: Double // Megatons pumped/year
)

data class GeomagneticAnomalousState(
    val regionName: String,
    val currentIntensityMicroTesla: Double, // Normal Earth is ~30-60 µT, SAA is ~22-24 µT
    val intensityDecayRatePerDecadePercent: Double,
    val northMagneticDriftKmPerYear: Double,
    val lowEarthOrbitRadiationRisk: String, // "CRITICĂ (Van Allen Seep)", "MODERATĂ", "NOMINALĂ"
    val isSplittingIntoDoubleCore: Boolean,
    val isProjectionModel: Boolean = true,
    val modelBasis: String = "Referință geofizică, nu observație live"
)

data class DeepBiosphereMetrics(
    val maxExploredDepthKm: Double,
    val totalEstimatedSubsurfaceBiomassGtCarbon: Double, // ~15-23 Gt C
    val primaryEnergyMechanism: String,  // e.g. "Radioliza Apei (U, Th, 40K) -> H2 abiotik"
    val doublingTimeYears: String        // Microorganisms dividing once every 100 - 10,000 years!
)

data class AntarcticSubglacialLake(
    val id: String,
    val name: String,
    val region: String,
    val iceThicknessMeters: Double?,
    val estimatedWaterDepthMeters: Double?,
    val pressureAtmospheres: Double,
    val isolationAgeYears: String,
    val extremaType: String,
    val geothermalHeatFluxMwM2: Double?,
    val researchStatus: String,
    val scientificSignificance: String,
    val sourceReference: String? = null,
    val geothermalUncertaintyMwM2: Double? = null
)

data class AntarcticBedrockFeature(
    val id: String,
    val name: String,
    val type: String,
    val bedrockElevationMeters: Int?,
    val iceCoverThicknessMeters: Int?,
    val locationDescription: String,
    val discoveryMethod: String,
    val isostaticReboundEstimateMeters: Int?,
    val description: String,
    val sourceReference: String? = null
)

data class PolarAltimetryState(
    val activeMission: String,
    val sensorType: String,
    val photonCountPerPulse: String,
    val pulseRepetitionRateHz: String = "10.000 Hz (10 kHz, pas orizontal ~70 cm)",
    val totalIceVolumeKm3: Double,
    val annualIceMassBalanceGtYear: Double,
    val seaLevelEquivalentTotalMeters: Double,
    val iceVelocityMaxMetersPerYear: Double,
    val radarPenetrationDepthMeters: Int?,
    val lastCalibrationTime: String,
    val isHistoricalReference: Boolean = true,
    val referenceEpochAndSources: String = "Valori istorice din literatură; a consulta referința fiecărei înregistrări."
)

data class IsostaticReboundSimulation(
    val iceMeltPercent: Float,
    val iceVolumeLostKm3: Double,
    val globalSeaLevelRiseMeters: Double,
    val crustalReboundMaxMeters: Double,
    val newExposedLandAreaKm2: Double,
    val crustalReboundMeanMeters: Double = crustalReboundMaxMeters,
    val isSimplifiedLinearModel: Boolean = true,
    val modelUncertaintyNote: String = "Model izostatic liniar de ordinul I (grosime medie 2.160 m / maxim local ~4.200 m; aria expusă este scalare liniară orientativă, nu simulare hipsometrică BedMachine/GIA vâscoelastică)."
)
