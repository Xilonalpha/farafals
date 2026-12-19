package com.synthesis

import com.synthesis.data.gwosc.GwoscExplorer
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import org.junit.Assert.*
import org.junit.Test

class GwoscExplorerTest {
    private fun fixture(name: String): String =
        checkNotNull(javaClass.getResourceAsStream("/gwosc/$name.json")).bufferedReader().use { it.readText() }

    @Test fun publishedGatewayRetainsPinnedEventDetectorAndPreferredUncertainty() {
        val event = GwoscExplorer.parseEvent("GW150914-v3", fixture("event"))
        assertEquals(listOf("H1", "L1"), event.detectors)
        assertEquals("GWTC-1-confident", event.catalog)
        assertEquals(1126259462.4, event.gps, 0.0)
        val estimates = GwoscExplorer.parseEstimates(fixture("parameters"))
        assertTrue(estimates.any { it.low != null && it.high != null && it.pipeline == "lalinference" })
        val product = GwoscExplorer.parseProduct(event, "H1", fixture("index"))
        assertEquals(1126259447L, product.startGps)
        assertTrue(runCatching { GwoscExplorer.parseProduct(event, "L1", fixture("index")) }.isFailure)
        assertTrue(runCatching {
            GwoscExplorer.parseProduct(event, "H1", fixture("index").replace("gwosc.org", "example.com"))
        }.isFailure)
        assertTrue(runCatching { GwoscExplorer.parseEvent("GW150914-v2", fixture("event")) }.isFailure)
    }

    @Test fun syntheticFormatFixtureTestsMissingSamplesAndRejectsMismatchOrTruncation() {
        val event = GwoscExplorer.parseEvent("GW150914-v3", fixture("event"))
        val product = GwoscExplorer.parseProduct(event, "H1", fixture("index"))
        val n = 4096 * 32
        fun gzip(detector: String, count: Int): ByteArray = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).bufferedWriter().use { w ->
                w.write("# Test waveform $detector\n# This file has 4096 samples per second\n# starting GPS 1126259447 duration 32\n")
                repeat(count) { w.write(if (it == 0) "NaN\n" else "1e-20\n") }
            }
        }.toByteArray()
        val record = GwoscExplorer.parseStrain(event, product, gzip("H1", n))
        assertEquals(n, record.samples.size)
        assertTrue(record.samples[0].isNaN())
        assertEquals(1e-20, record.samples[1], 0.0)
        val csv = GwoscExplorer.csv(record).decodeToString()
        assertTrue(csv.contains(product.source))
        assertTrue(csv.contains(record.sha256))
        assertTrue(csv.lineSequence().drop(1).first().endsWith(",0,"))
        assertTrue(runCatching { GwoscExplorer.parseStrain(event, product, gzip("L1", n)) }.isFailure)
        assertTrue(runCatching { GwoscExplorer.parseStrain(event, product, gzip("H1", n - 1)) }.isFailure)
    }
}

