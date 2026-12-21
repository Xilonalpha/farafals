package com.synthesis.engine.exoplanet

import com.synthesis.domain.model.exoplanet.MagnetosphereShieldingResult
import com.synthesis.domain.model.exoplanet.ShieldingVerdict
import com.synthesis.engine.physics.AstrophysicsConstants
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.PI
import kotlin.math.pow

/**
 * Space Weather & Magnetospheric Shielding Engine
 *
 * Scenario approximations, not an observational retrieval or a calibrated dynamo:
 * 1. Christensen et al. (2009, Nature 457:167) convective buoyancy-flux core dynamo scaling
 *    (rotation-independent in the low-Rossby rapid-rotator regime; Coriolis attenuation only for slow/tidally locked rotators).
 * 2. Chapman-Ferraro magnetopause standoff radius with standard magnetopause compression
 *    factor f_0 = 2.44 (Mead 1964; Grießmeier et al. 2004; Vidotto et al. 2013):
 *      R_mp / R_p = [ (f_0 * B_0)^2 / (2 * mu_0 * P_ram) ]^(1/6)
 * 3. Owen & Wu (2013, ApJ 775:105) energy-limited XUV atmospheric photoevaporation.
 */
@Singleton
class SpaceWeatherMagnetosphereEngine @Inject constructor() {

    companion object {
        const val MU_0 = 4.0 * PI * 1e-7 // H / m
        const val PROTON_MASS_KG = 1.67262192e-27
        const val G_CONST = AstrophysicsConstants.G_CONST
        const val M_EARTH_KG = AstrophysicsConstants.M_EARTH_KG
        const val R_EARTH_M = AstrophysicsConstants.R_EARTH_M
        const val B_EARTH_EQUATORIAL_TESLA = 3.1e-5 // ~0.31 Gauss
        const val EARTH_DIPOLE_MOMENT_AM2 = 7.94e22 // A * m^2
        // Mead (1964) / Chapman-Ferraro magnetopause current-sheet compression factor
        const val CHAPMAN_FERRARO_F0 = 2.44
    }

    fun evaluateMagnetosphereAndShielding(
        planetName: String,
        hostStar: String,
        semiMajorAxisAu: Double,
        planetMassEarth: Double,
        planetRadiusEarth: Double,
        rotationPeriodHours: Double = 24.0,
        coreMassFraction: Double = 0.32,
        stellarWindVelocityKms: Double = 450.0,
        stellarWindDensityProtonsCm3: Double = 1000.0,
        stellarXuvFluxEarthUnits: Double = 50.0,
        initialAtmosphereMassKg: Double? = null
    ): MagnetosphereShieldingResult {
        require(semiMajorAxisAu.isFinite() && semiMajorAxisAu > 0.0) { "semiMajorAxisAu must be finite and > 0" }
        require(planetMassEarth.isFinite() && planetMassEarth > 0.0) { "planetMassEarth must be finite and > 0" }
        require(planetRadiusEarth.isFinite() && planetRadiusEarth > 0.0) { "planetRadiusEarth must be finite and > 0" }
        require(rotationPeriodHours.isFinite() && rotationPeriodHours > 0.0) { "rotationPeriodHours must be finite and > 0" }
        require(coreMassFraction.isFinite() && coreMassFraction in 0.01..0.95) { "coreMassFraction must be in [0.01, 0.95]" }
        require(stellarWindVelocityKms.isFinite() && stellarWindVelocityKms > 0.0) { "stellarWindVelocityKms must be finite and > 0" }
        require(stellarWindDensityProtonsCm3.isFinite() && stellarWindDensityProtonsCm3 > 0.0) { "stellarWindDensityProtonsCm3 must be finite and > 0" }
        require(stellarXuvFluxEarthUnits.isFinite() && stellarXuvFluxEarthUnits >= 0.0) { "stellarXuvFluxEarthUnits must be finite and >= 0" }
        if (initialAtmosphereMassKg != null) {
            require(initialAtmosphereMassKg.isFinite() && initialAtmosphereMassKg > 0.0) { "initialAtmosphereMassKg must be > 0" }
        }

        val mPlanetKg = planetMassEarth * M_EARTH_KG
        val rPlanetM = planetRadiusEarth * R_EARTH_M

        require(mPlanetKg.isFinite() && rPlanetM.isFinite()) { "Planet exceeds numerical range" }
        require(initialAtmosphereMassKg == null || initialAtmosphereMassKg < mPlanetKg) {
            "Initial atmosphere mass must be less than the planet mass"
        }

        // 1. Heuristic proxies inspired by Christensen et al. (2009), not published fit coefficients.
        val coreRadiusFractionRatio = (coreMassFraction / 0.32).pow(1.0 / 3.0)
        val coreDensityRatio = (planetMassEarth / planetRadiusEarth.pow(3)).coerceAtLeast(0.05)
        val buoyancyFluxRatio = (planetMassEarth.pow(0.75) / planetRadiusEarth.pow(2)).coerceAtLeast(0.01)
        val rossbyFactor = if (rotationPeriodHours <= 240.0) {
            1.0
        } else {
            (240.0 / rotationPeriodHours).pow(0.25).coerceAtLeast(0.25)
        }

        val bSurfaceRatio = coreDensityRatio.pow(1.0 / 6.0) *
            buoyancyFluxRatio.pow(1.0 / 3.0) *
            coreRadiusFractionRatio.pow(3.0) *
            rossbyFactor

        val bSurfaceTesla = B_EARTH_EQUATORIAL_TESLA * bSurfaceRatio
        val bSurfaceGauss = bSurfaceTesla * 10_000.0
        val dipoleMomentAm2 = (4.0 * PI * rPlanetM.pow(3) * bSurfaceTesla) / MU_0
        val dipoleMomentEarthUnits = dipoleMomentAm2 / EARTH_DIPOLE_MOMENT_AM2

        // 2. Stellar Wind Dynamic Ram Pressure P_ram = rho * v^2
        val densityKgM3 = (stellarWindDensityProtonsCm3 * 1e6) * PROTON_MASS_KG
        val velocityMS = stellarWindVelocityKms * 1000.0
        val pRamPa = densityKgM3 * velocityMS.pow(2)
        val pRamNanoPa = pRamPa * 1e9

        // 3. Chapman-Ferraro Magnetopause Standoff Radius with f_0 = 2.44 compression factor
        val compressedMagPressurePa = (CHAPMAN_FERRARO_F0 * bSurfaceTesla).pow(2) / (2.0 * MU_0)
        val rStandoffRp = (compressedMagPressurePa / pRamPa).pow(1.0 / 6.0)

        // 4. SYN-038, SYN-176: Strictly separate THERMAL XUV photoevaporation (Owen & Wu 2013; UNAFFECTED
        //    by magnetic fields because XUV photons are neutral) from NON-THERMAL ion pick-up / CME sputtering
        //    (which depends on magnetopause standoff radius and stellar wind particle flux).
        val fXuvWm2 = stellarXuvFluxEarthUnits * 0.0045 // Modern Sun at 1 AU ~ 4.5 mW/m^2 XUV
        val efficiency = 0.12
        val thermalXuvLossKgS = (efficiency * PI * rPlanetM.pow(3) * fXuvWm2) / (G_CONST * mPlanetKg)

        // Non-thermal ion pickup / sputtering term: scales with stellar wind mass flux intercepted at interaction cross-section
        // and decreases sharply when a strong magnetopause shields the upper atmosphere (rStandoffRp > 2).
        val windMassFluxKgM2S = densityKgM3 * velocityMS
        val ionPickupCoupling = when {
            rStandoffRp >= 2.0 -> 0.005 * (2.0 / rStandoffRp).pow(2) // Polar cap escape only
            rStandoffRp >= 1.0 -> 0.03 * (2.0 - rStandoffRp) + 0.005
            else -> 0.08 // Unmagnetized direct wind-atmosphere stripping
        }
        val nonThermalIonLossKgS = ionPickupCoupling * PI * rPlanetM.pow(2) * windMassFluxKgM2S

        val totalLossKgS = thermalXuvLossKgS + nonThermalIonLossKgS

        // SYN-177: Explicitly track whether initial atmosphere mass is caller-supplied or Earth-scaled scenario
        val isEarthScaled = initialAtmosphereMassKg == null
        val atmMassKg = initialAtmosphereMassKg ?: (5.15e18 * planetMassEarth)
        val lossPerYearKg = totalLossKgS * 3.15576e7
        // SYN-178: Keep raw unclamped atmospheric retention timescale
        val rawLifetimeGyr = if (lossPerYearKg > 0.0) (atmMassKg / lossPerYearKg) / 1e9 else Double.POSITIVE_INFINITY

        require(listOf(bSurfaceGauss, dipoleMomentEarthUnits, pRamNanoPa, rStandoffRp, thermalXuvLossKgS, nonThermalIonLossKgS, totalLossKgS, atmMassKg, lossPerYearKg).all { it.isFinite() && it >= 0.0 } && pRamPa > 0.0 && atmMassKg > 0.0 && rawLifetimeGyr.isFinite()) { "Magnetosphere scenario exceeds numerical range" }

        val verdict = when {
            rStandoffRp >= 2.0 && rawLifetimeGyr >= 4.0 ->
                ShieldingVerdict.MODELED_LOW_EROSION_RISK
            rStandoffRp >= 1.2 || rawLifetimeGyr >= 1.0 ->
                ShieldingVerdict.CRITICAL_STRIPPING_WARNING
            else ->
                ShieldingVerdict.MODELED_SEVERE_EROSION_RISK
        }

        val lifeStr = String.format(Locale.US, "%.2f Gyr", rawLifetimeGyr)
        val standoffText = if (rStandoffRp > 1.0)
            String.format(Locale.US, "%.2f R_p", rStandoffRp)
        else "indisponibilă (echilibrul idealizat este la sau sub suprafață)"
        val atmNote = if (isEarthScaled) "masă atm. scenariu terestru (5.15e18 kg × M_p)" else "masă atm. furnizată"
        val analysis = when (verdict) {
            ShieldingVerdict.MODELED_LOW_EROSION_RISK ->
                "SCENARIU RETENTIE FAVORABILĂ (risc modelat scăzut, nu confirmă locuibilitatea): B_eq = ${String.format(Locale.US, "%.2f", bSurfaceGauss)} G, " +
                    "magnetopauză la $standoffText (f₀=2.44). " +
                    "Pierdere termică XUV: ${String.format(Locale.US, "%.2f", thermalXuvLossKgS)} kg/s + non-termică: ${String.format(Locale.US, "%.2f", nonThermalIonLossKgS)} kg/s " +
                    "(timp caracteristic: $lifeStr; $atmNote)."
            ShieldingVerdict.CRITICAL_STRIPPING_WARNING ->
                "SCENARIU RISC MODERAT/RIDICAT DE EROZIUNE: Vânt stelar (${String.format(Locale.US, "%.1f", pRamNanoPa)} nPa) " +
                    "magnetopauză modelată: $standoffText. " +
                    "XUV termic: ${String.format(Locale.US, "%.2f", thermalXuvLossKgS)} kg/s + non-termic: ${String.format(Locale.US, "%.2f", nonThermalIonLossKgS)} kg/s " +
                    "(timp caracteristic: $lifeStr; $atmNote)."
            ShieldingVerdict.MODELED_SEVERE_EROSION_RISK ->
                "SCENARIU RISC SEVER DE ERODARE (nu confirmă absența atmosferei): Presiunea dinamică (${String.format(Locale.US, "%.1f", pRamNanoPa)} nPa) " +
                    "magnetopauză modelată: $standoffText; " +
                    "XUV termic: ${String.format(Locale.US, "%.2f", thermalXuvLossKgS)} kg/s + non-termic: ${String.format(Locale.US, "%.2f", nonThermalIonLossKgS)} kg/s " +
                    "(timp caracteristic instantaneu: $lifeStr; $atmNote)."
        }

        return MagnetosphereShieldingResult(
            planetName = planetName,
            hostStar = hostStar,
            semiMajorAxisAu = semiMajorAxisAu,
            stellarWindVelocityKms = stellarWindVelocityKms,
            stellarWindDensityProtonsCm3 = stellarWindDensityProtonsCm3,
            stellarXuvFluxEarthUnits = stellarXuvFluxEarthUnits,
            coreMassFraction = coreMassFraction,
            rotationPeriodHours = rotationPeriodHours,
            dipoleMagneticMomentEarthUnits = dipoleMomentEarthUnits,
            surfaceMagneticFieldGauss = bSurfaceGauss,
            solarWindRamPressureNanoPa = pRamNanoPa,
            magnetopauseStandoffRadiusRp = rStandoffRp,
            atmosphericMassLossRateKgS = totalLossKgS,
            estimatedAtmosphericLifetimeGyr = rawLifetimeGyr,
            shieldingVerdict = verdict,
            spaceWeatherAnalysis = analysis,
            thermalXuvLossRateKgS = thermalXuvLossKgS,
            nonThermalIonLossRateKgS = nonThermalIonLossKgS,
            rawAtmosphericLifetimeGyr = rawLifetimeGyr,
            isEarthScaledAtmosphereScenario = isEarthScaled,
            modelAssumptionsNote = "Dinam: proxy-uri M/R³ și M^0.75/R² cu praguri; atenuarea rotației peste 240 h (minim 0.25) nu este o calibrare Rossby. " +
                "Magnetopauză: echilibru static dipol–presiune dinamică, f₀=2.44 (nu se interpretează ca limită fizică sub suprafață). " +
                "XUV: model energetic cu ε=0.12 asumată; termen ionic separat cu coeficienți euristici. " +
                "M_atm=$atmMassKg kg ($atmNote)."
        )
    }
}
