package com.synthesis.engine.exoplanet

import kotlin.math.ceil
import kotlin.math.floor

/** Candidate integer epochs in an inclusive time window for a fixed-period ephemeris. */
internal fun transitEpochRange(start: Double, end: Double, epoch: Double, period: Double): LongRange {
    require(start.isFinite() && end.isFinite() && start <= end && epoch.isFinite())
    require(period.isFinite() && period > 0.0)
    val first = ceil((start - epoch) / period)
    val last = floor((end - epoch) / period)
    // Doubles cannot identify individual cycles beyond their exact integer precision.
    val maxExact = 9_007_199_254_740_991.0
    require(first in -maxExact..maxExact && last in -maxExact..maxExact)
    // Guard a rounded epoch quotient at either endpoint; caller checks physical time.
    return (first.toLong() - 1)..(last.toLong() + 1)
}
