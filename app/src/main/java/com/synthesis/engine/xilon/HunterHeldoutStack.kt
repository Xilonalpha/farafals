package com.synthesis.engine.xilon

import kotlin.math.sqrt
import kotlin.math.hypot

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
    /** Contributions are in depth units, not independent event detections.
     * Each block is tagged by sector AND absolute A cycle. */
    data class PooledCycleEvidence(val sector: Int, val cycle: Long, val rows: Long,
        val primaryTemplateRows: Int, val informationFraction: Double,
        val observedDepthContribution: Double, val expectedDepthContribution: Double,
        val commonDepthResidual: Double, val residualErrorUpperBoundUnknownSectorCovariance: Double,
        val independenceOnlyResidualError: Double, val excludeInnovationBlock: Evidence?)
    data class PooledCycleReview(val primary: Evidence, val conservativeConditionalScore: Double,
        val independenceOnlyConditionalScore: Double, val sumObservedDepthContribution: Double,
        val cycles: List<PooledCycleEvidence>)
    data class CoherentReview(val status: String, val sectors: List<SectorJointEvidence>,
                              val allSelectedSectorsFit: Boolean, val phases: List<JointContrast>,
                              val pooledCycles: PooledCycleReview? = null)

    /**
     * Caller-specified engineering goal, never a detection or promotion cutoff.
     * Absolute error and assumed depth use fractional relative flux (not ppm).
     * If both fields are supplied the stricter conditional precision is used.
     */
    data class ObservationGoal(val maximumConditionalDepthError: Double? = null,
        val minimumExpectedConditionalScore: Double? = null)

    data class SectorDetectability(val sector: Int, val rows: Long, val primaryTemplateRows: Int,
        val coveredPrimarySectorWindows: Int, val conditionalDepthError: Double,
        val conditionalDepthInformation: Double, val expectedConditionalScoreAtReferenceDepth: Double)

    data class InformationRequirement(val status: String, val requested: ObservationGoal?,
        val targetConditionalDepthError: Double? = null, val targetDepthInformation: Double? = null,
        val conditionalGoalMetUnderErrorUpperBound: Boolean? = null,
        val additionalIndependentDepthInformation: Double? = null,
        val equivalentAdditionalCurrentInformationBlocks: Double? = null)

    data class Detectability(val status: String, val referenceDepth: Double?,
        val sectors: List<SectorDetectability>, val primary: Evidence?,
        val independenceOnlyDepthInformation: Double?, val conservativeDepthInformationLowerBound: Double?,
        val independenceOnlyExpectedConditionalScore: Double?, val conservativeExpectedConditionalScore: Double?,
        val actualWithinSectorConditionalInformation: Double?, val requirement: InformationRequirement)

    private fun information(error: Double): Double? {
        if(!error.isFinite()||error<=0)return null
        val inv=1.0/error
        return (inv*inv).takeIf{it.isFinite()&&it>0}
    }

    /**
     * Information of the ALREADY OBSERVED fixed-A primary template, after
     * profiling all sector nuisance columns and phase controls. The reported
     * depth error is conditional on A's fixed point geometry and covariance.
     * Covered-window counts describe template samples, not full transit or
     * future visibility. Correlated sectors are not independent trials.
     *
     * For one usable selected B sector, an engineering precision target e
     * requires total I*=1/e². For a hypothetical A reference depth d and
     * conditional-score target q, e=d/q. In either case additional information
     * max(0,I*-I) is IDEALIZED and requires new, independent information with
     * the same depth model; no cadence, time or sector-count extrapolation.
     * If multiple selected sectors have unknown covariance, their precision
     * bounds are retained but no additional information budget is inferred.
     * No assumption of future independence is asserted by this function.
     */
    fun detectability(review: CoherentReview, referenceDepth: Double,
        goal: ObservationGoal? = null): Detectability {
        val depth=referenceDepth.takeIf{it.isFinite()&&it>0&&it<1}
        fun unavailable(status: String) = Detectability(status,depth,emptyList(),null,null,null,null,null,null,
            InformationRequirement(status,goal))
        if(depth==null)return unavailable("INVALID_REFERENCE_DEPTH")
        if(!review.allSelectedSectorsFit||review.sectors.isEmpty())return unavailable("INCOMPLETE_SELECTED_SECTOR_COVERAGE")
        val sectors=review.sectors.map{s->
            val fit=s.fit?:return unavailable("INCOMPLETE_SELECTED_SECTOR_COVERAGE")
            if(fit.rows<=7||fit.phases.isEmpty()||fit.phases.any{it.coveredWindows<=0})
                return unavailable("INCOMPLETE_SELECTED_SECTOR_COVERAGE")
            val p=fit.phases.singleOrNull{it.phase==0.0}?:return unavailable("INVALID_PRIMARY_TEMPLATE")
            if(p.templateRows<=0||p.templateRows>fit.rows)return unavailable("INVALID_PRIMARY_TEMPLATE")
            val info=information(p.conditionalError)?:return unavailable("UNAVAILABLE_CONDITIONAL_INFORMATION")
            val score=depth/p.conditionalError
            if(!score.isFinite()||score<=0)return unavailable("UNAVAILABLE_CONDITIONAL_INFORMATION")
            SectorDetectability(s.sector,fit.rows,p.templateRows,p.coveredWindows,p.conditionalError,info,score)
        }
        val measurements=review.sectors.map{ s->
            val p=requireNotNull(s.fit).phases.single{it.phase==0.0}
            Measurement(s.sector,p.signedDepth,p.conditionalError)
        }
        val pooled=combine(measurements)?:return unavailable("INVALID_SECTOR_COMBINATION")
        val independenceInfo=information(pooled.independenceOnlyConditionalError)
            ?:return unavailable("UNAVAILABLE_CONDITIONAL_INFORMATION")
        val boundInfo=information(pooled.covarianceAgnosticConditionalErrorUpperBound)
            ?:return unavailable("UNAVAILABLE_CONDITIONAL_INFORMATION")
        val independenceScore=depth/pooled.independenceOnlyConditionalError
        val boundScore=depth/pooled.covarianceAgnosticConditionalErrorUpperBound
        if(listOf(independenceScore,boundScore).any{!it.isFinite()||it<=0})
            return unavailable("UNAVAILABLE_CONDITIONAL_INFORMATION")
        val actual=sectors.singleOrNull()?.conditionalDepthInformation
        val req=if(goal==null)InformationRequirement("NOT_REQUESTED",null) else {
            val precision=goal.maximumConditionalDepthError
            val score=goal.minimumExpectedConditionalScore
            if((precision==null&&score==null)||precision?.let{!it.isFinite()||it<=0}==true||
                score?.let{!it.isFinite()||it<=0}==true)
                InformationRequirement("INVALID_GOAL",goal)
            else {
                val e=minOf(precision?:Double.POSITIVE_INFINITY,
                    score?.let{depth/it}?:Double.POSITIVE_INFINITY)
                val targetI=information(e)
                if(targetI==null)InformationRequirement("UNAVAILABLE_TARGET_INFORMATION",goal)
                else {
                    val meets=pooled.covarianceAgnosticConditionalErrorUpperBound<=e
                    if(actual==null)InformationRequirement("UNAVAILABLE_UNKNOWN_CROSS_SECTOR_DEPENDENCE",
                        goal,e,targetI,meets)
                    else {
                        val missing=maxOf(0.0,targetI-actual)
                        val equivalent=missing/actual
                        if(!missing.isFinite()||!equivalent.isFinite())InformationRequirement(
                            "UNAVAILABLE_ADDITIONAL_INFORMATION_NUMERIC_RANGE",goal,e,targetI,meets)
                        else InformationRequirement("IDEALIZED_IF_FUTURE_INFORMATION_INDEPENDENT",goal,e,
                            targetI,meets,missing,equivalent)
                    }
                }
            }
        }
        return Detectability("CONDITIONAL_SELECTED_SECTOR_INFORMATION_NOT_CALIBRATED",depth,sectors,
            pooled,independenceInfo,boundInfo,independenceScore,boundScore,actual,req)
    }

    /**
     * Inverse conditional variance weighted common-depth estimator. Unknown
     * cross-sector covariance is allowed; its error upper bound uses the
     * triangle inequality, not an independence assertion. The conditional score
     * is therefore not a calibrated significance or a probability.
     *
     * Let sector s have fitted depth d_s, conditional sigma_s, fixed normalized
     * weight a_s, and within-sector normalized block residual r_j (orthogonal
     * to d_s under its fixed covariance). For block information fraction f_j
     * the contribution to pooled depth D is a_s*(f_j*d_s+sigma_s*r_j).
     * Its residual against common depth D is a_s*sigma_s*r_j +
     * a_s*f_j*(d_s-D). Within-sector residual and depth have zero covariance;
     * other sectors may be arbitrarily correlated. Upper residual SD is:
     * a_s*[sigma_s*hypot(sd(r_j),f_j*(1-a_s)) +
     * f_j*sum_{t!=s} a_t sigma_t].
     * No assumption of independence across either cycles or sectors.
     */
    internal fun poolCycles(sectors: List<SectorJointEvidence>,checkCancelled: ()->Unit={}): PooledCycleReview? {
        if(sectors.isEmpty())return null
        val measurements=sectors.map{s->
            val phase=s.fit?.phases?.firstOrNull{it.phase==0.0}?:return null
            Measurement(s.sector,phase.signedDepth,phase.conditionalError)
        }
        val pooled=combine(measurements)?:return null
        val scale=measurements.minOf{it.conditionalError}
        val weights=measurements.map{(scale/it.conditionalError).let{q->q*q}}
        val norm=weights.sum()
        val a=weights.map{it/norm}
        val cycles=ArrayList<PooledCycleEvidence>()
        for((s,sector) in sectors.withIndex()){
            checkCancelled()
            val fit=sector.fit?.cycleConsistency?:return null
            val sigma=measurements[s].conditionalError
            val d=measurements[s].depth
            val otherErrors=measurements.indices.filter{it!=s}.map{a[it]*measurements[it].conditionalError}
            val otherUpper=otherErrors.sum()
            val otherIndependent=otherErrors.fold(0.0,::hypot)
            for(c in fit.cycles){
                checkCancelled()
                val f=c.informationFraction
                val residualSigma=c.conditionalResidualError?:0.0 // exact zero in this valid fit
                if(!f.isFinite()||f<0||!residualSigma.isFinite()||residualSigma<0)return null
                val contribution=a[s]*sigma*c.observedScore
                val expected=a[s]*f*pooled.depth
                val local=a[s]*sigma*hypot(residualSigma,f*(1-a[s]))
                val upper=local+a[s]*f*otherUpper
                val independent=hypot(local,a[s]*f*otherIndependent)
                val residual=a[s]*(sigma*c.consistencyResidual+f*(d-pooled.depth))
                if(listOf(contribution,expected,upper,independent,residual).any{!it.isFinite()})return null
                val excluded=if(c.leaveOneBlockDepth==null||c.leaveOneBlockConditionalError==null)null else
                    combine(measurements.mapIndexed{j,m->if(j==s)m.copy(depth=c.leaveOneBlockDepth,
                        conditionalError=c.leaveOneBlockConditionalError) else m})
                cycles+=PooledCycleEvidence(sector.sector,c.cycle,c.rows,c.primaryTemplateRows,
                    a[s]*f,contribution,expected,residual,upper,independent,excluded)
            }
        }
        val conservative=pooled.depth/pooled.covarianceAgnosticConditionalErrorUpperBound
        val independent=pooled.depth/pooled.independenceOnlyConditionalError
        val sum=cycles.sumOf{it.observedDepthContribution}
        if(listOf(conservative,independent,sum).any{!it.isFinite()})return null
        return PooledCycleReview(pooled,conservative,independent,sum,cycles)
    }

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
        return CoherentReview("EVALUATED_FIXED_A_JOINT_CONTROL_STACK_REVIEW_ONLY",sectors,true,phases,poolCycles(sectors,checkCancelled))
    }
}
