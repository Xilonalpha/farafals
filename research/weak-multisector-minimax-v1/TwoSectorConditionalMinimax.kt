package com.synthesis.research

import kotlin.math.hypot
import kotlin.math.sqrt

internal object TwoSectorConditionalMinimax {
    data class PrecisionDesign(
        val weightFirst: Double,
        val weightSecond: Double,
        val conditionalErrorUpper: Double,
        val effectiveCorrelationUpper: Double,
        val boundWasProvided: Boolean,
        val usesBothSectors: Boolean
    )

    // Standard errors, not scores; same units, valid common fixed template.
    // The supplied value is a design input, NOT an estimated correlation.
    // Null represents no validated bound; r=1 is the conservative full bound.
    fun precisionDesign(
        sigmaFirst: Double,
        sigmaSecond: Double,
        correlationUpper: Double? = null
    ): PrecisionDesign? {
        if (!sigmaFirst.isFinite() || sigmaFirst <= 0.0 ||
            !sigmaSecond.isFinite() || sigmaSecond <= 0.0) return null
        val r = correlationUpper ?: 1.0
        if (!r.isFinite() || r < 0.0 || r > 1.0) return null
        val firstBetter = sigmaFirst <= sigmaSecond
        val s = if (firstBetter) sigmaFirst else sigmaSecond
        val t = if (firstBetter) sigmaSecond else sigmaFirst
        fun bestOnly() = PrecisionDesign(
            if (firstBetter) 1.0 else 0.0,
            if (firstBetter) 0.0 else 1.0,
            s, r, correlationUpper != null, false
        )
        // Stable normalized formula q=s/t. If covariance upper >= s^2,
        // derivative at best-only is nonnegative: best only is minimax.
        val q = s / t
        if (q <= r) return bestOnly()
        val u = 1.0 - q
        val den = u * u + 2.0 * q * (1.0 - r)
        if (!den.isFinite() || den <= 0.0) return bestOnly()
        // w_worse=q*(q-r)/den; w_worse/q computed without dividing by q.
        val badScaled = (q - r) / den
        val bad = q * badScaled
        if (!bad.isFinite() || bad <= 0.0 || bad >= 1.0) return bestOnly()
        val good = 1.0 - bad
        val relativeUpper = hypot(
            good + r * badScaled,
            sqrt((1.0 - r) * (1.0 + r)) * badScaled
        )
        // When floating-point resolution prevents showing a gain, retain
        // best-only without downward clipping the computed bound.
        if (!relativeUpper.isFinite() || relativeUpper >= 1.0) return bestOnly()
        val upper = s * relativeUpper
        if (!upper.isFinite() || upper <= 0.0 || upper >= s) return bestOnly()
        return PrecisionDesign(
            if (firstBetter) good else bad,
            if (firstBetter) bad else good,
            upper, r, correlationUpper != null, true
        )
    }
}
