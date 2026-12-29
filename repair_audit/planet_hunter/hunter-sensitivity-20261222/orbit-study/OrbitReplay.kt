package com.synthesis.engine.xilon

import java.io.File
import java.security.MessageDigest
import kotlin.math.*

private fun lag(rows: List<RawFitsCadence>): Double? {
    val x=rows.map{it.detrendedFlux}.average()
    val cadence=120.0/86400
    var a=0.0;var b=0.0;var c=0.0
    for(i in 1 until rows.size) {
        if(rows[i].btjd-rows[i-1].btjd>cadence*1.5)continue
        val u=rows[i].detrendedFlux-x;val v=rows[i-1].detrendedFlux-x
        a+=u*v;b+=u*u;c+=v*v
    }
    return if(b>0&&c>0)a/sqrt(b*c) else null
}
private data class Product(val original: List<RawFitsCadence>,val swapped: List<RawFitsCadence>,
    val gap: Double,val left:Int,val right:Int)
private fun parse(engine: Engine, file:File, tic:Long, sector:Int, sha:String, bounds:LongArray): Product {
    check(MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString(""){"%02x".format(it)}==sha)
    val raw=checkNotNull(checkNotNull(engine.parseTessFitsLightCurve(file)).measuredRows())
    check(raw.headerTicId?.trim()?.toLongOrNull()==tic&&raw.sector==sector&&
          raw.fluxColumnName=="PDCSAP_FLUX"&&raw.qualityFlagStatus=="FILTERED_QUALITY_ZERO"&&
          raw.nativeCadenceSeconds?.let{abs(it-120.0)<1}==true)
    val t=raw.times;val f=raw.fluxes;val e=checkNotNull(raw.fluxErrors)
    check(t.size>2&&e.all{it.isFinite()&&it>0}&&t.indices.drop(1).all{t[it]>t[it-1]})
    val c=checkNotNull(raw.cadenceNumbers)
    check(c.size==t.size&&c.indices.drop(1).all{c[it]>c[it-1]})
    check(c.all { it in bounds[0]..bounds[1] || it in bounds[2]..bounds[3] }) { "Accepted cadence outside official orbit intervals" }
    val split=c.indexOfFirst{it>=bounds[2]}
    check(split>=2&&t.size-split>=2)
    val gap=t[split]-t[split-1]
    check(gap>0)
    val seq=(split until t.size).toList()+(0 until split).toList()
    val t2=DoubleArray(t.size);val f2=DoubleArray(f.size);val e2=DoubleArray(e.size)
    val right=t.size-split
    for((j,i) in seq.withIndex()) {
        t2[j]=if(j<right)t[0]+(t[i]-t[split])
            else t[0]+(t.last()-t[split])+gap+(t[i]-t[0])
        f2[j]=f[i];e2[j]=e[i]
    }
    check(t2.indices.drop(1).all{t2[it]>t2[it-1]}&&abs((t2.last()-t2.first())-(t.last()-t.first()))<1e-8)
    val a=engine.detrendLightCurve(t,f,e,true,true)
    val s=engine.detrendLightCurve(t2,f2,e2,true,true)
    check(a.size>20&&s.size>20)
    return Product(a,s,gap,split,right)
}
fun main(args:Array<String>){
    val engine=Engine()
    val bounds=File(args[2]).readLines().drop(1).associate {
        val x=it.split('	'); x[0].toInt() to longArrayOf(x[2].toLong(),x[3].toLong(),x[5].toLong(),x[6].toLong())
    }
    println("tic\tvariant\tband\tstatus\tnA\tnB\tgapA\tgapB\tleftA\trightA\tleftB\trightB\tlagA\tlagB\tspanA\tspanB\tgridPoints\tSDE\tmaxResidue\tperiod\tepoch\tdurationHours\tdepthPpm\tAqualified\tAveto\tBveto\tBstatus\tBcovered\tBsupported\tBcontrol\tBpass")
    for(row in File(args[0]).readLines().drop(1)){
        val r=row.split('\t');val tic=r[0].toLong()
        try {
            val a0=parse(engine,File(args[1],r[3]),tic,r[1].toInt(),r[5],bounds.getValue(r[1].toInt()))
            val b0=parse(engine,File(args[1],r[4]),tic,r[2].toInt(),r[6],bounds.getValue(r[2].toInt()))
            for(mode in listOf("ORIGINAL","NASA_ORBIT_SWAPPED")){
                val a=if(mode=="ORIGINAL")a0.original else a0.swapped
                val b=if(mode=="ORIGINAL")b0.original else b0.swapped
                val spanA=a.last().btjd-a.first().btjd;val spanB=b.last().btjd-b.first().btjd
                val ws=listOf("STANDARD" to HunterResiduals.periodWindow(spanA,spanB,1),
                    "SHORT" to HunterResiduals.periodWindow(spanA,spanB,1,true),
                    "ULTRA" to HunterResiduals.ultraWindow(spanA,spanB,1))
                for((band,w) in ws) {
                    checkNotNull(w)
                    val f=checkNotNull(engine.scanBoxLeastSquares(a,w.minimum,w.maximum,w.gridPoints,
                        collectShadowRegions=band=="STANDARD",adaptiveRegions=true))
                    val box=checkNotNull(f.diagnosticBox)
                    val av=engine.computeOddEvenAndSecondary(a,box.periodDays,box.epochBtjd,box.durationHours)
                    val bv=engine.computeOddEvenAndSecondary(b,box.periodDays,box.epochBtjd,box.durationHours)
                    val held=predictSector(b,box.epochBtjd,box.periodDays,box.durationHours,box.depthPpm/1e6)
                    val qualified=f.isSignificant&&f.weightingMode=="WEIGHTED_FLUX_ERR"&&
                        HunterResiduals.coveragePass(1,f.distinctTransitEpochsCount)&&f.sde.isFinite()&&
                        f.sde>=HunterResiduals.minimumSde(1)&&box.periodDays in w.minimum..w.maximum&&
                        box.epochBtjd.isFinite()&&box.durationHours>0&&box.durationHours<6*box.periodDays&&
                        HunterResiduals.depthGate(box.depthPpm)==HunterResiduals.DepthGate.WITHIN
                    println(listOf(tic,mode,band,"OK",a.size,b.size,a0.gap,b0.gap,a0.left,a0.right,b0.left,b0.right,
                        lag(a),lag(b),spanA,spanB,w.gridPoints,f.uncensoredSde,f.maximumSignalResidue,
                        box.periodDays,box.epochBtjd,box.durationHours,box.depthPpm,qualified,
                        PlanetHunterPolicy.passesVeto(av.oddEvenSigmaDiff,av.secondarySnr),
                        PlanetHunterPolicy.passesVeto(bv.oddEvenSigmaDiff,bv.secondarySnr),held.status,held.covered,
                        held.supported,held.control,HunterResiduals.passesRepeat(1,held)).joinToString("\t"))
                }
            }
        } catch(e:Exception) {
            System.err.println("UNRESOLVED\t$tic\t${e.javaClass.simpleName}\t${e.message}")
        }
    }
}
