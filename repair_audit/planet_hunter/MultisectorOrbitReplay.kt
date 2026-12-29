package com.synthesis.engine.xilon

import java.io.File
import kotlin.math.*

fun main(args:Array<String>) {
    check(args.isNotEmpty() && args.size%9==0)
    val engine=TessFitsLightCurveEngine()
    for(i in args.indices step 9) {
        val tic=args[i]; val cadence=args[i+1].toDouble()
        val (low,high)=args[i+2].split(":").map(String::toDouble)
        fun read(j:Int):List<RawFitsCadence>{
            val fits=checkNotNull(engine.parseTessFitsLightCurve(File(args[i+6+j]).readBytes()))
            check(fits.headerTicId==tic && fits.sector==args[i+3+j].toInt() &&
                fits.fluxColumnName=="PDCSAP_FLUX" && abs(checkNotNull(fits.nativeCadenceSeconds)-cadence)<1)
            return engine.detrendLightCurve(fits.times,fits.fluxes,fits.fluxErrors,preserveNativeSampling=true)
        }
        val a=read(0); val b=read(1)
        check(a.last().btjd < b.first().btjd)
        val seedA=engine.runBoxLeastSquares(a,low,high,16384)
        val seedB=engine.runBoxLeastSquares(b,low,high,16384)
        val fitA=refineDiscoveryOrbit(a,seedA.bestEpochBtjd,seedA.bestPeriodDays,
            seedA.transitDurationHours,cadence)
        val fitB=refineDiscoveryOrbit(b,seedB.bestEpochBtjd,seedB.bestPeriodDays,
            seedB.transitDurationHours,cadence)
        val audit=if(fitA!=null && fitB!=null) combineDiscoveryOrbits(fitA,fitB,low,high)
            else AliasAudit("LOCAL_FIT_UNRESOLVED")
        val prefix=listOf(tic,args[i+3],args[i+4],args[i+5],a.size,b.size,seedA.bestPeriodDays,
            seedB.bestPeriodDays,seedA.sde,seedB.sde,seedA.distinctTransitEpochsCount,
            seedB.distinctTransitEpochsCount,fitA?.period,fitB?.period,audit.state,audit.aliases.size,
            audit.aliases.firstOrNull()?.let{"${it.cycleGap}:${it.mismatch}"},
            audit.aliases.getOrNull(1)?.let{"${it.cycleGap}:${it.mismatch}"})
        // Explicitly freeze all potential predictions before loading the third product.
        val variants=listOf("A" to (seedA.bestEpochBtjd to seedA.bestPeriodDays),
            "AB" to audit.selected?.fit?.let{it.epoch to it.period})
        val h=read(2)
        check(b.last().btjd < h.first().btjd)
        fun score(e:Pair<Double,Double>?):String?=e?.let { (t,p) ->
            listOf(0.0,.125).joinToString(","){off->
                val c=predictSector(h,t+off*p,p,seedA.transitDurationHours,seedA.transitDepthPpm/1e6)
                "${c.status}:${c.supported}/${c.covered}:${c.control}"
            }
        }
        val m=audit.selected?.fit
        val tail=listOf(h.size,score(variants[0].second),score(variants[1].second),
            m?.period,m?.epoch,m?.epochPeriodCovariance,m?.periodVariance?.let{sqrt(it)*86400},
            m?.conditionalSigmaDays(round((h[h.size/2].btjd-m.epoch)/m.period))?.times(1440),
            seedA.transitDurationHours*60)
        println((prefix+tail).joinToString("\t"){it?.toString()?:"NA"})
    }
}
