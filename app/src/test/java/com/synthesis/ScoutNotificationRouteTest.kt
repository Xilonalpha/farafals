package com.synthesis

import com.synthesis.ui.navigation.ScoutNotificationRoute
import org.junit.Assert.*
import org.junit.Test

class ScoutNotificationRouteTest {
    @Test fun acceptsOnlyCanonicalPositiveTicOnXilonDestination() {
        assertEquals("25155310", ScoutNotificationRoute.parse("xilon", "25155310"))
        for (invalid in listOf(null, "0", "0123", "-8", "1234567890123", "123?tic=89", " 123")) {
            assertNull(ScoutNotificationRoute.parse("xilon", invalid))
        }
        assertNull(ScoutNotificationRoute.parse("other", "25155310"))
    }
}
