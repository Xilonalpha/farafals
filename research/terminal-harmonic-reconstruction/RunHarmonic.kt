package com.synthesis.engine.xilon
import java.io.DataInputStream
import java.io.FileInputStream
fun main(args:Array<String>){
 val all=mutableListOf<HunterFixedBoxHarmonicReview.Measurement>()
 DataInputStream(FileInputStream(args.single())).use { r ->
  require(r.readInt()==2)
  repeat(2) {
   val side=r.readUnsignedByte().toChar();val n=r.readInt();val p=r.readDouble();val e=r.readDouble();val d=r.readDouble()
   val t=DoubleArray(n);val f=DoubleArray(n);val s=DoubleArray(n)
   for(i in 0 until n){t[i]=r.readDouble();f[i]=r.readDouble();s[i]=r.readDouble()}
   val q=checkNotNull(HunterFixedBoxHarmonicReview.fit(t,f,s,p,e,d));all.add(q)
   println(listOf(side,q.rows,q.inTransitRows,q.boxDepthPpm,q.boxConditionalWhiteErrorPpm,q.harmonicAmplitudePpm,q.harmonicMinusBoxWhiteLogLikelihood).joinToString("\t"))
  }
  require(r.read()==-1)
 }
 println(HunterFixedBoxHarmonicReview.groupReview(listOf(all[0]),listOf(all[1])))
}
