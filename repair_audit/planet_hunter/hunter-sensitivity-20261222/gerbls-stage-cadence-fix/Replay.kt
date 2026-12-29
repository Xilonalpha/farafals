package com.synthesis.engine.xilon
import java.io.File
import java.security.MessageDigest
fun main(args:Array<String>){
 val base=File(args[0]); val manifest=File(args[1]).readLines().drop(1).map{it.split('\t')}
 val out=File(args[2]); val engine=Engine()
 val proposed = if(args.size>3) File(args[3]).readLines().drop(1).map{it.split('\t')}.associateBy{it[0]} else emptyMap()
 for(r in manifest) {
  val tic=r[0]; val data=ArrayList<List<RawFitsCadence>>()
  for(i in 0..(if(args.size>3) 1 else 0)){
    val f=File(base,r[3+i]); val sum=MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}
    check(sum==r[5+i]); val p=requireNotNull(engine.parseTessFitsLightCurve(f))
    check(p.headerTicId?.trim()?.toLongOrNull()==tic.toLong()&&p.sector==r[1+i].toInt()&&
         matchesTessCadence(p.nativeCadenceSeconds,120)&&p.fluxColumnName=="PDCSAP_FLUX"&&
         p.qualityFlagStatus=="FILTERED_QUALITY_ZERO"&&p.fluxErrors!=null&&p.fluxErrors.all{it.isFinite()&&it>0})
    val rows=engine.detrendLightCurve(p.times,p.fluxes,p.fluxErrors,true,true)
    check(rows.isNotEmpty()); data.add(rows)
    File(out,"$tic.${if(i==0) "A" else "B"}.tsv").printWriter().use { w ->
        rows.forEach { x-> w.println("${x.btjd}\t${x.detrendedFlux}\t${x.fluxError}") } }
  }
  val a=data[0]
  if(args.size<=3){println(listOf(tic,a.size).joinToString("\t"));continue}
  val b=data[1]; val row=proposed.getValue(tic)
  val p=row[1].toDouble();val t=row[2].toDouble();val h=row[3].toDouble()*24;val d=row[4].toDouble()
  val av=engine.computeOddEvenAndSecondary(a,p,t,h)
  val bv=engine.computeOddEvenAndSecondary(b,p,t,h)
  val held=predictSector(b,t,p,h,d)
  val repeat=HunterResiduals.passesRepeat(1,held)
  println(listOf(tic,a.size,b.size,p,t,h/24,d,held.status,held.covered,held.supported,held.control,repeat,
       PlanetHunterPolicy.passesVeto(av.oddEvenSigmaDiff,av.secondarySnr),
       PlanetHunterPolicy.passesVeto(bv.oddEvenSigmaDiff,bv.secondarySnr),thirdAliasConflict(a,b,t,p,h,d,1)).joinToString("\t"))
 }
}
