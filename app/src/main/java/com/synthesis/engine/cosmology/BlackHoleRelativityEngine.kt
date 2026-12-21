package com.synthesis.engine.cosmology

import com.synthesis.domain.model.cosmology.BlackHoleTarget
import com.synthesis.domain.model.cosmology.RelativisticBlackHoleProfile
import com.synthesis.domain.model.cosmology.ShadowDistanceKind
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.*

/**
 * Kerr & Schwarzschild General Relativity Black Hole Engine.
 *
 * Implements exact analytical GR relations:
 * - Gravitational radius r_g = GM/c^2, Schwarzschild radius r_s = 2 r_g
 * - Kerr outer event horizon r_+ = r_g * (1 + sqrt(1 - a*^2))
 * - Bardeen, Press & Teukolsky (1972, ApJ 178:347) prograde ISCO & photon sphere
 * - Shadow angular diameter theta_sh = 2 * sqrt(27) * r_g / D (micro-arcseconds)
 * - Novikov & Thorne (1973) accretion radiative efficiency eta = 1 - sqrt(1 - 2/(3 * r_ISCO/r_g))
 * - Kerr Hawking temperature T_H = (hbar * kappa) / (2 * pi * c * k_B)
 * - Page (1976) black hole evaporation time t_evap = 5120 * pi * G^2 * M^3 / (hbar * c^4)
 * - Equal-mass merger ISCO gravitational wave frequency & radiated energy (~4.8% M)
 */
@Singleton
class BlackHoleRelativityEngine @Inject constructor() {

    companion object {
        // GM_sun / c^2 in km (IAU 2015 nominal solar mass parameter)
        private const val R_G_SOLAR_KM = 1.476625038
        private const val R_S_SOLAR_KM = 2.0 * R_G_SOLAR_KM // 2.953250076 km
        private const val MPC_IN_KM = 3.08567758149e19
        private const val RAD_TO_MICROARCSEC = 206264.80624709636 * 1e6
        // Hawking temperature of 1 M_sun Schwarzschild BH: hbar*c^3 / (8*pi*G*M_sun*k_B)
        private const val HAWKING_TEMP_SOLAR_K = 6.169e-8
        // Evaporation lifetime of 1 M_sun BH: 5120*pi*G^2*M_sun^3 / (hbar*c^4) in Julian years
        private const val EVAP_LIFETIME_SOLAR_YEARS = 2.097e67
        // Schwarzschild ISCO GW frequency for 1 M_sun total mass: c^3 / (6^(3/2) * pi * G * M_sun)
        private const val GW_ISCO_FREQ_SOLAR_HZ = 4397.0
    }

    fun getBenchmarkBlackHoles(): List<BlackHoleTarget> {
        return listOf(
            BlackHoleTarget(
                id = "m87",
                name = "M87* (Galaxia Virgo A)",
                massSolar = 6.5e9,
                distanceMpc = 16.8,
                spinParameterAStar = 0.90,
                discoveryMethod = "Event Horizon Telescope (EHT)",
                description = "Gaură neagră supermasivă cu disc de acreție și jet relativist.",
                literatureCitation = "EHT Collaboration (2019, ApJL 875:L1–L6)",
                parameterUncertaintyNote = "M = (6.5 ± 0.7)×10⁹ M☉, D = 16.8 ± 0.8 Mpc, inel EHT ≈ 42 ± 3 μas; spinul a* = 0.90 este scenariu asumat din modele GRMHD.",
                isSpinAssumed = true,
                isBinaryMergerContext = false,
                binaryTotalMassSolar = null
            ),
            BlackHoleTarget(
                id = "sgra",
                name = "Sagittarius A* (Centrul Căii Lactee)",
                massSolar = 4.15e6,
                distanceMpc = 0.0082,
                spinParameterAStar = 0.84,
                discoveryMethod = "VLBI EHT & Orbitografia GRAVITY",
                description = "Gaură neagră centrală a galaxiei noastre.",
                literatureCitation = "GRAVITY Collaboration (2019, A&A 625:L10) & EHT (2022, ApJL 930:L12)",
                parameterUncertaintyNote = "M = (4.154 ± 0.014)×10⁶ M☉, D = 8.178 ± 0.035 kpc, inel EHT ≈ 51.8 ± 2.3 μas; spinul a* = 0.84 este valoare ilustrativă (neconstrâns unic).",
                isSpinAssumed = true,
                isBinaryMergerContext = false,
                binaryTotalMassSolar = null
            ),
            BlackHoleTarget(
                id = "gw150914",
                name = "GW150914 (Fuziune LIGO/Virgo)",
                massSolar = 62.0,
                distanceMpc = 410.0,
                spinParameterAStar = 0.67,
                discoveryMethod = "Interferometrie de Unde Gravitaționale",
                description = "Prima fuziune directă de găuri negre detectată prin unde gravitaționale (36 + 29 M☉ → 62 M☉ + ~3 M☉c²).",
                literatureCitation = "Abbott et al. (2016, PRL 116:061102, LIGO/Virgo)",
                parameterUncertaintyNote = "M_remnant = 62 +4/-4 M☉ (M_tot pre-fuziune ≈ 65 +5/-4 M☉), D_L = 410 +160/-180 Mpc, a_f = 0.67 +0.05/-0.07.",
                isSpinAssumed = false,
                isBinaryMergerContext = true,
                binaryTotalMassSolar = 65.0,
                distanceKind = ShadowDistanceKind.LUMINOSITY
            )
        )
    }

    fun computeRelativisticProfile(
        target: BlackHoleTarget,
        mergerMassRatioQ: Double = 1.0,
        binaryTotalMassOverrideSolar: Double? = null
    ): RelativisticBlackHoleProfile {
        require(target.massSolar.isFinite() && target.massSolar > 0.0) { "massSolar must be finite and > 0" }
        require(target.distanceMpc.isFinite() && target.distanceMpc > 0.0) { "distanceMpc must be finite and > 0" }
        require(target.spinParameterAStar.isFinite() && target.spinParameterAStar in -0.9999..0.9999) {
            "spinParameterAStar must be finite in [-0.9999, 0.9999] (negative = retrograde, positive = prograde)"
        }
        require(mergerMassRatioQ.isFinite() && mergerMassRatioQ in 0.001..1.0) {
            "mergerMassRatioQ (m2/m1) must be finite in (0, 1]"
        }
        if (binaryTotalMassOverrideSolar != null) {
            require(binaryTotalMassOverrideSolar.isFinite() && binaryTotalMassOverrideSolar > 0.0) {
                "binaryTotalMassOverrideSolar must be finite and > 0"
            }
        }

        val mSolar = target.massSolar
        val aSigned = target.spinParameterAStar
        val aAbs = abs(aSigned)
        val isRetrograde = aSigned < 0.0
        val distMpc = target.distanceMpc

        val rG = R_G_SOLAR_KM * mSolar
        val rS = R_S_SOLAR_KM * mSolar
        val sqrtOneMinusA2 = sqrt(1.0 - aAbs * aAbs)

        // Kerr outer event horizon: r_+ = r_g * (1 + sqrt(1 - a^2))
        val rH = rG * (1.0 + sqrtOneMinusA2)

        // Bardeen, Press & Teukolsky (1972) exact equatorial ISCO (prograde: -, retrograde: +)
        val oneMinusA2Cbrt = (1.0 - aAbs * aAbs).pow(1.0 / 3.0)
        val z1 = 1.0 + oneMinusA2Cbrt * ((1.0 + aAbs).pow(1.0 / 3.0) + (1.0 - aAbs).pow(1.0 / 3.0))
        val z2 = sqrt(3.0 * aAbs * aAbs + z1 * z1)
        val iscoRadical = sqrt(((3.0 - z1) * (3.0 + z1 + 2.0 * z2)).coerceAtLeast(0.0))
        val rIscoOverRg = if (isRetrograde) 3.0 + z2 + iscoRadical else 3.0 + z2 - iscoRadical
        val rIscoKm = rIscoOverRg * rG

        // Bardeen et al. (1972) exact equatorial photon orbit:
        // r_ph / r_g = 2 * [ 1 + cos( (2/3) * arccos(-a_signed) ) ]
        val rPhotonOverRg = 2.0 * (1.0 + cos((2.0 / 3.0) * acos(-aSigned)))
        val rPhotonKm = rPhotonOverRg * rG

        // Schwarzschild reference shadow diameter (micro-arcseconds):
        // Schwarzschild critical impact parameter b_c = sqrt(27) * r_g; not a Kerr prediction
        // D_L is not D_A (D_L = (1 + z)^2 D_A); do not infer an angular size from a luminosity distance.
        val shadowDiameterMicroArcsec = if (target.distanceKind == ShadowDistanceKind.ANGULAR_DIAMETER) {
            val distanceKm = distMpc * MPC_IN_KM
            require(distanceKm.isFinite() && rG > 0.0 && distanceKm / rG >= 1e4) {
                "Distant-observer approximation requires D_A/r_g >= 10000"
            }
            ((2.0 * sqrt(27.0) * rG) / distanceKm * RAD_TO_MICROARCSEC).also {
                require(it.isFinite() && it > 0.0) { "Angular shadow exceeds numerical range" }
            }
        } else null

        // Novikov-Thorne radiative binding-energy efficiency at equatorial ISCO (%)
        val specificEnergyIsco = sqrt((1.0 - 2.0 / (3.0 * rIscoOverRg)).coerceAtLeast(1e-6))
        val efficiencyPercent = (2.0 / (3.0 * rIscoOverRg)) / (1.0 + specificEnergyIsco) * 100.0

        // Bardeen, Press & Teukolsky (1972, ApJ 178:347) Eq. (3.10) exact circular orbital
        // velocity at ISCO in the Locally Non-Rotating Frame (LNRF), supporting both prograde & retrograde:
        val deltaIsco = (rIscoOverRg * rIscoOverRg - 2.0 * rIscoOverRg + aAbs * aAbs).coerceAtLeast(1e-9)
        val signOrbit = if (isRetrograde) -1.0 else 1.0
        val vIscoOverC = abs(
            (rIscoOverRg * rIscoOverRg - 2.0 * signOrbit * aAbs * sqrt(rIscoOverRg) + aAbs * aAbs) /
                (sqrt(deltaIsco) * (rIscoOverRg.pow(1.5) + signOrbit * aAbs))
        )
        require(vIscoOverC.isFinite() && vIscoOverC >= 0.0 && vIscoOverC < 1.0) { "Invalid local orbital velocity" }

        // Kerr Hawking temperature (scales to 0 as |a| -> 1 extremal limit)
        val kerrKappaRatio = (2.0 * sqrtOneMinusA2) / (1.0 + sqrtOneMinusA2)
        val hawkingTempK = (HAWKING_TEMP_SOLAR_K / mSolar) * kerrKappaRatio

        // Equatorial Kerr ZAMO lapse at r = 1.5 r_+; inverse lapse is dt/dtau, not a generic photon redshift.
        val rEval = 1.5 * (1.0 + sqrtOneMinusA2)
        val sigmaEq = rEval * rEval
        val deltaEq = (sigmaEq - 2.0 * rEval + aAbs * aAbs).coerceAtLeast(1e-9)
        val metricA = (sigmaEq + aAbs * aAbs).pow(2) - aAbs * aAbs * deltaEq
        val lapseAlpha = sqrt((deltaEq * sigmaEq / metricA).coerceIn(1e-9, 1.0))
        val zamoTimeRatio = 1.0 / lapseAlpha

        // Schwarzschild order-of-magnitude Hawking evaporation time (Page 1976):
        val evaporationYears = exp(ln(EVAP_LIFETIME_SOLAR_YEARS) + 3.0 * ln(mSolar))

        // Source-frame Schwarzschild ISCO frequency scale, not a measured chirp or detector-frame frequency.
        val binaryTotalMass = binaryTotalMassOverrideSolar ?: if (target.isBinaryMergerContext) {
            target.binaryTotalMassSolar
        } else {
            null
        }
        require(binaryTotalMass == null || (binaryTotalMass.isFinite() && binaryTotalMass > 0.0 && binaryTotalMass >= mSolar)) { "Binary total mass must be finite and at least the remnant mass" }
        val gwChirpFreqHz = binaryTotalMass?.let { GW_ISCO_FREQ_SOLAR_HZ / it }
        val symmetricMassRatioEta = mergerMassRatioQ / (1.0 + mergerMassRatioQ).pow(2)
        val radiatedFraction = 0.048 * (4.0 * symmetricMassRatioEta).pow(2)
        val gwRadiatedMassSolar = binaryTotalMass?.let { radiatedFraction * it }
        val scenarioNote = if (binaryTotalMass != null) {
            "Scenariu teoretic de fuziune binară (M_tot=${String.format(java.util.Locale.US, "%.1f", binaryTotalMass)} M☉, " +
                "raport mase q=${String.format(java.util.Locale.US, "%.2f", mergerMassRatioQ)}, " +
                "η=${String.format(java.util.Locale.US, "%.3f", symmetricMassRatioEta)}, spinuri nemodelate; estimarea radiației este independentă de masa remanentului, nu un bilanț de masă pentru acest obiect): " +
                "frecvență ISCO în cadrul sursei; fracțiune radiată ≈ ${String.format(java.util.Locale.US, "%.2f", radiatedFraction * 100.0)}% din M_tot."
        } else {
            "N/A — ${target.name} este tratată ca gaură neagră izolată (frecvența ISCO GW și energia radiată necesită un scenariu explicit de fuziune binară)."
        }

        val orbitDirection = when {
            isRetrograde -> "RETROGRADE"
            aAbs == 0.0 -> "SCHWARZSCHILD"
            else -> "PROGRADE"
        }

        require(listOf(rG, rS, rH, rIscoKm, rPhotonKm,
            efficiencyPercent, vIscoOverC, hawkingTempK, zamoTimeRatio, evaporationYears).all { it.isFinite() }) {
            "Relativistic profile exceeds numerical range"
        }
        require(rG > 0.0 && hawkingTempK > 0.0 && evaporationYears > 0.0)
        require(gwChirpFreqHz?.isFinite() != false && gwRadiatedMassSolar?.isFinite() != false)
        return RelativisticBlackHoleProfile(
            schwarzschildRadiusKm = rS,
            eventHorizonRadiusKm = rH,
            iscoRadiusKm = rIscoKm,
            photonSphereRadiusKm = rPhotonKm,
            shadowDiameterMicroArcsec = shadowDiameterMicroArcsec,
            novikovThorneIscoEfficiencyPercent = efficiencyPercent,
            iscoVelocityFractionC = vIscoOverC,
            hawkingTemperatureKelvin = hawkingTempK,
            zamoCoordinateToProperTimeRatioAt1_5Horizon = zamoTimeRatio,
            evaporationLifetimeYears = evaporationYears,
            sourceFrameSchwarzschildIscoScaleHz = gwChirpFreqHz,
            gravitationalWaveRadiatedMassSolar = gwRadiatedMassSolar,
            gwMergerMassRatioQ = if (binaryTotalMass != null) mergerMassRatioQ else null,
            gwMergerScenarioNote = scenarioNote,
            spinOrbitDirection = orbitDirection
        )
    }
}
