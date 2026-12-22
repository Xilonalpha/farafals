package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test

class HunterErrorSelectionTest {
    private val source = TessFitsLightCurveEngine.ParsedFitsTable(
        doubleArrayOf(10.0,11.0,12.0),doubleArrayOf(3.0,4.0,5.0),
        doubleArrayOf(.1,.2,.3), 9, "PDCSAP_FLUX", "FILTERED_QUALITY_ZERO",
        cadenceNumbers=longArrayOf(20,21,22))
    @Test fun intactRowsDoNotAllocateAndUnknownWeightsDoNotPass() {
        assertSame(source, source.measuredRows())
        assertNull(source.copy(fluxErrors=null).measuredRows())
        assertNull(source.copy(fluxErrors=DoubleArray(3)).measuredRows())
        assertNull(source.copy(cadenceNumbers=longArrayOf(21)).measuredRows())
        assertNull(source.copy(fluxErrors=doubleArrayOf(.1)).measuredRows())
    }
    @Test fun badUncertaintyPreservesGapsAndIdentityWithoutMutatingSource() {
        for (error in listOf(Double.NaN, Double.POSITIVE_INFINITY, -1.0, 0.0, Double.MIN_VALUE, Double.MAX_VALUE)) {
            val partial = source.copy(fluxErrors=doubleArrayOf(.1,error,.3))
            val rows = requireNotNull(partial.measuredRows())
            assertArrayEquals(doubleArrayOf(10.0,12.0),rows.times,0.0)
            assertArrayEquals(doubleArrayOf(3.0,5.0),rows.fluxes,0.0)
            assertArrayEquals(doubleArrayOf(.1,.3),rows.fluxErrors,0.0)
            assertArrayEquals(longArrayOf(20,22),rows.cadenceNumbers)
            assertEquals(9,rows.totalRows)
            assertEquals(3,partial.times.size)
            assertEquals("PARTIAL_MEASURED_ROWS_REVIEW_ONLY",rows.fluxUncertaintyStatus)
        }
    }
}
