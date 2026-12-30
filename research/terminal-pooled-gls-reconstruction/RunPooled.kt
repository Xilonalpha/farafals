package com.synthesis.engine.xilon
import java.io.DataInputStream
import java.io.FileInputStream
fun main(args:Array<String>){
 val rows=linkedMapOf<Pair<Int,Char>,List<RawFitsCadence>>()
 DataInputStream(FileInputStream(args.single())).use { r ->
  require(r.readInt()==2)
  repeat(2){
   val di=r.readInt()
   repeat(2){
    val side=r.readUnsignedByte().toChar();val n=r.readInt()
    rows[di to side]=List(n){val t=r.readDouble();val y=r.readDouble();val e=r.readDouble();RawFitsCadence(t,1+y,y,e)}
   }
  }
  require(r.readInt()==6)
  repeat(6){
   val i=r.readInt();val di=r.readInt();val p=r.readDouble();val e=r.readDouble();val h=r.readDouble()
   for(side in "AB"){
    val a=checkNotNull(HunterCorrelatedTransitDiagnostic.fixedPhaseSensitivity(rows.getValue(di to side),p,e,h,120.0/86400))
    require(a.size==12)
    for((j,x) in a.withIndex()){
      val f=checkNotNull(x.fit)
      println(listOf(i,side,j,x.model,x.phase,x.noise.amplitude*1e6,x.noise.correlationDays,x.coveredWindows,
         f.secondaryDepth*1e6,f.secondaryConditionalError*1e6,f.rows).joinToString("\t"))
    }
   }
  }
  require(r.read()==-1)
 }
}
