package com.synthesis

import com.synthesis.engine.xilon.vettingTic
import org.junit.Assert.*
import org.junit.Test

class VettingIdentity98Test {
    @Test fun exactIdentifiersOnly() {
        assertEquals("150428135", vettingTic(" tic 150428135 "))
        assertEquals("42", vettingTic("42"))
        for (bad in listOf("0", "TIC 12-34", "TOI-123.01", "1TIC2", "", "1234567890123")) {
            assertNull(bad, vettingTic(bad))
        }
    }
}
