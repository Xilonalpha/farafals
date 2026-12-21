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
 * Estimates orbital and planetary parameters from a single supplied profile, under fixed geometry.
 * It uses a short-arc, constant projected-speed approximation to circular transit geometry
 * (cf. Seager & Mallén-Ornelas 2003), not a unique solution or a SPOC detection.
 */
@Singleton
class MonoTransitHunterEngine @Inject constructor(
    private val exoplanetCandidateFinder: ExoplanetCandidateFinder
) {
    /**
     * Returns a conditional short-arc estimate, with a circular reference and fixed impact parameter.
     */
    fun analyzeSingleTransit(
        ticId: String,
        candidateName: String,
        sector: String,
        epochBtjd: Double?,
        transitDurationHours: Double,
        transitDepthPpm: Double,
        stellarTeffK: Double,
        stellarRadiusSun: Double,
        stellarMassSun: Double,
        stellarDistancePc: Double?,
        apparentMagV: Double?,
        impactParameter: Double = 0.0, // Default central transit (b = 0)
        assumedMaxEccentricityForLowerBound: Double = 0.25,
        sourceCitation: String? = null,
        sourceUrl: String? = null
    ): MonoTransitCandidate {
        require(transitDurationHours.isFinite() && transitDurationHours > 0.0) { "transitDurationHours must be finite and > 0" }
        require(transitDepthPpm.isFinite() && transitDepthPpm > 0.0 && transitDepthPpm < 1_000_000.0) { "transitDepthPpm must be in (0, 1e6)" }
        require(stellarTeffK.isFinite() && stellarTeffK > 0.0) { "stellarTeffK must be finite and > 0" }
        require(stellarRadiusSun.isFinite() && stellarRadiusSun > 0.0) { "stellarRadiusSun must be finite and > 0" }
        require(stellarMassSun.isFinite() && stellarMassSun > 0.0) { "stellarMassSun must be finite and > 0" }
        require(impactParameter.isFinite() && impactParameter >= 0.0) { "impactParameter must be finite and >= 0" }
        require(assumedMaxEccentricityForLowerBound.isFinite() && assumedMaxEccentricityForLowerBound in 0.0..0.95)
        require(epochBtjd == null || epochBtjd.isFinite()) { "Epoch must be finite BTJD or unavailable" }
        require(stellarDistancePc == null || stellarDistancePc.isFinite() && stellarDistancePc > 0.0) { "Distance must be positive parsecs or unavailable" }
        require(apparentMagV == null || apparentMagV.isFinite()) { "V magnitude must be finite or unavailable" }
        require((sourceCitation == null) == (sourceUrl == null)) { "Source citation and URL must be supplied together" }
        val eMax = assumedMaxEccentricityForLowerBound

        val tauSeconds = transitDurationHours * 3600.0

        val mStarKg = stellarMassSun * AstrophysicsConstants.M_SUN_KG
        val rStarMeters = stellarRadiusSun * AstrophysicsConstants.R_SUN_M

        // 1. Planetary Radius: Rp = R* * sqrt(depth) (IAU 2015 nominal R_sun / R_earth)
        val planetRadiusEarth = AstrophysicsConstants.earthRadiusFromTransitDepth(stellarRadiusSun, transitDepthPpm)

        // 2. Circular Semi-Major Axis Inversion (short-arc limit of Seager & Mallén-Ornelas 2003, Eq. 3):
        // Orbital velocity: v_c = sqrt(G * M* / a)
        // Total transit duration: T_14 = 2 * R* * sqrt((1 + k)^2 - b^2) / v_c, where k = R_p / R* = sqrt(depth)
        // => sqrt(a) = T_14 * sqrt(G * M*) / (2 * R* * sqrt((1 + k)^2 - b^2))
        val kRatio = sqrt(transitDepthPpm / 1_000_000.0)
        require(impactParameter <= (1.0 - kRatio)) {
            "The depth-to-radius inversion requires a planet fully inside the stellar disk at mid-transit (b ≤ 1 − Rp/R*)."
        }
        val sqrtChordCorrection = sqrt((1.0 + kRatio - impactParameter) * (1.0 + kRatio + impactParameter))
        val sqrtA = (tauSeconds * sqrt(AstrophysicsConstants.G_CONST * mStarKg)) / (2.0 * rStarMeters * sqrtChordCorrection)
        val semiMajorAxisMeters = sqrtA.pow(2)
        val semiMajorAxisAu = semiMajorAxisMeters / AstrophysicsConstants.AU_METERS

        // 3. Orbital Period via Kepler's Third Law: P = 2*pi * sqrt(a^3 / (G * M*))
        val periodSeconds = 2.0 * Math.PI * sqrt(semiMajorAxisMeters.pow(3) / (AstrophysicsConstants.G_CONST * mStarKg))
        val circularPeriodDays = periodSeconds / 86400.0
        require(semiMajorAxisMeters.isFinite() && semiMajorAxisMeters > rStarMeters * (1.0 + kRatio) && circularPeriodDays.isFinite()) { "Invalid circular-orbit approximation" }

        // Goodness of the short-arc approximation at the inferred circular orbit,
        // not an estimated uncertainty. For this same orbit, exact circular contact
        // geometry gives P/pi * asin(C / sqrt((a/R*)^2 - b^2)), with C in units of R*.
        val scaledA = semiMajorAxisMeters / rStarMeters
        val relativeChord = sqrtChordCorrection / scaledA
        val sineContactAngle = relativeChord / sqrt((1.0 - impactParameter / scaledA) * (1.0 + impactParameter / scaledA))
        require(sineContactAngle in 0.0..1.0 && relativeChord > 0.0) { "Invalid circular contact geometry" }
        val geometryDurationDifference = (asin(sineContactAngle) / relativeChord - 1.0).coerceAtLeast(0.0)

        // Fixed chord and projected speed, short transit, approximately edge-on:
        // vis-viva gives v_apo^2=(GM/a)*(1-e)/(1+e). For fixed v this yields a_apo<a_circ
        // and P_apo=P_circ*((1-e)/(1+e))^(3/2). Periastron gives the inverse factor.
        // The circular reference is NOT an upper bound or a confidence limit.
        val eccFactor = ((1.0 - eMax) / (1.0 + eMax)).pow(1.5)
        val lowerPeriodBoundDays = circularPeriodDays * eccFactor
        val apoastronScenarioClearsPhotosphere = scaledA * ((1.0 - eMax) / (1.0 + eMax)) * (1.0 - eMax) > 1.0 + kRatio
        val boundAssumptions = "Limită inferioară condiționată (b=${String.format(Locale.US, "%.2f", impactParameter)}, e≤${String.format(Locale.US, "%.2f", eMax)}, durată scurtă și viteză proiectată constantă, tranzit la apoastru); nu este o limită fizică generală. Perioada circulară este o referință, nu o limită superioară." +
            if (apoastronScenarioClearsPhotosphere) "" else " Scenariul extrem intersectează fotosfera la periastru și nu este o orbită fizică."

        // 4. Stellar Luminosity & Insolation (IAU 2015 T_eff_sun = 5772 K):
        val insolationEarth = AstrophysicsConstants.insolationEarthFlux(stellarTeffK, stellarRadiusSun, semiMajorAxisAu)

        // 5. Equilibrium Temperature (assuming Bond albedo A = 0.30):
        val teqK = AstrophysicsConstants.equilibriumTempK(stellarTeffK, stellarRadiusSun, semiMajorAxisAu, bondAlbedo = 0.30)

        require(insolationEarth.isFinite() && insolationEarth > 0.0 && teqK.isFinite() && teqK > 0.0) { "The radiative model is not defined for these inputs" }

        // 6. Circumstellar Habitable Zone Evaluation (Kopparapu et al. 2013/2014 Teff-dependent limits)
        val hzStatus = AstrophysicsConstants.habitableZoneFluxStatus(insolationEarth, stellarTeffK)
        val isHz = hzStatus == "IN_HZ"

        // 7. Earth Similarity Index
        val esi = exoplanetCandidateFinder.calculateEarthSimilarityIndex(planetRadiusEarth, teqK)

        val notes = buildString {
            append("Single-transit model (not a SPOC detection; uniform stellar disk, no dilution; no propagated observational uncertainty): duration=${String.format(Locale.US, "%.2f", transitDurationHours)}h, depth=${String.format(Locale.US, "%.0f", transitDepthPpm)}ppm. ")
            append("Circular-orbit baseline (e=0, b=${String.format(Locale.US, "%.2f", impactParameter)}): a=${String.format(Locale.US, "%.3f", semiMajorAxisAu)} AU, P_circ=${String.format(Locale.US, "%.1f", circularPeriodDays)} d (P_lower[e≤${String.format(Locale.US, "%.2f", eMax)}]=${String.format(Locale.US, "%.1f", lowerPeriodBoundDays)} d). ")
            append("Exact circular contact geometry changes the model duration by ${String.format(Locale.US, "%.3f", 100.0 * geometryDurationDifference)}% at this reference orbit; this is not a statistical error bar. ")
            if (isHz) {
                append("Circular model places orbit in the circumstellar habitable-zone screening band (S=${String.format(Locale.US, "%.2f", insolationEarth)} S⊕, Teq=${teqK.roundToInt()} K). ")
            }
            if (circularPeriodDays > 27.4) {
                append("This circular reference exceeds a nominal 27.4-day sector span. Actual coverage and gaps must be checked before interpreting event multiplicity.")
            } else {
                append("This circular reference is within a nominal 27.4-day sector span; the observation window and gaps determine whether repeats were observable.")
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
            sourceCitation = sourceCitation,
            sourceUrl = sourceUrl,
            circularGeometryDurationRelativeDifference = geometryDurationDifference,
            habitableZoneScreeningStatus = hzStatus,
            apoastronScenarioClearsPhotosphere = apoastronScenarioClearsPhotosphere,
            lowerPeriodBoundAssumptions = boundAssumptions
        )
    }
}
