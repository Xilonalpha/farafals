package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test

class HunterQuadraticTransitProfileTest {
    @Test fun physicalConditionalGeometryMatchesBatman() {
        // Independent batman 2.5.3 with radius=.1, b=.5, duration=.13 d,
        // P=3 d, u=(.3,.2), e=0, exposure=120 s, 11 endpoint subsamples.
        val profile=requireNotNull(HunterPhysicalTransitProfile.fromGeometry(3.0,0.0,.13,.1,.5,.3,.2))
        val expected=listOf(.9889826002604392,.9895552395832968,.9979227126798982,.9999768417915317,1.0)
        val times=listOf(0.0,.03,.06,.065,.09)
        for(i in times.indices) {
            assertEquals(expected[i],1-.01*profile.exposureProfile(times[i],120.0/86400),2e-6)
            assertEquals(profile.exposureProfile(times[i],120.0/86400),
                profile.exposureProfile(-times[i],120.0/86400),1e-10)
        }
        assertEquals(0.0,profile.instantaneous(.065+1e-8),0.0)
        assertEquals(profile.instantaneous(0.02),profile.shifted(.5).instantaneous(1.52),1e-10)
    }

    @Test fun conditionalGrazingAndInvalidGeometries() {
        val central=requireNotNull(HunterPhysicalTransitProfile.fromGeometry(2.0,0.0,.1,.1,0.0,.3,.2))
        val graze=requireNotNull(HunterPhysicalTransitProfile.fromGeometry(2.0,0.0,.1,.1,1.05,.3,.2))
        assertTrue(graze.instantaneous(0.0) < central.instantaneous(0.0))
        assertTrue(central.instantaneous(0.0)>1.0)
        assertEquals(0.0,graze.instantaneous(.051),0.0)
        assertNull(HunterPhysicalTransitProfile.fromGeometry(2.0,0.0,.2,.1,1.1,.3,.2))
        assertNull(HunterPhysicalTransitProfile.fromGeometry(2.0,0.0,.2,.1,.4,.7,.5))
        assertNull(HunterPhysicalTransitProfile.fromGeometry(2.0,0.0,.2,.1,.4,.1,-.2))
    }
}
