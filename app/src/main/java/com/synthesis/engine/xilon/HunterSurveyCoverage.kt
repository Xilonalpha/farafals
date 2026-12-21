package com.synthesis.engine.xilon

import java.math.BigInteger

/** Selection and execution coverage are separate; an indexed TIC is not a searched TIC. */
internal object HunterSurveyCoverage {
    data class Roster(val unionCount: Int, val matchingSeedTics: Set<Long>) {
        val outsideSeedIntersection get() = unionCount - matchingSeedTics.size
    }

    fun roster(seedIndexes: List<Set<Long>>): Roster {
        require(seedIndexes.isNotEmpty())
        val smallest = seedIndexes.minBy { it.size }
        val intersection = smallest.filterTo(linkedSetOf()) { tic -> seedIndexes.all { tic in it } }
        // Count each union element exactly once by its earliest containing index without
        // allocating an additional union-sized set alongside the downloaded seed indexes.
        val total = seedIndexes.indices.sumOf { index ->
            seedIndexes[index].count { tic -> (0 until index).none { tic in seedIndexes[it] } }
        }
        return Roster(total, intersection)
    }

    data class PlanGridCoverage(val completedMetadataPlans: Int, val metadataPlansWithoutFullGrid: BigInteger)

    /** At least one full grid on the exact selected plan; no claim about residual or other bands. */
    fun planGridCoverage(total: BigInteger, selected: BigInteger?, completedGridCount: Int): PlanGridCoverage {
        require(total.signum() >= 0 && completedGridCount >= 0)
        require(selected == null || selected.signum() >= 0 && selected < total)
        val covered = if (selected != null && completedGridCount > 0) 1 else 0
        return PlanGridCoverage(covered,total- BigInteger.valueOf(covered.toLong()))
    }
}
