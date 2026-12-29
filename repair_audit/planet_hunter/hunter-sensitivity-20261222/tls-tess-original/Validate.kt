package com.synthesis.engine.xilon
import java.io.File
import java.security.MessageDigest
import kotlin.math.*
fun main(args:Array<String>){
 val side=args[0]; val engine=Engine(); val receipts=File("$side-receipts.tsv").readLines().map{it.split('\t')}.groupBy{it[0]}; val noms=if(side=="B")File("tls-for-kotlin.tsv").readLines().filter{it.isNotBlank()}.map{it.split('\t')}.groupBy{it[0]} else emptyMap()
 fun load(r:List<String>):List<RawFitsCadence>{
  val file=File("fits",r[3]); check(r.size==7); val sha=MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString(""){"%02x".format(it)}; check(sha==r[4]);
  val parsed=requireNotNull(engine.parseTessFitsLightCurve(file)); val p=requireNotNull(parsed.measuredRows()); check(p.headerTicId?.trim()?.toLongOrNull()==r[0].toLong()&&p.sector==r[2].toInt()&&matchesTessCadence(p.nativeCadenceSeconds,120)&&p.fluxColumnName=="PDCSAP_FLUX"&&p.qualityFlagStatus=="FILTERED_QUALITY_ZERO"&&p.fluxErrors!=null)
  return engine.detrendLightCurve(p.times,p.fluxes,p.fluxErrors,true,true)
 }
 for((tic,rr) in receipts){if(args.size>1&&tic!=args[1])continue
 try {
  check(rr.size==2); val data=rr.map(::load); check(data[0].last().btjd < data[1].first().btjd)
  for(n in listOf(1,2)){val rows=data.take(n).flatten(); val span=rows.last().btjd-rows.first().btjd
   if(side=="A"){val win=requireNotNull(HunterResiduals.periodWindow(span,span,1));val out=engine.runBoxLeastSquares(rows,win.minimum,win.maximum,win.gridPoints);val box=out.diagnosticBox;val veto=box?.let{engine.computeOddEvenAndSecondary(rows,it.periodDays,it.epochBtjd,it.durationHours)}
    println(listOf(tic,n,rows.size,rows.first().btjd,rows.last().btjd,win.minimum,win.maximum,win.gridPoints,box?.periodDays,box?.epochBtjd,box?.durationHours,box?.depthPpm?.div(1e6),out.uncensoredSde,out.isSignificant,veto?.oddEvenSigmaDiff,veto?.secondarySnr,veto?.let{PlanetHunterPolicy.passesVeto(it.oddEvenSigmaDiff,it.secondarySnr)}).joinToString("\t"))
   }else{val nom=noms[tic]?.firstOrNull{it[1]==n.toString()}?:continue; if(nom[8]=="null")continue; check(nom[4].toDouble()<rows.first().btjd);val p=nom[8].toDouble();val ep=nom[9].toDouble();val h=nom[10].toDouble();val d=nom[11].toDouble(); val v=engine.computeOddEvenAndSecondary(rows,p,ep,h);val held=predictSector(rows,ep,p,h,d);val a=File("A-receipts.tsv").readLines().map{it.split('\t')}.filter{it[0]==tic}.take(n).flatMap(::load); val repetition=HunterResiduals.passesRepeat(1,held); val av=engine.computeOddEvenAndSecondary(a,p,ep,h)
    println(listOf(tic,n,rows.size,span,p,p<=span/2,held.status,held.covered,held.supported,held.control,repetition,v.oddEvenSigmaDiff,v.secondarySnr,PlanetHunterPolicy.passesVeto(v.oddEvenSigmaDiff,v.secondarySnr),thirdAliasConflict(a,rows,ep,p,h,d,1),av.oddEvenSigmaDiff,av.secondarySnr,PlanetHunterPolicy.passesVeto(av.oddEvenSigmaDiff,av.secondarySnr)).joinToString("\t"))
   }
  }
 }catch(e:Exception){System.err.println("$side\t$tic\t${e.javaClass.simpleName}\t${e.message}")}
 }
}
