package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test
import java.security.MessageDigest
import java.nio.ByteBuffer
import kotlin.math.floor

class HunterSecondaryCaptureTest {
    private fun rows(start:Double,flat:Boolean=false):List<RawFitsCadence> =
        (0 until 500).map { i ->
            val t=start+i*.013
            val phase=t-floor(t)
            val y=if(flat)0.0 else if(phase>.35&&phase<.45)-.001 else .0001*kotlin.math.sin(i.toDouble())
            RawFitsCadence(t,1+y,y,.0001,.0001)
        }
    @Test fun resultAndCompleteOrderedDigest() {
        val a=rows(0.0);val b=rows(100.0)
        val ordinary=HunterSecondaryModelShift.evaluate(a,b,0.0,1.0,2.4)
        val sink=ArrayList<ByteArray>()
        val c=HunterSecondaryModelShift.ResearchCapture{sink.add(it)}
        val observed=HunterSecondaryModelShift.evaluateCaptured(a,b,0.0,1.0,2.4,c)
        assertNotNull(ordinary);assertEquals(ordinary,observed)
        val q=c.receipt()
        assertTrue(q.visitedCenters>2L);assertEquals(q.visitedCenters,sink.size.toLong())
        assertEquals(q.visitedCenters,q.finiteCenters+q.unavailableCenters+q.nonrepresentableCenters)
        assertEquals(observed!!.discovery,q.selectedA);assertEquals(observed.validation,q.fixedB)
        assertTrue(q.bEvaluated);assertEquals(q.selectedA!!.phase,q.fixedB!!.phase,0.0)
        val md=MessageDigest.getInstance("SHA-256")
        var count=0L;var positive=0L;var max:Double?=null
        for(bytes in sink) {
            assertEquals(41,bytes.size);md.update(bytes)
            val x=ByteBuffer.wrap(bytes);x.long;val status=x.get().toInt()
            val depth=Double.fromBits(x.long);x.long;val ratio=Double.fromBits(x.long)
            x.int;x.int
            if(status==1){count++;max=max?.let{maxOf(it,ratio)}?:ratio}
            if(status!=0&&depth>0)positive++
        }
        assertEquals(q.finiteCenters,count);assertEquals(q.positiveDepthCenters,positive)
        assertEquals(q.maximumFiniteSignedContrast,max)
        assertEquals(q.orderedAOperandsSha256,md.digest().joinToString(""){"%02x".format(it)})
        assertTrue(runCatching{HunterSecondaryModelShift.evaluateCaptured(a,b,0.0,1.0,2.4,c)}.isFailure)
    }
    @Test fun emptyAndMeasuredZeroRemainDistinct() {
        val c=HunterSecondaryModelShift.ResearchCapture()
        assertNull(HunterSecondaryModelShift.evaluateCaptured(emptyList(),emptyList(),0.0,1.0,2.4,c))
        val bad=c.receipt();assertEquals("UNAVAILABLE_EMPTY_OR_OVERLAPPING_INPUT",bad.status)
        assertEquals(0L,bad.visitedCenters);assertNull(bad.maximumFiniteSignedContrast);assertFalse(bad.bEvaluated)
        val z=HunterSecondaryModelShift.ResearchCapture()
        assertNull(HunterSecondaryModelShift.evaluateCaptured(rows(0.0,true),rows(100.0,true),0.0,1.0,2.4,z))
        val q=z.receipt();assertEquals("COMPLETED_NO_POSITIVE_A_NOMINATION",q.status)
        assertTrue(q.finiteCenters>0L);assertEquals(0.0,q.maximumFiniteSignedContrast!!,0.0)
        assertEquals(0L,q.positiveDepthCenters);assertFalse(q.bEvaluated);assertNull(q.fixedB)
    }
    @Test fun interruptedCaptureCannotClaimCompletion() {
        val c=HunterSecondaryModelShift.ResearchCapture()
        assertTrue(runCatching{HunterSecondaryModelShift.evaluateCaptured(rows(0.0),rows(100.0),0.0,1.0,2.4,c){error("cancelled")}}.isFailure)
        assertTrue(runCatching{c.receipt()}.isFailure)
    }
}
