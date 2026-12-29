package com.synthesis.engine.exoplanet

import com.synthesis.domain.model.exoplanet.ClimateRegime
import com.synthesis.domain.model.exoplanet.ClimateSimulationResult
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*

/**
 * 1D Budyko-Sellers Energy Balance Climate Simulator (deterministic climatic screening model).
 *
 * Implements Budyko (1969) / Sellers (1969) / North (1975) / Kopparapu et al. (2013)
 * energy balance equations with ice-albedo feedback, explicit convergence tracking,
 * and single-state mutually exclusive regime classification.
 */
@Singleton
class EnergyBalanceClimateEngine @Inject constructor() {

    private val SOLAR_CONSTANT = 1361.0 // W/m^2 (Earth insolation S_0)

    fun simulateClimate(
        planetName: String,
        stellarInsolationSolar: Double,
        co2LevelBar: Double,
        surfacePressureBar: Double,
        baseOceanAlbedo: Double = 0.25,
        iceAlbedo: Double = 0.65,
        surfaceWaterFraction: Double? = null
    ): ClimateSimulationResult {
        require(stellarInsolationSolar.isFinite() && stellarInsolationSolar > 0.0 && stellarInsolationSolar <= Double.MAX_VALUE / SOLAR_CONSTANT) {
            "Insolația stelară trebuie să fie finită și > 0 (primit: $stellarInsolationSolar)."
        }
        require(co2LevelBar.isFinite() && co2LevelBar >= 0.0) {
            "Presiunea parțială CO2 trebuie să fie finită și ≥ 0 (primit: $co2LevelBar)."
        }
        require(surfacePressureBar.isFinite() && surfacePressureBar >= 0.0) {
            "Presiunea de suprafață trebuie să fie finită și ≥ 0 (primit: $surfacePressureBar)."
        }
        require(co2LevelBar <= surfacePressureBar) {
            "Presiunea parțială CO2 ($co2LevelBar bar) nu poate depăși presiunea totală la suprafață ($surfacePressureBar bar)."
        }
        require(baseOceanAlbedo.isFinite() && baseOceanAlbedo in 0.0..1.0) {
            "Albedoul de bază al suprafeței trebuie să fie în [0, 1] (primit: $baseOceanAlbedo)."
        }
        require(iceAlbedo.isFinite() && iceAlbedo in 0.0..1.0) {
            "Albedoul gheții trebuie să fie în [0, 1] (primit: $iceAlbedo)."
        }

        require(surfaceWaterFraction == null || (surfaceWaterFraction.isFinite() && surfaceWaterFraction in 0.0..1.0)) { "Invalid surface water fraction" }
        // Preserve the difference between global radiative flux and the mean of local surface temperatures.
        // T_eff is the blackbody temperature of the total emitted power over 4πR² (not a local temperature),
        // with no internal heat and unit emissivity. A vacuum scenario has no modeled water/ice or runaway threshold.
        if (surfacePressureBar == 0.0) {
            val fluxMean = (stellarInsolationSolar * SOLAR_CONSTANT * (1.0 - baseOceanAlbedo)) / 4.0
            val effectiveK = fluxMean.pow(0.25) / 5.670374419e-8.pow(0.25)
            return ClimateSimulationResult(
                planetName = planetName,
                stellarInsolationSolar = stellarInsolationSolar,
                co2LevelBar = co2LevelBar,
                surfacePressureBar = surfacePressureBar,
                bondAlbedo = baseOceanAlbedo,
                greenhouseWarmingK = 0.0,
                meanSurfaceTempC = Double.NaN,
                polarIceLatitudeDeg = Double.NaN,
                liquidOceanCoveragePercent = Double.NaN,
                climateRegime = ClimateRegime.AIRLESS_RADIATIVE_REFERENCE,
                runawayThresholdInsolation = Double.NaN,
                snowballThresholdInsolation = Double.NaN,
                climateSummary = "Scenariu fără atmosferă: temperatură radiativă efectivă (corp negru, fără căldură internă), nu temperatură medie de suprafață. Nicio inferență despre gheață, lichid sau vapori.",
                iceFreeSurfaceFractionPercent = Double.NaN,
                effectiveRadiativeTemperatureK = effectiveK
            )
        }
        // 1. Greenhouse Warming Model:
        // Pressure coupling smoothly reduces Delta T_GH -> 0 K for airless / vacuum worlds (P -> 0 bar),
        // while preserving calibrated pressure-broadened behavior at P >= 0.01 bar.
        val pressureCoupling = (surfacePressureBar / 0.01).coerceIn(0.0, 1.0)
        val logCo2 = if (co2LevelBar > 0.0) ln((co2LevelBar / 0.0004).coerceAtLeast(0.001)) else ln(0.001)
        val rawGreenhouse = (5.35 * logCo2 * 0.8 + 33.0 * surfacePressureBar.pow(0.3)).coerceIn(0.0, 180.0)
        val greenhouseWarmingK = (rawGreenhouse * pressureCoupling).coerceIn(0.0, 180.0)

        // 2. Empirical thresholds internal to this toy scenario, NOT Kopparapu HZ boundaries:
        val runawayThreshold =
            (1.12 * (1.0 + 0.05 * ln(surfacePressureBar.coerceAtLeast(0.1)))).coerceIn(0.95, 1.80)
        val snowballThreshold = if (co2LevelBar <= 0.0) {
            0.98
        } else {
            (0.82 - 0.10 * ln((co2LevelBar / 0.0004).coerceAtLeast(1e-4))).coerceIn(0.25, 0.98)
        }

        // 3. Iterative Energy Balance with Ice-Albedo Feedback and explicit convergence check
        var iceLatDeg = 65.0
        var meanTempK = 288.0
        val maxIterations = 50
        var iterationsUsed = 0
        var residualK = Double.POSITIVE_INFINITY
        var converged = false

        for (iter in 1..maxIterations) {
            iterationsUsed = iter
            val prevTempK = meanTempK
            val prevIceLat = iceLatDeg

            val iceFraction = (1.0 - sin(Math.toRadians(iceLatDeg))).coerceIn(0.0, 1.0)
            val effectiveAlbedo = (1.0 - iceFraction) * baseOceanAlbedo + iceFraction * iceAlbedo

            val absorbedFlux = (stellarInsolationSolar * SOLAR_CONSTANT * (1.0 - effectiveAlbedo)) / 4.0
            val teffK = absorbedFlux.pow(0.25) / 5.670374e-8.pow(0.25)
            meanTempK = teffK + (greenhouseWarmingK * (1.0 - effectiveAlbedo * 0.4))

            // North (1975) / Budyko-Sellers 2nd Legendre mode:
            // T(phi) = T_mean - DeltaT * (sin^2(phi) - 1/3) => sin^2(phi_ice) = 1/3 + (T_mean - 263.15) / DeltaT
            val equatorToPoleDelta = 42.0
            val sin2Lat = ((1.0 / 3.0) + (meanTempK - 263.15) / equatorToPoleDelta).coerceIn(0.0, 1.0)
            iceLatDeg = Math.toDegrees(asin(sqrt(sin2Lat))).coerceIn(0.0, 90.0)

            residualK = abs(meanTempK - prevTempK)
            if (residualK < 1e-4 && abs(iceLatDeg - prevIceLat) < 1e-3) {
                converged = true
                break
            }
        }

        // Single mutually-exclusive regime decision (Runaway takes precedence over Snowball if extreme greenhouse pushes T > 350 K)
        val rawRunaway = stellarInsolationSolar > runawayThreshold || meanTempK > 350.0
        val rawSnowball = !rawRunaway && (stellarInsolationSolar < snowballThreshold || iceLatDeg < 32.0)

        val steamAlbedo = 0.45
        val steamAbsorbedFlux = (stellarInsolationSolar * SOLAR_CONSTANT * (1.0 - steamAlbedo)) / 4.0
        val steamRadiatingTempK = steamAbsorbedFlux.pow(0.25) / 5.670374e-8.pow(0.25)
        val steamOpticalDepth = (6.0 + 4.0 * (stellarInsolationSolar / runawayThreshold.coerceAtLeast(0.1)).coerceAtLeast(1.0)).coerceAtMost(40.0)
        val runawaySurfaceTempC = (steamRadiatingTempK * (1.0 + 0.75 * steamOpticalDepth).pow(0.25)) - 273.15

        val snowballAbsorbedFlux = (stellarInsolationSolar * SOLAR_CONSTANT * (1.0 - iceAlbedo)) / 4.0
        val snowballTeffK = snowballAbsorbedFlux.pow(0.25) / 5.670374e-8.pow(0.25)
        val snowballTempC = (snowballTeffK + greenhouseWarmingK * (1.0 - iceAlbedo * 0.4)) - 273.15

        val regime = when {
            rawRunaway -> ClimateRegime.RUNAWAY_GREENHOUSE
            rawSnowball -> ClimateRegime.SNOWBALL_GLACIATED
            (meanTempK - 273.15) in 20.0..28.0 && iceLatDeg > 85.0 -> ClimateRegime.TROPICAL_SUPER_HABITABLE
            else -> ClimateRegime.TEMPERATE_EARTH_LIKE
        }

        // Derive ALL state outputs strictly from the single resolved regime (no conflicting branch priorities)
        val finalIceLat = when (regime) {
            ClimateRegime.AIRLESS_RADIATIVE_REFERENCE -> error("Vacuum reference is returned before the atmospheric solver")
            ClimateRegime.RUNAWAY_GREENHOUSE -> 90.0
            ClimateRegime.SNOWBALL_GLACIATED -> 0.0
            ClimateRegime.TROPICAL_SUPER_HABITABLE,
            ClimateRegime.TEMPERATE_EARTH_LIKE -> iceLatDeg
        }
        val finalTempC = when (regime) {
            ClimateRegime.AIRLESS_RADIATIVE_REFERENCE -> error("Vacuum reference is returned before the atmospheric solver")
            ClimateRegime.RUNAWAY_GREENHOUSE -> max(runawaySurfaceTempC, meanTempK - 273.15)
            ClimateRegime.SNOWBALL_GLACIATED -> snowballTempC
            ClimateRegime.TROPICAL_SUPER_HABITABLE,
            ClimateRegime.TEMPERATE_EARTH_LIKE -> meanTempK - 273.15
        }
        // sin(iceLat) is the geometric ice-free latitude fraction (NOT confirmed ocean coverage unless waterFraction is supplied)
        val iceFreeFractionPercent = when (regime) {
            ClimateRegime.AIRLESS_RADIATIVE_REFERENCE -> error("Vacuum reference is returned before the atmospheric solver")
            ClimateRegime.RUNAWAY_GREENHOUSE -> 100.0
            ClimateRegime.SNOWBALL_GLACIATED -> 0.0
            ClimateRegime.TROPICAL_SUPER_HABITABLE,
            ClimateRegime.TEMPERATE_EARTH_LIKE -> (sin(Math.toRadians(finalIceLat)) * 100.0).coerceIn(0.0, 100.0)
        }
        // A geometric ice-free area and assumed inventory cannot establish the phase
        // or distribution of surface water. Total pressure above the triple point is
        // necessary but not sufficient (H2O partial pressure, local T and heat transport).
        val effectiveWaterCoveragePercent = Double.NaN
        val finalBondAlbedo = when (regime) {
            ClimateRegime.AIRLESS_RADIATIVE_REFERENCE -> error("Vacuum reference is returned before the atmospheric solver")
            ClimateRegime.RUNAWAY_GREENHOUSE -> steamAlbedo
            ClimateRegime.SNOWBALL_GLACIATED -> iceAlbedo
            ClimateRegime.TROPICAL_SUPER_HABITABLE,
            ClimateRegime.TEMPERATE_EARTH_LIKE -> {
                val fIceFree = (iceFreeFractionPercent / 100.0).coerceIn(0.0, 1.0)
                (1.0 - fIceFree) * iceAlbedo + fIceFree * baseOceanAlbedo
            }
        }

        val convergenceTag = if (converged) {
            "Convergență atinsă în $iterationsUsed iterații (reziduu ${String.format(Locale.US, "%.4f", residualK)} K)."
        } else {
            "ATENȚIE: Soluția 1D nu a convergat în $iterationsUsed iterații (reziduu ${String.format(Locale.US, "%.2f", residualK)} K)."
        }

        val summary = when (regime) {
            ClimateRegime.AIRLESS_RADIATIVE_REFERENCE -> error("Vacuum reference is returned before the atmospheric solver")
            ClimateRegime.RUNAWAY_GREENHOUSE ->
                "Scenariu climatic euristic, nu prognoză: Insolația depășește pragul runaway (${String.format(Locale.US, "%.2f", runawayThreshold)} S☉) sau T>350 K; ramură euristică fierbinte, fără calcul al fazei apei (~${String.format(Locale.US, "%.0f", finalTempC)}°C). $convergenceTag"
            ClimateRegime.SNOWBALL_GLACIATED ->
                "Scenariu climatic euristic, nu prognoză: Instabilitate gheață-albedo (latitudine critică <32°), regim de glaciațiune globală (~${String.format(Locale.US, "%.1f", finalTempC)}°C). $convergenceTag"
            ClimateRegime.TROPICAL_SUPER_HABITABLE ->
                "Clasificare climatică 1D cald-maritimă (nu confirmare de locuibilitate): latitudine gheață ${String.format(Locale.US, "%.0f", finalIceLat)}°, fracție geometrică fără gheață ~${iceFreeFractionPercent.roundToInt()}%, T=${String.format(Locale.US, "%.1f", finalTempC)}°C. $convergenceTag"
            ClimateRegime.TEMPERATE_EARTH_LIKE ->
                "Clasificare climatică 1D temperată: calote polare de la ${String.format(Locale.US, "%.0f", finalIceLat)}°, fracție geometrică fără gheață ~${iceFreeFractionPercent.roundToInt()}%, T=${String.format(Locale.US, "%.1f", finalTempC)}°C. $convergenceTag"
        }

        return ClimateSimulationResult(
            planetName = planetName,
            stellarInsolationSolar = stellarInsolationSolar,
            co2LevelBar = co2LevelBar,
            surfacePressureBar = surfacePressureBar,
            bondAlbedo = finalBondAlbedo,
            greenhouseWarmingK = greenhouseWarmingK,
            meanSurfaceTempC = finalTempC,
            polarIceLatitudeDeg = finalIceLat,
            liquidOceanCoveragePercent = effectiveWaterCoveragePercent,
            climateRegime = regime,
            runawayThresholdInsolation = runawayThreshold,
            snowballThresholdInsolation = snowballThreshold,
            climateSummary = summary,
            iceFreeSurfaceFractionPercent = iceFreeFractionPercent,
            converged = converged,
            iterationsUsed = iterationsUsed,
            convergenceResidualK = residualK
        )
    }
}

/** Ideal-mixture Dalton conversion from mole ppm and total pressure to partial pressure. */
internal fun climateCo2PartialPressureBar(ppm: Double, totalBar: Double): Double {
    require(ppm.isFinite() && ppm in 0.0..1.0e6 && totalBar.isFinite() && totalBar >= 0.0)
    return (ppm * 1e-6) * totalBar
}
