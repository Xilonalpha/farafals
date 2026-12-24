package com.synthesis.engine.xilon

import kotlin.math.exp
import kotlin.math.expm1
import kotlin.math.sqrt

/**
 * Fixed-parameter Gaussian correlated-noise diagnostic. Fits both exposure-
 * integrated transit profiles and a nuisance level and slope simultaneously.
 * The exponential kernel is implemented as an OU state-space innovation.
 * No mask, no interpolated data and no statistically calibrated alert/FAP.
 */
internal object HunterCorrelatedTransitDiagnostic {
    data class Noise(val amplitude: Double, val correlationDays: Double, val jitter: Double = 0.0) {
        init {
            require(amplitude.isFinite() && amplitude >= 0.0 && (amplitude*amplitude).isFinite())
            require(correlationDays.isFinite() && correlationDays > 0.0)
            require(jitter.isFinite() && jitter >= 0.0 && (jitter*jitter).isFinite())
        }
    }

    data class Fit(
        val baseline: Double, val baselineSlopePerDay: Double, val primaryDepth: Double,
        val secondaryDepth: Double, val secondaryConditionalError: Double, val rows: Long,
        val primaryConditionalError: Double, val depthDifferenceConditionalError: Double,
    )

    /** Conditional model-sensitivity evidence for an A-frozen ephemeris. These
     * scenarios are reference models, NOT estimated photometric covariance,
     * independent nulls, or a calibrated acceptance rule. All are reported.
     * This uses the same weighted, exposure-integrated GLS as the joint fit.
     */
    data class FixedPhaseEvidence(val model: String, val noise: Noise, val phase: Double,
        val coveredWindows: Int, val fit: Fit?)

    fun fixedPhaseSensitivity(rows: List<RawFitsCadence>, period: Double, epoch: Double,
        durationHours: Double, exposureDays: Double, checkCancelled: () -> Unit = {}): List<FixedPhaseEvidence>? {
        if (!period.isFinite() || period <= 0.0 || !epoch.isFinite() ||
            !durationHours.isFinite() || durationHours <= 0.0 || durationHours / 24 >= period / 2 ||
            !exposureDays.isFinite() || exposureDays <= 0.0 || exposureDays >= period / 2 || rows.size < 5) return null
        if (rows.indices.any { i -> val row = rows[i]; !row.btjd.isFinite() || !row.detrendedFlux.isFinite() ||
            row.fluxError?.let { it.isFinite() && it > 0.0 && (1.0 / (it*it)).let { w -> w.isFinite() && w > 0.0 } } != true ||
            (i > 0 && row.btjd <= rows[i-1].btjd) }) return null
        val transit = HunterJointTransitDiagnostic.FixedTransit(period,epoch,durationHours / 24)
        val phases = listOf(0.0,.25,.5,.75)
        val models = listOf("WHITE_REPORTED_ERRORS" to Noise(0.0,.02),
            "OU_REFERENCE_400_PPM_0_02_D" to Noise(.0004,.02), "OU_REFERENCE_1000_PPM_0_08_D" to Noise(.001,.08))
        val samples = rows.asSequence().map { row -> HunterJointTransitDiagnostic.Sample(row.btjd,
            row.detrendedFlux, 1.0 / (row.fluxError!! * row.fluxError)) }
        val coverage = phases.associateWith { phase ->
            val template = transit.copy(epoch=epoch+period*phase)
            val counts = mutableMapOf<Long,Int>()
            rows.forEachIndexed { i,r ->
                if ((i and 255) == 0) checkCancelled()
                if (template.exposureProfile(r.btjd,exposureDays) > 0) {
                    val cycle = kotlin.math.round((r.btjd-template.epoch)/period)
                    if (cycle.isFinite() && kotlin.math.abs(cycle) < 4503599627370496.0)
                        counts.merge(cycle.toLong(),1,Int::plus)
                }
            }
            counts.values.count { it >= 2 }
        }
        return models.flatMap { (model,noise) -> phases.map { phase ->
            checkCancelled()
            val nuisance = if (phase == 0.0) transit.copy(epoch=epoch+.5*period) else transit
            val target = transit.copy(epoch=epoch+phase*period)
            FixedPhaseEvidence(model,noise,phase,coverage.getValue(phase),
                fit(samples,nuisance,target,exposureDays,noise,checkCancelled))
        } }
    }

    fun fit(
        samples: Sequence<HunterJointTransitDiagnostic.Sample>,
        primary: HunterJointTransitDiagnostic.FixedTransit,
        secondary: HunterJointTransitDiagnostic.FixedTransit,
        exposureDays: Double, noise: Noise, checkCancelled: () -> Unit = {},
    ): Fit? {
        require(exposureDays.isFinite() && exposureDays > 0 &&
            exposureDays < minOf(primary.period,secondary.period) / 2)
        return fitProfiles(samples, { primary.exposureProfile(it,exposureDays) },
            { secondary.exposureProfile(it,exposureDays) }, noise, checkCancelled)
    }

    /** Same celerite2-verified exponential-covariance solver with independently
     * defined normalized exposure-integrated templates. */
    internal fun fitProfiles(samples: Sequence<HunterJointTransitDiagnostic.Sample>,
        primaryProfile: (Double) -> Double, secondaryProfile: (Double) -> Double,
        noise: Noise, checkCancelled: () -> Unit = {}): Fit? {
        val solved=solveProfiles(samples,listOf(primaryProfile,secondaryProfile),noise,checkCancelled) ?: return null
        val coeff=solved.coeff
        // Preserve the original pairwise error convention and operation order.
        val error=1.0 / solved.l[3][3] / solved.q[3]
        val firstError=solved.contrastError(doubleArrayOf(1.0,0.0))
        val differenceError=solved.contrastError(doubleArrayOf(-1.0,1.0))
        if (listOf(error,firstError,differenceError).any { !it.isFinite()||it<=0 }) return null
        return Fit(coeff[0],coeff[1],coeff[2],coeff[3],error,solved.rows,firstError,differenceError)
    }

    /**
     * Joint fixed-A exposure-integrated template fit. The four shifted phases
     * are prespecified controls, NOT independent events or a noise-null law.
     * Fit all template depths at once so overlap and primary/control
     * covariance are retained. The time and shape are never optimized on B.
     */
    data class FixedJointPhase(val phase: Double, val coveredWindows: Int, val templateRows: Int,
        val signedDepth: Double, val conditionalError: Double,
        val primaryMinusControlDepth: Double?, val differenceConditionalError: Double?)
    /** Nearest-cycle innovation partitions, NOT isolated transit fits. The
     * whitened template and residual can extend outside an observed event. */
    data class FixedCycleEvidence(val cycle: Long, val rows: Long, val primaryTemplateRows: Int,
        val informationFraction: Double, val observedScore: Double, val expectedScore: Double,
        val consistencyResidual: Double, val conditionalResidualError: Double?,
        // Removing whitened innovations is not the same as removing original
        // photometry: the retained innovations keep the original OU transform.
        val leaveOneBlockDepth: Double? = null, val leaveOneBlockConditionalError: Double? = null)
    data class FixedCycleConsistency(val conditionalPrimaryScore: Double, val primaryInformation: Double,
        val sumObservedScore: Double, val cycles: List<FixedCycleEvidence>)
    data class FixedJointFit(val rows: Long, val phases: List<FixedJointPhase>,
        val cycleConsistency: FixedCycleConsistency? = null)
    private val fixedPhases = listOf(0.0,.125,.25,.5,.75)

    fun fitFixedJointPhases(rows: List<RawFitsCadence>, period: Double, epoch: Double,
        durationDays: Double, exposureDays: Double, noise: Noise,
        checkCancelled: () -> Unit = {}): FixedJointFit? {
        checkCancelled()
        if (!period.isFinite() || period<=0 || !epoch.isFinite() || !durationDays.isFinite() ||
            durationDays<=0 || durationDays>=period/4 || !exposureDays.isFinite() ||
            exposureDays<=0 || exposureDays>=period/2 || rows.size<=7) return null
        val templates=fixedPhases.map { phase ->
            val t=epoch+phase*period
            if(!t.isFinite()) return null
            HunterJointTransitDiagnostic.FixedTransit(period,t,durationDays)
        }
        val count=IntArray(templates.size)
        val windows=Array(templates.size){mutableMapOf<Long,Int>()}
        for((i,r) in rows.withIndex()){
            if ((i and 255)==0) checkCancelled()
            val err=r.fluxError ?: return null
            val weight=1/(err*err)
            if(!r.btjd.isFinite() || !r.detrendedFlux.isFinite() || !err.isFinite() || err<=0 ||
                !weight.isFinite() || weight<=0 || (i>0&&r.btjd<=rows[i-1].btjd))return null
            for((j,template) in templates.withIndex()){
                val cycle=(r.btjd-template.epoch)/period
                if(!cycle.isFinite()||kotlin.math.abs(cycle)>=4503599627370496.0||
                    Math.ulp(cycle)*period>=minOf(exposureDays,durationDays)/2) return null
                if(template.exposureProfile(r.btjd,exposureDays)>0.0){
                    count[j]++
                    windows[j].merge(kotlin.math.round(cycle).toLong(),1,Int::plus)
                }
            }
        }
        // Never fit or stack a control with no independently observed template
        // samples; unidentifiable or absent evidence must remain unavailable.
        if(count.any{it==0}||count.any{it==rows.size})return null
        val samples=rows.asSequence().map { r ->
            HunterJointTransitDiagnostic.Sample(r.btjd,r.detrendedFlux,1/(r.fluxError!!*r.fluxError))
        }
        val profileFns: List<(Double)->Double> = templates.map { t -> { time: Double -> t.exposureProfile(time,exposureDays) } }
        val solved=solveProfiles(samples,profileFns,noise,checkCancelled) {
            kotlin.math.round((it-epoch)/period).toLong()
        }?:return null
        val fitted=templates.indices.map { j ->
            val component=DoubleArray(templates.size).also{it[j]=1.0}
            val err=solved.contrastError(component)
            val delta=if(j==0)null else solved.coeff[2]-solved.coeff[j+2]
            val differenceError=if(j==0)null else solved.contrastError(DoubleArray(templates.size).also{
                it[0]=1.0;it[j]=-1.0
            })
            if(!err.isFinite()||err<=0 || delta?.isFinite()==false ||
                differenceError?.let{!it.isFinite()||it<=0}==true) return null
            FixedJointPhase(fixedPhases[j],windows[j].values.count{it>=2},count[j],
                solved.coeff[j+2],err,delta,differenceError)
        }
        return FixedJointFit(solved.rows,fitted, solved.cycleConsistency(windows[0],checkCancelled))
    }

    private class BlockStats(n: Int) {
        val normal=Array(n){DoubleArray(n)}
        val rhs=DoubleArray(n)
        var rows=0L
        fun add(z: DoubleArray) {
            rows++
            for(i in rhs.indices) {
                rhs[i]+=z[i]*z[rhs.size]
                for(j in 0..i) normal[i][j]+=z[i]*z[j]
            }
        }
        fun multiply(x: DoubleArray)=DoubleArray(rhs.size){i ->
            rhs.indices.sumOf{j -> normal[maxOf(i,j)][minOf(i,j)]*x[j]}
        }
    }

    private data class SolvedProfiles(val coeff: DoubleArray, val q: DoubleArray,
        val l: Array<DoubleArray>, val rows: Long, val blocks: Map<Long,BlockStats>,
        val normal: Array<DoubleArray>, val rhs: DoubleArray) {
        private fun inverseMultiply(c: DoubleArray): DoubleArray {
            val x=DoubleArray(c.size){i->c[i]/q[i]}
            for(i in x.indices){
                for(j in 0 until i)x[i]-=l[i][j]*x[j]
                x[i]/=l[i][i]
            }
            for(i in x.lastIndex downTo 0){
                for(j in i+1 until x.size)x[i]-=l[j][i]*x[j]
                x[i]/=l[i][i]
            }
            for(i in x.indices)x[i]/=q[i]
            return x
        }

        /** Fixed-model, conditional analogue of a transit-contribution
         * consistency analysis. Partition ALL whitened innovations by nearest
         * A-predicted cycle, including baseline/control/OU-tail rows. Therefore
         * scores sum to the exact joint GLS primary matched-filter score, but
         * are not independent isolated-transit statistics.
         *
         * Let G=X'X, u=G^-1 e_primary, w=u/u_primary, I=1/u_primary,
         * g=Xw. For a block j, I_j=||g_j||², and R_j=g_j'(y-X beta).
         * Var(R_j)=I_j-(G_j w)'G^-1(G_j w). The observed contribution to
         * the normalized matched-filter score is (I_j beta_primary+R_j)/sqrt(I).
         * No independence assumption, no chi-square threshold, no probability.
         */
        fun cycleConsistency(coverage: Map<Long,Int>,checkCancelled: ()->Unit): FixedCycleConsistency? {
            if(blocks.isEmpty())return null
            val v=inverseMultiply(DoubleArray(coeff.size).also{it[2]=1.0})
            val variance=v[2]
            if(!variance.isFinite()||variance<=0)return null
            val info=1.0/variance
            if(!info.isFinite()||info<=0)return null
            val w=DoubleArray(v.size){v[it]/variance}
            val norm=sqrt(info)
            val score=coeff[2]*norm
            if(!score.isFinite()||w.any{!it.isFinite()})return null
            val results=blocks.map{(cycle,b)->
                checkCancelled()
                val nw=b.multiply(w)
                val nb=b.multiply(coeff)
                val rawI=w.indices.sumOf{w[it]*nw[it]}
                val projected=inverseMultiply(nw)
                val cost=nw.indices.sumOf{nw[it]*projected[it]}
                // Suppress roundoff only; a non-PSD conditional covariance
                // invalidates this diagnostic, not the underlying transit fit.
                val tol=256*Math.ulp(maxOf(kotlin.math.abs(rawI),kotlin.math.abs(cost),info))
                if(!rawI.isFinite()||!cost.isFinite()||rawI < -tol || cost < -tol || rawI-cost < -tol)return null
                val i=maxOf(0.0,rawI)
                val residual=w.indices.sumOf{w[it]*(b.rhs[it]-nb[it])}/norm
                val expected=i*coeff[2]/norm
                val err= sqrt(maxOf(0.0,rawI-cost))/norm
                if(listOf(residual,expected,err).any{!it.isFinite()})return null
                // Exact linear fit on the remaining innovation rows, with
                // all nuisance parameters re-estimated on those rows. This
                // never changes A's timing or the frozen OU transformation.
                val remainder=Array(coeff.size){m->DoubleArray(coeff.size){n->
                    normal[m][n]-b.normal[m][n]}}
                val remainingRhs=DoubleArray(coeff.size){k->rhs[k]-b.rhs[k]}
                val reduced=solveNormal(remainder,remainingRhs,rows-b.rows,emptyMap())
                val reducedError=reduced?.contrastError(DoubleArray(coeff.size-2).also{it[0]=1.0})
                    ?.takeIf{it.isFinite()&&it>0}
                FixedCycleEvidence(cycle,b.rows,coverage[cycle]?:0,i/info,expected+residual,
                    expected,residual,err.takeIf{it>0},reduced?.coeff?.get(2)?.takeIf{reducedError!=null},
                    reducedError)
            }
            return FixedCycleConsistency(score,info,results.sumOf{it.observedScore},results)
        }
        // Var(c^T beta)=||L^-1 D^-1 c||², including the off-diagonal covariance.
        fun contrastError(depthWeights: DoubleArray): Double {
            require(depthWeights.size==coeff.size-2)
            val x=DoubleArray(coeff.size)
            for(i in depthWeights.indices)x[i+2]=depthWeights[i]/q[i+2]
            for (i in coeff.indices) {
                for (j in 0 until i) x[i] -= l[i][j]*x[j]
                x[i] /= l[i][i]
            }
            return sqrt(x.sumOf{it*it})
        }
    }

    /** The existing irregular-time OU innovations solver, generalized over
     * fixed template columns. No new noise model or fitted B hyperparameters. */
    private fun solveProfiles(samples: Sequence<HunterJointTransitDiagnostic.Sample>,
        profiles: List<(Double)->Double>,noise: Noise,checkCancelled: ()->Unit,
        cycleAt: ((Double)->Long)? = null): SolvedProfiles? {
        checkCancelled()
        val ncol=2+profiles.size
        val normal = Array(ncol) { DoubleArray(ncol) }
        val rhs = DoubleArray(ncol)
        val blocks=linkedMapOf<Long,BlockStats>()
        val state = DoubleArray(ncol + 1)
        val z = DoubleArray(ncol + 1)
        val stationary = noise.amplitude * noise.amplitude
        var stateVar = stationary
        var origin = 0.0
        var last = 0.0
        var used = 0L
        for (row in samples) {
            if (used > 0L && used % 256 == 0L) checkCancelled()
            require(row.time.isFinite() && row.weight.isFinite() && row.weight > 0.0 &&
                row.relativeFlux.isFinite())
            if (used == 0L) origin = row.time
            else {
                val dt = row.time - last
                require(dt.isFinite() && dt > 0.0)
                val u = dt / noise.correlationDays
                val decay = exp(-u)
                stateVar = decay * decay * stateVar - stationary * expm1(-2.0 * u)
                for (i in state.indices) state[i] *= decay
            }
            val whiteVar = 1.0 / row.weight + noise.jitter*noise.jitter
            val v = stateVar + whiteVar
            if (v <= 0.0 || !v.isFinite()) return null
            val gain = stateVar / v
            val scale = 1.0 / sqrt(v)
            z[0] = 1.0
            z[1] = row.time - origin
            if (!z[1].isFinite()) return null
            profiles.forEachIndexed { k,profile ->
                z[2+k]=-profile(row.time)
                if(!z[2+k].isFinite())return null
            }
            z[ncol] = row.relativeFlux
            for (i in z.indices) {
                val innovation = z[i] - state[i]
                state[i] += gain * innovation
                z[i] = innovation * scale
            }
            stateVar *= whiteVar / v
            for (i in 0 until ncol) {
                rhs[i] += z[i] * z[ncol]
                for (j in 0..i) normal[i][j] += z[i] * z[j]
            }
            if(cycleAt!=null)blocks.getOrPut(cycleAt(row.time)){BlockStats(ncol)}.add(z)
            last = row.time
            used++
        }
        checkCancelled()
        return solveNormal(normal,rhs,used,blocks)
    }

    private fun solveNormal(normal: Array<DoubleArray>,rhs: DoubleArray,used: Long,
        blocks: Map<Long,BlockStats>): SolvedProfiles? {
        val ncol=rhs.size
        if(used<=ncol)return null
        // Standardize before Cholesky so a long time coordinate does not
        // dominate the floating-point condition check. Reject singular fits.
        val q = DoubleArray(ncol) { sqrt(normal[it][it]) }
        if (q.any { !it.isFinite() || it <= 0.0 }) return null
        val l = Array(ncol) { DoubleArray(ncol) }
        for (i in 0 until ncol) {
            for (j in 0..i) {
                var a = normal[i][j] / q[i] / q[j]
                for (k in 0 until j) a -= l[i][k] * l[j][k]
                if (i == j) {
                    if (!a.isFinite() || a <= 64 * Math.ulp(1.0)) return null
                    l[i][j] = sqrt(a)
                } else l[i][j] = a / l[j][j]
            }
        }
        val coeff = DoubleArray(ncol)
        for (i in 0 until ncol) {
            var a = rhs[i] / q[i]
            for (k in 0 until i) a -= l[i][k] * coeff[k]
            coeff[i] = a / l[i][i]
        }
        for (i in ncol-1 downTo 0) {
            var a = coeff[i]
            for (k in i+1 until ncol) a -= l[k][i] * coeff[k]
            coeff[i] = a / l[i][i]
        }
        for (i in coeff.indices) coeff[i] /= q[i]
        if (coeff.any { !it.isFinite() }) return null
        return SolvedProfiles(coeff,q,l,used,blocks,normal,rhs)
    }
}
