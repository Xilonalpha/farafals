package com.synthesis.engine.exoplanet

import com.synthesis.domain.model.exoplanet.AtmosphericCharacterizationScore
import com.synthesis.domain.model.exoplanet.tsmScreeningTier
import com.synthesis.engine.physics.AstrophysicsConstants
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.pow

@Singleton
class AtmosphericTsmEngine @Inject constructor(
    private val finder: ExoplanetCandidateFinder
) {

    fun calculateAtmosphericScore(
        candidateName: String,
        ticId: String,
        planetRadiusEarth: Double,
        measuredMassEarth: Double?,
        equilibriumTempK: Double,
        stellarRadiusSun: Double,
        jMagnitude: Double,
        kMagnitude: Double?,
        stellarTeffK: Double? = null,
        massProvenance: String? = null,
        massUncertaintyUpperEarth: Double? = null,
        massUncertaintyLowerEarth: Double? = null,
        rankingScopeNote: String? = null
    ): AtmosphericCharacterizationScore {
        if (!planetRadiusEarth.isFinite() || planetRadiusEarth <= 0.0 ||
            !stellarRadiusSun.isFinite() || stellarRadiusSun <= 0.0 ||
            !equilibriumTempK.isFinite() || equilibriumTempK <= 0.0 ||
            !jMagnitude.isFinite() ||
            (measuredMassEarth != null && (!measuredMassEarth.isFinite() || measuredMassEarth <= 0.0))
        ) {
            return AtmosphericCharacterizationScore(
                candidateName = candidateName,
                ticId = ticId,
                planetRadiusEarth = planetRadiusEarth,
                planetMassEarth = Double.NaN,
                equilibriumTempK = equilibriumTempK,
                stellarRadiusSun = stellarRadiusSun,
                jMagnitude = jMagnitude,
                kMagnitude = kMagnitude,
                tsmScore = Double.NaN,
                esmScore = null,
                atmosphericScaleHeightKm = Double.NaN,
                transitFeatureAmplitudePpm = Double.NaN,
                thresholdRelativeIndex = Double.NaN,
                jwstRecommendation = "INVALID_INPUT: Parametri fizici nevalizi (NaN/Inf/≤0) — calculul TSM/ESM nu poate fi efectuat.",
                isMassEstimated = false,
                massProvenance = massProvenance,
                massUncertaintyUpperEarth = massUncertaintyUpperEarth,
                massUncertaintyLowerEarth = massUncertaintyLowerEarth,
                rankingScopeNote = rankingScopeNote,
                isInputValid = false,
                validationError = "Parametri fizici invalizi: Rp=$planetRadiusEarth, R*=$stellarRadiusSun, Teq=$equilibriumTempK, J=$jMagnitude, Mp=$measuredMassEarth"
            )
        }

        // SYN-515: Distinguish empirical mass (Mass), minimum mass (Msini), and archive M-R estimate (M-R relationship)
        val rawProv = massProvenance?.trim().orEmpty()
        val isArchiveEstimatedMass = rawProv.equals("M-R relationship", ignoreCase = true)
        val isMinimumMass = measuredMassEarth != null && rawProv.lowercase().filter { it.isLetter() }.contains("msin")
        val isDirectMass = rawProv.equals("Mass", ignoreCase = true)
        val manualScenario = measuredMassEarth != null && rawProv == "MANUAL_ASSUMPTION"
        val canUseMass = measuredMassEarth == null || (!isMinimumMass && (isDirectMass || isArchiveEstimatedMass || manualScenario))

        val isEstimatedMass = measuredMassEarth == null || isArchiveEstimatedMass
        val resolvedMassProvenance = when {
            measuredMassEarth == null -> "ESTIMAT_CHEN_KIPPING_2017"
            isMinimumMass -> "MASA_MINIMA_MSINI ($rawProv)"
            isArchiveEstimatedMass -> "ESTIMAT_M_R ($rawProv)"
            isDirectMass -> "MASURATA ($rawProv)"
            manualScenario -> "MANUAL_ASSUMPTION_NOT_A_MEASUREMENT"
            rawProv.isNotBlank() -> "PROVENIENTA_NEVERIFICATA ($rawProv)"
            else -> "PROVENIENTA_NESPECIFICATA"
        }
        val massEarth = measuredMassEarth ?: AstrophysicsConstants.estimateMassEarthChenKipping2017(planetRadiusEarth)

        // Kempton et al. (2018, PASP 130:114401) Table 1 scale factor C
        val scaleFactorC = when {
            planetRadiusEarth < 1.5 -> 0.190
            planetRadiusEarth < 2.75 -> 1.26
            planetRadiusEarth < 4.0 -> 1.28
            else -> 1.15
        }

        // TSM = C * (Rp^3 * Teq) / (Mp * R*^2) * 10^(-m_J / 5)
        val tsm = if (massEarth.isFinite() && massEarth > 0.0 && canUseMass) {
            kotlin.math.exp(kotlin.math.ln(scaleFactorC) + 3.0 * kotlin.math.ln(planetRadiusEarth) + kotlin.math.ln(equilibriumTempK) - kotlin.math.ln(massEarth) - 2.0 * kotlin.math.ln(stellarRadiusSun) - jMagnitude / 5.0 * kotlin.math.ln(10.0)).takeIf { it.isFinite() && it > 0.0 } ?: Double.NaN
        } else Double.NaN

        // Exact Kempton et al. (2018) Equation 4 ESM using Planck radiance at 7.5 um
        // Compute ONLY when both real kMagnitude and real stellarTeffK are available
        val esm: Double? = (if (kMagnitude != null && kMagnitude.isFinite() && stellarTeffK != null && stellarTeffK.isFinite() && stellarTeffK > 0.0) {
            val tDay = 1.10 * equilibriumTempK
            val bPlanet75 = AstrophysicsConstants.planckSpectralRadiance(7.5e-6, tDay)
            val bStar75 = AstrophysicsConstants.planckSpectralRadiance(7.5e-6, stellarTeffK)
            val radiusRatioSq = (planetRadiusEarth / (stellarRadiusSun * AstrophysicsConstants.R_SUN_PER_R_EARTH)).pow(2)
            if (bStar75 > 0.0) {
                4.29e6 * (bPlanet75 / bStar75) * radiusRatioSq * 10.0.pow(-kMagnitude / 5.0)
            } else null
        } else {
            null
        })?.takeIf { it.isFinite() && it > 0.0 }

        // Physical scale height H = k_B * T / (mu * g)
        val gSurface = if (!canUseMass) Double.NaN else AstrophysicsConstants.GM_EARTH_NOMINAL / AstrophysicsConstants.R_EARTH_EQ_M.pow(2) * (massEarth / planetRadiusEarth.pow(2))
        val muAmu = when {
            planetRadiusEarth < 1.5 -> 28.0 // N2/CO2 secondary atmosphere (assumed scenario)
            planetRadiusEarth < 2.75 -> 6.0 // H2/He + volatile envelope (assumed scenario)
            else -> 2.3 // H2/He dominated (assumed scenario)
        }
        val scaleHeightM = if (gSurface > 0.0 && gSurface.isFinite()) {
            (AstrophysicsConstants.K_BOLTZMANN * equilibriumTempK) /
                (muAmu * AstrophysicsConstants.AMU_KG * gSurface)
        } else Double.NaN
        val scaleHeightKm = (scaleHeightM / 1000.0).takeIf { it.isFinite() && it > 0.0 } ?: Double.NaN

        // Approximate 2-scale-height transmission modulation amplitude: delta_D ~ 2 * Rp * (2H) / R*^2 (ppm)
        val rPlanetM = planetRadiusEarth * AstrophysicsConstants.R_EARTH_M
        val rStarM = stellarRadiusSun * AstrophysicsConstants.R_SUN_M
        val featurePpm = if (scaleHeightM.isFinite()) {
            (4.0 * (rPlanetM / rStarM) * (scaleHeightM / rStarM) * 1e6).takeIf { it.isFinite() && it > 0.0 && it < 1e6 } ?: Double.NaN
        } else Double.NaN

        val recommendation = tsmScreeningTier(planetRadiusEarth, tsm) +
            ": screening orientativ; necesită ETC/PandExo, nu confirmă detectabilitatea."
        // Relative internal index, not a population percentile; no reference outside sample.
        val tsmThresholdIndex = if (tsm.isFinite() && tsm > 0.0 && planetRadiusEarth < 10.0 && !manualScenario)
            (tsm / (if (planetRadiusEarth < 1.5) 10.0 else 90.0) * 100.0).coerceIn(0.0, 100.0)
        else Double.NaN

        return AtmosphericCharacterizationScore(
            candidateName = candidateName,
            ticId = ticId,
            planetRadiusEarth = planetRadiusEarth,
            planetMassEarth = massEarth,
            equilibriumTempK = equilibriumTempK,
            stellarRadiusSun = stellarRadiusSun,
            jMagnitude = jMagnitude,
            kMagnitude = kMagnitude,
            tsmScore = tsm,
            esmScore = esm,
            atmosphericScaleHeightKm = scaleHeightKm,
            transitFeatureAmplitudePpm = featurePpm,
            thresholdRelativeIndex = tsmThresholdIndex,
            jwstRecommendation = recommendation,
            isMassEstimated = isEstimatedMass,
            massProvenance = resolvedMassProvenance,
            massUncertaintyUpperEarth = massUncertaintyUpperEarth?.takeIf { measuredMassEarth != null && it.isFinite() && it >= 0.0 },
            massUncertaintyLowerEarth = massUncertaintyLowerEarth?.takeIf { measuredMassEarth != null && it.isFinite() && it <= 0.0 },
            rankingScopeNote = rankingScopeNote,
            isInputValid = tsm.isFinite() && tsm > 0.0,
            validationError = when {
                tsm.isFinite() && tsm > 0.0 -> null
                !canUseMass -> "TSM indisponibil: masa nu are proveniență acceptată pentru calcul."
                else -> "TSM indisponibil numeric"
            }
        )
    }
}
