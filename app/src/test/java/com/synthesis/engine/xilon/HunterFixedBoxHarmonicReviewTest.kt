package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class HunterFixedBoxHarmonicReviewTest {
    private fun fixture(sine:Double,box:Double):HunterFixedBoxHarmonicReview.Measurement {
        val t=DoubleArray(503){100+it*.031+.002*sin(it*.7)}
        val err=DoubleArray(t.size){.05+.01*(it%7)}
        val f=DoubleArray(t.size){i ->
            val ph=abs((((t[i]-101.0+.75)%1.5+1.5)%1.5)-.75)
            1000*(1+sine*sin(2*PI*(t[i]-101.0)/1.5)+.00013*cos(i*.8)-(if(ph<.06)box else 0.0))
        }
        return checkNotNull(HunterFixedBoxHarmonicReview.fit(t,f,err,1.5,101.0,.12))
    }

    @Test fun exactAstropyV803WeightedShapeStatistics() {
        // Independent expected values from unmodified Astropy 8.0.3 compute_stats.
        val expected=arrayOf(doubleArrayOf(503.0,40.0,322.0269929912201,11.770358241979263,1997.55115289197,95217.50336713938),
            doubleArrayOf(503.0,40.0,10012.38367273205,11.768553895751605,1649.0430939373696,-295721.97576715314))
        val actual=listOf(fixture(.002,.0003),fixture(.0001,.01))
        actual.zip(expected.asList()).forEach{(m,e)->
            assertEquals(e[0].toInt(),m.rows)
            assertEquals(e[1].toInt(),m.inTransitRows)
            assertEquals(e[2],m.boxDepthPpm,1e-6)
            assertEquals(e[3],m.boxConditionalWhiteErrorPpm,1e-9)
            assertEquals(e[4],m.harmonicAmplitudePpm,1e-6)
            assertEquals(e[5],m.harmonicMinusBoxWhiteLogLikelihood,1e-5)
        }
        assertTrue(actual[0].harmonicMinusBoxWhiteLogLikelihood>0)
        assertTrue(actual[1].harmonicMinusBoxWhiteLogLikelihood<0)
    }
    @Test fun bothGroupsAndAllSectorsRequired() {
        val h=fixture(.002,.0003);val b=fixture(.0001,.01)
        val g=HunterFixedBoxHarmonicReview
        assertEquals(HunterFixedBoxHarmonicReview.GroupReview.ALL_FAVOR_HARMONIC,g.groupReview(listOf(h,h),listOf(h)))
        assertEquals(HunterFixedBoxHarmonicReview.GroupReview.NOT_ALL_FAVOR_HARMONIC,g.groupReview(listOf(h),listOf(h,b)))
        assertEquals(HunterFixedBoxHarmonicReview.GroupReview.INCOMPLETE,g.groupReview(listOf(h,null),listOf(h)))
        assertEquals(HunterFixedBoxHarmonicReview.GroupReview.INCOMPLETE,g.groupReview(emptyList(),listOf(h)))
        assertEquals(HunterFixedBoxHarmonicReview.GroupReview.INCOMPLETE,g.groupReview(listOf(h),listOf(h.copy(harmonicMinusBoxWhiteLogLikelihood=Double.NaN))))
    }
    @Test fun unavailableInvalidWeightsAndNoTransitCoverage() {
        val t=DoubleArray(100){it*.1}
        val f=DoubleArray(100){1.0}
        assertNull(HunterFixedBoxHarmonicReview.fit(t,f,DoubleArray(100){if(it==1)0.0 else .1},1.0,0.0,.2))
        assertNull(HunterFixedBoxHarmonicReview.fit(t,f,DoubleArray(100){.1},100.0,50.0,.2))
        assertNull(HunterFixedBoxHarmonicReview.fit(t,f,DoubleArray(100){.1},100.0,5.0,20.0))
        assertThrows(IllegalStateException::class.java){
            HunterFixedBoxHarmonicReview.fit(t,f,DoubleArray(100){.1},1.0,0.0,.2){error("cancelled")}
        }
    }
}
