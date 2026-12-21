package com.synthesis.engine.cosmology

import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.pow
import kotlin.math.sqrt

data class FlrwCosmologySnapshot(
    val redshiftZ: Double,
    val scaleFactorA: Double,
    val hubbleParameterKmSMpc: Double,
    val cmbTempKelvin: Double,
    val ageAtZBillionYears: Double,
    val lookbackTimeBillionYears: Double,
    val comovingDistanceMpc: Double,
    val luminosityDistanceMpc: Double,
    val angularDiameterDistanceMpc: Double,
    val matterDensityFractionAtZ: Double,
    val darkEnergyFractionAtZ: Double,
    val radiationFractionAtZ: Double,
    val dominantEraLabel: String,
    val isWithinValidatedDomain: Boolean = true,
    val domainWarning: String? = null
)

data class CosmicEpochBenchmark(
    val id: String,
    val name: String,
    val redshiftZ: Double,
    val summary: String,
    val referenceSource: String
)

/**
 * Deterministic Flat FLRW Lambda-CDM Cosmology Solver.
 * Uses fixed Planck 2018-inspired parameters (no parameter covariance):
 * H0 = 67.4 km/s/Mpc, Omega_m = 0.315, Omega_Lambda = 0.684908, Omega_r = 9.2e-5, T_CMB = 2.7255 K.
 */
@Singleton
class BigBangCosmologyEngine @Inject constructor() {

    companion object {
        // Fixed Planck 2018-inspired flat Lambda-CDM teaching parameters
        const val H0_KM_S_MPC = 67.4
        const val OMEGA_M = 0.315
        const val OMEGA_LAMBDA = 0.684908
        const val OMEGA_R = 9.2e-5
        const val T_CMB_0_KELVIN = 2.7255
        const val SPEED_OF_LIGHT_KM_S = 299792.458
        // Conversion factor: 1 / H0 in Gyr = (Mpc in km) / (H0 * seconds per Gyr)
        private const val MPC_IN_KM = 3.085677581491367e19
        private const val SECONDS_PER_GYR = 3.15576e16
    }

    val hubbleTimeGyr: Double = (MPC_IN_KM / (H0_KM_S_MPC * SECONDS_PER_GYR))
    val hubbleDistanceMpc: Double = SPEED_OF_LIGHT_KM_S / H0_KM_S_MPC

    val currentUniverseAgeGyr: Double by lazy {
        integrateAgeGyr(0.0)
    }

    val epochs: List<CosmicEpochBenchmark> = listOf(
        CosmicEpochBenchmark(
            id = "present",
            name = "Prezent (z = 0)",
            redshiftZ = 0.0,
            summary = "Expansiune accelerată dominată de energia întunecată (Ω_Λ ≈ 68.5%).",
            referenceSource = "Planck 2018 / PR4"
        ),
        CosmicEpochBenchmark(
            id = "lambda_eq",
            name = "Egalitate Materie–Λ (z ≈ 0.30)",
            redshiftZ = 0.30,
            summary = "Egalitatea densităților Ω_m(z) ≈ Ω_Λ(z) în modelul Planck 2018 (debutul accelerării cosmice q=0 a avut loc mai devreme, la z ≈ 0.63).",
            referenceSource = "Planck 2018 / PR4 (flat ΛCDM)"
        ),
        CosmicEpochBenchmark(
            id = "acceleration_onset",
            name = "Debut Accelerare Cosmică (z ≈ 0.63)",
            redshiftZ = 0.63,
            summary = "Parametrul de decelerare q(z) trece prin zero (Ω_m(z) = 2·Ω_Λ(z)); expansiunea trece din decelerare în accelerare.",
            referenceSource = "Riess et al. / Planck 2018 flat ΛCDM"
        ),
        CosmicEpochBenchmark(
            id = "cosmic_noon",
            name = "Amiaza Cosmică (z = 2.0)",
            redshiftZ = 2.0,
            summary = "Vârful istoric al ratei de formare stelară în galaxii.",
            referenceSource = "Madau & Dickinson (2014)"
        ),
        CosmicEpochBenchmark(
            id = "reionization",
            name = "Reionizare (z = 7.7)",
            redshiftZ = 7.7,
            summary = "Punctul median al reionizării hidrogenului intergalactic de către primele galaxii.",
            referenceSource = "Planck PR4 τ = 0.054"
        ),
        CosmicEpochBenchmark(
            id = "jwst_jades",
            name = "JADES-GS-z14-0 (z = 14.1793 ± 0.0007)",
            redshiftZ = 14.1793,
            summary = "Galaxie luminoasă la ~300 mil. ani după Big Bang; NIRSpec z = 14.32 rafinat prin detecția ALMA [O III] la z = 14.18 (2025).",
            referenceSource = "Schouws et al. (2025), ALMA [O III] • DOI 10.3847/1538-4357/adbf1b"
        ),
        CosmicEpochBenchmark(
            id = "jwst_mom_z14",
            name = "JWST MoM-z14 (z = 14.44 ± 0.02)",
            redshiftZ = 14.44,
            summary = "Reper spectroscopic JWST raportat (2025–2026), la doar ~280 milioane de ani după Big Bang.",
            referenceSource = "Naidu et al. (2026), JWST/NIRSpec • DOI 10.33232/001c.156033"
        ),
        CosmicEpochBenchmark(
            id = "cmb",
            name = "Recombinare CMB (z = 1089.8)",
            redshiftZ = 1089.8,
            summary = "Decuplarea fotonilor de plasma primordială la T ≈ 2973 K — suprafața ultimei împrăștieri.",
            referenceSource = "Planck 2018 VI"
        )
    )

    fun dimensionlessHubbleE(z: Double): Double {
        require(z.isFinite() && z >= 0.0) { "Redshift invalid" }
        val zp1 = 1.0 + z
        val result = sqrt(
            OMEGA_R * zp1.pow(4.0) +
                OMEGA_M * zp1.pow(3.0) +
                OMEGA_LAMBDA
        )
        require(result.isFinite()) { "Redshift exceeds numerical domain" }
        return result
    }

    fun evaluateAtRedshift(zInput: Double, checkActive: () -> Unit = {}): FlrwCosmologySnapshot {
        require(zInput.isFinite() && zInput >= 0.0) {
            "Redshift invalid: z=$zInput (trebuie să fie finit și ≥ 0)."
        }
        val outOfValidatedDomain = zInput > validatedRedshiftCeiling
        val domainWarning = if (outOfValidatedDomain) {
            "OUT_OF_DOMAIN: z=$zInput depășește domeniul recombinării CMB (z ≤ 1100); evaluat în modelul simplificat, fără validare fizică la energii pre-recombinare."
        } else null
        val z = zInput
        val zp1 = 1.0 + z
        val eZ = dimensionlessHubbleE(z)
        val e2 = eZ * eZ
        require(e2.isFinite()) { "Density calculation exceeds numerical domain" }

        val omegaRAtZ = (OMEGA_R * zp1.pow(4.0)) / e2
        val omegaMAtZ = (OMEGA_M * zp1.pow(3.0)) / e2
        val omegaLAtZ = OMEGA_LAMBDA / e2

        val comovingMpc = integrateComovingDistanceMpc(z,checkActive)
        val luminosityMpc = comovingMpc * zp1
        val angularMpc = comovingMpc / zp1

        val ageAtZ = integrateAgeGyr(z,checkActive)
        val lookback = hubbleTimeGyr * integrateConverged(kotlin.math.ln1p(z),checkActive) { u ->
            1.0 / dimensionlessHubbleE(kotlin.math.expm1(u))
        }

        val era = when {
            omegaRAtZ >= omegaMAtZ && omegaRAtZ >= omegaLAtZ -> "Epoca Radiației"
            omegaLAtZ >= omegaMAtZ -> "Epoca Energiei Întunecate (Λ)"
            else -> "Epoca Materiei"
        }

        return FlrwCosmologySnapshot(
            redshiftZ = z,
            scaleFactorA = 1.0 / zp1,
            hubbleParameterKmSMpc = H0_KM_S_MPC * eZ,
            cmbTempKelvin = T_CMB_0_KELVIN * zp1,
            ageAtZBillionYears = ageAtZ,
            lookbackTimeBillionYears = lookback,
            comovingDistanceMpc = comovingMpc,
            luminosityDistanceMpc = luminosityMpc,
            angularDiameterDistanceMpc = angularMpc,
            matterDensityFractionAtZ = omegaMAtZ,
            darkEnergyFractionAtZ = omegaLAtZ,
            radiationFractionAtZ = omegaRAtZ,
            dominantEraLabel = era,
            isWithinValidatedDomain = !outOfValidatedDomain,
            domainWarning = domainWarning
        )
    }

    private val validatedRedshiftCeiling = 1100.0

    /** Plot in the declared model domain only, from z=1100 to today.
     * Lazy indexed access does not allocate or integrate every requested point upfront.
     */
    fun computeExpansionCurve(samples: Int = 40, checkActive: () -> Unit = {}): List<Pair<Double, Double>> {
        require(samples > 0) { "Număr de eșantioane invalid" }
        val minA = 1.0 / (1.0 + validatedRedshiftCeiling)
        return object : AbstractList<Pair<Double, Double>>() {
            override val size = samples
            override fun get(index: Int): Pair<Double, Double> {
                if (index !in indices) throw IndexOutOfBoundsException("Expansion index: $index")
                val a = if (samples == 1) 1.0 else minA + (1.0 - minA) * (index.toDouble() / (samples - 1))
                val z = (1.0 / a - 1.0).coerceIn(0.0, validatedRedshiftCeiling)
                return integrateAgeGyr(z,checkActive) to a
            }
        }
    }

    private fun integrateComovingDistanceMpc(z: Double, checkActive: () -> Unit): Double {
        if (z <= 0.0) return 0.0
        // Integrate in u = ln(1 + z') for high accuracy across both low and high z
        val uMax = kotlin.math.ln1p(z)
        return hubbleDistanceMpc * integrateConverged(uMax,checkActive) { u ->
            kotlin.math.exp(u) / dimensionlessHubbleE(kotlin.math.expm1(u))
        }
    }

    private fun integrateAgeGyr(z: Double, checkActive: () -> Unit = {}): Double {
        val upper = 1.0 / (1.0 + z)
        // Rescale to [0,1] and avoid division by a at the origin.
        return hubbleTimeGyr * upper * upper * integrateConverged(1.0,checkActive) { x ->
            val a = upper * x
            x / sqrt(OMEGA_R + OMEGA_M * a + OMEGA_LAMBDA * a.pow(4.0))
        }
    }

    private fun integrateConverged(upper: Double, checkActive: () -> Unit, f: (Double) -> Double): Double {
        checkActive()
        if (upper == 0.0) return 0.0
        fun simpson(n: Int): Double {
            val h = upper / n
            var sum = f(0.0) + f(upper)
            for (i in 1 until n) {
                if (i % 256 == 0) checkActive()
                sum += (if (i % 2 == 0) 2.0 else 4.0) * f(i * h)
            }
            return sum * (h / 3.0)
        }
        var n = 64
        var previous = simpson(n)
        while (n < 131072) {
            n *= 2
            val next = simpson(n)
            require(next.isFinite()) { "Nonfinite cosmological integral" }
            if (kotlin.math.abs(next - previous) <= 1e-10 * kotlin.math.abs(next)) return next
            previous = next
        }
        error("Cosmological integral did not converge")
    }
}
