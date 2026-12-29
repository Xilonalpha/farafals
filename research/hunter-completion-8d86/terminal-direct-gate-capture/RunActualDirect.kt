package com.synthesis.service.worker
import com.synthesis.engine.xilon.*
import java.io.*
import java.security.MessageDigest
fun main(args:Array<String>){
 val digest=MessageDigest.getInstance("SHA-256")
 var clocks=0;var visited=0;var phases=0;var events=0
 DataInputStream(BufferedInputStream(FileInputStream(args.single()))).use { d ->
  check(d.readInt()==0x44474331);val sets=List(d.readInt()){
   d.readLong();val pass=d.readInt();check(pass in 1..2)
   List(d.readInt()){val t=d.readDouble();val y=d.readDouble();val e=d.readDouble();val raw=d.readDouble();val err=d.readDouble();RawFitsCadence(t,raw,y,e,err)}
  }
  check(sets.size==4);val m=d.readInt();check(m==12)
  repeat(m){
   val idx=d.readInt();val mode=d.readInt();val eligible=d.readBoolean()
   val rows=sets[idx];val period=d.readDouble();val epoch=d.readDouble();val hours=d.readDouble();val depth=d.readDouble()/1e6
   val status=d.readUTF();val covered=d.readInt();val supported=d.readInt();val control=d.readInt()
   fun checkBaseline(x:SectorCheck){check(x.status==status && x.covered==covered&&x.supported==supported&&x.control==control)}
   fun collect(cap:HunterFixedBGateCapture,x:SectorCheck){
      val e=cap.receipt(x);digest.update(e.toString().toByteArray(Charsets.UTF_8));visited++
      val arr=e.getJSONArray("phases")
      for(j in 0 until arr.length()) {
        val ph=arr.getJSONObject(j);if(ph.getString("status")=="ACTUAL_GATE_OPERANDS_DIGEST"){phases++;events+=ph.getInt("allEventsIncludingSingletons")}
      }
   }
   if(mode==0){
      val cap=HunterFixedBGateCapture();val result=predictSector(rows,epoch,period,hours,depth,cap::retain)
      check(result==predictSector(rows,epoch,period,hours,depth));checkBaseline(result);collect(cap,result)
   } else {
      val caps=linkedMapOf<String,HunterFixedBGateCapture>();val calls=mutableListOf<String>()
      val observer=object:HunterMaskedHoldout.GateObserver {
       override fun retain(route:String,phase:Int,value:HunterGateWindowMeasurement) {
         caps.getOrPut(route){HunterFixedBGateCapture()}.retain(phase,value)
       }
       override fun complete(route:String,rows:List<RawFitsCadence>,epoch:Double,result:SectorCheck){
         calls.add(route);collect(caps.remove(route)?:HunterFixedBGateCapture(),result)
       }
      }
      val test=HunterMaskedHoldout.evaluate(rows,epoch,period,hours,depth,eligible,{true},observer,{})
      val original=HunterMaskedHoldout.evaluate(rows,epoch,period,hours,depth,eligible,{true})
      check(test==original);checkBaseline(test.baseline);check(caps.isEmpty()&&calls.first()=="BASELINE")
   }
   clocks++
  }
  check(d.read()==-1)
 }
 println("ACTUAL_DIRECT_KOTLIN "+clocks+" old clocks and gate results PASS; "+visited+" visits "+phases+" measured phases "+events+" operands; digest "+digest.digest().joinToString(""){"%02x".format(it)})
}
