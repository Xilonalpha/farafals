package com.synthesis.service

import org.junit.Assert.assertEquals
import org.junit.Test

class GaiaHostTest {
    @Test fun compareMeanCoordinates() {
        // Astropy 8.0.3 apply_space_motion from J2016 then FK5(equinox=JD 2461392.5 TT).
        fun checkHost(id: String, ra: Double, dec: Double) {
            val (a,d) = GaiaHost.catalog.getValue(id).meanOfDate(1797552000000L)
            assertEquals(id, ra, a, 1.0/3600)
            assertEquals(id, dec, d, 1.0/3600)
        }
        checkHost("k2_18b", 172.90783199479634, 7.438521701561217)
        checkHost("ross128b", 177.28507905716847, 0.6454955667096084)
        checkHost("kepler186f", 298.871176178214, 44.027200597536705)
        checkHost("trappist1", 346.97779366603504, -4.898857732209391)
        checkHost("kepler452b", 296.21767768500126, 44.34367744475824)
        checkHost("wolf1069b", 306.6737228451252, 58.66652626967776)
        checkHost("toi700d", 97.11223290658985, -65.59666810091475)
        checkHost("proxima_b", 217.8904933715716, -62.79259496435806)
        checkHost("lhs1140b", 11.587052528480747, -15.128889152037756)
        checkHost("barnard_b", 269.7789750909032, 4.769963008338384)
        checkHost("dimidium", 344.6984578407045, 20.913947986591857)
        checkHost("wasp12b", 98.06676279331171, 29.651733564502994)
    }
}
