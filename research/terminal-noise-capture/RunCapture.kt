package com.synthesis.engine.xilon
import java.io.DataInputStream
import java.io.FileInputStream
import java.io.FileOutputStream
fun main(args:Array<String>){
 val rows=linkedMapOf<Pair<Int,Char>,List<RawFitsCadence>>()
 DataInputStream(FileInputStream(args[0])).use { r ->
  require(r.readInt()==2)
  repeat(2){
   val di=r.readInt()
   repeat(2){
    val side=r.readUnsignedByte().toChar();val n=r.readInt()
    rows[di to side]=List(n){val t=r.readDouble();val y=r.readDouble();val e=r.readDouble();RawFitsCadence(t,1+y,y,e)}
   }
  }
  val prior=r.readInt();require(prior==6);repeat(prior){r.readInt();r.readInt();r.readDouble();r.readDouble();r.readDouble()}
  require(r.read()==-1)
 }
 DataInputStream(FileInputStream(args[1])).use { r ->
  require(r.readInt()==5)
  repeat(5){
   val i=r.readInt();val di=r.readInt();r.readInt();r.readInt()
   val p=r.readDouble();val e=r.readDouble();val h=r.readDouble();r.readDouble()
   val a=rows.getValue(di to 'A');val exposure=120.0/86400
   val orig=checkNotNull(HunterNoiseEstimator.estimate(a,p,e,h/24,exposure))
   FileOutputStream(args[2]+i+".bin").use { out ->
    val cap=HunterNoiseEstimator.ResearchCapture{out.write(it)}
    val found=HunterNoiseEstimator.estimateCaptured(a,p,e,h/24,exposure,cap)
    check(orig==found);val q=cap.receipt()
    println(listOf(i,q.status,q.inputSha256,q.rows,q.visited,q.finite,q.unavailable,q.orderedSha256,q.maximum,q.whiteMaximum,orig.noise.amplitude,orig.noise.correlationDays,orig.noise.jitter,orig.whiteNoise.jitter).joinToString("\t"))
   }
  }
  require(r.read()==-1)
 }
}
