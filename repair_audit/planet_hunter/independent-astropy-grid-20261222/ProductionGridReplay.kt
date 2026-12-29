package com.synthesis.engine.xilon
import java.io.File
import java.security.MessageDigest
import com.synthesis.data.remote.api.MastPortalApi
import java.lang.reflect.Proxy
import okhttp3.OkHttpClient
fun main(args:Array<String>){
 val base=File(args[0]); val manifest=File(args[1]).readLines().drop(1).map{it.split('\t')}
 val out=File(args[2]); val engine=TessFitsLightCurveEngine(
  Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,arrayOf(MastPortalApi::class.java)){_,_,_->error("No network")} as MastPortalApi,
  OkHttpClient())
 val proposed = if(args.size>3) File(args[3]).readLines().drop(1).map{it.split('\t')}.groupBy{it[0]} else emptyMap()
 for(r in manifest){
  val tic=r[0]; val data=ArrayList<List<RawFitsCadence>>()
  try {
  for(i in 0..1){
   if(r[i+3].isBlank()) break
   val f=File(base,r[3+i]); val checksum=MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}
   check(checksum==r[5+i])
   val p=requireNotNull(engine.parseTessFitsLightCurve(f))
   check(p.headerTicId?.trim()?.toLongOrNull()==tic.toLong()&&p.sector==r[1+i].toInt()&&matchesTessCadence(p.nativeCadenceSeconds,120)&&
      p.fluxColumnName=="PDCSAP_FLUX"&&p.qualityFlagStatus=="FILTERED_QUALITY_ZERO"&&p.fluxErrors!=null&&p.fluxErrors.all{it.isFinite()&&it>0.0})
   val rows=engine.detrendLightCurve(p.times,p.fluxes,p.fluxErrors,true,true)
   check(rows.isNotEmpty())
   data+=rows
  }
  val a=data[0];val b=data.getOrNull(1)
  if(args.size>3){
   b?.let { rows -> File(out,"$tic.heldout-cadences.tsv").printWriter().use { w ->
    for(x in rows) w.println("${x.btjd}\t${x.detrendedFlux}\t${x.fluxError}")
   } }
   for(row in proposed[tic].orEmpty()){
    val p=row[2].toDouble();val t=row[3].toDouble();val dur=row[4].toDouble();val depth=row[5].toDouble()
    val av=engine.computeOddEvenAndSecondary(a,p,t,dur*24);val bv=b?.let{engine.computeOddEvenAndSecondary(it,p,t,dur*24)}
    val held=b?.let{predictSector(it,t,p,dur*24,depth)}
    val repeat=held?.let{HunterResiduals.passesRepeat(1,it)}
    println(listOf(tic,row[1],held?.status,held?.covered,held?.supported,held?.control,repeat,
       av.oddEvenSigmaDiff,av.secondarySnr,bv?.oddEvenSigmaDiff,bv?.secondarySnr,
       PlanetHunterPolicy.passesVeto(av.oddEvenSigmaDiff,av.secondarySnr),
       bv?.let{PlanetHunterPolicy.passesVeto(it.oddEvenSigmaDiff,it.secondarySnr)},
       b?.let{thirdAliasConflict(a,it,t,p,dur*24,depth,1)}).joinToString("\t"))
   }
   continue
  }
  val span=a.last().btjd-a.first().btjd
  val w=requireNotNull(HunterResiduals.periodWindow(span,b?.let{it.last().btjd-it.first().btjd}?:span,1))
  val search=engine.runBoxLeastSquares(a,w.minimum,w.maximum,w.gridPoints)
  val box=search.diagnosticBox
  File(out,"$tic.tsv").printWriter().use{p->for(x in a)p.println("${x.btjd}\t${x.detrendedFlux}\t${x.fluxError}")}
  val periods=search.periodogram.map{it.periodDays}.distinct()
  File(out,"$tic.periods").writeText(periods.joinToString("\n")+"\n")
  val fits=AstropyBls.evaluate(a,periods);check(fits.size==periods.size)
  val best=fits.maxByOrNull{it.likelihood}
  println(listOf(tic,a.size,b?.size,w.minimum,w.maximum,w.gridPoints,
      box?.periodDays,box?.epochBtjd,box?.durationHours?.div(24),box?.depthPpm?.div(1e6),search.uncensoredSde,
      best?.period,best?.epoch,best?.durationDays,best?.depth,best?.error,best?.likelihood,best?.snr).joinToString("\t"))
  } catch(e: Exception){System.err.println("UNAVAILABLE\t$tic\t${e.javaClass.simpleName}\t${e.message}")}
 }
}
