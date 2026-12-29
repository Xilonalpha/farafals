package com.synthesis.engine.xilon
import java.io.File
import java.security.MessageDigest
fun main(args:Array<String>){
 val base=File(args[0]); val manifest=File(args[1]).readLines().drop(1).map{it.split('\t')}
 val out=File(args[2]); val engine=Engine()
 val proposed = if(args.size>3) File(args[3]).readLines().drop(1).map{it.split('\t')}.groupBy{it[0]} else emptyMap()
 fun rows(r:List<String>,i:Int,wotan:Boolean):Pair<List<RawFitsCadence>,Int>{
  val tic=r[0]; val f=File(base,r[3+i]); val checksum=MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}
  check(checksum==r[5+i])
  val parsed=requireNotNull(engine.parseTessFitsLightCurve(f))
  val p=requireNotNull(parsed.measuredRows())
  check(p.headerTicId?.trim()?.toLongOrNull()==tic.toLong()&&p.sector==r[1+i].toInt()&&matchesTessCadence(p.nativeCadenceSeconds,120)&&
      p.fluxColumnName=="PDCSAP_FLUX"&&p.qualityFlagStatus=="FILTERED_QUALITY_ZERO"&&p.fluxErrors!=null)
  val result=if(wotan) requireNotNull(HunterWotanReviewInput(Triple(p.times,p.fluxes,checkNotNull(p.fluxErrors))).flatten {})
    else engine.detrendLightCurve(p.times,p.fluxes,p.fluxErrors,true,true)
  check(result.isNotEmpty());return result to (parsed.times.size-p.times.size)
 }
 for(r in manifest){
  val tic=r[0]
  try{
   val (a,excluded)=rows(r,0,false)
   val (origA,_)=rows(r,0,false)
   val minimum=r[10].toDouble();val maximum=r[11].toDouble();val n=r[12].toInt()
   if(args.size>3){
    val (b,excludedB)=rows(r,1,false); check(a.last().btjd<b.first().btjd)
    for(row in proposed[tic].orEmpty()){
      val p=row[2].toDouble();val t=row[3].toDouble();val dur=row[4].toDouble();val depth=row[5].toDouble()
      val av=engine.computeOddEvenAndSecondary(a,p,t,dur*24);val ov=engine.computeOddEvenAndSecondary(origA,p,t,dur*24)
      val bv=engine.computeOddEvenAndSecondary(b,p,t,dur*24)
      val held=predictSector(b,t,p,dur*24,depth)
      val repeat=HunterResiduals.passesRepeat(1,held)
      println(listOf(tic,row[1],held.status,held.covered,held.supported,held.control,repeat,
       av.oddEvenSigmaDiff,av.secondarySnr,bv.oddEvenSigmaDiff,bv.secondarySnr,
       PlanetHunterPolicy.passesVeto(av.oddEvenSigmaDiff,av.secondarySnr),
       PlanetHunterPolicy.passesVeto(bv.oddEvenSigmaDiff,bv.secondarySnr),
       thirdAliasConflict(a,b,t,p,dur*24,depth,1),
       PlanetHunterPolicy.passesVeto(ov.oddEvenSigmaDiff,ov.secondarySnr),
       excluded,excludedB,origA.size==a.size&&origA.indices.all{origA[it].btjd==a[it].btjd}).joinToString("\t"))
    }
    continue
   }
   val search=engine.runBoxLeastSquares(a,minimum,maximum,n)
   val box=search.diagnosticBox
   File(out,"$tic.tsv").printWriter().use{p->for(x in a)p.println("${x.btjd}\t${x.detrendedFlux}\t${x.fluxError}")}
   println(listOf(tic,a.size,excluded,minimum,maximum,n,box?.periodDays,box?.epochBtjd,box?.durationHours?.div(24),box?.depthPpm?.div(1e6),search.uncensoredSde,search.isSignificant,search.distinctTransitEpochsCount,search.weightingMode).joinToString("\t"))
  }catch(e:Exception){System.err.println("UNAVAILABLE\t$tic\t${e.javaClass.simpleName}\t${e.message}")}
 }
}
