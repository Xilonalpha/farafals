package com.synthesis.viewmodel.exoplanet

import com.synthesis.domain.model.exoplanet.MastBatchSignalStatus
import com.synthesis.engine.xilon.HunterEphemeris
import com.synthesis.engine.xilon.catalogTiming
import com.synthesis.service.worker.HunterExoMast
import org.junit.Assert.assertEquals
import org.junit.Test

class MastBatchSignalReviewerTest {
    @Test
    fun redetectionOfOfficialTceDoesNotSuppressAnAdditionalSignal() {
        val tic = 231717326L
        val ref = HunterExoMast.Ref("s0064-s0064", 1)
        val archived = checkNotNull(javaClass.getResource("/hunter/tic231717326/s0064-s0064-tce1.json")).readText()
        val known = HunterExoMast.ephemeris(archived, tic, ref)
        // The extra ephemeris is a policy-only negative control, not a real observation.
        val controls = listOf(BatchSignal(1, known), BatchSignal(2, HunterEphemeris(tic, 7.732, known.epochBtjd, 1.0)))
        val rows = MastBatchReviewPolicy.review(controls, listOf(BatchCatalogEvent(known, ref.label, false)),
            emptyList(), known.epochBtjd - 7, known.epochBtjd + 18)
        assertEquals(listOf(MastBatchSignalStatus.KNOWN_TCE, MastBatchSignalStatus.NO_MATCH_REVIEW), rows.map { it.status })
        assertEquals(listOf(ref.label), rows.first().references)
    }

    @Test
    fun incompleteCatalogNeverBecomesNoMatch() {
        val signal = BatchSignal(1, HunterEphemeris(123L, 3.2, 2001.4, 2.0))
        val row = MastBatchReviewPolicy.review(listOf(signal), emptyList(), listOf("Exo.MAST TCE"),
            1999.0, 2029.0).single()
        assertEquals(MastBatchSignalStatus.CATALOG_INCOMPLETE, row.status)
    }

    @Test
    fun harmonicDoesNotBecomeKnownPlanetAndWrongTicCannotMatch() {
        val signal = BatchSignal(1, HunterEphemeris(123L, 3.2, 2001.4, 2.0))
        val harmonic = BatchCatalogEvent(HunterEphemeris(123L, 6.4, 2001.4, 2.0), "harmonic", true)
        val wrongTic = BatchCatalogEvent(HunterEphemeris(321L, 3.2, 2001.4, 2.0), "wrong TIC", true)
        val row = MastBatchReviewPolicy.review(listOf(signal), listOf(harmonic, wrongTic), emptyList(),
            1999.0, 2029.0).single()
        assertEquals(MastBatchSignalStatus.POSSIBLE_ALIAS, row.status)
        assertEquals(listOf("harmonic"), row.references)
    }
    private fun nasaRows(name: String): List<com.synthesis.data.remote.dto.ConfirmedExoplanetDto> =
        com.google.gson.Gson().fromJson(
            checkNotNull(javaClass.getResource("/catalog-identity/$name")).readText(),
            Array<com.synthesis.data.remote.dto.ConfirmedExoplanetDto>::class.java
        ).toList()

    @Test
    fun archivedNasaEpochAndTimingErrorsControlTheExactSignalAssociation() {
        val rows = nasaRows("nasa-pscomppars-timing.json")
        val archived = rows.single { it.plName == "WASP-19 b" }
        val timing = checkNotNull(archived.catalogTiming())
        checkNotNull(timing.errors)
        val known = timing.ephemeris
        val from = known.epochBtjd - 1
        val to = from + 20
        val event = BatchCatalogEvent(known, "NASA PSCompPars • WASP-19 b", true, timing)
        fun status(local: HunterEphemeris, record: BatchCatalogEvent = event, start: Double = from, end: Double = to) =
            MastBatchReviewPolicy.review(listOf(BatchSignal(1, local)), listOf(record), emptyList(), start, end).single().status

        assertEquals(MastBatchSignalStatus.KNOWN_CONFIRMED, status(known))
        // These ephemeris changes are test-only controls, not astronomical observations.
        assertEquals(MastBatchSignalStatus.NO_MATCH_REVIEW, status(known.copy(epochBtjd = known.epochBtjd + known.periodDays * 0.4)))
        assertEquals(MastBatchSignalStatus.NO_MATCH_REVIEW, status(known.copy(periodDays = known.periodDays * 1.04)))
        assertEquals(MastBatchSignalStatus.CATALOG_INCOMPLETE, status(known, event.copy(timing = timing.copy(errors = null))))
        assertEquals(MastBatchSignalStatus.CATALOG_INCOMPLETE, status(known, event, known.epochBtjd - 0.1, known.epochBtjd + 0.1))
        val far = known.epochBtjd + known.periodDays * 100_000
        assertEquals(MastBatchSignalStatus.CATALOG_INCOMPLETE, status(known, event, far, far + 10))
        org.junit.Assert.assertNull(rows.single { it.plName == "GJ 367 b" }.catalogTiming())
        org.junit.Assert.assertNull(archived.copy(transitMidpointReference = "another publication").catalogTiming()?.errors)
    }

    @Test
    fun archivedMultiplanetHostWithUnspecifiedTimeScaleRemainsHostLevel() {
        val rows = nasaRows("nasa-toi270-pscomppars.json")
        assertEquals(setOf("TOI-270 b", "TOI-270 c", "TOI-270 d"), rows.map { it.plName }.toSet())
        org.junit.Assert.assertTrue(rows.all { it.ticId == "TIC 259377017" && it.catalogTiming() == null })
    }

    @Test
    fun reviewUsesOfficialTceAndDistinguishesFailedCatalogueFromSuccessfulEmptyCatalogue() = kotlinx.coroutines.runBlocking {
        val tic = 231717326L
        val resource = "/hunter/tic231717326/"
        fun json(file: String) = com.google.gson.JsonParser.parseString(
            checkNotNull(javaClass.getResource(resource + file)).readText()).asJsonObject
        val official = json("s0064-s0064-tce1.json").getAsJsonObject("DV Data Header")
        val start = official.get("TSTART").asDouble
        val end = official.get("TSTOP").asDouble
        // This is a DTO-boundary replay of archived metadata; no synthetic points are inferred as observations.
        val result = com.synthesis.engine.xilon.RealFitsBlsResult(
            ticId = tic.toString(), dataUri = "metadata-only-in-JVM-test", provenance = "archived Exo.MAST fixture",
            sectorLabel = "Sector 64", fluxColumnUsed = "PDCSAP_FLUX", totalRawRows = 2,
            validCadences = 2, baselineDays = end - start, bestPeriodDays = official.get("TPERIOD").asDouble,
            bestEpochBtjd = official.get("TEPOCH").asDouble, transitDepthPpm = official.get("TDEPTH").asDouble,
            transitDurationHours = official.get("TDUR").asDouble, blsSde = 4.0, oddDepthPpm = null,
            evenDepthPpm = null, oddEvenSigmaDiff = null, secondaryDepthPpm = null,
            secondarySnr = null, phaseFoldedPoints = emptyList(), periodogramTop = emptyList(),
            cadences = listOf(start, end).map { com.synthesis.engine.xilon.RawFitsCadence(it, Double.NaN, Double.NaN) },
            fileSizeKb = 0, qualityFlagStatus = "FILTERED_QUALITY_ZERO", detectionStatus = "SIGNIFICANT_TRANSIT",
            distinctTransitEpochsCount = 2, headerTicIdVerified = true)
        val archive = proxy(com.synthesis.data.remote.api.ExoplanetArchiveApi::class.java) { method, _ ->
            when (method) {
                "queryConfirmedTable", "queryToiTable" -> emptyList<Any>()
                else -> error("Unexpected call: $method")
            }
        }
        fun exo(behavior: Int) = proxy(com.synthesis.data.remote.api.MastExoApi::class.java) { method, args ->
            when (method) {
                "getTces" -> when (behavior) {
                    0 -> json("list.json")
                    1 -> throw java.io.IOException("test-only unavailable catalogue")
                    else -> com.google.gson.JsonParser.parseString("""{"TCE":[]}""").asJsonObject
                }
                "getDvInfo" -> json("${args[2]}-tce${args[1]}.json")
                else -> error("Unexpected call: $method")
            }
        }
        val checked = (0..2).map { MastBatchSignalReviewer(archive, exo(it)).review(result).single() }
        assertEquals(listOf(MastBatchSignalStatus.KNOWN_TCE, MastBatchSignalStatus.CATALOG_INCOMPLETE,
            MastBatchSignalStatus.NO_MATCH_REVIEW), checked.map { it.status })
        org.junit.Assert.assertTrue(checked[0].references.any { "s0064-s0064" in it })
    }

    private fun <T> proxy(type: Class<T>, call: (String, Array<out Any?>) -> Any?): T = type.cast(
        java.lang.reflect.Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, method, args ->
            call(method.name, args ?: emptyArray())
        }
    )

}
