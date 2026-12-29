package com.synthesis.engine.xilon
import java.io.File
import java.security.MessageDigest
import kotlin.math.*
private class MemSpectrum: Engine.BlsSpectrum {
 val scores=ArrayList<Double>(); override val count get()=scores.size
 override var peak=Engine.BlsPeak(-1,0.0,0,1,0.0);override fun append(score:Double){scores.add(score)};override fun commit(count:Int,peak:Engine.BlsPeak){check(count==scores.size);this.peak=peak};override fun replay(accept:(Double)->Unit){scores.forEach(accept)}
}
private data class Ref(val name:String,val source:String,val frame:String,val p:Double,val t:Double,val h:Double,val dep:Double,val pe:Double,val te:Double,val he:Double)
private fun overlap(dt:Double,d:Double,exp:Double)=max(0.0,min(dt+exp/2,d/2)-max(dt-exp/2,-d/2))/exp
private fun template(rows:List<List<RawFitsCadence>>,r:Ref):List<Any?> {
 val d=r.h/24;val exp=120.0/86400;var sxx=0.0;var sxy=0.0;var sx2=0.0;var sxy2=0.0;var ootSSE=0.0;var ootN=0;var lagNumer=0.0;var lagDen=0.0;var nNear=0;var sumOverlap=0.0;var timeMin=Double.POSITIVE_INFINITY;var timeMax=Double.NEGATIVE_INFINITY;val event=HashMap<Long,Int>();val expected=HashSet<Long>();var maxErr=0.0
 for(group in rows){val x=group.map{v->val k=round((v.btjd-r.t)/r.p);val dt=v.btjd-r.t-k*r.p;val xx=overlap(dt,d,exp);if(xx>0){nNear++;sumOverlap+=xx;event[k.toLong()]=(event[k.toLong()]?:0)+1};maxErr=max(maxErr,(abs(k)*r.pe+r.te));xx}
  val ws=group.map{1.0/it.fluxError!!.pow(2)};val sumW=ws.sum();val mx=x.indices.sumOf{ws[it]*x[it]}/sumW;val my=group.indices.sumOf{ws[it]*group[it].detrendedFlux}/sumW;val ux=x.average();val uy=group.map{it.detrendedFlux}.average();for(i in x.indices){val xx=x[i]-mx;val yy=group[i].detrendedFlux-my;sxx+=ws[i]*xx*xx;sxy+=ws[i]*xx*yy;sx2+=(x[i]-ux).pow(2);sxy2+=(x[i]-ux)*(group[i].detrendedFlux-uy)}
  val oot=group.indices.filter{x[it]==0.0};val base=oot.map{group[it].detrendedFlux}.average();for(i in oot){val z=group[i].detrendedFlux-base;ootSSE+=z*z;ootN++;if(i>0&&x[i-1]==0.0&&group[i].btjd-group[i-1].btjd<1.5*exp){lagNumer+=z*(group[i-1].detrendedFlux-base);lagDen+=z*z}}
  val k0=ceil((group.first().btjd-r.t)/r.p).toLong();val k1=floor((group.last().btjd-r.t)/r.p).toLong();if(k1>=k0)for(k in k0..k1)expected.add(k);timeMin=min(timeMin,group.first().btjd);timeMax=max(timeMax,group.last().btjd)
 }
 val rms=sqrt(ootSSE/(ootN-rows.size));val de=if(sxx>0)-sxy/sxx else Double.NaN;val err=if(sxx>0)1/sqrt(sxx) else Double.NaN;val ude=if(sx2>0)-sxy2/sx2 else Double.NaN;val uerr=if(sx2>0)rms/sqrt(sx2) else Double.NaN
 return listOf(rows.sumOf{it.size},timeMin,timeMax,expected.size,event.size,event.values.count{it>=2},nNear,sumOverlap,maxErr*1440,d*1440,rms*1e6,lagNumer/lagDen,de*1e6,err*1e6,de/err,r.dep/(err*1e6),ude*1e6,uerr*1e6,ude/uerr,r.dep/(uerr*1e6))
}
fun main(args:Array<String>){val host=args[0];val engine=Engine();val refs=File("forced/timing.tsv").readLines().drop(1).map{it.split('\t')}.filter{it[0]==host}.map{Ref(it[1],it[2],it[3],it[4].toDouble(),it[5].toDouble(),it[6].toDouble(),it[7].toDouble(),it[8].toDouble(),it[9].toDouble(),it[10].toDouble())}
 fun load(r:List<String>):List<RawFitsCadence>{val f=File("fits",r[3]);check(MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}==r[4]);val p=requireNotNull(requireNotNull(engine.parseTessFitsLightCurve(f)).measuredRows());check(p.headerTicId?.trim()?.toLongOrNull()==host.toLong()&&p.sector==r[2].toInt()&&matchesTessCadence(p.nativeCadenceSeconds,120)&&p.fluxColumnName=="PDCSAP_FLUX"&&p.qualityFlagStatus=="FILTERED_QUALITY_ZERO"&&p.fluxErrors!=null);return engine.detrendLightCurve(p.times,p.fluxes,p.fluxErrors,true,true)}
 val groupMap=listOf("A","B").associateWith{side->File("$side-receipts.tsv").readLines().map{it.split('\t')}.filter{it[0]==host}.map(::load)}
 for((side,groups)in groupMap)for(n in listOf(1,2)){val rs=groups.take(n);val rows=rs.flatten();for(r in refs)println((listOf("TEMPLATE",host,r.name,r.source,r.frame,side,n,r.p,r.t,r.h,r.dep)+template(rs,r)).joinToString("\t"))
 if(side=="A"&&n==2){val span=rows.last().btjd-rows.first().btjd;val win=requireNotNull(HunterResiduals.periodWindow(span,span,1));val spec=MemSpectrum();val out=requireNotNull(engine.scanBoxLeastSquares(rows,win.minimum,win.maximum,win.gridPoints,spectrum=spec,collectShadowRegions=true,adaptiveRegions=true));val box=out.diagnosticBox;val frozen=File("nominees.tsv").readLines().map{it.split('\t')}.single{it[0]==host&&it[1]=="2"};check(box?.periodDays==frozen[8].toDouble());val logStep=(ln(win.maximum)-ln(win.minimum))/(win.gridPoints-1);fun periodAt(i:Int)=if(i==0)win.maximum else if(i==win.gridPoints-1)win.minimum else win.maximum*exp(-i*logStep)
 for(r in refs){val fixed=requireNotNull(engine.scanBoxLeastSquares(rows,r.p,r.p,fixedTrialOnly=true));val fscore=fixed.maximumSignalResidue?:Double.NaN;val idx=spec.scores.indices.minBy{abs(1.0/periodAt(it)-1.0/r.p)};val nearest=spec.scores[idx];println(listOf("RANK",host,r.name,r.source,r.p,win.minimum,win.maximum,win.gridPoints,box?.periodDays,out.maximumSignalResidue,fscore,1+spec.scores.count{it>fscore},periodAt(idx),nearest,1+spec.scores.count{it>nearest},fixed.diagnosticBox?.epochBtjd,fixed.diagnosticBox?.durationHours,fixed.diagnosticBox?.depthPpm, out.shadowRegionTrials.size).joinToString("\t"));}
 // Save complete A-only alternative nomination list prior to consulting B gate verdicts; retrospective, not independent holdout.
 for(p in out.shadowRegionTrials)println(listOf("ALT",host,p,engine.refitFixedBoxForReview(rows,p,{})?.let{it.epochBtjd.toString()+"\t"+it.durationHours+"\t"+it.depthPpm}).joinToString("\t"))
 }
 }
}
