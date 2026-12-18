package com.synthesis.engine.terra

import kotlin.math.sin

/** Hydrostatic conversion for a TEOS-10 Reference Ocean, not a local pressure observation. */
internal object TerraHydrostatic {
    const val STANDARD_ATMOSPHERE_PA = 101_325.0
    const val PASCALS_PER_DBAR = 10_000.0
    const val MAX_DEPTH_METERS = 11_500.0
    private const val GRAVITY_GRADIENT_PER_METER = 2.26e-7

    // Roquet et al. (2015) Reference Ocean SSO/CT=0 thermodynamic coefficients.
    // This is a fixed-state specialization, not the general 75-term equation of state.
    private val referenceCoefficients = doubleArrayOf(
            9.726613854843870e-4, -2.252956605630465e-5, 2.376909655387404e-6,
            -1.664294869986011e-7, -5.988108894465758e-9, -2.10787688100e-9,
            2.80192913290e-10
        )

    /**
     * Solve H_ref(P) = integral(g dz). H_ref(P) is the integral of the
     * pressure-dependent specific volume at reference salinity 35.16504 g/kg
     * and conservative temperature 0 C, per the TEOS-10 reference-ocean
     * pressure/height conversion, with both geopotential corrections set to zero.
     *
     * Depth is positive down; emitted sea pressure is gauge dbar. Latitude
     * is geodetic degrees in [-90,90]. No local temperature/salinity profile
     * or bathymetric/gravimetric uncertainty is inferred.
     */
    fun seaPressureDbar(depthMeters: Double, latitudeDegrees: Double): Double {
        if (!depthMeters.isFinite() || depthMeters !in 0.0..MAX_DEPTH_METERS ||
            !latitudeDegrees.isFinite() || latitudeDegrees !in -90.0..90.0) return Double.NaN
        if (depthMeters == 0.0) return 0.0
        val s = sin(Math.toRadians(latitudeDegrees))
        val s2 = s*s
        val surfaceGravity = 9.780327 * (1.0 + s2 * (5.2792e-3 + 2.32e-5*s2))
        val geopotential = surfaceGravity * depthMeters *
            (1.0 + 0.5*GRAVITY_GRADIENT_PER_METER*depthMeters)
        var lower = 0.0
        var upper = 13_000.0
        repeat(55) {
            val p = (lower+upper)*0.5
            if (referenceEnthalpyJkg(p) < geopotential) lower=p else upper=p
        }
        return (lower+upper)*0.5
    }

    /** At fixed reference salinity/temperature, derivative of enthalpy in Pa is 1/rho(P). */
    private fun referenceEnthalpyJkg(pDbar: Double): Double {
        val q = pDbar * 1.0e-4
        var poly = 0.0
        for (i in referenceCoefficients.indices.reversed()) poly=poly*q+referenceCoefficients[i]
        return pDbar*PASCALS_PER_DBAR*poly
    }

    fun absolutePressurePa(depthMeters: Double, latitudeDegrees: Double,
                            surfacePressurePa: Double = STANDARD_ATMOSPHERE_PA): Double {
        if (!surfacePressurePa.isFinite() || surfacePressurePa <= 0.0) return Double.NaN
        return surfacePressurePa + PASCALS_PER_DBAR*seaPressureDbar(depthMeters,latitudeDegrees)
    }
}
