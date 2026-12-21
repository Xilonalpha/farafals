package com.synthesis.engine.xilon

import com.google.gson.Gson
import com.synthesis.data.remote.dto.ConfirmedExoplanetDto
import org.junit.Assert.*
import org.junit.Test

class HunterOrbitalAssociationTest {
    @Test fun noPredictedCentreDoesNotMatch() {
        val nominal = HunterEphemeris(42, 4.0, 1000.0, 2.0)
        assertNull(HunterTceMatcher.compare(nominal, nominal, 1001.1, 1002.9))
        val match = requireNotNull(HunterTceMatcher.compare(nominal, nominal, 1000.0, 1020.0))
        assertEquals(6L, match.predictedLongEvents)
    }

    @Test fun coherentlyPropagatesOverManyCyclesAndRejectsLateDrift() {
        val reference = HunterEphemeris(42, 4.0, 1000.0, 2.0)
        val local = reference.copy(periodDays = 4.005)
        val fine = requireNotNull(HunterTceMatcher.compare(local, reference, 1000.0, 1025.0))
        assertEquals(7L, fine.predictedLongEvents)
        assertEquals(0.030, fine.maximumPhaseErrorDays, 1e-12)
        assertNull(HunterTceMatcher.compare(local, reference, 1000.0, 1100.0))
    }

    @Test fun sourceLimitsAndErrorGrowthRemainConservative() {
        val archived = Gson().fromJson(
            requireNotNull(javaClass.getResource("/catalog-identity/nasa-pscomppars-timing.json")).readText(),
            Array<ConfirmedExoplanetDto>::class.java
        ).single { it.plName == "WASP-19 b" }
        val host = archived.copy(periodLimit = 0, epochLimit = 0)
        val record = requireNotNull(host.catalogTiming(requireMeasuredFlags = true))
        val model = record.ephemeris
        val start = model.epochBtjd - 1
        val end = start + 20
        assertTrue(record.supportsDirectMatch(model, start, end))
        assertFalse(record.supportsDirectMatch(model, model.epochBtjd - 0.1, model.epochBtjd + 0.1))
        assertFalse(record.supportsDirectMatch(model, end + 100_000, end + 100_010))
        assertNull(host.copy(epochLimit = 1).catalogTiming(requireMeasuredFlags = true)?.errors)
        assertNull(archived.catalogTiming(requireMeasuredFlags = true)?.errors)
        assertNull(host.copy(transitMidpointReference = "another publication").catalogTiming()?.errors)
    }
}
