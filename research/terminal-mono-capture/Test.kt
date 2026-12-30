package com.synthesis.engine.xilon
import java.io.*
import java.security.MessageDigest
import kotlin.math.*
fun main(args:Array<String>){
 val testRows=mutableListOf<List<RawFitsCadence>>()
 fun fixture(n:Int,dips:Set<Int>,noise:Boolean=true)=List(n){i-> val f=if(i in dips) -.03 else if(noise) (i%7-3)*.0001 else 0.0;RawFitsCadence(i/720.0,1+f,f,.0001)}
 testRows.add(fixture(39,emptySet())); testRows.add(fixture(240,emptySet(),false));testRows.add(fixture(240,emptySet()));testRows.add(fixture(240,(100..105).toSet()));testRows.add(fixture(240,(100..105).toSet()+(160..165).toSet()));testRows.add(fixture(240,(0..4).toSet()));testRows.add(fixture(240,(100..101).toSet()));
 val b=File(args[0]);require(MessageDigest.getInstance("SHA-256").digest(b.readBytes()).joinToString(""){"%02x".format(it.toInt() and 255)}=="dc09e9c60294a83a76b09904836522d887d60551f8efb3a1d9528912ac05eab8")
 DataInputStream(BufferedInputStream(b.inputStream())).use{d->val magic=ByteArray(4);d.readFully(magic);require(String(magic)=="DGC1"); val n=d.readInt();require(n==4);repeat(n){d.readLong();d.readInt();val rows=d.readInt();testRows.add(List(rows){val t=d.readDouble();val f=d.readDouble();val e=d.readDouble();val raw=d.readDouble();val err=d.readDouble();RawFitsCadence(t,raw,f,e,err)})}}
 for ((i,rows) in testRows.withIndex()){
  var oldOutcome="";var newOutcome="";var oldCount:Int?=null;var newCount:Int?=null;var ev:IsolatedDipOperands?=null
  val old=measureIsolatedDipOld(rows){o,n->oldOutcome=o.name;oldCount=n}
  val new=measureIsolatedDipWithEvidence(rows,{require(ev==null);ev=it}){o,n->newOutcome=o.name;newCount=n}
  check(oldOutcome==newOutcome&&oldCount==newCount);check(old?.toString()?.replace("OldIsolatedDipMeasurement","IsolatedDipMeasurement")==new?.toString());check(measureIsolatedDip(rows)==new)
  val x=checkNotNull(ev);check(x.outcome.name==oldOutcome&&x.qualifyingGroups==oldCount);check(x.preparedSeriesSha256.length==64)
  println(listOf(i,rows.size,x.usableRows,x.outcome.name,x.qualifyingGroups,x.testedCadences,x.belowThresholdCadences,x.allGroups,x.longestGroup,x.peakFiniteStandardizedDeficitBits,x.nonfiniteStandardizedDeficits,x.preparedSeriesSha256,x.groupRosterSha256).joinToString("\t"))
 }
}
