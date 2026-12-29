package com.synthesis.service

import kotlin.math.abs
import kotlin.math.roundToLong

internal object TransitAlertPolicy {
    private const val MILLIS_PER_DAY = 86_400_000.0

    // Invert the supplied forward model, not BTJD itself as if it were elapsed UTC.
    // The returned root is only as accurate as that model and input ephemeris.
    fun estimateEpochMillis(targetBtjd: Double, nowMillis: Long, forward: (Long) -> Double?): Long? {
        var guess = nowMillis
        repeat(8) {
            val model = forward(guess)?.takeIf(Double::isFinite) ?: return null
            val correction = (targetBtjd - model) * MILLIS_PER_DAY
            if (!correction.isFinite() || abs(correction) > 36_525 * MILLIS_PER_DAY) return null
            if (abs(correction) <= 1.0) return guess
            val step = correction.roundToLong()
            if ((step > 0 && guess > Long.MAX_VALUE - step) ||
                (step < 0 && guess < Long.MIN_VALUE - step)) return null
            guess += step
        }
        return null
    }

    fun eventTag(tic: String, name: String, period: Double, epoch: Double): String =
        "gps-transit:${tic.length}:$tic:${name.length}:$name:${period.toBits()}:${epoch.toBits()}"
}
