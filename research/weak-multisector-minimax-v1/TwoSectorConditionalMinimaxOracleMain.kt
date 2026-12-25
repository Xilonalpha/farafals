package com.synthesis.research

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

private fun near(a: Double, b: Double, tol: Double = 1e-12) {
    check(a.isFinite() && b.isFinite())
    check(abs(a - b) <= tol * max(1.0, max(abs(a), abs(b))))
}

private fun valid(a: Double, b: Double, r: Double? = null):
    TwoSectorConditionalMinimax.PrecisionDesign {
    val result = checkNotNull(TwoSectorConditionalMinimax.precisionDesign(a, b, r))
    check(result.weightFirst.isFinite() && result.weightSecond.isFinite())
    check(result.weightFirst in 0.0..1.0 && result.weightSecond in 0.0..1.0)
    near(result.weightFirst + result.weightSecond, 1.0)
    check(result.conditionalErrorUpper.isFinite() && result.conditionalErrorUpper > 0.0)
    check(result.conditionalErrorUpper <= minOf(a, b))
    check(result.boundWasProvided == (r != null))
    check(result.effectiveCorrelationUpper == (r ?: 1.0))
    check(result.usesBothSectors == (result.weightFirst > 0.0 && result.weightSecond > 0.0))
    return result
}

private fun bestOnly(a: Double, b: Double, r: Double? = null) {
    val z = valid(a, b, r)
    check(!z.usesBothSectors)
    check(z.conditionalErrorUpper == minOf(a, b))
    check(z.weightFirst == if (a <= b) 1.0 else 0.0)
    check(z.weightSecond == if (a <= b) 0.0 else 1.0)
}

fun main() {
    val M = TwoSectorConditionalMinimax
    for (bad in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY,
        Double.NEGATIVE_INFINITY)) {
        check(M.precisionDesign(bad, 1.0) == null)
        check(M.precisionDesign(1.0, bad) == null)
    }
    for (bad in listOf(-0.1, 1.01, Double.NaN, Double.POSITIVE_INFINITY,
        Double.NEGATIVE_INFINITY)) {
        check(M.precisionDesign(1.0, 2.0, bad) == null)
    }
    val equal = valid(2.0, 2.0, 0.0)
    check(equal.usesBothSectors)
    near(equal.weightFirst, 0.5)
    near(equal.weightSecond, 0.5)
    near(equal.conditionalErrorUpper, sqrt(2.0))
    val equalHalf = valid(2.0, 2.0, 0.5)
    near(equalHalf.weightFirst, 0.5)
    near(equalHalf.weightSecond, 0.5)
    near(equalHalf.conditionalErrorUpper, sqrt(3.0))
    val unequal = valid(1.0, 2.0, 0.0)
    near(unequal.weightSecond, 0.2)
    near(unequal.weightFirst, 0.8)
    near(unequal.conditionalErrorUpper, sqrt(0.8))
    val quarter = valid(1.0, 2.0, 0.25)
    near(quarter.weightSecond, 0.125)
    near(quarter.weightFirst, 0.875)
    near(quarter.conditionalErrorUpper, sqrt(0.9375))
    val reversed = valid(2.0, 1.0, 0.25)
    near(reversed.weightFirst, quarter.weightSecond)
    near(reversed.weightSecond, quarter.weightFirst)
    near(reversed.conditionalErrorUpper, quarter.conditionalErrorUpper)
    bestOnly(1.0, 2.0, 0.5)
    bestOnly(1.0, 2.0, 0.75)
    bestOnly(2.0, 1.0, 0.75)
    bestOnly(1.0, 2.0)
    bestOnly(2.0, 1.0)
    bestOnly(1.0, 1.0)
    bestOnly(1.0, 1.0, 1.0)

    // Near-singular covariance can round a real gain to zero.
    // Either positive-weight finite improvement or exact best fallback is valid.
    valid(1.0, 1.0, Math.nextDown(1.0))
    valid(1.0, Math.nextUp(1.0), Math.nextDown(1.0))
    valid(1.0, 2.0, Math.nextDown(0.5))

    // Extremely unequal precision: q may underflow; best-only safe.
    bestOnly(Double.MIN_VALUE, Double.MAX_VALUE, 0.0)
    bestOnly(Double.MAX_VALUE, Double.MIN_VALUE, 0.0)
    // Equal huge inputs: ratio arithmetic avoids squared-sigma overflow.
    val huge = valid(Double.MAX_VALUE, Double.MAX_VALUE, 0.0)
    check(huge.usesBothSectors)
    near(huge.conditionalErrorUpper / Double.MAX_VALUE, sqrt(0.5))
    valid(Double.MIN_VALUE, Double.MIN_VALUE, 0.0)

    // Independent analytic oracle in x-space expanded quadratic for a finite
    // fixed synthetic dimensional grid. Not the normalized q implementation.
    for (x in listOf(1.0, 1.25, 2.0, 4.0, 10.0, 100.0)) {
        for (r in listOf(0.0, 0.25, 0.5, 0.75, 1.0)) {
            val actual = valid(1.0, x, r)
            val D = (x - 1.0) * (x - 1.0) + 2.0 * x * (1.0 - r)
            val numerator = 1.0 - r * x
            val expectedWeight = if (D > 0.0 && numerator > 0.0) numerator / D else 0.0
            val expectedVariance = if (D > 0.0 && numerator > 0.0)
                1.0 - numerator * numerator / D else 1.0
            near(actual.weightSecond, expectedWeight)
            near(actual.conditionalErrorUpper * actual.conditionalErrorUpper, expectedVariance)
        }
    }
    println("TWO_SECTOR_CONDITIONAL_MINIMAX_SYNTHETIC_ORACLE_PASS")
}
