package com.synthesis

import com.synthesis.engine.xilon.gaiaAngularSeparationArcsec
import org.junit.Assert.assertEquals
import org.junit.Test

class GaiaGeometry106Test {
    @Test fun wraparound() = assertEquals(7.2, gaiaAngularSeparationArcsec(359.999, 0.0, 0.001, 0.0), 1e-6)
    @Test fun pole() = assertEquals(0.0, gaiaAngularSeparationArcsec(0.0, 90.0, 180.0, 90.0), 1e-6)
    @Test fun meridian() = assertEquals(36.0, gaiaAngularSeparationArcsec(12.0, 89.98, 12.0, 89.99), 1e-6)
}
