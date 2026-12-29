package com.synthesis.engine.xilon
import java.io.File
import com.synthesis.data.remote.api.MastPortalApi
import java.lang.reflect.Proxy
import okhttp3.OkHttpClient
import java.security.MessageDigest
fun main(args:Array<String>){
 val dir=File(args[0]); val rows=File(args[1]).readLines().drop(1).map{it.split('\t')}; val e=TessFitsLightCurveEngine(Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,arrayOf(MastPortalApi::class.java)){_,_,_->error("No network")} as MastPortalApi, OkHttpClient()); val mode=args[2]
 require(mode=="LIGHTKURVE" || mode=="KOTLIN")
 fun emit(vararg a:Any?)=println(a.joinToString("\t"){it?.toString()?:"NA"})
 emit("tic","arm","nA","nB","min","max","peakP","fitP","epoch","depth","duration","SDE","Aevents","A_gate","A_veto","Bstatus","Bsupport","Bcovered","Bcontrol","B_repeat","B_veto","numerical_pass")
 for(r in rows){ val tic=r[1];try{
   fun read(i:Int):List<RawFitsCadence>{
     if(mode=="LIGHTKURVE") return File(dir,"${r[0]}-${if(i==0)"A" else "B"}.tsv").useLines{lines->lines.map{it.split('\t').map(String::toDouble)}.map{RawFitsCadence(it[0],it[1],it[2],it[3])}.toList()}
     val file=File(r[4+i]);check(MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString(""){"%02x".format(it)}==r[6+i])
     val c=checkNotNull(e.parseTessFitsLightCurve(file));check(c.headerTicId?.trim()?.toLongOrNull()==tic.toLong()&&c.sector==r[2+i].toInt()&&matchesTessCadence(c.nativeCadenceSeconds,120)&&c.fluxColumnName=="PDCSAP_FLUX"&&c.qualityFlagStatus=="FILTERED_QUALITY_ZERO"&&c.fluxUncertaintyStatus=="COMPLETE"&&c.times.size in 1200..50000)
     return e.detrendLightCurve(c.times,c.fluxes,c.fluxErrors,true,true)
   }
   val a=read(0);val b=read(1); require(a.last().btjd<b.first().btjd)
  val aSpan=a.last().btjd-a.first().btjd;val bSpan=b.last().btjd-b.first().btjd
  fun scan(arm:String,x:List<RawFitsCadence>,y:List<RawFitsCadence>,min:Double,max:Double,grid:Int?){
   val z=e.runBoxLeastSquares(x,min,max,grid);val p=z.diagnosticBox;val f=z.takeIf{it.isSignificant};val g=z.isSignificant&&z.weightingMode=="WEIGHTED_FLUX_ERR"&&z.distinctTransitEpochsCount>=3&&z.sde.isFinite()&&z.sde>=6&&z.transitDepthPpm.isFinite()&&HunterResiduals.depthGate(z.transitDepthPpm)==HunterResiduals.DepthGate.WITHIN&&z.bestPeriodDays.isFinite()&&z.bestPeriodDays in min..max&&z.bestEpochBtjd.isFinite()&&z.transitDurationHours>0&&z.transitDurationHours<6*z.bestPeriodDays
   val aV=p?.let{e.computeOddEvenAndSecondary(x,it.periodDays,it.epochBtjd,it.durationHours)}?.let{PlanetHunterPolicy.passesVeto(it.oddEvenSigmaDiff,it.secondarySnr)};val h=p?.let{predictSector(y,it.epochBtjd,it.periodDays,it.durationHours,it.depthPpm/1e6)};val repeat=h?.let{HunterResiduals.passesRepeat(1,it)};val bV=p?.let{e.computeOddEvenAndSecondary(y,it.periodDays,it.epochBtjd,it.durationHours)}?.let{PlanetHunterPolicy.passesVeto(it.oddEvenSigmaDiff,it.secondarySnr)}
   emit(tic,arm,x.size,y.size,min,max,p?.periodDays?:z.periodogram.firstOrNull()?.periodDays,f?.bestPeriodDays,p?.epochBtjd,p?.depthPpm,p?.durationHours,z.uncensoredSde,z.distinctTransitEpochsCount,g,aV,h?.status,h?.supported,h?.covered,h?.control,repeat,bV,g&&aV==true&&repeat==true&&bV==true)
  }
  for((arm,w) in listOf("STANDARD" to HunterResiduals.periodWindow(aSpan,bSpan,1),"SHORT_REVIEW" to HunterResiduals.periodWindow(aSpan,bSpan,1,true),"ULTRA_REVIEW" to HunterResiduals.ultraWindow(aSpan,bSpan,1))){if(w!=null)scan(arm,a,b,w.minimum,w.maximum,w.gridPoints)}
 }catch(x:Exception){emit(tic,"ERROR",x.javaClass.simpleName,x.message)}}
}
