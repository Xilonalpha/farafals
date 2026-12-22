package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test

class HunterWotanReviewTest {
    private val t = doubleArrayOf(0.0,.045,.09,.135,.18,.225,.27,.315,.72,.765,.81,.855,.9,.945)
    private val f = doubleArrayOf(1.0,1.001,1.002,.95,1.004,1.005,1.006,1.008,1.03,1.031,1.032,.98,1.034,1.035)
    // Exact Wotan tag 207f4b6, original running_segment, no mask, .5 day
    // window / .25 day gap, edge cutoff=0 and cval=5. Synthetic fixture.
    private val expected = doubleArrayOf(1.0023759835001842,1.0029999999999999,
        1.0036788561994088,1.0036788561994088,1.0036788561994088,1.0036788561994088,
        1.0043166991085513,1.0049999999999999,1.0323759835001842,1.0323759835001842,
        1.0323759835001842,1.0323759835001842,1.0323759835001842,1.0323759835001842)

    @Test fun exactOriginalReferenceAndNativeRowsUnchanged() {
        val trend=WotanBiweight.trend(t,f,.5,.25) {}
        assertArrayEquals(expected,trend,1e-13)
        val errors=DoubleArray(t.size){ .0002+it*1e-6 }
        val input=HunterWotanReviewInput(Triple(t,f,errors))
        val data=checkNotNull(input.flatten {})
        assertEquals(t.size,data.size)
        data.forEachIndexed { i,r ->
            assertEquals(t[i],r.btjd,0.0)
            assertEquals(f[i],r.rawFlux,0.0)
            assertEquals(f[i]/expected[i]-1.0,r.detrendedFlux,1e-13)
            assertEquals(errors[i]/expected[i],r.fluxError!!,1e-15)
            assertEquals(errors[i],r.rawFluxError!!,0.0)
        }
        assertSame(data,input.flatten {})
    }

    @Test fun fixedBoxHarmonicUsesIdenticalOriginalErrorsAfterWotanCache() {
        val errors=DoubleArray(t.size){ .0002+it*1e-6 }
        val input=HunterWotanReviewInput(Triple(t,f,errors))
        val before=checkNotNull(input.fixedBoxHarmonic(.5,.135,.09){})
        assertNotNull(input.flatten {})
        val after=checkNotNull(input.fixedBoxHarmonic(.5,.135,.09){})
        assertEquals(before,after)
    }

    @Test fun invalidInputAndCancellationFailWithoutImputation() {
        assertThrows(IllegalArgumentException::class.java) {
            WotanBiweight.trend(doubleArrayOf(1.0,1.0),doubleArrayOf(1.0,2.0),.5,.25) {}
        }
        val invalid=HunterWotanReviewInput(Triple(t,f,DoubleArray(t.size){0.0}))
        assertNull(invalid.flatten {})
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            HunterWotanReviewInput(Triple(t,f,DoubleArray(t.size){.001})).flatten {
                throw java.util.concurrent.CancellationException("test")
            }
        }
        assertArrayEquals(doubleArrayOf(3.0,3.0),WotanBiweight.trend(
            doubleArrayOf(0.0,.1),doubleArrayOf(3.0,3.0),.5,.25) {},0.0)
    }
}
