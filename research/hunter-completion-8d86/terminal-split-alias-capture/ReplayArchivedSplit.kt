package com.synthesis.engine.xilon
import java.io.*
import java.security.MessageDigest
fun main(args:Array<String>){
 val digest=MessageDigest.getInstance("SHA-256")
 var clocks=0;var visits=0;var phases=0;var operands=0;var pass=0
 DataInputStream(BufferedInputStream(FileInputStream(args.single()))).use { d ->
  check(d.readInt()==0x44474331);val sets=List(d.readInt()){
   val tic=d.readLong();val pass=d.readInt();check(pass in 1..2)
   tic to List(d.readInt()){val t=d.readDouble();val y=d.readDouble();val e=d.readDouble();val raw=d.readDouble();val err=d.readDouble();RawFitsCadence(t,raw,y,e,err)}
  }
  check(sets.size==4);val m=d.readInt();check(m==12)
  repeat(m){
   val idx=d.readInt();d.readInt();d.readBoolean()
   val (tic,rows)=sets[idx];val period=d.readDouble();val epoch=d.readDouble();val hours=d.readDouble();val depth=d.readDouble()/1e6
   d.readUTF();d.readInt();d.readInt();d.readInt()
   val clock=HunterEphemeris(tic,period,epoch,hours)
   val caps=linkedMapOf<String,com.synthesis.service.worker.HunterFixedBGateCapture>()
   val calls=mutableListOf<String>()
   val observer=object:HunterGateVisitObserver {
    override fun retain(route:String,phase:Int,value:HunterGateWindowMeasurement) {
     caps.getOrPut(route){com.synthesis.service.worker.HunterFixedBGateCapture()}.retain(phase,value)
    }
    override fun complete(route:String,rows:List<RawFitsCadence>,epoch:Double,result:SectorCheck){
      calls.add(route);val receipt=(caps.remove(route)?:com.synthesis.service.worker.HunterFixedBGateCapture()).receipt(result)
      digest.update(receipt.toString().toByteArray(Charsets.UTF_8));visits++
      val arr=receipt.getJSONArray("phases")
      for(j in 0 until arr.length()) {
        val ph=arr.getJSONObject(j);if(ph.getString("status")=="ACTUAL_GATE_OPERANDS_DIGEST"){phases++;operands+=ph.getInt("allEventsIncludingSingletons")}
      }
    }
   }
   val original=HunterResiduals.splitHoldout(rows,clock,depth)
   val test=HunterResiduals.splitHoldout(rows,clock,depth,observer)
   check(original==test && caps.isEmpty())
   check(calls==if(test.isEmpty())emptyList() else listOf("B_SPLIT_LEFT","B_SPLIT_RIGHT"))
   if(HunterResiduals.passesSplit(test))pass++
   clocks++
  }
  check(d.read()==-1)
 }
 println("ARCHIVED_COUNTERFACTUAL_SPLIT_NOT_VISITED_WORKER clocks=$clocks visits=$visits measured_phases=$phases operands=$operands split_pass=$pass digest="+digest.digest().joinToString(""){"%02x".format(it)})
}
