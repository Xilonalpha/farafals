package com.synthesis.engine.xilon
import java.io.DataInputStream
import java.io.FileInputStream
import java.io.FileOutputStream
fun main(args:Array<String>){
 val series=linkedMapOf<Char,List<RawFitsCadence>>()
 DataInputStream(FileInputStream(args[0])).use { r ->
  require(r.readInt()==2)
  repeat(2){
   val side=r.readUnsignedByte().toChar();val n=r.readInt();val rows=ArrayList<RawFitsCadence>(n)
   repeat(n){val t=r.readDouble();val f=r.readDouble();val e=r.readDouble();val y=r.readDouble();val de=r.readDouble();rows.add(RawFitsCadence(t,f,y,de,e))}
   series[side]=rows
  }
  val count=r.readInt();require(count==2)
  repeat(count){i->
   val p=r.readDouble();val e=r.readDouble();val h=r.readDouble()
   val a=series.getValue('A');val b=series.getValue('B')
   val ordinary=HunterSecondaryModelShift.evaluate(a,b,e,p,h)
   FileOutputStream(args[1]+i+".bin").use { stream ->
    val capture=HunterSecondaryModelShift.ResearchCapture{stream.write(it)}
    val observed=HunterSecondaryModelShift.evaluateCaptured(a,b,e,p,h,capture)
    require(ordinary==observed);val q=capture.receipt()
    require(q.selectedA==observed?.discovery&&q.fixedB==observed?.validation&&q.bEvaluated)
    println(listOf(i,q.status,q.visitedCenters,q.unavailableCenters,q.finiteCenters,q.nonrepresentableCenters,
      q.positiveDepthCenters,q.maximumFiniteSignedContrast,q.minimumFiniteSignedContrast,q.orderedAOperandsSha256,
      q.selectedA?.phase,q.fixedB?.phase).joinToString("\t"))
   }
  }
  require(r.read()==-1)
 }
 val cap=HunterSecondaryModelShift.ResearchCapture()
 require(HunterSecondaryModelShift.evaluateCaptured(emptyList(),emptyList(),0.0,1.0,1.0,cap)==null)
 require(cap.receipt().status=="UNAVAILABLE_EMPTY_OR_OVERLAPPING_INPUT"&&cap.receipt().visitedCenters==0L)
 require(runCatching{cap.receipt();HunterSecondaryModelShift.evaluateCaptured(emptyList(),emptyList(),0.0,1.0,1.0,cap)}.isFailure)
 val interrupted=HunterSecondaryModelShift.ResearchCapture()
 require(runCatching{HunterSecondaryModelShift.evaluateCaptured(series.getValue('A'),series.getValue('B'),3936.1586040031375,.5659378415119792,1.3264168160437013,interrupted){error("cancelled")}}.isFailure)
 require(runCatching{interrupted.receipt()}.isFailure)
 println("UNAVAILABLE_AND_INTERRUPTED_FAIL_CLOSED")
}
