package com.synthesis

import com.synthesis.engine.xilon.HunterEphemeris
import com.synthesis.engine.xilon.HunterProduct
import com.synthesis.service.worker.HunterVettingProduct
import com.synthesis.service.worker.hunterOccultationReviewIdentity
import org.junit.Assert.*
import org.junit.Test

class HunterOccultationResumeIdentityTest {
    @Test fun exactEphemerisProductsAndAllContrastMeasurementsBindCheckpoint() {
        val p = HunterProduct(25155310L,98,"tess2025312202959-s0098-0000000025155310-0298-s_lc.fits")
        val sources = listOf(HunterVettingProduct(p,"a".repeat(64),"A"))
        val fixed = HunterEphemeris(25155310,3.288894,3991.435340,3.083)
        fun key(ep: HunterEphemeris = fixed, rows: List<HunterVettingProduct> = sources,
                depth: Double = 2000.0, a: Double? = 80.0, ea: Double? = 20.0,
                b: Double? = 100.0, eb: Double? = 30.0) =
            hunterOccultationReviewIdentity(ep,rows,depth,a,ea,b,eb)
        assertEquals(key(),key())
        for (other in listOf(key(depth=2001.0),key(a=null),key(ea=21.0),key(b=99.0),key(eb=null),
                key(ep=fixed.copy(epochBtjd=3991.435341)),key(rows=listOf(sources.first().copy(sha="b".repeat(64))))))
            assertNotEquals(key(),other)
    }
}
