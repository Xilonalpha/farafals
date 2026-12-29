package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class HunterSweetReviewTest {
    @Test fun independentOlsReference() {
        val t=DoubleArray(503) { 100+it*.031 }
        val f=DoubleArray(t.size) { i -> 1000*(1+.002*sin(2*PI*(t[i]-101)/3)+.00013*cos(i*.8)) }
        val fit=checkNotNull(HunterSweetReview.fit(t,f,1.5,101.0,.12))
        val expected=arrayOf(doubleArrayOf(0.75,0.7450000000000045,54.05351973406158,98.05799053271689),
            doubleArrayOf(1.5,1.438999999999993,111.11788715123653,97.95592934784696),
            doubleArrayOf(3.0,2.9369999999999976,2013.9971659334299,8.623700946604067))
        assertEquals(3,fit.size)
        fit.zip(expected.asList()).forEach { (m,e) ->
            assertEquals(e[0],m.nominalPeriodDays,1e-12)
            assertEquals(e[1],m.effectiveFitPeriodDays,1e-12)
            assertEquals(e[2],m.amplitudePpm,1e-7)
            assertEquals(e[3],m.residualScaleErrorPpm,1e-7)
            assertEquals(465,m.usedRows)
        }
    }
    @Test fun invalidInputAndConstantFluxAreUnavailable() {
        val t=DoubleArray(100) { it*.1 }
        assertNull(HunterSweetReview.fit(t,DoubleArray(100){1.0},1.0,0.0,.2))
        assertNull(HunterSweetReview.fit(t,DoubleArray(99){1.0},1.0,0.0,.2))
        assertNull(HunterSweetReview.fit(t,DoubleArray(100){if(it==1) Double.NaN else 1.0},1.0,0.0,.2))
    }
}
