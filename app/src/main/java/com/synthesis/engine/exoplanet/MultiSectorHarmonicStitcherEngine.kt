package com.synthesis.engine.exoplanet

import com.synthesis.domain.model.exoplanet.HarmonicPeriodHypothesis
import com.synthesis.domain.model.exoplanet.HarmonicStitchCandidate
import com.synthesis.domain.model.exoplanet.HarmonicObservedRecipe
import com.synthesis.engine.physics.AstrophysicsConstants
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * Multi-Sector Harmonic Stitcher Engine.
 *
 * Computes discrete period aliases P_k = |T2 - T1| / k for k = 1..maxHarmonicK.
 * Coverage windows alone cannot exclude harmonics; a sensitivity-qualified nondetection is required.
 */
@Singleton
class MultiSectorHarmonicStitcherEngine @Inject constructor() {

    companion object {
        // Nominal TESS Sector 1 start schedule approximation (NOT verified FITS cadence uptime)
        const val TESS_S1_START_BTJD = 1325.29
        const val SECTOR_DURATION_DAYS = 27.4
        const val ORBIT_PERIOD_DAYS = 13.7
        const val PERIGEE_DOWNLINK_GAP_DAYS = 1.25
        const val DEFAULT_MAX_HARMONIC_K = 25
        // Bounds computation and allocation per page, never the number of reachable pages.
        const val ALIAS_PAGE_SIZE = 25
        const val MAX_HARMONIC_INDEX = Int.MAX_VALUE
    }

    /**
     * Approximate nominal TESS sector schedule model (two 13.7-day orbits separated by a ~1.25-day perigee gap).
     * NOTE: This is an approximate schedule model, NOT verified FITS QUALITY==0 cadence uptime.
     */
    fun getSectorCoverageWindows(sectorStr: String): List<Pair<Double, Double>> {
        val secNum = Regex("^(?:sector\\s+|s)?([0-9]+)$", RegexOption.IGNORE_CASE)
            .matchEntire(sectorStr.trim())?.groupValues?.get(1)?.toIntOrNull() ?: return emptyList()
        if (secNum <= 0) return emptyList()
        val secStart = TESS_S1_START_BTJD + (secNum - 1) * SECTOR_DURATION_DAYS
        val orb1Start = secStart
        val orb1End = secStart + (ORBIT_PERIOD_DAYS - PERIGEE_DOWNLINK_GAP_DAYS / 2.0)
        val orb2Start = secStart + (ORBIT_PERIOD_DAYS + PERIGEE_DOWNLINK_GAP_DAYS / 2.0)
        val orb2End = secStart + SECTOR_DURATION_DAYS
        return listOf(Pair(orb1Start, orb1End), Pair(orb2Start, orb2End))
    }

    fun stitchHarmonics(
        candidateName: String,
        ticId: String,
        epoch1Btjd: Double,
        sector1: String,
        epoch2Btjd: Double,
        sector2: String,
        stellarMassSun: Double,
        stellarRadiusSun: Double,
        stellarTeffK: Double,
        monitoredGaps: List<Pair<Double, Double>> = emptyList(), // Verified FITS QUALITY==0 active camera windows
        maxHarmonicK: Int = DEFAULT_MAX_HARMONIC_K,
        allowUnknownStellar: Boolean = false,
        observedRecipe: HarmonicObservedRecipe? = null,
    ): HarmonicStitchCandidate {
        if (!epoch1Btjd.isFinite() || !epoch2Btjd.isFinite() ||
            (!allowUnknownStellar && (!stellarMassSun.isFinite() || stellarMassSun <= 0.0 ||
            !stellarRadiusSun.isFinite() || stellarRadiusSun <= 0.0 ||
            !stellarTeffK.isFinite() || stellarTeffK <= 0.0))
        ) {
            return HarmonicStitchCandidate(
                candidateName = candidateName,
                ticId = ticId,
                epoch1Btjd = epoch1Btjd,
                sector1 = sector1,
                epoch2Btjd = epoch2Btjd,
                sector2 = sector2,
                deltaDays = Double.NaN,
                candidateHarmonics = emptyList(),
                bestUniquePeriodDays = Double.NaN,
                bestSemiMajorAxisAu = Double.NaN,
                stellarTeffK = stellarTeffK,
                isHabitableZone = false,
                solutionConfidence = 0.0,
                coverageStatus = "INVALID_INPUT",
                maxHarmonicKChecked = 0
            )
        }

        val deltaDays = abs(epoch2Btjd - epoch1Btjd)
        if (!deltaDays.isFinite() || deltaDays <= 0.0) {
            return HarmonicStitchCandidate(
                candidateName = candidateName,
                ticId = ticId,
                epoch1Btjd = epoch1Btjd,
                sector1 = sector1,
                epoch2Btjd = epoch2Btjd,
                sector2 = sector2,
                deltaDays = 0.0,
                candidateHarmonics = emptyList(),
                bestUniquePeriodDays = Double.NaN,
                bestSemiMajorAxisAu = Double.NaN,
                stellarTeffK = stellarTeffK,
                isHabitableZone = false,
                solutionConfidence = 0.0,
                coverageStatus = "IDENTICAL_EPOCHS_NO_BASELINE",
                maxHarmonicKChecked = 0
            )
        }

        val verifiedWindows = monitoredGaps.filter { (s, e) -> s.isFinite() && e.isFinite() && e > s }
        val hasVerifiedCoverage = verifiedWindows.isNotEmpty()
        require(maxHarmonicK > 0) { "Harmonic count must be positive" }
        val kLimit = minOf(maxHarmonicK, ALIAS_PAGE_SIZE)
        val hypotheses = mutableListOf<HarmonicPeriodHypothesis>()

        for (k in 1..kLimit) {
            val periodDays = deltaDays / k.toDouble()
            val semiMajorAxisAu = if (stellarMassSun.isFinite() && stellarMassSun > 0) AstrophysicsConstants.semiMajorAxisAu(stellarMassSun, periodDays) else Double.NaN
            val isHz = semiMajorAxisAu.isFinite() && stellarRadiusSun.isFinite() && stellarTeffK.isFinite() && AstrophysicsConstants.isInHabitableZone(stellarTeffK, stellarRadiusSun, semiMajorAxisAu, optimistic = true)

            // Coverage alone does not establish a nondetection at sufficient sensitivity.
            val isRuledOut = false
            val ruleOutReason: String? = null

            hypotheses.add(
                HarmonicPeriodHypothesis(
                    harmonicIndexK = k,
                    periodDays = periodDays,
                    semiMajorAxisAu = semiMajorAxisAu,
                    isHabitableZone = isHz,
                    isRuledOutBySurveyCoverage = isRuledOut,
                    ruleOutReason = ruleOutReason
                )
            )
        }

        val surviving = hypotheses.filter { !it.isRuledOutBySurveyCoverage }
        // Longest surviving period (smallest k) is reported as reference alias, NOT proven unique unless surviving.size == 1 with verified coverage
        val referenceHypothesis = surviving.minByOrNull { it.harmonicIndexK } ?: hypotheses.first()
        // Multiplicity index 100 / N_surviving (degeneracy indicator over k <= kLimit, NOT calibrated Bayesian uniqueness)
        val degeneracyIndex = if (surviving.isNotEmpty()) {
            (100.0 / surviving.size.toDouble()).coerceIn(0.0, 100.0)
        } else {
            0.0
        }

        val coverageStatus = when {
            observedRecipe != null -> "OBSERVED_DIP_PAIR_NOT_VALIDATED"
            maxHarmonicK > kLimit -> "PARTIAL_ALIAS_PREVIEW_NO_UNIQUENESS"
            !hasVerifiedCoverage -> "UNKNOWN_NO_VERIFIED_FITS_COVERAGE"
            surviving.size == 1 -> "SINGLE_TESTED_ALIAS_NOT_CONFIRMED"
            surviving.isEmpty() -> "ALL_TESTED_HARMONICS_EXCLUDED"
            else -> "COVERAGE_ONLY_NO_DETECTION_TEST_MULTIPLE_ALIASES (${surviving.size} / $kLimit)"
        }

        return HarmonicStitchCandidate(
            candidateName = candidateName,
            ticId = ticId,
            epoch1Btjd = epoch1Btjd,
            sector1 = sector1,
            epoch2Btjd = epoch2Btjd,
            sector2 = sector2,
            deltaDays = deltaDays,
            candidateHarmonics = hypotheses,
            bestUniquePeriodDays = referenceHypothesis.periodDays,
            bestSemiMajorAxisAu = referenceHypothesis.semiMajorAxisAu,
            stellarTeffK = stellarTeffK,
            isHabitableZone = referenceHypothesis.isHabitableZone,
            solutionConfidence = if (observedRecipe == null && maxHarmonicK == kLimit) degeneracyIndex else 0.0,
            coverageStatus = coverageStatus,
            maxHarmonicKChecked = kLimit,
            observedRecipe = observedRecipe
        )
    }
}

/** Signed observed minus calculated timing relative to the nearest orbital cycle.
 * The two defining sectors are excluded. No orbital identity or timing error is assumed.
 */
internal fun independentTimingResiduals(
    first: Triple<Int, Double, String>, second: Triple<Int, Double, String>,
    periodDays: Double, epochs: List<Triple<Int, Double, String>>
): Map<Int, Double> {
    if (!periodDays.isFinite() || periodDays <= 0.0 || first.first == second.first ||
        first.first <= 0 || second.first <= 0 || first.third.isBlank() || second.third.isBlank() ||
        first.third == second.third ||
        !first.second.isFinite() || !second.second.isFinite() || first.second >= second.second)
        return emptyMap()
    val sourceCounts = epochs.groupingBy { it.third }.eachCount()
    return epochs.groupBy { it.first }.mapNotNull { (sector, rows) ->
        val event = rows.singleOrNull() ?: return@mapNotNull null
        if (sector <= 0 || sector == first.first || sector == second.first ||
            event.third.isBlank() || sourceCounts[event.third] != 1 || event.third == first.third || event.third == second.third ||
            !event.second.isFinite()) return@mapNotNull null
        val cycles = (event.second - first.second) / periodDays
        if (!cycles.isFinite() || kotlin.math.abs(cycles) >= 4503599627370496.0) return@mapNotNull null
        val n = kotlin.math.round(cycles)
        if (n == 0.0 || n == kotlin.math.round((second.second-first.second)/periodDays))
            return@mapNotNull null
        val minutes = (event.second - first.second - n * periodDays) * 1440.0
        if (minutes.isFinite()) sector to minutes else null
    }.toMap()
}

/** One indexed, reproducible page; other k are unexamined, not absent or excluded. */
internal fun observedHarmonicPage(stitch: HarmonicStitchCandidate, firstK: Int): List<HarmonicPeriodHypothesis> {
    val recipe = stitch.observedRecipe ?: return emptyList()
    require(firstK > 0 && stitch.deltaDays.isFinite() && stitch.deltaDays > 0.0)
    val lastK = (firstK.toLong() + MultiSectorHarmonicStitcherEngine.ALIAS_PAGE_SIZE - 1)
        .coerceAtMost(MultiSectorHarmonicStitcherEngine.MAX_HARMONIC_INDEX.toLong()).toInt()
    return (firstK..lastK).map { k ->
        val period = stitch.deltaDays / k
        require(period.isFinite() && period > 0.0) { "Period outside numerical precision" }
        HarmonicPeriodHypothesis(
            harmonicIndexK = k,
            periodDays = period,
            semiMajorAxisAu = Double.NaN, // No stellar mass is assumed for an observed dip pair.
            isHabitableZone = false,
            isRuledOutBySurveyCoverage = false,
            ruleOutReason = null,
            timingResidualsMinutes = independentTimingResiduals(recipe.first, recipe.second, period, recipe.epochs),
        )
    }
}
