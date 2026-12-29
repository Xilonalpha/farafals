package com.synthesis.engine.xilon

import java.io.File
import java.security.MessageDigest
import kotlin.math.*

private fun cumulative(x:Double,d:Double):Double {
    val h=d/2; val ingress=d*.2; val flat=h-ingress
    val u=abs(x).coerceAtMost(h)
    val part=(u-flat).coerceAtLeast(0.0)
    return sign(x)*(min(u,flat)+part-part*part/(2*ingress))
}
private fun template(t:Double,epoch:Double,p:Double,d:Double):Double {
    val x=Math.IEEEremainder(t-epoch,p)
    val exposure=120.0/86400
    return ((cumulative(x+exposure/2,d)-cumulative(x-exposure/2,d))/exposure).coerceIn(0.0,1.0)
}
private fun matches(fittedPeriod:Double,fittedEpoch:Double,p:Double,epoch:Double,d:Double,rows:List<RawFitsCadence>):Boolean {
    if(abs(fittedPeriod/p-1)>.01)return false
    return listOf(rows.first().btjd,rows.last().btjd).all{t->
        val k=round((t-epoch)/p)
        abs(Math.IEEEremainder(fittedEpoch-(epoch+k*p),fittedPeriod))<=d/2
    }
}
private fun noise(rows:List<RawFitsCadence>,epoch:Double,p:Double,d:Double):Double {
    val x=rows.filter{template(it.btjd,epoch,p,d)==0.0}.map{it.detrendedFlux}.sorted()
    if(x.isEmpty())return Double.NaN
    val mid=x[x.size/2]
    return 1e6*1.4826*x.map{abs(it-mid)}.sorted()[x.size/2]
}
fun main(args:Array<String>){
 val dir=File(args[0]); val rows=File(args[1]).readLines().drop(1).map{it.split('\t')}
 val engine=Engine()
 println("tic\tband\tinjectedPeriod\tinjectedDurationHours\tinjectedDepthPpm\tinjectedEpoch\tnA\tnB\tnoiseA_ppm\tnoiseB_ppm\tfitP\tfitT0\tfitDHours\tfitDepthPpm\tsde\tAevents\tAqual\tAoddEven\tAsecondary\tBoddEven\tBsecondary\tBcovered\tBsupport\tBcontrols\tBrepeat\tAidentity\tBidentity\tfullNumericInjectionMatch\tknownTimingBcovered\tknownTimingBsupport")
 for(r in rows) {
   val tic=r[0]; val data=ArrayList<Engine.ParsedFitsTable>()
   for(i in 0..1) {
     val f=File(dir,r[3+i]); val hash=MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}
     check(hash==r[5+i]); val p= requireNotNull(engine.parseTessFitsLightCurve(f))
     check(p.headerTicId?.trim()?.toLongOrNull()==tic.toLong()&&p.sector==r[1+i].toInt()&&matchesTessCadence(p.nativeCadenceSeconds,120)&&
      p.fluxColumnName=="PDCSAP_FLUX"&&p.qualityFlagStatus=="FILTERED_QUALITY_ZERO"&&p.fluxErrors!=null&&p.fluxErrors.all{it.isFinite()&&it>0})
     data.add(p)
   }
   for((period,minutes) in listOf(.46 to 45.0,2.8 to 150.0)) {
    val short=period<.6; val d=minutes/1440; val epoch=data[0].times.min()+.37*period
    for(ppm in listOf(0.0,75.0,300.0,1200.0)) {
     val curves=data.map{p->
       engine.detrendLightCurve(p.times,DoubleArray(p.fluxes.size){i->p.fluxes[i]*(1-ppm/1e6*template(p.times[i],epoch,period,d))},p.fluxErrors,true,true)
     }
     val a=curves[0]; val b=curves[1]
     val w=requireNotNull(HunterResiduals.periodWindow(a.last().btjd-a.first().btjd,b.last().btjd-b.first().btjd,1,short))
     val res=engine.runBoxLeastSquares(a,w.minimum,w.maximum,w.gridPoints)
     val fit=requireNotNull(res.diagnosticBox)
     val ah=engine.computeOddEvenAndSecondary(a,fit.periodDays,fit.epochBtjd,fit.durationHours)
     val bh=engine.computeOddEvenAndSecondary(b,fit.periodDays,fit.epochBtjd,fit.durationHours)
     val h=predictSector(b,fit.epochBtjd,fit.periodDays,fit.durationHours,fit.depthPpm/1e6)
     val aqual=res.isSignificant&&res.weightingMode=="WEIGHTED_FLUX_ERR"&&HunterResiduals.coveragePass(1,res.distinctTransitEpochsCount)&&res.sde>=HunterResiduals.minimumSde(1)&&HunterResiduals.depthGate(res.transitDepthPpm)==HunterResiduals.DepthGate.WITHIN&&res.bestPeriodDays in w.minimum..w.maximum&&res.bestEpochBtjd.isFinite()&&res.transitDurationHours>0&&res.transitDurationHours<6*res.bestPeriodDays
     val aMatch=matches(fit.periodDays,fit.epochBtjd,period,epoch,d,a); val bMatch=matches(fit.periodDays,fit.epochBtjd,period,epoch,d,b)
     val repeat=HunterResiduals.passesRepeat(1,h)
     val known=if(ppm>0)predictSector(b,epoch,period,24*d,ppm/1e6)else null
     println(listOf(tic,if(short)"SHORT" else "STANDARD",period,24*d,ppm,epoch,a.size,b.size,noise(a,epoch,period,d),noise(b,epoch,period,d),fit.periodDays,fit.epochBtjd,fit.durationHours,fit.depthPpm,res.uncensoredSde,res.distinctTransitEpochsCount,aqual,ah.oddEvenSigmaDiff,ah.secondarySnr,bh.oddEvenSigmaDiff,bh.secondarySnr,h.covered,h.supported,h.control,repeat,aMatch,bMatch,ppm>0&&aMatch&&bMatch&&aqual&&repeat&&PlanetHunterPolicy.passesVeto(ah.oddEvenSigmaDiff,ah.secondarySnr)&&PlanetHunterPolicy.passesVeto(bh.oddEvenSigmaDiff,bh.secondarySnr),known?.covered,known?.supported).joinToString("\t"))
    }
   }
 }
}
