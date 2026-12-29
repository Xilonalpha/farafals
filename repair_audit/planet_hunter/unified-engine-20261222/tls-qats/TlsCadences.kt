package com.synthesis.engine.xilon
import java.io.File
import java.security.MessageDigest
fun main(args:Array<String>){
 val base=File(args[0]); val manifest=File(args[1]).readLines().drop(1).map{it.split('\t')}
 val out=File(args[2]); val engine=Engine()
 val proposed = if(args.size>3) File(args[3]).readLines().drop(1).map{it.split('\t')}.groupBy{it[0]} else emptyMap()
 for(r in manifest){
  val tic=r[0]; val data=ArrayList<List<RawFitsCadence>>()
  for(i in 0..1){
   val f=File(base,r[3+i]); val checksum=MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}
   check(checksum==r[5+i])
   val p=requireNotNull(engine.parseTessFitsLightCurve(f))
   check(p.headerTicId?.trim()?.toLongOrNull()==tic.toLong()&&p.sector==r[1+i].toInt()&&matchesTessCadence(p.nativeCadenceSeconds,120)&&
      p.fluxColumnName=="PDCSAP_FLUX"&&p.qualityFlagStatus=="FILTERED_QUALITY_ZERO"&&p.fluxErrors!=null&&p.fluxErrors.all{it.isFinite()&&it>0.0})
   val rows=engine.detrendLightCurve(p.times,p.fluxes,p.fluxErrors,true,true)
   check(rows.isNotEmpty()); data.add(rows)
  }
  val a=data[0];val b=data[1];check(a.last().btjd<b.first().btjd)
  if(args.size>3){
   for(row in proposed[tic].orEmpty()){
    val p=row[2].toDouble();val t=row[3].toDouble();val dur=row[4].toDouble();val depth=row[5].toDouble()
    val av=engine.computeOddEvenAndSecondary(a,p,t,dur*24);val bv=engine.computeOddEvenAndSecondary(b,p,t,dur*24)
    val held=predictSector(b,t,p,dur*24,depth)
    val repeat=HunterResiduals.passesRepeat(1,held)
    println(listOf(tic,row[1],held.status,held.covered,held.supported,held.control,repeat,
       av.oddEvenSigmaDiff,av.secondarySnr,bv.oddEvenSigmaDiff,bv.secondarySnr,
       PlanetHunterPolicy.passesVeto(av.oddEvenSigmaDiff,av.secondarySnr),
       PlanetHunterPolicy.passesVeto(bv.oddEvenSigmaDiff,bv.secondarySnr),
       thirdAliasConflict(a,b,t,p,dur*24,depth,1)).joinToString("\t"))
   }
   continue
  }
  val w=requireNotNull(HunterResiduals.periodWindow(a.last().btjd-a.first().btjd,b.last().btjd-b.first().btjd,1))
  File(out,"$tic.tsv").printWriter().use{p->for(x in a)p.println("${x.btjd}\t${x.detrendedFlux}\t${x.fluxError}")}
  println(listOf(tic,a.size,b.size,w.minimum,w.maximum,w.gridPoints).joinToString("\t"))
 }
}
