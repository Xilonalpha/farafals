package com.synthesis.engine.xilon
import java.io.DataInputStream
import java.io.FileInputStream
fun main(args:Array<String>){
 val rows=linkedMapOf<Pair<Int,Char>,List<RawFitsCadence>>()
 DataInputStream(FileInputStream(args[0])).use { r ->
  require(r.readInt()==2)
  repeat(2){val di=r.readInt();repeat(2){val side=r.readUnsignedByte().toChar();val n=r.readInt();rows[di to side]=List(n){val t=r.readDouble();val y=r.readDouble();val e=r.readDouble();RawFitsCadence(t,1+y,y,e)}}}
  val prior=r.readInt();require(prior==6);repeat(prior){r.readInt();r.readInt();r.readDouble();r.readDouble();r.readDouble()};require(r.read()==-1)
 }
 DataInputStream(FileInputStream(args[1])).use {r->
  require(r.readInt()==2)
  repeat(2) {
   val i=r.readInt();val di=r.readInt();val p=r.readDouble();val e=r.readDouble();val h=r.readDouble();val d=r.readDouble()
   val amp=r.readDouble();val tau=r.readDouble();val jit=r.readDouble();val shift=r.readDouble()
   val a=rows.getValue(di to 'A');val b=rows.getValue(di to 'B')
   // Reconstruct original binary64 covariance from actual A (ppm receipt could round).
   val est=checkNotNull(HunterNoiseEstimator.estimate(a,p,e,h/24,120.0/86400))
   check(kotlin.math.abs(amp-est.noise.amplitude)<1e-18&&tau==est.noise.correlationDays&&kotlin.math.abs(jit-est.noise.jitter)<1e-18)
   val shapes=HunterConditionalReview.shapes(p,e,h,d)
   check(shapes.size==3)
   for(s in shapes){val m=s.model;println(listOf(i,"SHAPE",s.name,m.radiusRatio,m.impactParameter,m.u1,m.u2,m.aOverR).joinToString("\t"))}
   val values=HunterConditionalReview.fit(b,shapes,est.noise,120.0/86400,shift)
   for(v in values)for((name,fit)in listOf("primarySecondary" to v.primarySecondary,"evenOdd" to v.parity)){
    println(listOf(i,"FIT",v.shape,name,fit?.primaryDepth?.times(1e6),fit?.secondaryDepth?.times(1e6),fit?.primaryConditionalError?.times(1e6),fit?.secondaryConditionalError?.times(1e6),fit?.depthDifferenceConditionalError?.times(1e6),fit?.rows).joinToString("\t"))
   }
  };require(r.read()==-1)
 }
}
