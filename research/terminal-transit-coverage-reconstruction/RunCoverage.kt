package com.synthesis.engine.xilon
import java.io.DataInputStream
import java.io.FileInputStream
import org.json.JSONArray
import org.json.JSONObject
fun main(args:Array<String>){
 DataInputStream(FileInputStream(args.single())).use { r ->
  val n=r.readInt();require(n==8)
  repeat(n){
   val i=r.readInt();val side=r.readUnsignedByte().toChar();val p=r.readDouble();val e=r.readDouble();val h=r.readDouble()
   val rows=r.readInt();val t=DoubleArray(rows){r.readDouble()}
   val q=checkNotNull(HunterTransitCoverageReview.evaluate(t.asSequence(),p,e,h))
   val bins=q.get("phaseBinCounts") as JSONArray;val rubble=q.get("sampledEventsRubble") as JSONArray
   println(listOf(i,side,"SUMMARY",q.get("cadences"),q.get("equivalentEpochBtjd"),q.get("phaseCoverage"),
     (0 until bins.length()).joinToString(","){bins.get(it).toString()},rubble.length()).joinToString("\t"))
   for(j in 0 until rubble.length()){
    val v=rubble.get(j) as JSONObject;val ratio=v.get("observedToExpectedCadenceRatio")
    println(listOf(i,side,"EVENT",j,v.get("centerBtjd"),v.get("sampledCadenceCentersWithinTwoDurations"),
       if(ratio===JSONObject.NULL)"NULL" else ratio).joinToString("\t"))
   }
  }
  require(r.read()==-1)
 }
}
