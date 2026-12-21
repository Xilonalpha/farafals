package com.synthesis

import com.synthesis.engine.xilon.HunterEphemeris
import com.synthesis.engine.xilon.HunterProduct
import com.synthesis.engine.xilon.PixelAudit
import com.synthesis.service.worker.HunterVettingProduct
import com.synthesis.service.worker.hunterPixelReceipt
import com.synthesis.service.worker.hunterVettingIdentity
import org.junit.Assert.*
import org.junit.Test

class HunterVettingReceiptTest {
    private val lc = HunterProduct(25155310L,98,"tess2025312202959-s0098-0000000025155310-0298-s_lc.fits")
    private val product = HunterVettingProduct(lc,"a".repeat(64),"A")
    private val eph = HunterEphemeris(25155310,3.288894,3991.435340,3.083)

    @Test fun productDigestGroupAndFixedEphemerisAreBoundToAResumeKey() {
        val x = hunterVettingIdentity(eph,listOf(product))
        assertEquals(x,hunterVettingIdentity(eph,listOf(product)))
        assertNotEquals(x,hunterVettingIdentity(eph.copy(periodDays = 3.28),listOf(product)))
        assertNotEquals(x,hunterVettingIdentity(eph,listOf(product.copy(sha="b".repeat(64)))))
        assertNotEquals(x,hunterVettingIdentity(eph,listOf(product.copy(group="B"))))
    }

    @Test fun nearbyAndUnavailableAreNotMadeIntoAConfirmationOrAnUncertainty() {
        val result = hunterPixelReceipt(98,product.sha,"A",PixelAudit(status="NEAR_TARGET",offset=.241))
        assertEquals("NEAR_TARGET",result.getString("status"))
        assertEquals(.241,result.getDouble("centroidOffsetPixels"),0.0)
        assertTrue(result.isNull("centroidUncertaintyPixels"))
        assertTrue(result.getString("scope").contains("NOT_A_PRF_CONFIRMATION"))
        val unavailable = hunterPixelReceipt(98,product.sha,"B",PixelAudit("DOWNLOAD_FAILED"))
        assertTrue(unavailable.isNull("centroidOffsetPixels"))
        assertEquals("DOWNLOAD_FAILED",unavailable.getString("status"))
    }
}
