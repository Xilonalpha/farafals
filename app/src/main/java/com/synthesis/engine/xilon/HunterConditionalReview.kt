package com.synthesis.engine.xilon

/** Discovery-selected OU covariance and conditional circular transit geometry.
 * No holdout search, no FAP, no promotion. The alternatives describe a finite
 * geometry sensitivity experiment, not a posterior or a measured impact.
 */
internal object HunterConditionalReview {
    data class Shape(val name: String, val model: HunterPhysicalTransitProfile)
    data class Fits(val shape: String, val primarySecondary: HunterCorrelatedTransitDiagnostic.Fit?,
        val parity: HunterCorrelatedTransitDiagnostic.Fit?)
    fun shapes(period: Double, epoch: Double, hours: Double, depth: Double): List<Shape> {
        val nominal=HunterPhysicalTransitProfile.fromBox(period,epoch,hours/24,depth) ?: return emptyList()
        return listOfNotNull(Shape("UNIFORM_CENTRAL",nominal),
            HunterPhysicalTransitProfile.fromGeometry(period,epoch,hours/24,nominal.radiusRatio,.5,.3,.2)
                ?.let{Shape("QUADRATIC_B050_U030_U020",it)},
            HunterPhysicalTransitProfile.fromGeometry(period,epoch,hours/24,nominal.radiusRatio,.85,.3,.2)
                ?.let{Shape("QUADRATIC_B085_U030_U020",it)})
    }
    fun fit(rows: List<RawFitsCadence>, shapes: List<Shape>,
            noise: HunterCorrelatedTransitDiagnostic.Noise,
            exposureDays: Double, secondaryPhase: Double, check: ()->Unit={}): List<Fits> {
        if (shapes.isEmpty() || rows.size<5 ||
            !exposureDays.isFinite() || exposureDays<=0 ||
            exposureDays>=shapes.first().model.period/2 ||
            !secondaryPhase.isFinite() || rows.indices.any { i ->
                val r=rows[i]
                !r.btjd.isFinite() || !r.detrendedFlux.isFinite() ||
                    r.fluxError?.let{it.isFinite()&&it>0&&(1/(it*it)).isFinite()&&(1/(it*it))>0}!=true ||
                    (i>0&&r.btjd<=rows[i-1].btjd)
            }) return emptyList()
        val samples=rows.asSequence().map{HunterJointTransitDiagnostic.Sample(it.btjd,it.detrendedFlux,1/(it.fluxError!!*it.fluxError))}
        return shapes.map { shape ->
            check()
            val m=shape.model
            val second=m.shifted(secondaryPhase)
            // Profiles are exposed to the GL solver on demand; no dense
            // covariance or folded sample substitutes for the measurements.
            fun parity(t: Double, odd: Boolean): Double {
                val cycle=kotlin.math.floor((t-m.epoch)/m.period+.5)
                if(!cycle.isFinite()||kotlin.math.abs(cycle)>=4503599627370496.0)return Double.NaN
                return if((cycle.toLong() and 1L != 0L)==odd) m.exposureProfile(t,exposureDays) else 0.0
            }
            Fits(shape.name,
                HunterCorrelatedTransitDiagnostic.fitProfiles(samples,{m.exposureProfile(it,exposureDays)},
                    {second.exposureProfile(it,exposureDays)},noise,check),
                HunterCorrelatedTransitDiagnostic.fitProfiles(samples,{parity(it,false)},{parity(it,true)},noise,check))
        }
    }
}
