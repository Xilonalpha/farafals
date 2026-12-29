package com.synthesis

import com.synthesis.data.neo.OfficialNeoFeeds
import com.synthesis.data.neo.OfficialNeoFeeds.Feed
import org.junit.Assert.*
import org.junit.Test

class OfficialNeoFeedsTest {
    private fun fixture(name: String): String = checkNotNull(javaClass.getResourceAsStream("/neo/$name"))
        .bufferedReader().use { it.readText() }

    @Test fun officialCadAndEsaCloseKeepProviderTimeAndUnitsSeparateFromRisk() {
        val cad = OfficialNeoFeeds.parse(Feed.JPL_CLOSE, fixture("jpl-cad.json")).rows.single()
        val esa = OfficialNeoFeeds.parse(Feed.ESA_CLOSE, fixture("esa-close.txt")).rows.single()
        assertEquals("2018 FQ4", cad.designation)
        assertEquals(cad.designation, esa.designation)
        assertTrue(cad.text.contains("00:36 TDB · 0.0428612578924717 au"))
        assertTrue(esa.text.contains("2026-12-19 · 6411935 km · 0.042861 au"))
        assertFalse(esa.text.contains("IP cumulată"))
    }

    @Test fun onlyOfficialRiskFeedsDisplayPublishedCumulativeProbabilities() {
        val sentry = OfficialNeoFeeds.parse(Feed.JPL_RISK, fixture("jpl-sentry.json")).rows.single()
        val esa = OfficialNeoFeeds.parse(Feed.ESA_RISK, fixture("esa-risk.txt"))
        assertTrue(sentry.text.contains("IP cumulată 2.952e-06"))
        assertTrue(esa.rows.single().text.contains("IP cumulată 1.68E-4"))
        assertTrue(esa.rows.single().text.contains("IP max. 1.51E-4"))
        assertEquals("2026-12-19 11:34 UTC", esa.providerUpdated)
    }

    @Test fun exportPreservesOfficialOriginalAndRetrievalProvenance() {
        val raw = fixture("jpl-cad.json")
        val verified = OfficialNeoFeeds.parse(Feed.JPL_CLOSE, raw).copy(
            originalText = raw, receivedUtc = java.time.Instant.parse("2026-12-19T13:00:00Z")
        )
        val artifact = com.google.gson.JsonParser.parseString(
            OfficialNeoFeeds.export(Feed.JPL_CLOSE, verified).decodeToString()
        ).asJsonObject
        assertEquals(raw, artifact["original_body_text"].asString)
        assertEquals(Feed.JPL_CLOSE.url, artifact["source_url"].asString)
        assertEquals("2026-12-19T13:00:00Z", artifact["retrieved_utc"].asString)
        assertEquals(64, artifact["body_text_sha256_utf8"].asString.length)
    }

    @Test fun mismatchedVersionOrInvalidProbabilityCannotLookLikeAnEmptyList() {
        assertTrue(runCatching {
            OfficialNeoFeeds.parse(Feed.JPL_CLOSE, fixture("jpl-cad.json").replace("\"1.5\"", "\"9.0\""))
        }.isFailure)
        assertTrue(runCatching {
            OfficialNeoFeeds.parse(Feed.ESA_RISK, fixture("esa-risk.txt").replace("1.68E-4", "1.01"))
        }.isFailure)
        assertTrue(runCatching { OfficialNeoFeeds.parse(Feed.ESA_CLOSE, "<html>Maintenance</html>") }.isFailure)
    }
}
