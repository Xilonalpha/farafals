package com.synthesis.engine.exoplanet

import com.synthesis.domain.model.exoplanet.*
import com.synthesis.engine.physics.AstrophysicsConstants
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*

@Singleton
class DilutionDeBlenderEngine @Inject constructor() {

    companion object {
        // TESS 21 arcsec/pixel plate scale; PSF contamination falls off smoothly with angular separation
        private const val TESS_PIXEL_SCALE_ARCSEC = 21.0
    }

    fun deblendTransitDepth(
        starName: String,
        ticId: String,
        observedDepthPpm: Double,
        primaryTmag: Double,
        neighborTmag: Double,
        separationArcsec: Double,
        stellarRadiusSun: Double
    ): DilutionRescueCandidate {
        return deblendCandidate(
            candidateName = starName,
            ticId = ticId,
            originalNasaStatus = "Unvetted / Blended",
            observedTransitDepthPpm = observedDepthPpm,
            targetStarMagGaia = primaryTmag,
            blendingStarMagGaia = neighborTmag,
            angularSeparationArcsec = separationArcsec,
            stellarRadiusSun = stellarRadiusSun
        )
    }

    /**
     * Corrects observed transit depth for third-light dilution from a nearby companion star:
     *   F_blend / F_target = 10^(-0.4 * (m_blend - m_target)) * f_PSF(sep)
     *   D_true = D_obs * (1 + F_blend / F_target) = D_obs / (1 - c)
     * where c = F_blend / (F_target + F_blend) is the flux contamination fraction.
     */
    fun deblendCandidate(
        candidateName: String,
        ticId: String,
        originalNasaStatus: String,
        observedTransitDepthPpm: Double,
        targetStarMagGaia: Double,
        blendingStarMagGaia: Double,
        angularSeparationArcsec: Double,
        stellarRadiusSun: Double
    ): DilutionRescueCandidate {
        require(observedTransitDepthPpm.isFinite() && observedTransitDepthPpm >= 0.0 && observedTransitDepthPpm < 1_000_000.0) {
            "observedTransitDepthPpm must be finite in [0, 1e6)"
        }
        require(stellarRadiusSun.isFinite() && stellarRadiusSun > 0.0) { "stellarRadiusSun must be finite and > 0" }
        require(targetStarMagGaia.isFinite() && blendingStarMagGaia.isFinite()) { "Magnitudes must be finite" }
        require(angularSeparationArcsec.isFinite() && angularSeparationArcsec >= 0.0) { "angularSeparationArcsec must be finite and >= 0" }

        val deltaMag = blendingStarMagGaia - targetStarMagGaia

        // Gaussian aperture PSF weight for TESS (~1-2 pixel aperture FWHM)
        val psfWeight = if (angularSeparationArcsec <= 0.0) {
            1.0
        } else {
            exp(-0.5 * (angularSeparationArcsec / (1.5 * TESS_PIXEL_SCALE_ARCSEC)).pow(2))
        }
        val effectiveFluxRatio = 10.0.pow(-0.4 * deltaMag) * psfWeight
        val contaminationFactor = (effectiveFluxRatio / (1.0 + effectiveFluxRatio)).coerceIn(0.0, 0.999)
        val trueDepthPpm = observedTransitDepthPpm / (1.0 - contaminationFactor)

        val apparentRadiusEarth = AstrophysicsConstants.earthRadiusFromTransitDepth(
            starRadiusSun = stellarRadiusSun,
            depthPpm = observedTransitDepthPpm
        )
        val trueRadiusEarth = if (trueDepthPpm < 1_000_000.0) {
            AstrophysicsConstants.earthRadiusFromTransitDepth(
                starRadiusSun = stellarRadiusSun,
                depthPpm = trueDepthPpm
            )
        } else {
            Double.NaN
        }

        // Physical planetary regimes (planets extend up to ~22 R_Earth ~ 2.0 R_Jupiter; > 22 R_Earth suggests EB/star)
        val isRocky = trueRadiusEarth.isFinite() && trueRadiusEarth in 0.4..1.8
        val verdict = when {
            !trueRadiusEarth.isFinite() -> "INCOMPATIBLE_DILUTION_MODEL_DEPTH_EXCEEDS_100PCT"
            trueRadiusEarth <= 0.0 -> "NO_TRANSIT_SIGNAL"
            trueRadiusEarth <= 1.8 -> "RESCUED_ROCKY_PLANET_CANDIDATE"
            trueRadiusEarth <= 4.0 -> "RESCUED_SUB_NEPTUNE_CANDIDATE"
            trueRadiusEarth <= 22.0 -> "RESCUED_GAS_GIANT_CANDIDATE"
            else -> "ECLIPSING_BINARY_OR_STELLAR_COMPANION"
        }

        return DilutionRescueCandidate(
            candidateName = candidateName,
            ticId = ticId,
            originalNasaStatus = originalNasaStatus,
            observedTransitDepthPpm = observedTransitDepthPpm,
            targetStarMagGaia = targetStarMagGaia,
            blendingStarMagGaia = blendingStarMagGaia,
            angularSeparationArcsec = angularSeparationArcsec,
            stellarRadiusSun = stellarRadiusSun,
            dilutionCorrectionFactor = contaminationFactor,
            trueTransitDepthPpm = trueDepthPpm,
            apparentRadiusEarth = apparentRadiusEarth,
            trueCorrectedRadiusEarth = trueRadiusEarth,
            isRescuedToRockyPlanet = isRocky,
            rescueVerdict = verdict
        )
    }
}

@Singleton
class PlatoAsteroseismologyEngine @Inject constructor() {

    companion object {
        private const val SOLAR_NU_MAX_UHZ = 3090.0
        private const val SOLAR_DELTA_NU_UHZ = 135.1
        private const val SOLAR_TEFF_K = AstrophysicsConstants.T_SUN_EFF_K // 5772.0 K (IAU 2015)
        private const val SOLAR_LOG_G = 4.4381
        private const val SOLAR_DENSITY_GCM3 = 1.408
    }

    /**
     * Kjeldsen & Bedding (1995, A&A 293:87) asteroseismic scaling relations:
     *   g / g_sun = (nu_max / nu_max_sun) * (T_eff / T_eff_sun)^(1/2)
     *   rho / rho_sun = (delta_nu / delta_nu_sun)^2
     *   R / R_sun = (nu_max / nu_max_sun) * (delta_nu / delta_nu_sun)^(-2) * (T_eff / T_eff_sun)^(1/2)
     *   M / M_sun = (nu_max / nu_max_sun)^3 * (delta_nu / delta_nu_sun)^(-4) * (T_eff / T_eff_sun)^(3/2)
     *
     * SYN-011, SYN-035: Validates inputs strictly (no silent clamping of invalid physical values),
     * propagates caller-supplied measured uncertainties when provided (otherwise explicitly labels
     * nominal PLATO-class scenario errors), marks ZAMS age as an approximate scaling estimate,
     * and avoids claiming official ESA PLATO mission validation.
     */
    fun solveStellarAndPlanetaryProperties(
        starName: String,
        ticId: String,
        nuMaxMicroHz: Double,
        deltaNuMicroHz: Double,
        teffK: Double,
        metallicityFeH: Double,
        observedTransitDepthPpm: Double,
        starRadiusErrorPercent: Double? = null,
        depthErrorPercent: Double? = null
    ): PlatoAsteroseismicResult {
        require(nuMaxMicroHz.isFinite() && nuMaxMicroHz > 0.0) { "nuMaxMicroHz must be finite and > 0" }
        require(deltaNuMicroHz.isFinite() && deltaNuMicroHz > 0.0) { "deltaNuMicroHz must be finite and > 0" }
        require(teffK.isFinite() && teffK > 0.0) { "teffK must be finite and > 0" }
        require(metallicityFeH.isFinite()) { "metallicityFeH must be finite" }
        require(observedTransitDepthPpm.isFinite() && observedTransitDepthPpm >= 0.0 && observedTransitDepthPpm < 1_000_000.0) {
            "observedTransitDepthPpm must be finite in [0, 1e6)"
        }
        if (starRadiusErrorPercent != null) {
            require(starRadiusErrorPercent.isFinite() && starRadiusErrorPercent >= 0.0) { "starRadiusErrorPercent must be >= 0" }
        }
        if (depthErrorPercent != null) {
            require(depthErrorPercent.isFinite() && depthErrorPercent >= 0.0) { "depthErrorPercent must be >= 0" }
        }

        val nuRatio = nuMaxMicroHz / SOLAR_NU_MAX_UHZ
        val dnuRatio = deltaNuMicroHz / SOLAR_DELTA_NU_UHZ
        val teffRatio = teffK / SOLAR_TEFF_K

        val massSun = nuRatio.pow(3) * dnuRatio.pow(-4) * teffRatio.pow(1.5)
        val radiusSun = nuRatio * dnuRatio.pow(-2) * sqrt(teffRatio)
        val densitySun = dnuRatio.pow(2)
        val densityGcm3 = SOLAR_DENSITY_GCM3 * densitySun

        val gRatio = nuRatio * sqrt(teffRatio)
        val logG = SOLAR_LOG_G + log10(gRatio)

        // Approximate main-sequence lifetime & ZAMS expansion scaling proxy (NOT a measured asteroseismic age — SYN-011)
        val metallicityFactor = 10.0.pow(0.15 * metallicityFeH.coerceIn(-2.5, 1.0))
        val msLifetimeGyr = 10.0 * massSun.pow(-2.5) * metallicityFactor
        val zamsRadiusSun = massSun.pow(0.80)
        val expansionRatio = radiusSun / zamsRadiusSun
        val fractionalMsAge = ((expansionRatio - 0.88) / 0.55).coerceIn(0.05, 1.0)
        val estimatedAgeGyr = (fractionalMsAge * msLifetimeGyr).coerceAtMost(13.8)

        val planetRadiusEarth = AstrophysicsConstants.earthRadiusFromTransitDepth(
            starRadiusSun = radiusSun,
            depthPpm = observedTransitDepthPpm
        )

        // SYN-035: Propagate real measured errors if supplied; otherwise explicitly mark nominal PLATO scenario
        val isNominalScenario = starRadiusErrorPercent == null || depthErrorPercent == null
        val effectiveRStarErrPct = starRadiusErrorPercent ?: 2.0
        val effectiveDepthErrPct = depthErrorPercent ?: if (observedTransitDepthPpm > 0.0) 1.5 else 5.0
        val radiusErrorPct = hypot(effectiveRStarErrPct, 0.5 * effectiveDepthErrPct)
        val uncNote = if (isNominalScenario) {
            "Scenariu nominal PLATO (R* ±${String.format(Locale.US, "%.1f", effectiveRStarErrPct)}%, adâncime ±${String.format(Locale.US, "%.1f", effectiveDepthErrPct)}%) — erori nefurnizate prin măsurătoare."
        } else {
            "Propagare reală: σ(Rp)/Rp = hypot(σ(R*)/R*, 0.5·σ(δ)/δ) din incertitudini măsurate."
        }

        val isOldEnough = estimatedAgeGyr >= 1.5 && msLifetimeGyr >= 3.0
        val verdict = when {
            logG < 3.5 -> "EVOLVED_SUBGIANT_OR_GIANT"
            !isOldEnough -> "YOUNG_OR_SHORT_LIVED_HOST"
            planetRadiusEarth in 0.5..2.0 -> "PLATO_SCALING_TERRESTRIAL_CANDIDATE"
            else -> "PLATO_SCALING_HOST_CANDIDATE"
        }

        val summary = "Scalare asteroseismică Kjeldsen & Bedding (1995) — estimare de model (nu validare oficială ESA PLATO): " +
            "M* = ${String.format(Locale.US, "%.2f", massSun)} M☉, " +
            "R* = ${String.format(Locale.US, "%.2f", radiusSun)} R☉, " +
            "log g = ${String.format(Locale.US, "%.2f", logG)}, " +
            "ρ* = ${String.format(Locale.US, "%.2f", densityGcm3)} g/cm³, " +
            "vârstă aproximativă ZAMS ≈ ${String.format(Locale.US, "%.1f", estimatedAgeGyr)} Gyr (proxy de scalare, nu vârstă măsurată; " +
            "τ_MS ≈ ${String.format(Locale.US, "%.1f", msLifetimeGyr)} Gyr). $uncNote"

        return PlatoAsteroseismicResult(
            starName = starName,
            ticId = ticId,
            nuMaxMicroHz = nuMaxMicroHz,
            deltaNuMicroHz = deltaNuMicroHz,
            teffK = teffK,
            metallicityFeH = metallicityFeH,
            observedTransitDepthPpm = observedTransitDepthPpm,
            stellarMassSun = massSun,
            stellarRadiusSun = radiusSun,
            meanStellarDensitySun = densitySun,
            surfaceGravityLogG = logG,
            stellarAgeGyr = estimatedAgeGyr,
            mainSequenceLifetimeGyr = msLifetimeGyr,
            planetRadiusEarth = planetRadiusEarth,
            planetRadiusErrorPercent = radiusErrorPct,
            isOldEnoughForLife = isOldEnough,
            habitabilityVerdict = verdict,
            asteroseismicMethodSummary = summary,
            isAgeFromZamsScalingApproximation = true,
            isUncertaintyNominalScenario = isNominalScenario,
            uncertaintyProvenanceNote = uncNote
        )
    }
}

@Singleton
class ExomoonTidalOceanEngine @Inject constructor() {

    companion object {
        private const val M_JUPITER_KG = 1.89813e27
        private const val R_JUPITER_M = 6.9911e7
        private const val M_JUPITER_IN_M_EARTH = 317.828
        private const val M_SUN_KG = AstrophysicsConstants.M_SUN_KG
        private const val AU_IN_M = AstrophysicsConstants.AU_METERS
        // Typical Europa/Enceladus-like Love-to-Q tidal dissipation ratio k2 / Q
        private const val K2_OVER_Q_DEFAULT = 1.5e-3
        private const val ICE_THERMAL_CONDUCTIVITY_WMK = 2.6 // W / (m * K)
        private const val WATER_MELT_TEMP_K = 270.0
        private const val EARTH_OCEAN_VOLUME_M3 = 1.335e18
    }

    /**
     * Real physical exomoon stability, Peale-Cassen-Reynolds (1979) tidal heating,
     * conductive ice shell thickness, and Kipping (2009) TTV/TDV amplitude calculation.
     *
     * SYN-036: Strictly separates `planetOrbitalEccentricity` (e_p, used in Domingos et al. 2006
     * prograde Hill stability limit 0.4895 * R_H * (1 - 1.0305 * e_p)) from `orbitalEccentricity`
     * (e_m, moon orbital eccentricity used in Peale-Cassen-Reynolds 1979 tidal heating ∝ e_m^2).
     * SYN-037: Computes exact spherical shell volume (4/3)*pi*(R_outer^3 - R_inner^3) and explicitly
     * labels subsurface ocean as a thermal model scenario (8% water-ice shell), never confirmed water.
     */
    fun analyzeExomoonAndTidalOcean(
        moonName: String,
        hostPlanet: String,
        hostStar: String,
        planetMassJupiter: Double,
        stellarMassSun: Double,
        planetSemiMajorAxisAu: Double,
        moonMassEarth: Double,
        moonRadiusEarth: Double,
        semiMajorAxisMoonKm: Double,
        orbitalEccentricity: Double,
        surfaceTemperatureK: Double,
        planetOrbitalEccentricity: Double = 0.0
    ): ExomoonTidalOceanResult {
        require(planetMassJupiter.isFinite() && planetMassJupiter > 0.0) { "planetMassJupiter must be finite and > 0" }
        require(stellarMassSun.isFinite() && stellarMassSun > 0.0) { "stellarMassSun must be finite and > 0" }
        require(planetSemiMajorAxisAu.isFinite() && planetSemiMajorAxisAu > 0.0) { "planetSemiMajorAxisAu must be finite and > 0" }
        require(moonMassEarth.isFinite() && moonMassEarth > 0.0) { "moonMassEarth must be finite and > 0" }
        require(moonRadiusEarth.isFinite() && moonRadiusEarth > 0.0) { "moonRadiusEarth must be finite and > 0" }
        require(semiMajorAxisMoonKm.isFinite() && semiMajorAxisMoonKm > 0.0) { "semiMajorAxisMoonKm must be finite and > 0" }
        require(orbitalEccentricity.isFinite() && orbitalEccentricity in 0.0..<1.0) { "moon orbitalEccentricity must be in [0, 1)" }
        require(planetOrbitalEccentricity.isFinite() && planetOrbitalEccentricity in 0.0..<1.0) { "planetOrbitalEccentricity must be in [0, 1)" }
        require(surfaceTemperatureK.isFinite() && surfaceTemperatureK > 0.0) { "surfaceTemperatureK must be finite and > 0" }

        val mPlanetKg = planetMassJupiter * M_JUPITER_KG
        val mStarKg = stellarMassSun * M_SUN_KG
        val aPlanetM = planetSemiMajorAxisAu * AU_IN_M
        val mMoonKg = moonMassEarth * AstrophysicsConstants.M_EARTH_KG
        val rMoonM = moonRadiusEarth * AstrophysicsConstants.R_EARTH_M
        val aMoonM = semiMajorAxisMoonKm * 1000.0
        val eMoon = orbitalEccentricity
        val ePlanet = planetOrbitalEccentricity

        // 1. Hill sphere radius: R_H = a_p * (M_p / (3 * M_*))^(1/3)
        val hillRadiusM = aPlanetM * (mPlanetKg / (3.0 * mStarKg)).pow(1.0 / 3.0)
        val hillRadiusKm = hillRadiusM / 1000.0

        // Fluid Roche limit: R_Roche = 2.44 * R_p * (rho_p / rho_m)^(1/3)
        val rPlanetM = if (planetMassJupiter >= 0.1) {
            R_JUPITER_M * planetMassJupiter.coerceAtMost(5.0).pow(0.1)
        } else {
            val mEarth = planetMassJupiter * M_JUPITER_IN_M_EARTH
            val rEarth = if (mEarth <= 2.04) {
                mEarth.pow(0.279)
            } else {
                2.04.pow(0.279) * (mEarth / 2.04).pow(0.589)
            }
            rEarth * AstrophysicsConstants.R_EARTH_M
        }
        val rhoPlanet = mPlanetKg / ((4.0 / 3.0) * PI * rPlanetM.pow(3))
        val rhoMoon = mMoonKg / ((4.0 / 3.0) * PI * rMoonM.pow(3))
        val rocheLimitKm = (2.44 * rPlanetM * (rhoPlanet / rhoMoon.coerceAtLeast(100.0)).pow(1.0 / 3.0)) / 1000.0

        // SYN-036: Domingos et al. (2006) prograde stability limit uses PLANET eccentricity e_p and MOON eccentricity e_m:
        //   a_max = 0.4895 * R_H * (1 - 1.0305 * e_p - 0.2738 * e_m)
        val stabilityFactor = (1.0 - 1.0305 * ePlanet - 0.2738 * eMoon).coerceAtLeast(0.0)
        val maxStableKm = 0.4895 * hillRadiusKm * stabilityFactor
        val isStable = maxStableKm > rocheLimitKm && semiMajorAxisMoonKm in rocheLimitKm..maxStableKm

        // 2. Peale, Cassen & Reynolds (1979) tidal heating uses MOON eccentricity e_m^2 (valid for low e_m):
        //    E_dot = (21/2) * (k2 / Q) * (G * M_p^2 * R_m^5 * n * e_m^2) / a_m^6
        val mTotalMoonSystemKg = mPlanetKg + mMoonKg
        val meanMotionMoonRadS = sqrt(AstrophysicsConstants.G_CONST * mTotalMoonSystemKg / aMoonM.pow(3))
        val tidalPowerWatts = 10.5 * K2_OVER_Q_DEFAULT *
            (AstrophysicsConstants.G_CONST * mPlanetKg.pow(2) * rMoonM.pow(5) * meanMotionMoonRadS * eMoon.pow(2)) /
            aMoonM.pow(6)
        val surfaceAreaM2 = 4.0 * PI * rMoonM.pow(2)
        val tidalHeatFluxWm2 = (tidalPowerWatts / surfaceAreaM2).coerceAtLeast(0.0)

        // 3. Conductive ice shell thickness: h_ice = k_ice * (T_melt - T_surf) / F_total
        val radiogenicFluxWm2 = 0.01 * moonRadiusEarth
        val totalHeatFluxWm2 = tidalHeatFluxWm2 + radiogenicFluxWm2
        val iceShellKm = if (surfaceTemperatureK >= WATER_MELT_TEMP_K) {
            0.0
        } else {
            val deltaT = (WATER_MELT_TEMP_K - surfaceTemperatureK).coerceAtLeast(1.0)
            ((ICE_THERMAL_CONDUCTIVITY_WMK * deltaT) / totalHeatFluxWm2.coerceAtLeast(1e-4) / 1000.0)
                .coerceAtMost(rMoonM / 1000.0)
        }

        // 4. Kipping (2009, MNRAS 392:181) TTV & TDV RMS amplitudes
        val planetPeriodSec = 2.0 * PI * sqrt(aPlanetM.pow(3) / (AstrophysicsConstants.G_CONST * mStarKg))
        val vPlanetMs = (2.0 * PI * aPlanetM) / planetPeriodSec
        val vMoonMs = meanMotionMoonRadS * aMoonM
        val starRadiusM = AstrophysicsConstants.R_SUN_M * stellarMassSun.coerceAtLeast(0.1).pow(0.8)
        val nominalTransitDurSec = (planetPeriodSec * starRadiusM) / (PI * aPlanetM)

        val ttvAmpSec = (1.0 / sqrt(2.0)) * (aMoonM * mMoonKg * planetPeriodSec) / (2.0 * PI * aPlanetM * mTotalMoonSystemKg)
        val tdvAmpSec = (1.0 / sqrt(2.0)) * nominalTransitDurSec * (mMoonKg / mTotalMoonSystemKg) * (vMoonMs / vPlanetMs.coerceAtLeast(1.0))

        // 5. Subsurface ocean thermal scenario classification (Io volcanism > 2.5 W/m^2, Europa-like 0.02 - 2.5 W/m^2)
        val oceanRegime = when {
            !isStable -> TidalOceanRegime.FROZEN_SOLID_ICE
            tidalHeatFluxWm2 > 2.5 -> TidalOceanRegime.HYPER_VOLCANIC_MAGMA_OCEAN
            tidalHeatFluxWm2 >= 0.02 || surfaceTemperatureK >= WATER_MELT_TEMP_K -> TidalOceanRegime.SUSTAINED_SUB_SURFACE_OCEAN
            else -> TidalOceanRegime.FROZEN_SOLID_ICE
        }

        // SYN-037: Exact spherical shell volume V = (4/3)*pi*(R_outer^3 - R_inner^3) for assumed 8% water-ice outer shell
        val oceanVolumeEarthOceans = if (oceanRegime == TidalOceanRegime.SUSTAINED_SUB_SURFACE_OCEAN) {
            val totalWaterIceLayerM = rMoonM * 0.08
            val iceShellM = (iceShellKm * 1000.0).coerceAtLeast(0.0)
            if (iceShellM < totalWaterIceLayerM) {
                val rOuterLiquidM = rMoonM - iceShellM
                val rInnerLiquidM = rMoonM - totalWaterIceLayerM
                val shellVolM3 = (4.0 / 3.0) * PI * (rOuterLiquidM.pow(3) - rInnerLiquidM.pow(3))
                (shellVolM3 / EARTH_OCEAN_VOLUME_M3).coerceAtLeast(0.0)
            } else {
                0.0
            }
        } else {
            0.0
        }

        val potential = when {
            !isStable -> "INSTABIL ORBITAL (în afara limitei Domingos 2006 / Roche; e_p=${String.format(Locale.US, "%.2f", ePlanet)}, e_m=${String.format(Locale.US, "%.3f", eMoon)})"
            oceanRegime == TidalOceanRegime.SUSTAINED_SUB_SURFACE_OCEAN && iceShellKm < 50.0 ->
                "SCENARIU TERMIC COMPATIBIL CU OCEAN SUBGLACIAR (F_mareic = ${String.format(Locale.US, "%.3f", tidalHeatFluxWm2)} W/m², calotă ≈ ${String.format(Locale.US, "%.1f", iceShellKm)} km; ipoteză strat 8% H2O, apă neconfirmată)"
            oceanRegime == TidalOceanRegime.HYPER_VOLCANIC_MAGMA_OCEAN ->
                "SCENARIU VULCANISM MAREIC EXTREM (analog Io: ${String.format(Locale.US, "%.2f", tidalHeatFluxWm2)} W/m²)"
            else ->
                "SCENARIU ÎNGHEȚAT / ÎNCĂLZIRE MAREICĂ INSUFICIENTĂ (${String.format(Locale.US, "%.4f", tidalHeatFluxWm2)} W/m²)"
        }

        return ExomoonTidalOceanResult(
            moonName = moonName,
            hostPlanet = hostPlanet,
            hostStar = hostStar,
            planetMassJupiter = planetMassJupiter,
            moonMassEarth = moonMassEarth,
            moonRadiusEarth = moonRadiusEarth,
            semiMajorAxisMoonKm = semiMajorAxisMoonKm,
            orbitalEccentricity = eMoon,
            hillRadiusKm = hillRadiusKm,
            isDynamicallyStable = isStable,
            ttvAmplitudeSeconds = ttvAmpSec,
            tdvAmplitudeSeconds = tdvAmpSec,
            ttvTdvPhaseShiftRad = PI / 2.0, // Exact Kipping (2009) pi/2 quadrature shift
            tidalHeatFluxWattsM2 = tidalHeatFluxWm2,
            estimatedIceShellThicknessKm = iceShellKm,
            oceanVolumeEarthOceans = oceanVolumeEarthOceans,
            oceanRegime = oceanRegime,
            astrobiologicalPotential = potential,
            planetOrbitalEccentricity = ePlanet,
            isWaterPresenceScenarioOnly = true
        )
    }
}
