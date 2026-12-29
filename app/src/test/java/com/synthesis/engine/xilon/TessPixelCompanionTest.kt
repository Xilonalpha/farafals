package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test

class TessPixelCompanionTest {
    private val lc = "mast:TESS/product/tess2025312202959-s0098-0000000025155310-0298-s_lc.fits"

    @Test fun exactPublicSpoCProductPairsToTheTargetPixelFilename() {
        assertEquals("mast:TESS/product/tess2025312202959-s0098-0000000025155310-0298-s_tp.fits",
            tessPairedTargetPixelUri("25155310",98,lc))
    }

    @Test fun wrongIdentitySectorProductSchemeAndUnsupportedCadenceAreNotAuditedAsPaired() {
        assertNull(tessPairedTargetPixelUri("110996418",98,lc))
        assertNull(tessPairedTargetPixelUri("25155310",97,lc))
        assertNull(tessPairedTargetPixelUri("25155310",98,lc + "?unexpected"))
        assertNull(tessPairedTargetPixelUri("25155310",98,lc.replace("mast:TESS/","mast:HLSP/")))
        assertNull(tessPairedTargetPixelUri("25155310",98,lc.replace("-s_lc","-a_fast-lc")))
    }
}
