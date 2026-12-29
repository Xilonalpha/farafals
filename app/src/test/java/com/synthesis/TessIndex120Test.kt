package com.synthesis

import com.synthesis.engine.xilon.TessProductIndex
import org.junit.Assert.*
import org.junit.Test

class TessIndex120Test {
    @Test fun lookupUsesExactTicAndExcludesSourceSector() {
        val hits = TessProductIndex.lookup("150428135")
        assertTrue(hits.any { it.uri == "mast:TESS/product/tess2018263035959-s0003-0000000150428135-0123-s_lc.fits" })
        assertEquals(hits.size, hits.distinctBy { it.sector }.size)
        assertTrue(hits.all { it.uri.contains("-0000000150428135-") })
        val others = TessProductIndex.lookup("150428135",3)
        assertEquals(hits.size - 1, others.size)
        assertTrue(others.none { it.sector == 3 })
        assertEquals(listOf(4,5),others.take(2).map { it.sector })
    }

    @Test fun emptyOrAmbiguousInputDoesNotSelectAStar() {
        for (invalid in listOf("", "0", "0123", "-1", "TIC 42", "1/2", "99999999999999999")) {
            assertTrue(TessProductIndex.lookup(invalid).isEmpty())
        }
        assertTrue(TessProductIndex.lookup("1025574",4).isEmpty())
    }
}
