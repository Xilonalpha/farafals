package com.synthesis.engine.xilon
import java.io.DataInputStream
import java.io.FileInputStream
import java.io.FileOutputStream
fun main(args:Array<String>){
 val rows=linkedMapOf<Int,List<RawFitsCadence>>()
 DataInputStream(FileInputStream(args[0])).use { r ->
  require(r.readInt()==2)
  repeat(2){val di=r.readInt();repeat(2){val side=r.readUnsignedByte().toChar();val n=r.readInt();val data=List(n){val t=r.readDouble();val y=r.readDouble();val e=r.readDouble();RawFitsCadence(t,1+y,y,e)};if(side=='A')rows[di]=data}}
  val prior=r.readInt();require(prior==6);repeat(prior){r.readInt();r.readInt();r.readDouble();r.readDouble();r.readDouble()};require(r.read()==-1)
 }
 DataInputStream(FileInputStream(args[1])).use {r->
  require(r.readInt()==2);repeat(2){
   val i=r.readInt();val seed=r.readDouble();val min=r.readDouble();val max=r.readDouble();val duration=r.readDouble();val a=rows.getValue(i)
   val ordinary=HunterCoherentShadow.searchSingleDiscovery(a,seed,min,max,duration)
   var g:HunterCoherentGridEvidence?=null
   FileOutputStream(args[2]+i+".bin").use {out->
    val captured=HunterCoherentShadow.searchSingleDiscoveryCaptured(a,seed,min,max,duration,{g=it},{out.write(it)},{})
    check(ordinary==captured)
   }
   val grid=checkNotNull(g);val q=checkNotNull(grid.templateEvidence);val b=checkNotNull(ordinary.best)
   println(listOf("SUMMARY",i,ordinary.state,ordinary.trialPeriods,ordinary.maximumConditionalWhiteGain,ordinary.evaluatedFiniteInformationTemplates,ordinary.nonrepresentableInformationTemplates,b.periodDays,b.midTransitBtjd,b.durationDays*24,b.commonDepth*1e6,b.improvement,q.visited,q.structurallyUnavailable,q.finite,q.nonrepresentable,q.positive,q.orderedSha256,q.minSigned,q.maxSigned).joinToString("\t"))
   grid.maximumPositiveGain.indices.forEach{j->println(listOf("GRID",i,j,grid.originBtjd,grid.firstFrequency,grid.frequencyStep,grid.durationsDays.single(),grid.maximumPositiveGain[j],grid.finiteInformationCounts[j],grid.nonrepresentableInformationCounts[j]).joinToString("\t"))}
  };require(r.read()==-1)
 }
}
