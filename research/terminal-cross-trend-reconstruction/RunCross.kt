package com.synthesis.engine.xilon
import java.io.DataInputStream
import java.io.FileInputStream
fun main(args:Array<String>){
 val original=linkedMapOf<Char,List<RawFitsCadence>>()
 val reference=linkedMapOf<Char,List<RawFitsCadence>>()
 val wotan=linkedMapOf<Char,List<RawFitsCadence>>()
 DataInputStream(FileInputStream(args[0])).use { r ->
  require(r.readInt()==2)
  repeat(2){
   val side=r.readUnsignedByte().toChar();val n=r.readInt();val t=DoubleArray(n);val f=DoubleArray(n);val err=DoubleArray(n);val rows=ArrayList<RawFitsCadence>(n)
   for(i in 0 until n){t[i]=r.readDouble();f[i]=r.readDouble();err[i]=r.readDouble();val y=r.readDouble();val de=r.readDouble();rows.add(RawFitsCadence(t[i],f[i],y,de,err[i]))}
   original[side]=rows;reference[side]=checkNotNull(HunterReferenceTrend.flatten(t,f,err));wotan[side]=checkNotNull(HunterWotanReviewInput(Triple(t,f,err)).flatten{})
   for((label,seq)in listOf("ORIGINAL" to rows,"REFERENCE" to reference.getValue(side),"WOTAN" to wotan.getValue(side))){
    val md=java.security.MessageDigest.getInstance("SHA-256");val buf=java.nio.ByteBuffer.allocate(24)
    seq.forEach { x->buf.clear();buf.putLong(x.btjd.toRawBits()).putLong(x.detrendedFlux.toRawBits()).putLong(x.fluxError!!.toRawBits());md.update(buf.array()) }
    println(listOf("SERIES",side,label,seq.size,md.digest().joinToString(""){"%02x".format(it)}).joinToString("\t"))
    if(args.size>2)java.io.DataOutputStream(java.io.FileOutputStream(args[2]+"-"+side+"-"+label+".bin")).use { out->seq.forEach{x->out.writeDouble(x.btjd);out.writeDouble(x.detrendedFlux);out.writeDouble(x.fluxError!!)} }
   }
  }
  require(r.readInt()==2);repeat(2){r.readDouble();r.readDouble();r.readDouble()};require(r.read()==-1)
 }
 DataInputStream(FileInputStream(args[1])).use{r->require(r.readInt()==2);repeat(2){
  val idx=r.readInt();val p=r.readDouble();val e=r.readDouble();val h=r.readDouble();val depth=r.readDouble()
  for((label,alt)in listOf("REFERENCE" to reference,"WOTAN" to wotan)){
   var calls=0
   val result=checkNotNull(HunterCrossTrendReview.evaluate(original.getValue('A'),original.getValue('B'),alt.getValue('A'),alt.getValue('B'),e,p,h,depth){points->
    val x=OriginalMorphology().computeOddEvenAndSecondary(points,p,e,h);val pass=PlanetHunterPolicy.passesVeto(x.oddEvenSigmaDiff,x.secondarySnr)
    println(listOf("MORPH",idx,label,calls++,x.oddDepthPpm,x.evenDepthPpm,x.oddEvenSigmaDiff,x.secondaryDepthPpm,x.secondarySnr,pass).joinToString("\t"));pass
   });check(calls==4)
   for((name,v)in listOf("ORIGINAL" to result.original,"ALTERNATE" to result.alternate)){
    val c=v.holdout;println(listOf("VOTE",idx,label,name,v.aMorphology,v.bMorphology,c.status,c.supported,c.covered,c.control,c.hasControlCoverage,result.corroboratedReview).joinToString("\t"))
   }
  }
 };require(r.read()==-1)}
}
