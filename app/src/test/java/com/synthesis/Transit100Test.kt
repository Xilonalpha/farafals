package com.synthesis

import com.synthesis.engine.xilon.*
import com.synthesis.domain.model.xilon.ArchivalCatalogStatus
import org.junit.Assert.*
import org.junit.Test

class Transit100Test {
    private fun row(t: Double, drop: Double) = RawFitsCadence(t, 1.0-drop, -drop, 0.001)
    @Test fun repeatsNeedDistinctDippedCadences() {
        val base = (1..8).map { row(it/10.0,0.0) }
        val one = base + row(0.0,0.01) + row(0.01,0.01)
        fun count(r: List<RawFitsCadence>) = supportedEpochs(r,0.0,1.0,2.4,0.01)
        // One independently supported epoch remains; duplicate timestamps cannot create a second.
        assertEquals(1,count(one + row(1.0,0.01) + row(1.0,0.01)))
        assertEquals(0,count(base + row(1.0,0.01) + row(1.0,0.01)))
        assertEquals(1,count(one))
        assertEquals(1,count(one + row(1.0,0.0001) + row(1.01,0.0001)))
        assertEquals(2,count(one + row(1.0,0.01) + row(1.01,0.01)))
    }
    @Test fun noAutomaticPromotion() {
        for (s in ArchivalCatalogStatus.values()) {
            assertEquals(s != ArchivalCatalogStatus.POTENTIAL_NEW_SIGNAL,
                XilonTransitDetector.needsCatalogReview(s,false))
        }
        assertTrue(XilonTransitDetector.needsCatalogReview(ArchivalCatalogStatus.NETWORK_UNAVAILABLE,true))
        assertFalse(XilonTransitDetector.needsCatalogReview(ArchivalCatalogStatus.CONFIRMED_PLANET_VALIDATION,true))
    }
}
