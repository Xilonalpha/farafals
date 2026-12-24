package com.synthesis.engine.xilon

import kotlin.math.sqrt

/**
 * Fixed-A sector contrasts with inverse conditional variance weights.
 * The reported upper bound uses Cauchy-Schwarz, not independence:
 * SD(sum(w_i X_i)) <= sum(w_i SD(X_i)).
 * Neither error is a calibrated detection significance or FAP.
 */
internal object HunterHeldoutStack {
    data class Measurement(val sector: Int, val depth: Double, val conditionalError: Double)
    data class Evidence(val sectors: List<Int>, val depth: Double,
                        val covarianceAgnosticConditionalErrorUpperBound: Double,
                        val independenceOnlyConditionalError: Double,
                        val minimumDepth: Double, val maximumDepth: Double)
    fun combine(rows: List<Measurement>): Evidence? {
        if (rows.isEmpty() || rows.map { it.sector }.distinct().size != rows.size ||
            rows.any { it.sector <= 0 || !it.depth.isFinite() ||
                !it.conditionalError.isFinite() || it.conditionalError <= 0 }) return null
        val scale = rows.minOf { it.conditionalError }
        val weights = rows.map { (scale / it.conditionalError).let { q -> q*q } }
        val norm = weights.sum()
        if (!norm.isFinite() || norm <= 0) return null
        val w = weights.map { it / norm }
        val depth = rows.indices.sumOf { w[it] * rows[it].depth }
        val upper = rows.indices.sumOf { w[it] * rows[it].conditionalError }
        val independent = scale / sqrt(norm)
        if (!depth.isFinite() || !upper.isFinite() || !independent.isFinite()) return null
        return Evidence(rows.map { it.sector },depth,upper,independent,
            rows.minOf { it.depth }, rows.maxOf { it.depth })
    }

    data class SectorInterval(val sector: Int, val firstBtjd: Double, val lastBtjd: Double)
    data class SectorInput(val sector: Int, val rows: List<RawFitsCadence>)
    data class SectorJointEvidence(val sector: Int, val fit: HunterCorrelatedTransitDiagnostic.FixedJointFit?)
    data class JointContrast(val phase: Double, val coveredSectorWindows: Int, val signedDepth: Evidence?,
                             val primaryMinusControl: Evidence?, val leaveOneSectorOut: List<Evidence>)
    data class CoherentReview(val status: String, val sectors: List<SectorJointEvidence>,
                              val allSelectedSectorsFit: Boolean, val phases: List<JointContrast>)

    /**
     * A-frozen held-out joint-profile analysis. The input A intervals are
     * used ONLY to refuse data overlap. No B time/period/shape optimization.
     * Each sector gets its own trend, and differences use the joint within-
     * sector covariance. Across sectors report a covariance-agnostic upper
     * error bound as well as an explicitly independence-only diagnostic.
     * A partial analysis is retained, never silently reported as complete.
     */
    fun coherentReview(discovery: List<SectorInterval>, heldout: List<SectorInput>,
        period: Double, epoch: Double, durationDays: Double, exposureDays: Double,
        discoveryNoise: HunterCorrelatedTransitDiagnostic.Noise,
        checkCancelled: () -> Unit = {}): CoherentReview {
        fun unavailable(status: String) = CoherentReview(status,emptyList(),false,emptyList())
        checkCancelled()
        if (discovery.isEmpty() || heldout.isEmpty() || !exposureDays.isFinite() || exposureDays<=0 ||
            discovery.any { it.sector <= 0 || !it.firstBtjd.isFinite() || !it.lastBtjd.isFinite() ||
                it.lastBtjd < it.firstBtjd } || heldout.any { it.sector <= 0 || it.rows.isEmpty() })
            return unavailable("INVALID_OR_EMPTY_A_B_OBSERVATIONS")
        val bIntervals = heldout.map { s ->
            val lo=s.rows.first().btjd; val hi=s.rows.last().btjd
            if (!lo.isFinite() || !hi.isFinite() || hi<lo) return unavailable("INVALID_B_OBSERVATIONS")
            SectorInterval(s.sector,lo,hi)
        }
        val intervals = discovery+bIntervals
        if(intervals.map{it.sector}.distinct().size!=intervals.size)
            return unavailable("DUPLICATE_A_B_SECTOR")
        val chronological=intervals.sortedBy{it.firstBtjd}
        if(chronological.zipWithNext().any{(a,b)->b.firstBtjd-a.lastBtjd < exposureDays})
            return unavailable("OVERLAPPING_A_B_OR_SECTOR_EXPOSURES")
        val sectors=heldout.map { s ->
            checkCancelled()
            SectorJointEvidence(s.sector,HunterCorrelatedTransitDiagnostic.fitFixedJointPhases(
                s.rows,period,epoch,durationDays,exposureDays,discoveryNoise,checkCancelled))
        }
        if(sectors.any{s->s.fit==null||s.fit.phases.any{it.coveredWindows==0}})
            return CoherentReview("INCOMPLETE_JOINT_PHASE_COVERAGE",sectors,false,emptyList())
        val phases=requireNotNull(sectors.first().fit).phases.indices.map{j->
            val phaseRows=sectors.map{s->s.sector to requireNotNull(s.fit).phases[j]}
            val phase=phaseRows.first().second.phase
            val depths=phaseRows.map{(id,r)->Measurement(id,r.signedDepth,r.conditionalError)}
            val differences=if(j==0)emptyList() else phaseRows.map{(id,r)->
                Measurement(id,requireNotNull(r.primaryMinusControlDepth),requireNotNull(r.differenceConditionalError))
            }
            val looRows=if(j==0)depths else differences
            val loo=if(looRows.size<=1)emptyList() else looRows.indices.mapNotNull { excluded->
                combine(looRows.filterIndexed{index,_->index!=excluded})
            }
            JointContrast(phase,phaseRows.sumOf{it.second.coveredWindows},
                combine(depths),combine(differences),loo)
        }
        return CoherentReview("EVALUATED_FIXED_A_JOINT_CONTROL_STACK_REVIEW_ONLY",sectors,true,phases)
    }
}
