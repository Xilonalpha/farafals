package com.synthesis.engine.xilon

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HunterSectorPlannerTest {
    @Test fun archivedProductMetadataReproducesBothRealRegressionSplits() {
        val l9859 = 307210830L
        val toi270 = 259377017L
        val rows = HunterSectorPlanner.snapshotProducts(setOf(l9859, toi270))
        fun plan(tic: Long, a: Int, b: Int): HunterSectorPlanner.Plan {
            val candidates = rows.getValue(tic)
            val split = HunterPair(candidates.single { it.sector == a }, candidates.single { it.sector == b })
            return HunterSectorPlanner.choose(split, candidates)
        }
        val l98 = plan(l9859, 10, 11)
        assertEquals(listOf(9, 10), l98.pair.discovery.map { it.sector })
        assertEquals(listOf(11, 12), l98.pair.validation.map { it.sector })
        assertTrue(l98.indexedSectors.size > 20)
        val toi = plan(toi270, 4, 5)
        assertEquals(listOf(3, 4), toi.pair.discovery.map { it.sector })
        assertEquals(listOf(5, 30), toi.pair.validation.map { it.sector })
    }

    @Test fun currentOfficialSnapshotSeparatesFastCadenceAndNonChronologicalCampaign() {
        val overlappingTic = 590241L // MAST sector 109, both official LC variants
        val campaignTic = 15899779L
        val inventory = HunterSectorPlanner.cadenceInventory(setOf(overlappingTic, campaignTic))
        val row = inventory.getValue(overlappingTic)
        assertTrue(109 in row.fastIndexedSectors)
        assertEquals(
            "tess2026277215959-s0109-0000000000590241-0311-s_lc.fits",
            row.standardSupplement.single { it.sector == 109 }.filename,
        )
        val campaign = inventory.getValue(campaignTic)
        assertEquals(listOf(1751), campaign.unsequencedCampaigns)
        assertTrue(campaign.standardSupplement.none { it.sector == 1751 })
        assertTrue(1751 !in campaign.fastIndexedSectors)
    }

    @Test fun requestedCadenceLooksUpBothPinnedFileIdentitiesWithoutMixing() {
        val tic = 590241L
        val std = HunterSectorPlanner.productsForCadence(tic, 120, requiredSector = 109).single()
        val fast = HunterSectorPlanner.productsForCadence(tic, 20, requiredSector = 109).single()
        assertTrue(std.filename.endsWith("-s_lc.fits"))
        assertTrue(fast.filename.endsWith("-a_fast-lc.fits"))
        assertEquals(109, std.sector)
        assertEquals(109, fast.sector)
        assertEquals(tic, fast.tic)
        assertTrue(HunterSectorPlanner.productsForCadence(tic, 20, 109, 1..108).isEmpty())
        assertTrue(HunterSectorPlanner.productsForCadence(tic, 20, 109, exclude = 109).isEmpty())
    }

    @Test fun enumeratesAllChronologicalCutsWithoutDoubleCountingACadence() {
        val tic = 590241L
        val standard = HunterSectorPlanner.productsForCadence(tic, 120)
        val fast = HunterSectorPlanner.productsForCadence(tic, 20)
        val windows = HunterChronologicalWindows.windows(standard, fast).toList()
        assertTrue(windows.isNotEmpty())
        assertEquals(windows, HunterChronologicalWindows.windows(standard.reversed(),fast.reversed()).toList())
        val groups = windows.groupBy { it.policy }
        assertEquals(standard.size - 1, groups.getValue(
            HunterChronologicalWindows.CadencePolicy.STANDARD_ONLY).size)
        for (w in windows) {
            val a = w.discovery.map { it.sector }
            val b = w.holdout.map { it.sector }
            assertTrue(a.last() < b.first())
            assertEquals((a + b).distinct(), a + b)
            assertTrue(1751 !in a && 1751 !in b)
        }
    }

    @Test fun frozenPlanIgnoresOrderAndDuplicatesAndRefusesAmbiguousUnseededSector() {
        fun product(sector: Int, revision: String = "0120", tic: Long = 1): HunterProduct {
            val name = "tess2018206045859-s${sector.toString().padStart(4,'0')}-${tic.toString().padStart(16,'0')}-$revision-s_lc.fits"
            return HunterProduct(tic, sector, name)
        }
        val seed = HunterPair(product(10), product(13))
        val indexed = listOf(product(8), product(9), product(9, "0130"), product(11),
            product(11, tic = 2), product(12), product(14), product(16))
        val first = HunterSectorPlanner.choose(seed, indexed)
        assertEquals(first, HunterSectorPlanner.choose(seed, indexed.reversed() + indexed))
        assertEquals(listOf(9), first.ambiguousSectors)
        assertEquals(listOf(10, 11), first.pair.discovery.map { it.sector })
        assertEquals(listOf(13, 14), first.pair.validation.map { it.sector })
        assertEquals(2, HunterSectorPlanner.PRODUCTION_PRODUCTS_PER_GROUP)
        val experimental = HunterSectorPlanner.chooseForExperiment(seed, indexed, 3).pair
        assertEquals(3, experimental.discovery.size)
        assertEquals(3, experimental.validation.size)
        assertTrue(experimental.discovery.last().sector < experimental.validation.first().sector)
    }
}
