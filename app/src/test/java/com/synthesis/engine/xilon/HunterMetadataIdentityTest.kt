package com.synthesis.engine.xilon

import org.junit.Assert.*
import org.junit.Test

class HunterMetadataIdentityTest {
    private fun product(sector: Int, fast: Boolean = false): HunterProduct =
        HunterProduct(1, sector, "tess2026001000000-s%04d-0000000000000001-0300-%s.fits".format(
            java.util.Locale.ROOT, sector, if (fast) "a_fast-lc" else "s_lc"))

    @Test fun bothPlanGeneratorsRejectMismatchedEmbeddedIdentityAndCadence() {
        for (invalid in listOf(product(1).copy(sector = 2), product(1).copy(tic = 2), product(1, true), product(0))) {
            assertThrows(IllegalArgumentException::class.java) {
                HunterChronologicalSpace.from(listOf(invalid), emptyList())
            }
            assertThrows(IllegalArgumentException::class.java) {
                HunterChronologicalWindows.ordered(listOf(invalid), emptyList(),
                    HunterChronologicalWindows.CadencePolicy.STANDARD_ONLY)
            }
        }
        val ordered = listOf(product(1), product(2))
        assertEquals(1, HunterChronologicalWindows.windows(ordered, emptyList()).count())
        assertEquals(java.math.BigInteger.ONE, HunterChronologicalSpace.from(ordered, emptyList()).count)
    }

    @Test fun numberedSpecialCampaignDoesNotBecomeAnAutomaticHoldout() {
        val ordinary = HunterPair(listOf(product(95)), listOf(product(96)))
        val planned = HunterSectorPlanner.choose(ordinary, listOf(product(1751)))
        assertEquals(ordinary, planned.pair)
        assertFalse(1751 in planned.indexedSectors)
        assertThrows(IllegalArgumentException::class.java) {
            HunterSectorPlanner.choose(HunterPair(listOf(product(95)), listOf(product(1751))), emptyList())
        }
    }
}
