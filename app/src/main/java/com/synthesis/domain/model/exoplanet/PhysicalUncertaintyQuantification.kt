package com.synthesis.domain.model.exoplanet

import java.util.Locale

/**
 * Gaussian and Monte Carlo uncertainty container for derived exoplanet physical parameters.
 * Reports 1-sigma propagated uncertainties and reduced chi-squared goodness-of-fit metadata.
 */
data class PhysicalUncertaintyQuantification(
    val planetRadiusEarth: Double,
    val planetRadiusError1Sigma: Double,
    val semiMajorAxisAu: Double,
    val semiMajorAxisError1Sigma: Double,
    val equilibriumTempK: Double,
    val equilibriumTempError1Sigma: Double,
    val periodDays: Double,
    val periodError1Sigma: Double,
    val transitDepthPpm: Double,
    val depthError1Sigma: Double,
    val reducedChiSquared: Double,
    val degreesOfFreedom: Int
) {
    init {
        require(planetRadiusEarth.isFinite() && planetRadiusEarth > 0.0 && planetRadiusError1Sigma.isFinite() && planetRadiusError1Sigma >= 0.0) {
            "Invalid planet radius uncertainty"
        }
        require(semiMajorAxisAu.isFinite() && semiMajorAxisAu > 0.0 && semiMajorAxisError1Sigma.isFinite() && semiMajorAxisError1Sigma >= 0.0) {
            "Invalid semi-major axis uncertainty"
        }
        require(equilibriumTempK.isFinite() && equilibriumTempK > 0.0 && equilibriumTempError1Sigma.isFinite() && equilibriumTempError1Sigma >= 0.0) {
            "Invalid equilibrium temperature uncertainty"
        }
        require(periodDays.isFinite() && periodDays > 0.0 && periodError1Sigma.isFinite() && periodError1Sigma >= 0.0) {
            "Invalid orbital period uncertainty"
        }
        require(transitDepthPpm.isFinite() && transitDepthPpm >= 0.0 && transitDepthPpm < 1_000_000.0 && depthError1Sigma.isFinite() && depthError1Sigma >= 0.0) {
            "Invalid transit depth uncertainty"
        }
        require(degreesOfFreedom > 0) { "Degrees of freedom must be positive (got $degreesOfFreedom)" }
        require(reducedChiSquared.isNaN() || (reducedChiSquared.isFinite() && reducedChiSquared >= 0.0)) {
            "Reduced chi-squared must be non-negative or NaN when unmeasured"
        }
    }

    private fun number(value: Double, digits: Int): String {
        val fixed = String.format(Locale.US, "%.${digits}f", value)
        return if (value != 0.0 && fixed.toDoubleOrNull() == 0.0)
            String.format(Locale.US, "%.2e", value) else fixed
    }

    private fun pair(value: Double, sigma: Double, digits: Int, unit: String) =
        "${number(value, digits)} ± ${number(sigma, digits)} $unit"

    fun formatRadiusWithSigma() = pair(planetRadiusEarth, planetRadiusError1Sigma, 2, "R_Earth")
    fun formatSemiMajorAxisWithSigma() = pair(semiMajorAxisAu, semiMajorAxisError1Sigma, 4, "AU")
    fun formatTemperatureWithSigma() = pair(equilibriumTempK, equilibriumTempError1Sigma, 1, "K")
    fun formatPeriodWithSigma() = pair(periodDays, periodError1Sigma, 5, "d")
    fun formatDepthWithSigma() = pair(transitDepthPpm, depthError1Sigma, 1, "ppm")

    fun formatLatexString(): String {
        fun tex(v: Double, n: Int): String {
            val parts = number(v, n).split('e')
            return if (parts.size == 1) parts[0] else "${parts[0]}\\times 10^{${parts[1].toInt()}}"
        }
        val chi = if (reducedChiSquared.isNaN()) "\\text{N/A}" else tex(reducedChiSquared, 2)
        return "R_p = ${tex(planetRadiusEarth,2)} \\pm ${tex(planetRadiusError1Sigma,2)}\\, R_\\oplus,\\quad " +
            "a = ${tex(semiMajorAxisAu,4)} \\pm ${tex(semiMajorAxisError1Sigma,4)}\\, \\text{AU},\\quad " +
            "T_{\\text{eq}} = ${tex(equilibriumTempK,1)} \\pm ${tex(equilibriumTempError1Sigma,1)}\\, \\text{K},\\quad " +
            "\\chi^2_\\nu = $chi"
    }
}
