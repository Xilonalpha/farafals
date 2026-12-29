package com.synthesis.service

import org.junit.Assert.*
import org.junit.Test

class TransitAlertPolicyTest {
    @Test fun inverseReevaluatesForwardModelAtEvent() {
        val origin = 1_700_000_000_000L
        val expected = origin + 10_000_000L
        val forward: (Long) -> Double = { 3600.0 + (it - origin) / 86_400_000.0 * 1.0001 }
        val actual = TransitAlertPolicy.estimateEpochMillis(forward(expected), origin, forward)
        assertNotNull(actual)
        assertTrue(kotlin.math.abs(actual!! - expected) <= 1L)
    }

    @Test fun impossibleOrUnusableConversionIsNotReportedAsAnEpoch() {
        assertNull(TransitAlertPolicy.estimateEpochMillis(Double.NaN, 0) { 0.0 })
        assertNull(TransitAlertPolicy.estimateEpochMillis(0.0, 0) { null })
        assertNull(TransitAlertPolicy.estimateEpochMillis(1.0, 0) { 0.0 })
        assertNull(TransitAlertPolicy.estimateEpochMillis(1.0, Long.MAX_VALUE) { 0.0 })
    }

    @Test fun notificationIdentitySeparatesHostsSignalsAndEvents() {
        fun tag(tic: String, epoch: Double, period: Double = 2.0) =
            TransitAlertPolicy.eventTag(tic, "same name", period, epoch)
        val variants = listOf(tag("1", 10.0), tag("2", 10.0), tag("1", 11.0), tag("1", 10.0, 3.0))
        assertEquals(4, variants.toSet().size)
        assertEquals(variants[0], tag("1", 10.0))
    }
}
