package com.synthesis.data.repository.terra

import com.google.gson.JsonParser
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test

class AdvancedNoaaGoesTest {
    @Test fun picksLatestValidLongBandAndRejectsFutureAndShortBand() {
        val payload = JsonParser.parseString("""[
            {"time_tag":"2026-12-18T05:02:00Z","energy":"0.05-0.4nm","flux":1e-4},
            {"time_tag":"2026-12-18T05:01:00Z","energy":"0.1-0.8nm","flux":1e-7},
            {"time_tag":"2026-12-18T05:03:00Z","energy":"0.1-0.8nm","flux":1e-3},
            {"time_tag":"2026-12-18T05:00:00Z","energy":"0.1-0.8nm","flux":1e-8},
            {"time_tag":"2026-12-18T05:02:00Z","energy":"0.1-0.8nm","flux":"NaN"},
            null
        ]""").asJsonArray
        val now = Instant.parse("2026-12-18T05:02:00Z")
        val result = checkNotNull(parsePrimaryGoesLongBand(payload, now))
        assertEquals(1e-7, result.value, 0.0)
        assertEquals("2026-12-18T05:01:00Z", result.observedAtUtc)
        assertNull(parsePrimaryGoesLongBand(payload, Instant.EPOCH))
    }
}
