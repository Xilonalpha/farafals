package com.synthesis.engine.xilon

import kotlin.math.*

/**
 * A-frozen exposure-mask detrending, one verified native 120s B sector, first pass only.
 * Exclude predicted transit exposures from the existing 24h median; preserve all rows.
 * Separate phase-specific trends for primary and each control, unchanged event-support predicate.
 * No calibrated FAP, no refit/optimization on B, no override of old morphology/alias/catalogue.
 */
internal typealias HunterCenteredMedianWindow = TessFitsLightCurveEngine.CenteredMedianWindow

internal object HunterMaskedHoldout {
    private data class Source(val time: Double,val flux: Double,val error: Double?)
    private fun flatten(rows: List<Source>, epoch: Double, period: Double, hours: Double,
                exposureSeconds: Double=120.0, checkActive: ()->Unit={}): List<RawFitsCadence>? {
        if(rows.isEmpty()||!period.isFinite()||period<=0||!epoch.isFinite()||!hours.isFinite()||hours<=0||hours>=period*6||
           !exposureSeconds.isFinite()||exposureSeconds<=0)return null
        val mask=BooleanArray(rows.size)
        val half=(hours/24+exposureSeconds/86400)/2
        for(i in rows.indices){
            if((i and 255)==0)checkActive()
            val r=rows[i]
            if(!r.time.isFinite()||!r.flux.isFinite()||(i>0&&r.time<=rows[i-1].time))return null
            val offset=r.time-epoch
            if(!offset.isFinite()||abs(offset/period)>=4503599627370496.0)return null
            mask[i]=abs(Math.IEEEremainder(offset,period))<=half
        }
        val out=ArrayList<RawFitsCadence>(rows.size)
        var start=0
        while(start<rows.size){
            var end=start+1
            while(end<rows.size&&rows[end].time-rows[end-1].time<=.25)end++
            val window=HunterCenteredMedianWindow()
            var left=start;var right=start
            for(i in start until end){
              if((i and 255)==0)checkActive()
              val t=rows[i].time
              while(right<end&&rows[right].time<=t+.5){
                  if(!mask[right])window.add(rows[right].flux)
                  right++
              }
              while(left<right&&rows[left].time<t-.5){
                  if(!mask[left])window.remove(rows[left].flux)
                  left++
              }
              val med=window.median()
              if(!med.isFinite()||med<=0)return null
              val norm=rows[i].flux/med-1
              if(!norm.isFinite()||norm < -1 || norm > .25)return null
              out+=RawFitsCadence(t,rows[i].flux,norm,rows[i].error?.takeIf{it.isFinite()&&it>0}?.div(med), rows[i].error)
            }
            start=end
        }
        checkActive()
        return out
    }

    data class ExtraControl(val phase: Double,val covered: Int,val hits: Int)
    data class Review(val baseline: SectorCheck,val effective: SectorCheck,
        val maskedPrimary: SectorCheck?=null, val separateControls: List<PhaseControl> = emptyList(),
        val extraControl: ExtraControl? = null, val status: String){
        val applied: Boolean get() = status=="REPEATED_WITH_A_FROZEN_MASKED_TREND"
    }

    /** Do not re-normalize residual-pass rows or multi-sector/mixed-cadence populations here.
     * Callers explicitly vouch for a single verified first-pass 120s PDCSAP product.
     * Return old strict evidence unless the fixed-mask method satisfies every gate. */
    // Optional research observer receives only actually visited gate calls.
    // The existing ordinary overload preserves the previous evaluation path.
    interface GateObserver {
        fun retain(route: String, phase: Int, value: HunterGateWindowMeasurement)
        fun complete(route: String, rows: List<RawFitsCadence>, epoch: Double, result: SectorCheck)
    }

    fun evaluate(rows: List<RawFitsCadence>, epoch: Double, period: Double, hours: Double,
                 depth: Double, eligibleNativeFirstPass120: Boolean,
                 morphologyPass: (List<RawFitsCadence>) -> Boolean,
                 checkActive: () -> Unit = {}): Review =
        evaluate(rows,epoch,period,hours,depth,eligibleNativeFirstPass120,morphologyPass,null,checkActive)

    fun evaluate(rows: List<RawFitsCadence>, epoch: Double, period: Double, hours: Double,
                 depth: Double, eligibleNativeFirstPass120: Boolean,
                 morphologyPass: (List<RawFitsCadence>) -> Boolean,
                 observer: GateObserver?, checkActive: () -> Unit): Review {
        checkActive()
        fun gate(route:String,points:List<RawFitsCadence>,at:Double):SectorCheck {
            val result=predictSector(points,at,period,hours,depth,
                observer?.let { sink -> { percent,value -> sink.retain(route,percent,value) } })
            observer?.complete(route,points,at,result)
            return result
        }
        val baseline=gate("BASELINE",rows,epoch)
        fun unchanged(status: String) = Review(baseline,baseline,status=status)
        if (!eligibleNativeFirstPass120) return unchanged("NOT_ELIGIBLE_NATIVE_SINGLE_SECTOR_FIRST_PASS_120")
        if (baseline.status!="PARTIAL" || baseline.covered<3 || baseline.control!=0 || !baseline.hasControlCoverage)
            return unchanged("NOT_APPLICABLE_BASELINE_NOT_CLEAN_PARTIAL")
        if (!morphologyPass(rows)) return unchanged("BASELINE_MORPHOLOGY_VETO")
        val heap=Runtime.getRuntime()
        if (heap.maxMemory()-(heap.totalMemory()-heap.freeMemory())<=rows.size.toLong()*400L)
            return unchanged("MASKED_TREND_UNAVAILABLE_MEMORY")
        val source=ArrayList<Source>(rows.size)
        rows.forEachIndexed { i,r ->
            if ((i and 255)==0)checkActive()
            val err=r.rawFluxError?.takeIf{it.isFinite()&&it>0}?:return unchanged("UNAVAILABLE_RAW_ERROR")
            source.add(Source(r.btjd,r.rawFlux,err))
        }
        val primaryRows=flatten(source,epoch,period,hours,120.0,checkActive=checkActive)?:return unchanged("MASKED_PRIMARY_TREND_UNAVAILABLE")
        val primary=gate("MASKED_PRIMARY",primaryRows,epoch)
        if (primary.covered!=baseline.covered || primary.supported!=primary.covered ||
            primary.control!=0 || !primary.hasControlCoverage || !morphologyPass(primaryRows))
            return Review(baseline,baseline,primary,status="MASKED_PRIMARY_OR_MORPHOLOGY_NOT_REPEATED")
        val controls=ArrayList<PhaseControl>(3)
        for(step in 1..3){
            checkActive()
            val controlEpoch=epoch+period*step/4
            val ctl=flatten(source,controlEpoch,period,hours,120.0,checkActive=checkActive)
                ?:return Review(baseline,baseline,primary,controls,status="MASKED_PHASE_CONTROL_UNAVAILABLE")
            val result=gate("MASKED_CONTROL_"+(step*25),ctl,controlEpoch)
            controls+=PhaseControl(step*25,result.covered,result.supported)
            val original=baseline.controls[step-1]
            if(result.covered!=original.covered||result.covered<=0||result.supported!=0)
               return Review(baseline,baseline,primary,controls,status="MASKED_PHASE_CONTROL_NOT_CLEAN")
        }
        // Existing strict LHS regression also checks +1/8; retain the same
        // extra control for every attempt, no special-case timing for that TIC.
        val extraEpoch=epoch+period/8
        val oldExtra=gate("BASELINE_EXTRA_125",rows,extraEpoch)
        val extraRows=flatten(source,extraEpoch,period,hours,120.0,checkActive=checkActive)
            ?:return Review(baseline,baseline,primary,controls,status="MASKED_EXTRA_CONTROL_UNAVAILABLE")
        val extra=gate("MASKED_EXTRA_125",extraRows,extraEpoch)
        val supplemental=ExtraControl(.125,extra.covered,extra.supported)
        if(oldExtra.covered<=0||oldExtra.supported!=0||extra.covered!=oldExtra.covered||extra.supported!=0)
            return Review(baseline,baseline,primary,controls,supplemental,"EXTRA_CONTROL_NOT_CLEAN")
        checkActive()
        val effective=primary.copy(status="REPEATED",control=0,controls=controls)
        return Review(baseline,effective,primary,controls,supplemental,"REPEATED_WITH_A_FROZEN_MASKED_TREND")
    }
}
