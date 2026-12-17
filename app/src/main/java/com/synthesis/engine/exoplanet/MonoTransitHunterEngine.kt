package com.synthesis.engine.exoplanet

import com.synthesis.domain.model.exoplanet.MonoTransitCandidate
import com.synthesis.engine.physics.AstrophysicsConstants
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*

/**
 * Mono-Transit Inversion Engine
 *
 * NASA SPOC pipeline blindspot recovery:
 * SPOC automated Box Least Squares (BLS) requires >= 2 or 3 transits in a 27.4-day TESS sector.
 * Temperate planets in the Habitable Zone around Solar-type stars (P > 100-365 days) only transit ONCE
 * per sector and are systematically discarded as instrumental or attitude-control anomalies.
 *
 * This engine applies the Seager & Mallen-Ornelas (2003) circular orbit inversion to recover
 * semi-major axis, orbital period, insolation, and habitability from a single transit profile.
 */
@Singleton
class MonoTransitHunterEngine @Inject constructor(
    private val exoplanetCandidateFinder: ExoplanetCandidateFinder
) {
    /**
     * Inverts a single transit profile into complete orbital and planetary parameters.
     * Assumes circular orbit (eccentricity e = 0) as minimum-energy baseline.
     */
    fun analyzeSingleTransit(
        ticId: String,
        candidateName: String,
        sector: String,
        epochBtjd: Double,
        transitDurationHours: Double,
        transitDepthPpm: Double,
        stellarTeffK: Double,
        stellarRadiusSun: Double,
        stellarMassSun: Double,
        stellarDistancePc: Double?,
        apparentMagV: Double,
        impactParameter: Double = 0.0, // Default central transit (b = 0)
        assumedMaxEccentricityForLowerBound: Double = 0.25
    ): MonoTransitCandidate {
        require(transitDurationHours.isFinite() && transitDurationHours > 0.0) { "transitDurationHours must be finite and > 0" }
        require(transitDepthPpm.isFinite() && transitDepthPpm > 0.0 && transitDepthPpm < 1_000_000.0) { "transitDepthPpm must be in (0, 1e6)" }
        require(stellarTeffK.isFinite() && stellarTeffK > 0.0) { "stellarTeffK must be finite and > 0" }
        require(stellarRadiusSun.isFinite() && stellarRadiusSun > 0.0) { "stellarRadiusSun must be finite and > 0" }
        require(stellarMassSun.isFinite() && stellarMassSun > 0.0) { "stellarMassSun must be finite and > 0" }
        require(impactParameter.isFinite() && impactParameter >= 0.0) { "impactParameter must be finite and >= 0" }
        require(assumedMaxEccentricityForLowerBound.isFinite() && assumedMaxEccentricityForLowerBound in 0.0..0.95)
        val eMax = assumedMaxEccentricityForLowerBound

        val tauSeconds = transitDurationHours * 3600.0

        val mStarKg = stellarMassSun * AstrophysicsConstants.M_SUN_KG
        val rStarMeters = stellarRadiusSun * AstrophysicsConstants.R_SUN_M

        // 1. Planetary Radius: Rp = R* * sqrt(depth) (IAU 2015 nominal R_sun / R_earth)
        val planetRadiusEarth = AstrophysicsConstants.earthRadiusFromTransitDepth(stellarRadiusSun, transitDepthPpm)

        // 2. Circular Semi-Major Axis Inversion (Seager & Mallen-Ornelas 2003, Eq. 19):
        // Orbital velocity: v_c = sqrt(G * M* / a)
        // Total transit duration: T_14 = 2 * R* * sqrt((1 + k)^2 - b^2) / v_c, where k = R_p / R* = sqrt(depth)
        // => sqrt(a) = T_14 * sqrt(G * M*) / (2 * R* * sqrt((1 + k)^2 - b^2))
        val kRatio = sqrt(transitDepthPpm / 1_000_000.0)
        require(impactParameter < (1.0 + kRatio)) { "impactParameter ($impactParameter) >= 1 + Rp/R* (${1.0 + kRatio}): non-transiting geometry" }
        val sqrtChordCorrection = sqrt((1.0 + kRatio - impactParameter) * (1.0 + kRatio + impactParameter))
        val sqrtA = (tauSeconds * sqrt(AstrophysicsConstants.G_CONST * mStarKg)) / (2.0 * rStarMeters * sqrtChordCorrection)
        val semiMajorAxisMeters = sqrtA.pow(2)
        val semiMajorAxisAu = semiMajorAxisMeters / AstrophysicsConstants.AU_METERS

        // 3. Orbital Period via Kepler's Third Law: P = 2*pi * sqrt(a^3 / (G * M*))
        val periodSeconds = 2.0 * Math.PI * sqrt(semiMajorAxisMeters.pow(3) / (AstrophysicsConstants.G_CONST * mStarKg))
        val circularPeriodDays = periodSeconds / 86400.0
        require(semiMajorAxisMeters.isFinite() && semiMajorAxisMeters > rStarMeters * (1.0 + kRatio) && circularPeriodDays.isFinite()) { "Invalid circular-orbit approximation" }

        // SYN-027: Conditional lower period bound for a transit occurring at periastron with e <= eMax:
        // v_peri / v_circ = sqrt((1 + e) / (1 - e)) => P_lower(eMax) = P_circ * ((1 - eMax) / (1 + eMax))^(3/2)
        // Explicitly conditioned on (b, e <= eMax); NOT a universal demonstrated physical minimum period.
        val eccFactor = ((1.0 - eMax) / (1.0 + eMax)).pow(1.5)
        val lowerPeriodBoundDays = circularPeriodDays * eccFactor
        val boundAssumptions = "Limită inferioară condiționată (b=${String.format(Locale.US, "%.2f", impactParameter)}, e≤${String.format(Locale.US, "%.2f", eMax)}, tranzit la periastru); excentricități mai mari pot reduce perioada; b este fixat în acest model."

        // 4. Stellar Luminosity & Insolation (IAU 2015 T_eff_sun = 5772 K):
        val stellarLuminositySolar = AstrophysicsConstants.stellarLuminositySun(stellarRadiusSun, stellarTeffK)
        val insolationEarth = AstrophysicsConstants.insolationEarthFlux(stellarTeffK, stellarRadiusSun, semiMajorAxisAu)

        // 5. Equilibrium Temperature (assuming Bond albedo A = 0.30):
        val teqK = AstrophysicsConstants.equilibriumTempK(stellarTeffK, stellarRadiusSun, semiMajorAxisAu, bondAlbedo = 0.30)

        // 6. Circumstellar Habitable Zone Evaluation (Kopparapu et al. 2013/2014 Teff-dependent limits)
        val isHz = AstrophysicsConstants.isInHabitableZone(stellarTeffK, stellarRadiusSun, semiMajorAxisAu, optimistic = true)

        // 7. Earth Similarity Index
        val esi = exoplanetCandidateFinder.calculateEarthSimilarityIndex(planetRadiusEarth, teqK)

        val notes = buildString {
            append("SPOC single-transit inversion: duration=${String.format(Locale.US, "%.2f", transitDurationHours)}h, depth=${String.format(Locale.US, "%.0f", transitDepthPpm)}ppm. ")
            append("Circular-orbit baseline (e=0, b=${String.format(Locale.US, "%.2f", impactParameter)}): a=${String.format(Locale.US, "%.3f", semiMajorAxisAu)} AU, P_circ=${String.format(Locale.US, "%.1f", circularPeriodDays)} d (P_lower[e≤${String.format(Locale.US, "%.2f", eMax)}]=${String.format(Locale.US, "%.1f", lowerPeriodBoundDays)} d). ")
            if (isHz) {
                append("★ LOCATED IN CIRCUMSTELLAR HABITABLE ZONE (S=${String.format(Locale.US, "%.2f", insolationEarth)} S⊕, Teq=${teqK.roundToInt()} K). ")
            }
            if (circularPeriodDays > 27.4) {
                append("Single-transit regime: orbital period exceeds a standard 27.4-day TESS sector window, requiring multi-sector or ground follow-up.")
            } else {
                append("Estimated circular period (≤ 27.4 d) lies within a single TESS sector — check full sector photometry for additional transits.")
            }
        }

        return MonoTransitCandidate(
            ticId = ticId,
            candidateName = candidateName,
            sector = sector,
            epochBtjd = epochBtjd,
            transitDurationHours = transitDurationHours,
            transitDepthPpm = transitDepthPpm,
            stellarTeffK = stellarTeffK,
            stellarRadiusSun = stellarRadiusSun,
            stellarMassSun = stellarMassSun,
            stellarDistancePc = stellarDistancePc,
            apparentMagV = apparentMagV,
            impactParameter = impactParameter,
            planetRadiusEarth = planetRadiusEarth,
            minimumPeriodDays = lowerPeriodBoundDays,
            circularEstimatedPeriodDays = circularPeriodDays,
            semiMajorAxisAu = semiMajorAxisAu,
            stellarInsolationEarth = insolationEarth,
            equilibriumTempK = teqK,
            isHabitableZone = isHz,
            earthSimilarityIndex = esi,
            detectionNotes = notes,
            lowerPeriodBoundAssumptions = boundAssumptions
        )
    }
}
