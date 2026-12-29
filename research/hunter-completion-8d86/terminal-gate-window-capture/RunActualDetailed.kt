package com.synthesis.service.worker
import com.synthesis.engine.xilon.*
import java.io.*
import java.security.MessageDigest
import kotlin.math.*
fun main(args:Array<String>){
 val digest=MessageDigest.getInstance("SHA-256")
 var count=0;var events=0
 DataInputStream(BufferedInputStream(FileInputStream(args.single()))).use { d ->
  check(d.readInt()==0x47574231);val n=d.readInt();check(n==28918)
  val rows=List(n){val t=d.readDouble();val y=d.readDouble();val e=d.readDouble();RawFitsCadence(t,y,y,e)}
  val m=d.readInt();check(m==66)
  repeat(m){
   val period=d.readDouble();val epoch=d.readDouble();val hours=d.readDouble();val depth=d.readDouble()/1e6
   val cap=HunterFixedBGateCapture();val actual=linkedMapOf<Int,MutableList<HunterGateWindowMeasurement>>()
   val x=predictSector(rows,epoch,period,hours,depth){phase,e->cap.retain(phase,e);actual.getOrPut(phase){mutableListOf()}.add(e)}
   val baseline=predictSector(rows,epoch,period,hours,depth)
   check(x==baseline)
   for(i in 0..3){
    val p=d.readInt();check(p==i*25);val covered=d.readInt();val hits=d.readInt()
    val control=x.controls.singleOrNull{it.percent==p}
    check((if(p==0)x.covered else control?.covered?:0)==covered)
    check((if(p==0)x.supported else control?.hits?:0)==hits)
    val map=actual[p].orEmpty().filter{it.rows>=2}.associateBy{it.cycle}
    check(map.size==covered)
    repeat(covered){
     val cyc=d.readLong();val k=d.readInt();val deficit=d.readDouble();val threshold=d.readDouble();val hit=d.readBoolean()
     val e=checkNotNull(map[cyc]);check(e.rows==k && e.supported==hit)
     check(abs(e.deficit-deficit)<=1e-9*maxOf(1.0,abs(deficit)))
     check(abs(3*sqrt(e.variance*e.inflation)-threshold)<=1e-9*maxOf(1.0,abs(threshold)))
     events++
    }
   }
   val json=cap.receipt(x);check(!json.getBoolean("calibrationEligible")&&json.isNull("completeFamilyStatistic"))
   for(i in 0..3) {
    val p=json.getJSONArray("phases").getJSONObject(i)
    val st=p.getString("status")
    if(st=="ACTUAL_GATE_OPERANDS_DIGEST") {
      fun bits(k:String)=if(p.isNull(k))"NULL" else java.lang.Long.toUnsignedString(p.getDouble(k).toRawBits(),16).padStart(16,'0')
      println(listOf(count,i*25,st,p.getInt("gateCovered"),p.getInt("gateSupported"),
        p.getInt("allEventsIncludingSingletons"),p.getInt("finiteConditionalRatios"),p.getString("operandsSha256"),
        bits("maxSignedDeficitOverConditionalScale"),bits("minSignedDeficitOverConditionalScale")).joinToString("\t"))
    } else println(listOf(count,i*25,st).joinToString("\t"))
   }
   digest.update(json.toString().toByteArray(Charsets.UTF_8));count++
  }
  check(d.read()==-1)
 }
 val empty=HunterFixedBGateCapture();val invalid=predictSector(emptyList(),0.0,1.0,1.0,.001,empty::retain)
 val r=empty.receipt(invalid);check((0..3).all{r.getJSONArray("phases").getJSONObject(it).getString("status")=="UNAVAILABLE_NO_GATE_OPERANDS"})
 println("ACTUAL_EXTRACTED_KOTLIN "+count+" clocks "+events+" covered event operands and original counts PASS; receipt digest "+digest.digest().joinToString(""){"%02x".format(it)})
}
