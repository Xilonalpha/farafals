package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test

class HunterReviewGateCustodyTest {
    private fun rows(start:Int,phases:Set<Int>)=(0 until 3600).map { i ->
        val inDip=(i % 360 / 120) in phases && (i % 120) in 55..65
        val flux=if(inDip)-.01 else 0.0
        RawFitsCadence(start+i/120.0,1.0+flux,flux,.0001)
    }
    private data class Visit(val route:String,val rows:List<RawFitsCadence>,val epoch:Double,val result:SectorCheck)
    private class Observer:HunterGateVisitObserver {
        val visits=mutableListOf<Visit>()
        val operands=linkedMapOf<String,Int>()
        override fun retain(route:String,phase:Int,value:HunterGateWindowMeasurement) {
            assertTrue(visits.none { it.route==route })
            assertTrue(phase in listOf(0,25,50,75))
            operands[route]=(operands[route]?:0)+1
        }
        override fun complete(route:String,rows:List<RawFitsCadence>,epoch:Double,result:SectorCheck) {
            assertTrue(visits.none { it.route==route })
            visits.add(Visit(route,rows,epoch,result))
        }
    }
    @Test fun thirdAliasFullVisitsPreserveResultsAndFrozenOffsets() {
        val a=rows(0,setOf(0,1,2));val b=rows(30,setOf(0,1,2));val observer=Observer()
        val actual=thirdAliasConflict(a,b,.5,3.0,2.4,.01,1,observer)
        assertTrue(actual);assertEquals(thirdAliasConflict(a,b,.5,3.0,2.4,.01,1),actual)
        assertEquals(listOf("A_THIRD_ALIAS_1","A_THIRD_ALIAS_2","B_THIRD_ALIAS_1","B_THIRD_ALIAS_2"),observer.visits.map{it.route})
        assertEquals(listOf(1.5,2.5,1.5,2.5),observer.visits.map{it.epoch})
        assertTrue(observer.visits.all{it.result==predictSector(it.rows,it.epoch,3.0,2.4,.01)})
        assertEquals(observer.visits.map{it.route}.toSet(),observer.operands.keys)
    }
    @Test fun thirdAliasStopsAtFirstFailureAndDoesNotInventInvalidVisits() {
        val all=setOf(0,1,2);val a=rows(0,all);val b=rows(30,all-2);val observer=Observer()
        val original=thirdAliasConflict(a,b,.5,3.0,2.4,.01,1)
        assertFalse(original);assertEquals(original,thirdAliasConflict(a,b,.5,3.0,2.4,.01,1,observer))
        assertTrue(observer.visits.isNotEmpty())
        assertFalse(HunterResiduals.passesRepeat(1,observer.visits.last().result))
        assertTrue(observer.visits.dropLast(1).all { HunterResiduals.passesRepeat(1,it.result) })
        val invalid=Observer();assertFalse(thirdAliasConflict(a,a,.5,3.0,2.4,.01,1,invalid))
        assertTrue(invalid.visits.isEmpty());assertTrue(invalid.operands.isEmpty())
        val first=Observer();assertFalse(thirdAliasConflict(rows(0,setOf(0)),rows(30,all),.5,3.0,2.4,.01,1,first))
        assertEquals(listOf("A_THIRD_ALIAS_1"),first.visits.map{it.route})
    }
    @Test fun splitRecordsOnlyOriginalDisjointPartitions() {
        val b=rows(30,setOf(0));val clock=HunterEphemeris(1,3.0,.5,2.4);val observer=Observer()
        val original=HunterResiduals.splitHoldout(b,clock,.01)
        assertEquals(original,HunterResiduals.splitHoldout(b,clock,.01,observer))
        assertEquals(listOf("B_SPLIT_LEFT","B_SPLIT_RIGHT"),observer.visits.map{it.route})
        val parts=checkNotNull(HunterResiduals.splitRowsWithoutSharedWindows(b,clock))
        assertEquals(parts.first,observer.visits[0].rows);assertEquals(parts.second,observer.visits[1].rows)
        assertTrue(parts.first.intersect(parts.second.toSet()).isEmpty())
        assertEquals(original,observer.visits.map{it.result})
        val invalid=Observer();assertTrue(HunterResiduals.splitHoldout(b.take(199),clock,.01,invalid).isEmpty())
        assertTrue(invalid.visits.isEmpty());assertTrue(invalid.operands.isEmpty())
    }
}
