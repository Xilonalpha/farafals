package com.synthesis.engine.xilon

import java.io.File
import kotlin.math.*

fun main(args:Array<String>) {
    check(args.isNotEmpty() && args.size%10==0)
    val engine=TessFitsLightCurveEngine()
    for(i in args.indices step 10) {
        val tic=args[i]; val cadence=args[i+1].toDouble()
        val (low,high)=args[i+2].split(":").map(String::toDouble)
        val durs=args[i+3].split(":").map(String::toDouble).toDoubleArray()
        fun read(j:Int):Pair<List<RawFitsCadence>,List<RawFitsCadence>> {
            val fits=checkNotNull(engine.parseTessFitsLightCurve(File(args[i+7+j]).readBytes()))
            val errors=checkNotNull(fits.fluxErrors)
            check(fits.headerTicId==tic && fits.sector==args[i+4+j].toInt() &&
                fits.fluxColumnName=="PDCSAP_FLUX" && fits.qualityFlagStatus=="FILTERED_QUALITY_ZERO" && abs(checkNotNull(fits.nativeCadenceSeconds)-cadence)<1)
            val filter=fits.fluxes.indices.filter{ k ->
                fits.times[k].isFinite() && fits.fluxes[k].isFinite() && fits.fluxes[k]>0 &&
                    errors[k].isFinite() && errors[k]>0
            }.sortedBy{fits.times[it]}.distinctBy{fits.times[it]}
            val median=filter.map{fits.fluxes[it]}.sorted()[filter.size/2]
            val raw=filter.map{ k ->
                RawFitsCadence(fits.times[k],fits.fluxes[k],fits.fluxes[k]/median,errors[k]/median)
            }
            return raw to engine.detrendLightCurve(fits.times,fits.fluxes,errors,preserveNativeSampling=true)
        }
        val (a,ad)=read(0); val (b,bd)=read(1)
        check(a.last().btjd < b.first().btjd)
        val seed=engine.runBoxLeastSquares(ad,low,high,16384)
        val p=seed.bestPeriodDays; val t=seed.bestEpochBtjd
        val duration=seed.transitDurationHours/24; val depth=seed.transitDepthPpm/1e6
        val original=HunterShadowBox(p,t,duration,depth,0.0).takeIf{p>0 && duration>0 && depth>0}
        val variants=listOf("RAW_PDCSAP" to HunterCoherentShadow.search(a,b,p,low,high,durs),
            "NATIVE_DETRENDED" to HunterCoherentShadow.search(ad,bd,p,low,high,durs))
        // Holdout flux is not parsed until both phase/period/duration predictions freeze.
        val (h,hd)=read(2)
        check(b.last().btjd < h.first().btjd && a.isNotEmpty() && b.isNotEmpty() && h.isNotEmpty())
        fun score(c:SectorCheck)="${c.status}:${c.supported}/${c.covered}:${c.control}"
        for((arm,fit) in variants) {
            val selected=fit.best
            val v=listOf(tic,args[i+4],args[i+5],args[i+6],arm,a.size,b.size,h.size,p,t,duration,depth*1e6,
                seed.sde,seed.distinctTransitEpochsCount,fit.state,fit.trialPeriods,selected?.periodDays,selected?.midTransitBtjd,
                selected?.durationDays,selected?.commonDepth?.times(1e6),selected?.improvement,fit.rivalPhaseSeparatedImprovement)
            fun scans(box:HunterShadowBox?)=listOf(0.0,.125,.25,.5,.75).joinToString(","){off->
                HunterCoherentShadow.signedDepth(h,box ?: return@joinToString "NA",off)
                    ?.let{"${it.depth*1e6}:${it.weightedContrast}:${it.inRows}"} ?: "NA"
            }
            val old=original?.let{score(predictSector(hd,t,p,duration*24,depth))}
            val ephemOnly=selected?.let{score(predictSector(hd,it.midTransitBtjd,it.periodDays,duration*24,depth))}
            val full=selected?.let{score(predictSector(hd,it.midTransitBtjd,it.periodDays,it.durationDays*24,it.commonDepth))}
            println((v+listOf(old,ephemOnly,full,scans(original),scans(selected))).joinToString("\t"){it?.toString()?:"NA"})
        }
    }
}
