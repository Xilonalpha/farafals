package com.synthesis

import com.synthesis.engine.xilon.TessEbSnapshot
import org.junit.Assert.*
import org.junit.Test

class TessEb105Test {
    @Test fun targetWarnings() {
        for (id in listOf("3815360","3816260","3921749","10756751","10838695")) {
            assertTrue(TessEbSnapshot.contains("TIC 000$id"))
            assertTrue(TessEbSnapshot.contains(id))
            assertFalse(TessEbSnapshot.contains("${id}x"))
        }
        assertFalse(TessEbSnapshot.contains("0"))
    }
}
