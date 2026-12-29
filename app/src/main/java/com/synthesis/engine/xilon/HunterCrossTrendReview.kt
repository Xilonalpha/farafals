package com.synthesis.engine.xilon

/** One frozen-A candidate, re-evaluated in a second trend and in the original
 * trend. The alternate method never generates its own ephemeris here.
 * Existing DAVE-style odd/even and secondary-veto decisions are required on
 * both trends, not replaced by a prettier flattened curve. This is a review
 * score only; no new candidate promotion or calibrated probability. */
internal object HunterCrossTrendReview {
    data class Vote(val aMorphology: Boolean, val bMorphology: Boolean, val holdout: SectorCheck)
    data class Evidence(val original: Vote, val alternate: Vote, val corroboratedReview: Boolean)
    data class PhysicalFit(val scenario: String, val noise: HunterCorrelatedTransitDiagnostic.Noise,
                           val primarySecondary: HunterCorrelatedTransitDiagnostic.Fit?,
                           val oddEven: HunterCorrelatedTransitDiagnostic.Fit?,
                           val shiftedSecondary: HunterCorrelatedTransitDiagnostic.Fit?)

    private fun sameTimes(a: List<RawFitsCadence>,b: List<RawFitsCadence>) =
        a.size==b.size && a.indices.all { a[it].btjd==b[it].btjd }

    fun evaluate(originalA: List<RawFitsCadence>, originalB: List<RawFitsCadence>,
                 alternateA: List<RawFitsCadence>, alternateB: List<RawFitsCadence>,
                 epoch: Double, period: Double, durationHours: Double, depth: Double,
                 morphology: (List<RawFitsCadence>) -> Boolean): Evidence? {
        if(!sameTimes(originalA,alternateA)||!sameTimes(originalB,alternateB)||
            originalA.isEmpty()||originalB.isEmpty()||
            originalA.last().btjd>=originalB.first().btjd||
            !period.isFinite()||period<=0||!epoch.isFinite()||
            !durationHours.isFinite()||durationHours<=0||durationHours>=period*6||
            !depth.isFinite()||depth<=0||depth>=1)return null
        fun vote(a: List<RawFitsCadence>,b: List<RawFitsCadence>) =
            Vote(morphology(a),morphology(b),predictSector(b,epoch,period,durationHours,depth))
        val original=vote(originalA,originalB)
        val alternate=vote(alternateA,alternateB)
        // Require consistency of the existing vetoes, and never let a positive
        // off-phase control disappear solely because of the change in trend.
        // Partial original repeat is evidence insufficient for promotion, but
        // can be preserved as corroborated review when the existing repeat
        // test succeeds with the second trend. Not independently calibrated.
        return Evidence(original,alternate,corroborated(original,alternate))
    }
    internal fun corroborated(original: Vote, alternate: Vote): Boolean =
        original.aMorphology&&original.bMorphology&&alternate.aMorphology&&alternate.bMorphology&&
            original.holdout.hasControlCoverage&&original.holdout.control==0&&original.holdout.supported>0&&
            HunterResiduals.passesRepeat(1,alternate.holdout)

    /** Uniform-disc, circular, edge-on model with A-derived duration and
     * nominal radius. Independent primary/secondary and alternating parity
     * amplitudes under the same fixed reference OU covariance scenarios.
     * Each call is for one actual sector; no B ephemeris or noise tuning. */
    fun physical(rows: List<RawFitsCadence>,epoch: Double,period: Double,durationHours: Double,
                 depth: Double,exposureDays: Double,secondaryPhase:Double?=null,check: ()->Unit={}): List<PhysicalFit>? {
        val model=HunterPhysicalTransitProfile.fromBox(period,epoch,durationHours/24,depth)?:return null
        val second=model.shifted(.5)
        if(rows.size<5||!exposureDays.isFinite()||exposureDays<=0||exposureDays>=period/2||
            rows.indices.any { i->val r=rows[i]; !r.btjd.isFinite()||!r.detrendedFlux.isFinite()||
                r.fluxError?.let{it.isFinite()&&it>0&&(1/(it*it)).isFinite()&&(1/(it*it))>0}!=true||
                (i>0&&r.btjd<=rows[i-1].btjd) })return null
        val samples=rows.asSequence().map{HunterJointTransitDiagnostic.Sample(it.btjd,it.detrendedFlux,1/(it.fluxError!!*it.fluxError))}
        val models=listOf("WHITE_REPORTED_ERRORS" to HunterCorrelatedTransitDiagnostic.Noise(0.0,.02),
            "OU_REFERENCE_400_PPM_0_02_D" to HunterCorrelatedTransitDiagnostic.Noise(.0004,.02),
            "OU_REFERENCE_1000_PPM_0_08_D" to HunterCorrelatedTransitDiagnostic.Noise(.001,.08))
        fun fit(a:HunterPhysicalTransitProfile,b:HunterPhysicalTransitProfile,noise:HunterCorrelatedTransitDiagnostic.Noise) =
            HunterCorrelatedTransitDiagnostic.fitProfiles(samples,{a.exposureProfile(it,exposureDays)},
                {b.exposureProfile(it,exposureDays)},noise,check)
        fun parity(time: Double, odd: Boolean): Double {
            val cycle=kotlin.math.floor((time-epoch)/period+.5)
            if(!cycle.isFinite()||kotlin.math.abs(cycle)>=4503599627370496.0)return Double.NaN
            return if((cycle.toLong() and 1L != 0L)==odd) model.exposureProfile(time,exposureDays) else 0.0
        }
        return models.map{(name,noise)->
            check()
            val shifted=secondaryPhase?.takeIf{it.isFinite()&&it>=durationHours/24/period&&it<=1-durationHours/24/period}
                ?.let{fit(model,model.shifted(it),noise)}
            PhysicalFit(name,noise,fit(model,second,noise),
                HunterCorrelatedTransitDiagnostic.fitProfiles(samples,{parity(it,false)},{parity(it,true)},noise,check),shifted)
        }
    }
}
