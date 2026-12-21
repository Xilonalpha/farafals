package com.synthesis.domain.model.exoplanet

import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sqrt

/** Rectilinear point-lens, point-source amplification, without finite-source or parallax corrections. */
internal object PointLensMagnification {
    fun amplification(u: Double): Double {
        require(u.isFinite() && u > 0.0) { "Impact parameter must be finite and positive" }
        val value = if (u >= 1.0) {
            val inverse = 1.0 / u
            val v = inverse * inverse
            val h = sqrt(1.0 + 4.0 * v)
            1.0 + (8.0 * v * v) / (h * (1.0 + h) * (1.0 + h))
        } else (u * u + 2.0) / (u * hypot(u,2.0))
        require(value.isFinite()) { "Amplification outside representable range" }
        return value
    }

    /** log(A-1), from the rationalized identity 8/[u h (u+h)^2], h = hypot(u,2). */
    fun logExcess(u: Double): Double {
        require(u > 0.0)
        if (u == Double.POSITIVE_INFINITY) return Double.NEGATIVE_INFINITY
        val h = hypot(u, 2.0)
        val logSum = ln(h) + kotlin.math.ln1p(u / h)
        return ln(8.0) - ln(u) - ln(h) - 2.0 * logSum
    }
}
