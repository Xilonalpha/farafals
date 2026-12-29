package com.synthesis.domain.model.cosmology

enum class ShadowDistanceKind { ANGULAR_DIAMETER, LUMINOSITY }

data class BlackHoleTarget(
    val id: String = "m87",
    val name: String = "M87*",
    val massSolar: Double = 6.5e9,
    val distanceMpc: Double = 16.8,
    val spinParameterAStar: Double = 0.9,
    val discoveryMethod: String = "Event Horizon Telescope (EHT)",
    val description: String = "Supermassive black hole at the center of galaxy M87.",
    val literatureCitation: String = "EHT Collaboration (2019, ApJL 875:L1–L6)",
    val parameterUncertaintyNote: String = "M = (6.5 ± 0.7)×10⁹ M☉, D = 16.8 ± 0.8 Mpc; spinul a* este scenariu asumat din modele GRMHD (neconstrâns unic).",
    val isSpinAssumed: Boolean = true,
    val isBinaryMergerContext: Boolean = false,
    val binaryTotalMassSolar: Double? = null,
    val distanceKind: ShadowDistanceKind = ShadowDistanceKind.ANGULAR_DIAMETER
)

data class RelativisticBlackHoleProfile(
    val schwarzschildRadiusKm: Double = 0.0,
    val eventHorizonRadiusKm: Double = 0.0,
    val iscoRadiusKm: Double = 0.0,
    val photonSphereRadiusKm: Double = 0.0,
    val shadowDiameterMicroArcsec: Double? = null,
    val novikovThorneIscoEfficiencyPercent: Double = 0.0,
    val iscoVelocityFractionC: Double = 0.0,
    val hawkingTemperatureKelvin: Double = 0.0,
    val zamoCoordinateToProperTimeRatioAt1_5Horizon: Double? = null,
    val evaporationLifetimeYears: Double = 0.0,
    val sourceFrameSchwarzschildIscoScaleHz: Double? = null,
    val gravitationalWaveRadiatedMassSolar: Double? = null,
    val gwMergerMassRatioQ: Double? = null,
    val gwMergerScenarioNote: String = "N/A — gaură neagră izolată (frecvența și energia GW necesită context binar de fuziune).",
    val spinOrbitDirection: String = "PROGRADE",
    val shadowModelNote: String = "Referință Schwarzschild 2√27 r_g/D, nu predicție Kerr; necesită distanță unghiulară pentru surse cosmologice. Separat de inelul EHT măsurat.",
    val evaporationModelNote: String = "Estimare de ordin de mărime Schwarzschild (Page 1976; neglijează efectul spinului Kerr și spectrul complet al particulelor)."
)
