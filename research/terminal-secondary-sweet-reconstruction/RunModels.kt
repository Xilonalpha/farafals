package com.synthesis.engine.xilon
import java.io.DataInputStream
import java.io.FileInputStream
fun main(args:Array<String>){
 val raw=linkedMapOf<Char,Pair<DoubleArray,DoubleArray>>()
 val series=linkedMapOf<Char,List<RawFitsCadence>>()
 DataInputStream(FileInputStream(args.single())).use { r ->
  require(r.readInt()==2)
  repeat(2){
   val side=r.readUnsignedByte().toChar();val n=r.readInt();val t=DoubleArray(n);val f=DoubleArray(n);val rows=ArrayList<RawFitsCadence>(n)
   for(i in 0 until n){t[i]=r.readDouble();f[i]=r.readDouble();val e=r.readDouble();val y=r.readDouble();val de=r.readDouble();rows.add(RawFitsCadence(t[i],f[i],y,de,e))}
   raw[side]=t to f;series[side]=rows
  }
  val count=r.readInt();require(count==2)
  repeat(count){i->
   val p=r.readDouble();val e=r.readDouble();val h=r.readDouble()
   val shift=checkNotNull(HunterSecondaryModelShift.evaluate(series.getValue('A'),series.getValue('B'),e,p,h))
   for((side,m)in listOf("A" to shift.discovery,"B_fixedASecondaryPhase" to checkNotNull(shift.validation)))
    println(listOf(i,"SHIFT",side,m.phase,m.depth*1e6,m.conditionalError*1e6,m.inside,m.outside).joinToString("\t"))
   for(side in "AB"){
    val(t,f)=raw.getValue(side);val fits=checkNotNull(HunterSweetReview.fit(t,f,p,e,h/24))
    for((j,m)in fits.withIndex())println(listOf(i,"SWEET",side,j,m.nominalPeriodDays,m.effectiveFitPeriodDays,m.amplitudePpm,m.residualScaleErrorPpm,m.nominalAmplitudeRatio,m.usedRows).joinToString("\t"))
   }
  }
  require(r.read()==-1)
 }
}
