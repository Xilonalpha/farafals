package com.synthesis.service.worker

import com.synthesis.engine.xilon.RawFitsCadence
import com.synthesis.engine.xilon.isolatedDipEpoch
import com.synthesis.engine.xilon.measureIsolatedDip
import com.google.gson.JsonParser
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HunterMonoScienceTest {
    private val t0 = 1660.0
    private val cadence = 120.0 / 86400.0
    // Deterministic mathematical regression samples, never observation receipts.
    private fun samples(events: Set<Int> = (25..29).toSet()) = (0..60).map { i ->
        val f = if (i in events) 0.99 else 1.0 + ((i % 3) - 1) * 0.0001
        RawFitsCadence(t0 + cadence * i, f, f - 1.0, 0.0001)
    }

    @Test fun screeningPreservesTimingAndMeasuresOnlyObservableThresholdDescriptors() {
        val x = requireNotNull(measureIsolatedDip(samples()))
        assertEquals(x.epochBtjd, isolatedDipEpoch(samples())!!, 0.0)
        assertEquals(t0 + 27 * cadence, x.epochBtjd, 1e-10)
        assertEquals(10_000.0, x.relativeDepthPpm!!, 1e-6)
        assertEquals(8.0 / 60.0, x.lowerThresholdWidthHours, 1e-9)
        assertEquals(12.0 / 60.0, x.upperThresholdWidthHours, 1e-9)
        assertTrue(x.beforeBtjd < x.firstBelowBtjd && x.lastBelowBtjd < x.afterBtjd)
        assertEquals(61, x.distinctUsableCadences)
        assertEquals(5, x.belowThresholdCadences)
    }

    @Test fun noMeasurementForUngroundedRepeatedOrDuplicatePoints() {
        assertNull(measureIsolatedDip(samples((25..29).toSet() + (40..44))))
        assertNull(measureIsolatedDip(samples().filterIndexed { i, _ -> i != 24 }))
        assertNull(measureIsolatedDip(samples(setOf(25,26)).let { it + it[25].copy() + it[26].copy() }))
        assertNull(measureIsolatedDip(samples(emptySet())))
    }

    @Test fun receiptConservesProductAndNoInventedOrbitalParameters() {
        val x = requireNotNull(measureIsolatedDip(samples()))
        val sha = "0123456789abcdef".repeat(4)
        // Production-format identity fixture only; no such observation is asserted here.
        val filename = "tess2000000000000-s0019-0000000000000001-0000-s_lc.fits"
        val url = com.synthesis.engine.xilon.HunterProduct(1,19,filename).url
        val event = HunterMonoReceipt.event(19, filename, url, sha, x)
        val product = JSONObject().put("sector",19).put("filename",filename).put("url",url)
            .put("sha256",sha).put("timeReference","BTJD_TDB").put("cadenceSeconds",120)
            .put("fluxColumn","PDCSAP_FLUX").put("qualityPolicy","QUALITY_ZERO")
            .put("samplingPolicy","NATIVE_TIMESTAMPS").put("rawCadences",61).put("retainedCadences",61)
        val trace = JSONObject().put("scope", "SINGLE_DIP_SCREEN_ONLY_NOT_A_CONFIRMED_EVENT")
            .put("tic", 1).put("timeReference","BTJD_TDB").put("products",JSONArray().put(product))
            .put("candidateDips", JSONArray().put(event)).put("periodDays", JSONObject.NULL)
        val saved = PlanetHunterEvidenceExport.Snapshot(null, null, "", "", 1, 0, 1,
            allStoredSignals = mapOf("mono_screen_$sha" to trace.toString()))
        val root = JsonParser.parseString(PlanetHunterEvidenceExport.json(saved)).asJsonObject
        assertTrue(root.get("candidate").isJsonNull)
        val mono = root.getAsJsonArray("single_dip_screens")[0].asJsonObject
        assertTrue(mono.get("periodDays").isJsonNull)
        val emitted = mono.getAsJsonArray("candidateDips")[0].asJsonObject
        assertEquals(sha, emitted.get("sha256").asString)
        val measured = emitted.getAsJsonObject("measurement")
        assertTrue(measured.get("physicalTransitDurationHours").isJsonNull)
        assertTrue(measured.get("depthUncertaintyPpm").isJsonNull)
        assertEquals(10_000.0, measured.get("dipDepthPpm").asDouble, 1e-6)
        val csv = PlanetHunterEvidenceExport.csv(saved)
        assertTrue(csv.contains("\"mono_thresholdWidthLowerHours\""))
        assertTrue(csv.contains("\"mono_product_sha256\""))
        assertTrue(csv.contains("\"$sha\""))
    }
}
