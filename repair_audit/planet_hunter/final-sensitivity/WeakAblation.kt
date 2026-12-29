package com.synthesis.engine.xilon
import java.io.File
import kotlin.math.*
fun main(args:Array<String>){
 val e=Engine();val root=File(args[0]);val manifest=File(args[1]).readLines().drop(1).map{it.split('\t')}.filter{it[2]=="A"}.associateBy{it[0]}; val r=File(args[2]).readLines().drop(1).map{it.split('\t')}
 fun emit(vararg a:Any?)=println(a.joinToString("\t"){it?.toString()?:"NA"})
 emit("planet","trend","nA","refPeriod","refDepth","refDurH","maxWidthH","phaseBinMin","globalP","globalSR","knownP_SR","fineP","fineSR","lag1corr","rms2m_ppm","rms10m_ppm","rms120m_ppm")
 fun sd(x:List<Double>):Double {val m=x.average();return sqrt(x.sumOf{(it-m).pow(2)}/x.size)}
 for(row in r){val m=manifest.getValue(row[0]); val c=requireNotNull(e.parseTessFitsLightCurve(File(root,m[4]))); val p=row[2].toDouble();val d=row[4].toDouble();
  for(trend in listOf(false,true)) {val a=e.detrendLightCurve(c.times,c.fluxes,c.fluxErrors,true,trend);val bfile=File(root,m[4].replace("xxx","xxx"));val span=a.last().btjd-a.first().btjd;val max=span/2
   val global=e.runBoxLeastSquares(a,.6,max);val fixed=requireNotNull(e.scanBoxLeastSquares(a,p,p,fixedTrialOnly=true));val fine=e.runBoxLeastSquares(a,p*.99,p*1.01,4096);val v=a.map{it.detrendedFlux};val mean=v.average();val pairs=a.zipWithNext().filter{(x,y)->y.btjd-x.btjd<.002};val cov=pairs.sumOf{(x,y)->(x.detrendedFlux-mean)*(y.detrendedFlux-mean)};val var1=pairs.sumOf{(x,y)->(x.detrendedFlux-mean).pow(2)};fun rmsBin(k:Int):Double {val g=mutableListOf<Double>();var i=0;while(i+k<=a.size){val part=a.subList(i,i+k);if(part.last().btjd-part.first().btjd<k*120.0/86400*1.1){g.add(part.map{it.detrendedFlux}.average());i+=k}else i++};return sd(g)*1e6}
   emit(row[1],if(trend)"CORRECTED" else "OLD_NATIVE",a.size,p,row[3],d,p*24*25/256,p*1440/256,global.diagnosticBox?.periodDays,global.maximumSignalResidue,fixed.maximumSignalResidue,fine.diagnosticBox?.periodDays,fine.maximumSignalResidue,cov/var1,sd(v)*1e6,rmsBin(5),rmsBin(60))
  }
 }
}
