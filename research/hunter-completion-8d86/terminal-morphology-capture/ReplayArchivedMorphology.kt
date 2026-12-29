package com.synthesis.service.worker
import com.synthesis.engine.xilon.*
import java.io.*
import java.security.MessageDigest
import org.json.JSONObject

fun main(args:Array<String>){
 val digest=MessageDigest.getInstance("SHA-256")
 val engine=TessFitsLightCurveEngine()
 val original=OriginalMorphology()
 var total=0;var estimable=0;var oddEven=0;var secondary=0;var vetoPass=0
 var singleton=0;var noSecondary=0;var noOddEven=0
 fun evaluate(rows:List<RawFitsCadence>,p:Double,t:Double,h:Double) {
   val old=original.computeOddEvenAndSecondary(rows,p,t,h)
   var receipt:TessFitsLightCurveEngine.MorphologyOperands?=null
   val result=engine.computeOddEvenAndSecondary(rows,p,t,h){check(receipt==null);receipt=it}
   fun bits(values:List<Double?>)=values.map{it?.toRawBits()}
   check(bits(listOf(old.oddDepthPpm,old.evenDepthPpm,old.oddEvenSigmaDiff,old.secondaryDepthPpm,old.secondarySnr,old.secondaryErrorPpm))==
      bits(listOf(result.oddDepthPpm,result.evenDepthPpm,result.oddEvenSigmaDiff,result.secondaryDepthPpm,result.secondarySnr,result.secondaryErrorPpm)))
   val evidence=morphologyOperandsReceipt(checkNotNull(receipt),result)
   check(validMorphologyOperandsReceipt(evidence));digest.update(evidence.toString().toByteArray(Charsets.UTF_8))
   if(receipt!!.status=="PARTITION_AND_ESTIMATES_RETURNED")estimable++
   if(result.oddEvenSigmaDiff!=null)oddEven++ else noOddEven++
   if(result.secondarySnr!=null)secondary++ else noSecondary++
   if(evidence.getBoolean("vetoPass"))vetoPass++
   for(g in listOf(receipt!!.odd,receipt!!.even,receipt!!.secondary))if(g!=null)singleton+=g.groups-g.eligibleEvents
   println(evidence)
   total++
 }
 DataInputStream(BufferedInputStream(FileInputStream(args[0]))).use { d ->
  check(d.readInt()==0x47574231);check(d.readInt()==28918)
  val rows=List(28918){val t=d.readDouble();val y=d.readDouble();val e=d.readDouble();RawFitsCadence(t,y,y,e)}
  check(d.readInt()==66)
  repeat(66){
   val p=d.readDouble();val t=d.readDouble();val h=d.readDouble();d.readDouble()
   evaluate(rows,p,t,h)
   repeat(4){
    check(d.readInt()==it*25);val covered=d.readInt();d.readInt()
    repeat(covered){d.readLong();d.readInt();d.readDouble();d.readDouble();d.readBoolean()}
   }
  }
  check(d.read()==-1)
 }
 DataInputStream(BufferedInputStream(FileInputStream(args[1]))).use { d ->
  check(d.readInt()==0x44474331);val sets=List(d.readInt()){
   d.readLong();val pass=d.readInt();check(pass in 1..2)
   List(d.readInt()){val t=d.readDouble();val y=d.readDouble();val e=d.readDouble();val raw=d.readDouble();val err=d.readDouble();RawFitsCadence(t,raw,y,e,err)}
  }
  check(sets.size==4);check(d.readInt()==12)
  repeat(12){val rows=sets[d.readInt()];d.readInt();d.readBoolean();val p=d.readDouble();val t=d.readDouble();val h=d.readDouble()
   d.readDouble();d.readUTF();d.readInt();d.readInt();d.readInt();evaluate(rows,p,t,h)}
  check(d.read()==-1)
 }
 System.err.println("ARCHIVED_MORPHOLOGY_COUNTERFACTUAL clocks=$total partitioned=$estimable oddEven=$oddEven secondary=$secondary noOddEven=$noOddEven noSecondary=$noSecondary singletonWindows=$singleton vetoPass=$vetoPass digest="+digest.digest().joinToString(""){"%02x".format(it)})
}
