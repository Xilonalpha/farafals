package com.synthesis.engine.xilon

import java.math.BigInteger
import org.junit.Assert.*
import org.junit.Test

class HunterChronologicalSpaceTest {
    private fun product(sector: Int, fast: Boolean = false, release: Int = 120, tic: Long = 1): HunterProduct =
        HunterProduct(tic, sector, "tess2018206045859-s%04d-%016d-%04d-%s.fits".format(
            java.util.Locale.ROOT, sector, tic, release, if (fast) "a_fast-lc" else "s_lc"))

    @Test fun rankVisitsExactlyEveryChronologicalPlanAndNeverRepeatsASector() {
        val standard = listOf(product(1), product(3), product(5))
        val fast = listOf(product(1,true), product(3,true), product(4,true))
        val groups = (standard + fast).groupBy { it.sector }.toSortedMap().values.toList()
        val expected = mutableSetOf<HunterPair>()
        fun exhaustive(prefix: List<HunterProduct>, i: Int) {
            if (i == groups.size) {
                for (n in 1 until prefix.size) expected += HunterPair(prefix.take(n), prefix.drop(n))
                return
            }
            exhaustive(prefix, i + 1)
            for (p in groups[i]) exhaustive(prefix + p, i + 1)
        }
        exhaustive(emptyList(), 0)
        val actual = HunterChronologicalSpace.from(standard, fast)
        assertEquals(expected.size.toBigInteger(), actual.count)
        val got = (0 until expected.size).map {
            val p = actual.planAt(it.toBigInteger())
            assertEquals(it.toBigInteger(), actual.ordinalOf(p))
            p
        }
        assertEquals(expected.size, got.distinct().size)
        assertEquals(expected, got.toSet())
        assertThrows(IllegalArgumentException::class.java) { actual.planAt(actual.count) }
        assertThrows(IllegalArgumentException::class.java) { actual.planAt(BigInteger.ONE.negate()) }
    }

    @Test fun duplicateRowsAreInvariantWhileConflictingRevisionsAndCampaignsStayOut() {
        val standard = listOf(product(1), product(2), product(2, release = 121), product(3), product(1751))
        val fast = listOf(product(2,true))
        val s = HunterChronologicalSpace.from(standard, fast)
        assertEquals(1, s.ambiguousCadenceSlots)
        assertEquals(1, s.excludedCampaignProducts)
        assertEquals(3, s.productCount)
        assertEquals(BigInteger.valueOf(5), s.count)
        assertEquals(s.identity, HunterChronologicalSpace.from(standard.reversed() + standard, fast + fast).identity)
        assertNotEquals(s.identity, HunterChronologicalSpace.from(standard.dropLast(1), fast).identity)
        assertNull(s.ordinalOf(HunterPair(product(1), product(2))))
        val last = s.planAt(s.count - BigInteger.ONE)
        assertEquals(s.count - BigInteger.ONE, s.ordinalOf(last))
    }

    @Test fun hundredSectorsAreExactAndSeekablePastLongWithoutEnumeration() {
        val n = 100
        val s = HunterChronologicalSpace.from((1..n).map { product(it) }, emptyList())
        val resultByBinomialIdentity = BigInteger.ONE.shiftLeft(n - 1) * (n - 2).toBigInteger() + BigInteger.ONE
        assertEquals(resultByBinomialIdentity, s.count)
        val pos = s.count - 123.toBigInteger()
        assertTrue(pos > Long.MAX_VALUE.toBigInteger())
        assertEquals(pos, s.ordinalOf(s.planAt(pos)))
    }

    @Test fun realBothCadencesForL9859GiveExactIndependentCount() {
        val tic = 307210830L
        val std = HunterSectorPlanner.productsForCadence(tic, 120)
        val fast = HunterSectorPlanner.productsForCadence(tic, 20)
        val s = HunterChronologicalSpace.from(std, fast)
        val multiplicities = (std + fast).groupBy { it.sector }.toSortedMap().values.map { it.size.toBigInteger() }
        var pref = BigInteger.ONE
        var expected = BigInteger.ZERO
        // Disjoint cases by first holdout sector: any nonempty prefix discovery set,
        // select one cadence at that first holdout, arbitrary remaining holdout choices.
        for (i in multiplicities.indices) {
            val tail = multiplicities.drop(i + 1).fold(BigInteger.ONE) { p, m -> p * (m + BigInteger.ONE) }
            val m = multiplicities[i]
            expected += (pref - BigInteger.ONE) * m * tail
            pref *= m + BigInteger.ONE
        }
        assertEquals(s.count, expected)
        assertEquals(BigInteger("7066549719361"), s.count)
        assertEquals(27, s.sectorCount)
        assertEquals(47, s.productCount)
        assertEquals(s.count - BigInteger.ONE, s.ordinalOf(s.planAt(s.count - BigInteger.ONE)))
    }
}
