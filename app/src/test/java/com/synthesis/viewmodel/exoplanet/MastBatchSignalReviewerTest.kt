package com.synthesis.viewmodel.exoplanet

import com.synthesis.domain.model.exoplanet.MastBatchSignalStatus
import com.synthesis.engine.xilon.HunterEphemeris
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
}
