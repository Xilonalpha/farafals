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
 val d=r.h/24;val exp=0.02043359821692;var sxx=0.0;var sxy=0.0;var sx2=0.0;var sxy2=0.0;var ootSSE=0.0;var ootN=0;var lagNumer=0.0;var lagDen=0.0;var nNear=0;var sumOverlap=0.0;var timeMin=Double.POSITIVE_INFINITY;var timeMax=Double.NEGATIVE_INFINITY;val event=HashMap<Long,Int>();val expected=HashSet<Long>();var maxErr=0.0
 for(group in rows){val x=group.map{v->val k=round((v.btjd-r.t)/r.p);val dt=v.btjd-r.t-k*r.p;val xx=overlap(dt,d,exp);if(xx>0){nNear++;sumOverlap+=xx;event[k.toLong()]=(event[k.toLong()]?:0)+1};maxErr=max(maxErr,(abs(k)*r.pe+r.te));xx}
  val ws=group.map{1.0/it.fluxError!!.pow(2)};val sumW=ws.sum();val mx=x.indices.sumOf{ws[it]*x[it]}/sumW;val my=group.indices.sumOf{ws[it]*group[it].detrendedFlux}/sumW;val ux=x.average();val uy=group.map{it.detrendedFlux}.average();for(i in x.indices){val xx=x[i]-mx;val yy=group[i].detrendedFlux-my;sxx+=ws[i]*xx*xx;sxy+=ws[i]*xx*yy;sx2+=(x[i]-ux).pow(2);sxy2+=(x[i]-ux)*(group[i].detrendedFlux-uy)}
  val oot=group.indices.filter{x[it]==0.0};val base=oot.map{group[it].detrendedFlux}.average();for(i in oot){val z=group[i].detrendedFlux-base;ootSSE+=z*z;ootN++;if(i>0&&x[i-1]==0.0&&group[i].btjd-group[i-1].btjd<1.5*exp){lagNumer+=z*(group[i-1].detrendedFlux-base);lagDen+=z*z}}
  val k0=ceil((group.first().btjd-r.t)/r.p).toLong();val k1=floor((group.last().btjd-r.t)/r.p).toLong();if(k1>=k0)for(k in k0..k1)expected.add(k);timeMin=min(timeMin,group.first().btjd);timeMax=max(timeMax,group.last().btjd)
 }
 val rms=sqrt(ootSSE/(ootN-rows.size));val de=if(sxx>0)-sxy/sxx else Double.NaN;val err=if(sxx>0)1/sqrt(sxx) else Double.NaN;val ude=if(sx2>0)-sxy2/sx2 else Double.NaN;val uerr=if(sx2>0)rms/sqrt(sx2) else Double.NaN
 return listOf(rows.sumOf{it.size},timeMin,timeMax,expected.size,event.size,event.values.count{it>=2},nNear,sumOverlap,(maxErr*1440).takeIf{it.isFinite()},d*1440,rms*1e6,lagNumer/lagDen,de*1e6,err*1e6,de/err,r.dep/(err*1e6),ude*1e6,uerr*1e6,ude/uerr,r.dep/(uerr*1e6))
}
fun main(args:Array<String>){val side=args[0];val engine=Engine();val rows=File("$side-decoded.tsv").readLines().map{it.split('\t')}.groupBy{it[0]};val fits=File("matched-A.tsv").readLines().drop(1).map{it.split('\t')}
 fun load(r:List<String>):List<RawFitsCadence>{check(r.size==15);val p=File("fits",r[3]+".tsv");check(MessageDigest.getInstance("SHA-256").digest(p.readBytes()).joinToString(""){"%02x".format(it)}==r[12]);val m=p.readLines().map{it.split('\t').map(String::toDouble)};check(m.size==r[7].toInt());return engine.detrendLightCurve(DoubleArray(m.size){m[it][0]},DoubleArray(m.size){m[it][1]},DoubleArray(m.size){m[it][2]},true,true)}
 for(x in fits){val kic=x[0];val g=rows[kic]!!.map(::load);val r=Ref(x[1],x[2],"FIXED_A_FIT_TDB",x[3].toDouble(),x[4].toDouble(),x[5].toDouble(),x[6].toDouble(),Double.NaN,Double.NaN,Double.NaN);for(phase in listOf(0.0,0.25,0.5,0.75)){val shifted=r.copy(t=r.t+phase*r.p);println((listOf("FIXED_A_PHASE_CONTROL",kic,r.name,r.source,side,phase,r.p,shifted.t,r.h,r.dep)+template(g,shifted)).joinToString("\t"))}}
}
