package com.synthesis.engine.physics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.ln1p
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Shared IAU nominal conversion constants, SI constants, and documented screening models.
 * Estimates are not interchangeable with measurements or validity outside a model's domain.
 */
object AstrophysicsConstants {
    // IAU 2015 Resolution B3 & CODATA 2018 exact/nominal values
    const val R_SUN_M = 6.957e8
    const val R_EARTH_EQ_M = 6.3781e6
    const val R_JUPITER_EQ_M = 7.1492e7
    const val R_SUN_PER_R_EARTH = R_SUN_M / R_EARTH_EQ_M           // 109.07637
    const val R_JUPITER_PER_R_EARTH = R_JUPITER_EQ_M / R_EARTH_EQ_M // 11.20898
    const val AU_M = 1.495978707e11
    const val R_SUN_IN_AU = R_SUN_M / AU_M                          // 0.004650467

    // Approximate masses in kg; the IAU nominal gravitational parameters, not masses, are exact.
    const val M_SUN_KG = 1.98841e30
    const val M_EARTH_KG = 5.97217e24
    const val M_JUPITER_PER_M_EARTH = 317.8284
    const val T_SUN_EFF_K = 5772.0

    const val G_SI = 6.67430e-11
    const val GM_SUN_NOMINAL = 1.3271244e20 // IAU 2015 B3, m³/s²
    const val GM_EARTH_NOMINAL = 3.986004e14
    const val G_CONST = G_SI
    const val C_SI = 299_792_458.0
    const val H_SI = 6.62607015e-34
    const val K_B_SI = 1.380649e-23
    const val K_BOLTZMANN = K_B_SI
    const val AMU_KG = 1.66053906660e-27
    const val G_STANDARD_EARTH = 9.80665
    const val R_EARTH_M = R_EARTH_EQ_M
    const val AU_METERS = AU_M
    const val M_SUN_IN_M_EARTH = M_SUN_KG / M_EARTH_KG
    const val SOLAR_TO_EARTH_RADIUS = R_SUN_PER_R_EARTH
    const val SIGMA_SB = 5.670374419e-8
    const val R_GAS = 8.314462618

    const val EARTH_DENSITY_GCM3 = 5.514
    const val EARTH_ESCAPE_VEL_KMS = 11.186
    const val EARTH_SURFACE_TEMP_K = 288.0

    /**
     * Undiluted, uniform stellar disk approximation Rp/Rs ≈ sqrt(depth).
     * It is not a limb-darkened or grazing transit fit and does not account for third light.
     */
    fun earthRadiusFromTransitDepth(starRadiusSun: Double, depthPpm: Double): Double {
        if (!starRadiusSun.isFinite() || starRadiusSun <= 0.0 || !depthPpm.isFinite() || depthPpm !in 0.0..1_000_000.0) return Double.NaN
        return starRadiusSun * sqrt(depthPpm / 1_000_000.0) * R_SUN_PER_R_EARTH
    }

    /** Kepler's 3rd Law semi-major axis in AU from stellar mass (M_sun) and orbital period (days). */
    fun semiMajorAxisAu(starMassSun: Double, periodDays: Double): Double {
        if (!starMassSun.isFinite() || !periodDays.isFinite() || starMassSun <= 0.0 || periodDays <= 0.0) return Double.NaN
        return semiMajorAxisTwoBodyAu(starMassSun, 0.0, periodDays)
    }

    /** Newtonian two-body relative semimajor axis; masses in nominal solar units. */
    fun semiMajorAxisTwoBodyAu(primaryMassSun: Double, companionMassSun: Double, periodDays: Double): Double {
        if (!primaryMassSun.isFinite() || primaryMassSun <= 0.0 || !companionMassSun.isFinite() || companionMassSun < 0.0 || !periodDays.isFinite() || periodDays <= 0.0) return Double.NaN
        val logMass = ln(maxOf(primaryMassSun, companionMassSun)) + kotlin.math.ln1p(minOf(primaryMassSun, companionMassSun) / maxOf(primaryMassSun, companionMassSun))
        val result = exp((ln(GM_SUN_NOMINAL) + logMass + 2.0 * (ln(periodDays) + ln(86400.0) - ln(2.0 * PI))) / 3.0 - ln(AU_M))
        return result.takeIf { it.isFinite() && it > 0.0 } ?: Double.NaN
    }

    /**
     * Radiative equilibrium Teq = T* sqrt(R_star/(2a)) (1-A_B)^(1/4), assuming a circular orbit,
     * full heat redistribution, unit thermal emissivity and no internal heat.
     * This is not a measured surface temperature or a greenhouse model.
     */
    fun equilibriumTempK(
        starTeffK: Double,
        starRadiusSun: Double,
        semiMajorAxisAu: Double,
        bondAlbedo: Double = 0.30
    ): Double {
        if (listOf(starTeffK, starRadiusSun, semiMajorAxisAu).any { !it.isFinite() || it <= 0.0 } || bondAlbedo !in 0.0..1.0) return Double.NaN
        if (ln(starRadiusSun) + ln(R_SUN_IN_AU) >= ln(semiMajorAxisAu)) return Double.NaN
        if (bondAlbedo == 1.0) return 0.0
        return positiveExp(ln(starTeffK) + 0.5 * (ln(starRadiusSun) + ln(R_SUN_IN_AU) - ln(2.0) - ln(semiMajorAxisAu)) + 0.25 * kotlin.math.ln1p(-bondAlbedo))
    }

    /** Stellar bolometric luminosity in L_sun via Stefan-Boltzmann law. */
    fun stellarLuminositySun(starRadiusSun: Double, starTeffK: Double): Double {
        if (listOf(starRadiusSun, starTeffK).any { !it.isFinite() || it <= 0.0 }) return Double.NaN
        return positiveExp(2.0 * ln(starRadiusSun) + 4.0 * (ln(starTeffK) - ln(T_SUN_EFF_K)))
    }

    /** Incident bolometric insolation flux in Earth units (S_eff / S_earth). */
    fun insolationEarthFlux(
        starTeffK: Double,
        starRadiusSun: Double,
        semiMajorAxisAu: Double
    ): Double {
        if (!semiMajorAxisAu.isFinite() || semiMajorAxisAu <= 0.0) return Double.NaN
        if (listOf(starRadiusSun, starTeffK).any { !it.isFinite() || it <= 0.0 }) return Double.NaN
        if (ln(starRadiusSun) + ln(R_SUN_IN_AU) >= ln(semiMajorAxisAu)) return Double.NaN
        return positiveExp(2.0 * (ln(starRadiusSun) - ln(semiMajorAxisAu)) + 4.0 * (ln(starTeffK) - ln(T_SUN_EFF_K)))
    }

    private fun positiveExp(logValue: Double): Double = exp(logValue).takeIf { it.isFinite() && it > 0.0 } ?: Double.NaN

    data class HabitableZoneBoundsAu(
        val recentVenusAu: Double,
        val runawayGreenhouseAu: Double,
        val maxGreenhouseAu: Double,
        val earlyMarsAu: Double,
        val isWithinKopparapuDomain: Boolean = true,
        val domainNote: String? = null
    )

    /**
     * Kopparapu et al. (2013, ApJ 765, 131; 2014, ApJ 787, L29) Habitable Zone boundaries
     * valid strictly for 2600 K <= Teff <= 7200 K and positive finite luminosity.
     * Out-of-domain inputs are explicitly marked with isWithinKopparapuDomain = false (never silently clamped).
     */
    fun kopparapuHabitableZoneBoundsAu(starTeffK: Double, luminositySun: Double): HabitableZoneBoundsAu {
        if (!starTeffK.isFinite() || !luminositySun.isFinite() || luminositySun <= 0.0 || starTeffK !in 2600.0..7200.0) {
            return HabitableZoneBoundsAu(
                recentVenusAu = Double.NaN,
                runawayGreenhouseAu = Double.NaN,
                maxGreenhouseAu = Double.NaN,
                earlyMarsAu = Double.NaN,
                isWithinKopparapuDomain = false,
                domainNote = "OUT_OF_DOMAIN: Kopparapu (2013/2014) necesită Teff ∈ [2600, 7200] K și L > 0 (primit Teff=$starTeffK K, L=$luminositySun L☉)."
            )
        }
        val tStar = starTeffK - 5780.0
        val t2 = tStar * tStar
        val t3 = t2 * tStar
        val t4 = t3 * tStar

        val sRecentVenus = 1.776 + 2.136e-4 * tStar + 2.533e-8 * t2 - 1.332e-11 * t3 - 3.097e-15 * t4
        val sRunaway = 1.107 + 1.332e-4 * tStar + 1.580e-8 * t2 - 8.308e-12 * t3 - 1.931e-15 * t4
        val sMaxGreenhouse = 0.356 + 6.171e-5 * tStar + 1.698e-9 * t2 - 3.198e-12 * t3 - 5.575e-16 * t4
        val sEarlyMars = 0.320 + 5.547e-5 * tStar + 1.526e-9 * t2 - 2.874e-12 * t3 - 5.011e-16 * t4

        return HabitableZoneBoundsAu(
            recentVenusAu = sqrt(luminositySun) / sqrt(sRecentVenus),
            runawayGreenhouseAu = sqrt(luminositySun) / sqrt(sRunaway),
            maxGreenhouseAu = sqrt(luminositySun) / sqrt(sMaxGreenhouse),
            earlyMarsAu = sqrt(luminositySun) / sqrt(sEarlyMars),
            isWithinKopparapuDomain = true,
            domainNote = null
        )
    }

    /** Kopparapu 2014 one-Earth-mass reference screening; unknown is not outside. */
    fun habitableZoneFluxStatus(flux: Double?, teff: Double?, optimistic: Boolean = true): String {
        if (flux == null || !flux.isFinite() || flux <= 0.0 || teff == null) return "UNKNOWN"
        val bounds = kopparapuHabitableZoneBoundsAu(teff, 1.0)
        if (!bounds.isWithinKopparapuDomain) return "UNKNOWN"
        val outerRadius = if (optimistic) bounds.earlyMarsAu else bounds.maxGreenhouseAu
        val innerRadius = if (optimistic) bounds.recentVenusAu else bounds.runawayGreenhouseAu
        val outer = 1.0 / (outerRadius * outerRadius)
        val inner = 1.0 / (innerRadius * innerRadius)
        // Include boundaries after round trips through sqrt and reciprocal.
        return if (flux >= outer - 4.0 * Math.ulp(outer) && flux <= inner + 4.0 * Math.ulp(inner))
            "IN_HZ" else "OUTSIDE_HZ"
    }

    /** Single-star orbit screening. Invalid geometry and unavailable inputs report UNKNOWN. */
    fun habitableZoneOrbitStatus(
        starTeffK: Double?,
        starRadiusSun: Double?,
        semiMajorAxisAu: Double?,
        optimistic: Boolean = true
    ): String {
        if (starTeffK == null || starRadiusSun == null || semiMajorAxisAu == null) return "UNKNOWN"
        return habitableZoneFluxStatus(
            insolationEarthFlux(starTeffK, starRadiusSun, semiMajorAxisAu), starTeffK, optimistic
        )
    }

    /** Legacy positive-only predicate: false means not established to be inside, not necessarily outside. */
    fun isInHabitableZone(
        starTeffK: Double,
        starRadiusSun: Double,
        semiMajorAxisAu: Double,
        optimistic: Boolean = true
    ): Boolean = habitableZoneOrbitStatus(starTeffK, starRadiusSun, semiMajorAxisAu, optimistic) == "IN_HZ"

    enum class MassRadiusRegime {
        TERRAN,
        NEPTUNIAN,
        JOVIAN_DEGENERATE
    }

    data class MassRadiusEstimate(
        val estimatedMassEarth: Double,
        val lower1SigmaMassEarth: Double,
        val upper1SigmaMassEarth: Double,
        val regime: MassRadiusRegime,
        val isDegenerateJovian: Boolean,
        val uncertaintyNote: String
    )

    /**
     * Approximate deterministic Mass-Radius screening relation based on Chen & Kipping (2017, ApJ 834, 17):
     * - Terran worlds (R < 1.23 R_earth): M = R^(1 / 0.279)
     * - Neptunian transition (1.23 <= R < 11.1 R_earth): M = 2.106 * (R / 1.23)^(1 / 0.589) (C0-continuous at 1.23)
     * - Jovian degenerate regime (R >= 11.1 R_earth): radius is nearly independent of mass (self-compression
     *   degeneracy, d ln R / d ln M ≈ -0.044). To avoid an unphysical discontinuous jump at R = 11.1 R_earth
     *   (where the Neptunian branch evaluates to ~88.0 M_earth), no unique mass is returned
     *   and callers MUST inspect [estimateMassEarthWithUncertainty] for degeneracy flags; calibrated bounds are unavailable.
     */
    fun estimateMassEarthWithUncertainty(radiusEarth: Double): MassRadiusEstimate {
        if (!radiusEarth.isFinite() || radiusEarth <= 0.0) {
            return MassRadiusEstimate(
                estimatedMassEarth = Double.NaN,
                lower1SigmaMassEarth = Double.NaN,
                upper1SigmaMassEarth = Double.NaN,
                regime = MassRadiusRegime.TERRAN,
                isDegenerateJovian = false,
                uncertaintyNote = "Invalid radius; mass cannot be estimated."
            )
        }
        val breakMassEarth = 1.23.pow(1.0 / 0.279) // ~2.106 M_Earth, C0-continuous at R = 1.23 R_Earth
        return when {
            radiusEarth < 1.23 -> {
                val m = radiusEarth.pow(1.0 / 0.279)
                MassRadiusEstimate(
                    estimatedMassEarth = m,
                    lower1SigmaMassEarth = Double.NaN,
                    upper1SigmaMassEarth = Double.NaN,
                    regime = MassRadiusRegime.TERRAN,
                    isDegenerateJovian = false,
                    uncertaintyNote = "Empirical Terran M-R estimate (Chen & Kipping 2017); not a dynamical RV/TTV measurement."
                )
            }
            radiusEarth < 11.1 -> {
                val m = (breakMassEarth * (radiusEarth / 1.23).pow(1.0 / 0.589)).coerceAtMost(M_JUPITER_PER_M_EARTH)
                MassRadiusEstimate(
                    estimatedMassEarth = m,
                    lower1SigmaMassEarth = Double.NaN,
                    upper1SigmaMassEarth = Double.NaN,
                    regime = MassRadiusRegime.NEPTUNIAN,
                    isDegenerateJovian = false,
                    uncertaintyNote = "Empirical Neptunian M-R estimate (Chen & Kipping 2017); uncertainty not calibrated."
                )
            }
            else -> {
                // No inversion or calibrated uncertainty is provided in this radius regime.
                MassRadiusEstimate(
                    estimatedMassEarth = Double.NaN,
                    lower1SigmaMassEarth = Double.NaN,
                    upper1SigmaMassEarth = Double.NaN,
                    regime = MassRadiusRegime.JOVIAN_DEGENERATE,
                    isDegenerateJovian = true,
                    uncertaintyNote = "Degenerate Jovian M-R regime (R >= 11.1 R⊕): radius cannot uniquely determine mass; RV/TTV required."
                )
            }
        }
    }

    fun estimateMassEarthChenKipping2017(radiusEarth: Double): Double =
        estimateMassEarthWithUncertainty(radiusEarth).estimatedMassEarth

    /**
     * Schulze-Makuch et al. (2011, Astrobiology 11, 1041) 4-parameter Earth Similarity Index (ESI).
     * Weights: radius=0.57, bulk density=1.07, escape velocity=0.70, surface temperature=5.58.
     */
    fun computeSchulzeMakuchEsi(
        radiusEarth: Double,
        bulkDensityGcm3: Double,
        escapeVelocityKms: Double,
        surfaceTempK: Double
    ): Double {
        if (listOf(radiusEarth, bulkDensityGcm3, escapeVelocityKms, surfaceTempK).any { !it.isFinite() || it <= 0.0 }) {
            return Double.NaN
        }
        fun term(x: Double, x0: Double, w: Double): Double {
            val ratio = 2.0 * (minOf(x, x0) / maxOf(x, x0)) / (1.0 + minOf(x, x0) / maxOf(x, x0))
            return ratio.pow(w / 4.0)
        }
        val esiR = term(radiusEarth, 1.0, 0.57)
        val esiRho = term(bulkDensityGcm3, EARTH_DENSITY_GCM3, 1.07)
        val esiVe = term(escapeVelocityKms, EARTH_ESCAPE_VEL_KMS, 0.70)
        val esiT = term(surfaceTempK, EARTH_SURFACE_TEMP_K, 5.58)
        return (esiR * esiRho * esiVe * esiT).coerceIn(0.0, 1.0)
    }

    /** Modified two-parameter screening index, not standard ESI or habitability probability. */
    fun radiusEquilibriumSimilarity(radiusEarth: Double?, equilibriumTempK: Double?): Float? {
        if (radiusEarth == null || equilibriumTempK == null ||
            !radiusEarth.isFinite() || !equilibriumTempK.isFinite() || radiusEarth <= 0 || equilibriumTempK <= 0) return null
        fun term(x: Double, ref: Double, weight: Double): Double {
            val q = minOf(x, ref) / maxOf(x, ref)
            return (2 * q / (1 + q)).pow(weight / 2)
        }
        return (term(radiusEarth, 1.0, 0.57) * term(equilibriumTempK, 255.0, 5.58)).toFloat()
    }

    /** Planck blackbody spectral radiance B_lambda(T) in W sr^-1 m^-3. */
    fun planckSpectralRadiance(wavelengthMeters: Double, tempK: Double): Double {
        if (listOf(wavelengthMeters, tempK).any { !it.isFinite() || it <= 0.0 }) return Double.NaN
        val logX = ln(H_SI * C_SI / K_B_SI) - ln(wavelengthMeters) - ln(tempK)
        val x = exp(logX)
        val logDenom = when { logX < -35.0 -> logX; x > 50.0 -> x; else -> ln(Math.expm1(x)) }
        val result = exp(ln(2.0 * H_SI * C_SI * C_SI) - 5.0 * ln(wavelengthMeters) - logDenom)
        return result.takeIf { it.isFinite() } ?: Double.NaN
    }

    /**
     * Numerically evaluate the exact two-tailed Student t distribution under its assumptions.
     * This does not account for serial dependence, selection, or multiple comparisons:
     * p = I_{df / (df + t^2)}(df / 2, 1 / 2) using the regularized incomplete beta function.
     */
    fun studentTTwoTailedPValue(tAbs: Double, df: Int): Double {
        if (df <= 0 || tAbs.isNaN() || tAbs < 0.0) return Double.NaN
        if (tAbs == 0.0) return 1.0
        if (tAbs.isInfinite()) return 0.0
        // The Cauchy tail remains representable even when a squared ratio underflows.
        if (df == 1) return (2.0 / PI) * atan(1.0 / tAbs)
        val scale = sqrt(df.toDouble())
        val a = df / 2.0
        val w = if (tAbs <= scale) tAbs / scale else scale / tAbs
        val w2 = w * w
        if (w2 == 0.0) return if (tAbs <= scale) 1.0 else 0.0
        val logLarge = -ln1p(w2)
        val logSmall = 2.0 * ln(w) + logLarge
        val small = w2 / (1.0 + w2)
        val large = 1.0 / (1.0 + w2)
        val x = if (tAbs <= scale) large else small
        val q = if (tAbs <= scale) small else large
        val logX = if (tAbs <= scale) logLarge else logSmall
        val logQ = if (tAbs <= scale) logSmall else logLarge
        val factor = exp(logGammaHalfRatio(a) - logGamma(0.5) + a * logX + 0.5 * logQ)
        val p = if (q > 1.5 / (a + 2.5)) {
            factor * betaContinuedFraction(x, a, 0.5) / a
        } else {
            1.0 - factor * betaContinuedFraction(q, 0.5, a) / 0.5
        }
        return p.coerceIn(0.0, 1.0)
    }

    private fun logGamma(z: Double): Double {
        val coeffs = doubleArrayOf(
            76.18009172947146,
            -86.50532032941677,
            24.01409824083091,
            -1.231739572450155,
            0.1208650973866179e-2,
            -0.5395239384953e-5
        )
        var y = z
        var tmp = z + 5.5
        tmp -= (z + 0.5) * ln(tmp)
        var ser = 1.000000000190015
        for (j in coeffs.indices) {
            y += 1.0
            ser += coeffs[j] / y
        }
        return -tmp + ln(2.5066282746310005 * ser / z)
    }

    /** log(Gamma(a+1/2)/Gamma(a)) without subtracting nearly equal large log-Gamma values. */
    private fun logGammaHalfRatio(a: Double): Double {
        if (a < 32.0) return logGamma(a + 0.5) - logGamma(a)
        fun stirlingCorrection(x: Double): Double {
            val r = 1.0 / x
            val r2 = r * r
            return r * (1.0 / 12.0 + r2 * (-1.0 / 360.0 + r2 / 1260.0))
        }
        return 0.5 * ln(a) + a * ln1p(0.5 / a) - 0.5 +
            stirlingCorrection(a + 0.5) - stirlingCorrection(a)
    }

    private fun betaContinuedFraction(x: Double, a: Double, b: Double): Double {
        val maxIter = 512
        val eps = 3.0e-14
        val fpMin = 1.0e-300
        val qab = a + b
        val qap = a + 1.0
        val qam = a - 1.0
        var c = 1.0
        var d = 1.0 - qab * x / qap
        if (abs(d) < fpMin) d = fpMin
        d = 1.0 / d
        var h = d
        for (m in 1..maxIter) {
            val m2 = 2 * m
            var aa = m * (b - m) * x / ((qam + m2) * (a + m2))
            d = 1.0 + aa * d
            if (abs(d) < fpMin) d = fpMin
            c = 1.0 + aa / c
            if (abs(c) < fpMin) c = fpMin
            d = 1.0 / d
            h *= d * c
            aa = -(a + m) * (qab + m) * x / ((a + m2) * (qap + m2))
            d = 1.0 + aa * d
            if (abs(d) < fpMin) d = fpMin
            c = 1.0 + aa / c
            if (abs(c) < fpMin) c = fpMin
            d = 1.0 / d
            val del = d * c
            h *= del
            if (del.isFinite() && abs(del - 1.0) < eps) return h
        }
        return Double.NaN
    }
}
