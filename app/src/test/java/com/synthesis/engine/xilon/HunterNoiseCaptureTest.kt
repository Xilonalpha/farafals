package com.synthesis.engine.xilon
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.security.MessageDigest
class HunterNoiseCaptureTest {
    private val rows=(0 until 360).map { i ->
        val t=i*.015;val y=.0003*kotlin.math.sin(i*.17)+.0001*kotlin.math.cos(i*.9)
        RawFitsCadence(t,1+y,y,.0001,.0001)
    }
    @Test fun exactOriginalAndOrderedSelection() {
        val records=ArrayList<ByteArray>()
        val c=HunterNoiseEstimator.ResearchCapture{records.add(it)}
        val expected=HunterNoiseEstimator.estimate(rows,1.3,.5,.08,.001)
        val actual=HunterNoiseEstimator.estimateCaptured(rows,1.3,.5,.08,.001,c)
        assertNotNull(expected);assertEquals(expected,actual)
        val q=c.receipt();assertEquals("COMPLETED_A_ONLY_TRIALS",q.status)
        assertEquals(238,q.visited);assertEquals(238,q.finite);assertEquals(0,q.unavailable)
        val md=MessageDigest.getInstance("SHA-256")
        val stages=IntArray(3);var max=Double.NEGATIVE_INFINITY;var white=Double.NEGATIVE_INFINITY
        for(bytes in records){
            assertEquals(34,bytes.size);md.update(bytes)
            val b=ByteBuffer.wrap(bytes);val stage=b.get().toInt();stages[stage]++
            b.long;b.long;b.long;assertEquals(1,b.get().toInt())
            val ll=Double.fromBits(b.long);max=maxOf(max,ll);if(stage==0)white=maxOf(white,ll)
        }
        assertArrayEquals(intArrayOf(31,135,72),stages);assertEquals(q.maximum!!,max,0.0)
        assertEquals(q.whiteMaximum!!,white,0.0)
        assertEquals(q.orderedSha256,md.digest().joinToString(""){"%02x".format(it)})
        assertTrue(runCatching{HunterNoiseEstimator.estimateCaptured(rows,1.3,.5,.08,.001,c)}.isFailure)
    }
    @Test fun unavailableIsNotZero() {
        val c=HunterNoiseEstimator.ResearchCapture()
        assertNull(HunterNoiseEstimator.estimateCaptured(emptyList(),1.3,.5,.08,.001,c))
        val r=c.receipt();assertEquals("UNAVAILABLE_NO_ESTIMABLE_A_COVARIANCE",r.status)
        assertEquals(0,r.visited);assertNull(r.maximum);assertNull(r.selected)
    }
    @Test fun cancellationCannotFinalizeReceipt() {
        val c=HunterNoiseEstimator.ResearchCapture()
        assertTrue(runCatching{HunterNoiseEstimator.estimateCaptured(rows,1.3,.5,.08,.001,c){error("cancelled")}}.isFailure)
        assertTrue(runCatching{c.receipt()}.isFailure)
    }
}
