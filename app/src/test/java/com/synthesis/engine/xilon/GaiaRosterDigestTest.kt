package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test

class GaiaRosterDigestTest {
    @Test fun exactIdentityDiffersEvenWhenTheCountIsEqual() {
        fun digest(vararg ids: String) = GaiaRosterDigest().apply { ids.forEach(::add) }.finish()
        assertEquals(digest("1", "9223372036854775807"),digest("01","9223372036854775807"))
        assertNotEquals(digest("1", "9223372036854775807"),digest("2","9223372036854775807"))
        assertThrows(IllegalArgumentException::class.java) { digest("1","1") }
        assertThrows(IllegalArgumentException::class.java) { digest("9","8") }
        assertThrows(IllegalArgumentException::class.java) { digest("1.0") }
        assertEquals("42",vettingTic("TIC 000000000042"))
    }
}
