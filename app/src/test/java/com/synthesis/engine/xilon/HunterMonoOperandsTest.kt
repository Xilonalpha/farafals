package com.synthesis.engine.xilon
import org.junit.Test
import org.junit.Assert.*
class HunterMonoOperandsTest {
 @Test fun capturePreservesOriginalOutcomeAndMeasurement() {
   val cases=listOf(emptySet(),(100..105).toSet(),(100..105).toSet()+(160..165).toSet(),(0..4).toSet(),setOf(100,101))
   for(dips in cases){
     val rows=List(240){i-> val f=if(i in dips) -.03 else (i%7-3)*.0001;RawFitsCadence(i/720.0,1+f,f,.0001)}
     var legacyOutcome: IsolatedDipScreenOutcome?=null; var legacyGroups:Int?=null
     val original=measureIsolatedDip(rows){o,n->legacyOutcome=o;legacyGroups=n}
     val seen=mutableListOf<IsolatedDipOperands>();val captured=measureIsolatedDipWithEvidence(rows,{seen.add(it)})
     assertEquals(original,captured);assertEquals(1,seen.size);val e=seen.single()
     assertEquals(legacyOutcome,e.outcome);assertEquals(legacyGroups,e.qualifyingGroups)
     assertEquals(rows.size,e.testedCadences);assertEquals(dips.size,e.belowThresholdCadences)
     assertEquals(64,e.preparedSeriesSha256.length);assertEquals(64,e.groupRosterSha256?.length)
   }
 }
 @Test fun invalidScatterDoesNotInventTestedScores() {
   val rows=List(240){i->RawFitsCadence(i/720.0,1.0,0.0,.0001)};var ev: IsolatedDipOperands?=null
   assertNull(measureIsolatedDipWithEvidence(rows,{ev=it}));val x=checkNotNull(ev)
   assertEquals(IsolatedDipScreenOutcome.INVALID_SCATTER,x.outcome);assertEquals(0,x.testedCadences);assertNull(x.allGroups);assertNull(x.peakFiniteStandardizedDeficitBits)
 }
}
