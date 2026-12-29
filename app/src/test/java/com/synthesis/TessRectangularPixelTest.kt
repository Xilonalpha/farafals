package com.synthesis

import com.synthesis.engine.xilon.TessPixelAudit
import org.junit.Assert.*
import org.junit.Test

class TessRectangularPixelTest {
    private fun header(w: Int,h: Int): MutableMap<String,String> {
        val n=w*h
        return mutableMapOf("NAXIS1" to (28+20*n).toString()).apply {
            for(i in 4..8) put("TDIM$i","($w,$h)")
            listOf("D","E","J","${n}J","${n}E","${n}E","${n}E","${n}E","J","E","E")
                .forEachIndexed{i,v->put("TFORM${i+1}",v)}
        }
    }

    @Test fun nonSquareSPOCLayoutAndApertureUseCorrectOffsetsAndDimensions() {
        val layout=requireNotNull(TessPixelAudit.pixelLayout(header(11,13)))
        assertEquals(143,layout.pixels)
        assertEquals(2888,layout.rowBytes)
        assertEquals(588,layout.fluxOffset)
        assertEquals(2876,layout.qualityOffset)
        assertEquals(2880,layout.aperturePaddedBytes)
        assertTrue(layout.matchesMask(mapOf("NAXIS1" to "11","NAXIS2" to "13")))
        assertFalse(layout.matchesMask(mapOf("NAXIS1" to "13","NAXIS2" to "11")))
        val larger=requireNotNull(TessPixelAudit.pixelLayout(header(25,33)))
        assertEquals(5760,larger.aperturePaddedBytes)
        for(n in listOf(1,150000,Int.MAX_VALUE)) {
            val padding=TessPixelAudit.pixelTablePadding(n,layout.rowBytes)
            assertTrue(padding in 0 until 2880)
            assertEquals(0L,(n.toLong()*layout.rowBytes+padding)%2880)
        }
    }

    @Test fun rejectsMismatchesAndUnsafeDimensionsBeforeAllocation() {
        assertNull(TessPixelAudit.pixelLayout(header(11,13).apply{put("TDIM4","(13,11)")}))
        assertNull(TessPixelAudit.pixelLayout(header(11,13).apply{put("NAXIS1","2448")}))
        assertNull(TessPixelAudit.pixelLayout(header(11,13).apply{put("TFORM5","121E")}))
        assertNull(TessPixelAudit.pixelLayout(header(11,13).apply{put("TDIM5","(2147483647,2147483647)")}))
        assertNull(TessPixelAudit.pixelLayout(header(11,13).apply{put("TDIM5","(0,13)")}))
        assertNull(TessPixelAudit.pixelLayout(header(11,13).apply{put("TDIM5","(11,13,1)")}))
    }

    @Test fun nonSquareCentroidRetainsOneBasedAxisGeometry() {
        // Synthetic numerical geometry fixture, not TESS observations.
        val w=4
        val h=5
        val images=(9..12).map { v ->
            DoubleArray(w*h){i->if(i in 13..15) v.toDouble() else 0.0}
        }
        assertEquals(0.0,requireNotNull(TessPixelAudit.offset(images,3.0,4.0,w,h)),1e-10)
        assertEquals(1.0,requireNotNull(TessPixelAudit.offset(images,3.0,5.0,w,h)),1e-10)
        assertNull(TessPixelAudit.offset(images,3.0,4.0,w,h+1))
    }
}
