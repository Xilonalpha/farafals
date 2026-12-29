package com.synthesis.engine.xilon

import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

/**
 * Select one reproducible chronological split using archive metadata only.
 * An index entry is not evidence that the file is currently reachable or passes FITS checks.
 */
internal object HunterSectorPlanner {
    const val SNAPSHOT = "STScI SPOC 120 s sector scripts, sectors 1–100"
    const val MANIFEST_SHA256 = "87fd540617e055af436ca4f4b8ec188c1d9e6d346fea24a2b623433f3c352ed9"
    const val POLICY = "chronological-nearest-anchor-v1"
    const val PRODUCTION_PRODUCTS_PER_GROUP = 2
    private const val MAX_EXPERIMENT_PRODUCTS_PER_GROUP = 3
    // 1751 is the separately numbered Comet 3I campaign, not chronological
    // "sector 1751"; the ordered A/B planner must never interpret it as such.
    const val LAST_ORDINARY_SUPPLEMENTAL_SECTOR = 109
    const val CADENCE_RESOURCE = "/tess-cadence/supplement.txt.gz"
    const val CADENCE_INDEX_SHA256 = "dc4a35e0d794d64ebbeee8acae78bc0ecd17290229830e12526297be442e731a"
    private val fastFilename = Regex("""tess[0-9]{13}-s([0-9]{4})-([0-9]{16})-[0-9]{4}-a_fast-lc\.fits""")
    private val filename = Regex("""tess[0-9]{13}-s([0-9]{4})-([0-9]{16})-[0-9]{4}-s_lc\.fits""")

    data class Plan(
        val pair: HunterPair,
        val indexedSectors: List<Int>,
        val ambiguousSectors: List<Int>,
    )

    /** Scan each requested TIC shard only once; do not retain unrelated product rows. */
    fun snapshotProducts(
        targets: Set<Long>,
        open: (String) -> InputStream? = { HunterSectorPlanner::class.java.getResourceAsStream(it) },
    ): Map<Long, List<HunterProduct>> {
        require(targets.all { it in 1..9_999_999_999_999_999 })
        val found = mutableMapOf<Long, MutableList<HunterProduct>>()
        for ((shard, ids) in targets.groupBy { (it % 100).toInt() }.toSortedMap()) {
            val wanted = ids.toHashSet()
            val path = "/tess120/${shard.toString().padStart(2, '0')}.gz"
            val raw = checkNotNull(open(path)) { "Missing archived SPOC index shard $shard" }
            raw.use {
                GZIPInputStream(it).bufferedReader(Charsets.US_ASCII).useLines { lines ->
                    lines.forEach { name ->
                        // Fast lookup before allocating a regex MatchResult for each row in the shard.
                        val tic = if (name.length >= 40) name.substring(24, 40).toLongOrNull() else null
                        if (tic != null && tic in wanted) {
                            val product = checkNotNull(readProduct(name, tic)) { "Invalid snapshot product" }
                            check(product.sector in 1..100) { "Snapshot sector outside documented coverage" }
                            found.getOrPut(tic, ::mutableListOf).add(product)
                        }
                    }
                }
            }
        }
        return found
    }

    data class CadenceInventory(
        val standardSupplement: List<HunterProduct>,
        val fastIndexedSectors: List<Int>,
        val unsequencedCampaigns: List<Int>,
        val fastProducts: List<HunterProduct>,
        val separatelyNumberedProducts: List<HunterProduct>,
    )

    /** Only finite per-batch results are retained. The resource lists metadata, not FITS checks. */
    fun cadenceInventory(
        targets: Set<Long>,
        open: (String) -> InputStream? = { HunterSectorPlanner::class.java.getResourceAsStream(it) },
    ): Map<Long, CadenceInventory> {
        if (targets.isEmpty()) return emptyMap()
        require(targets.all { it in 1..9_999_999_999_999_999 })
        val standard = mutableMapOf<Long, MutableList<HunterProduct>>()
        val fast = mutableMapOf<Long, MutableList<HunterProduct>>()
        val campaigns = mutableMapOf<Long, MutableList<HunterProduct>>()
        val digest = MessageDigest.getInstance("SHA-256")
        val raw = checkNotNull(open(CADENCE_RESOURCE)) { "Missing SPOC cadence metadata supplement" }
        DigestInputStream(raw, digest).use { hashed ->
            GZIPInputStream(hashed).bufferedReader(Charsets.US_ASCII).useLines { lines ->
                for (line in lines) {
                    val tic = if (line.length >= 40) line.substring(24, 40).toLongOrNull() else null
                    if (tic == null || tic !in targets) continue
                    val normal = readProduct(line, tic)
                    val sector = normal?.sector ?: checkNotNull(fastFilename.matchEntire(line)) {
                        "Invalid SPOC cadence supplement row"
                    }.groupValues[1].toInt()
                    if (sector == 1751) {
                        campaigns.getOrPut(tic, ::mutableListOf).add(HunterProduct(tic, sector, line))
                    } else if (normal != null) {
                        check(sector in 101..LAST_ORDINARY_SUPPLEMENTAL_SECTOR)
                        standard.getOrPut(tic, ::mutableListOf).add(normal)
                    } else {
                        check(sector in 27..LAST_ORDINARY_SUPPLEMENTAL_SECTOR)
                        fast.getOrPut(tic, ::mutableListOf).add(HunterProduct(tic, sector, line))
                    }
                }
            }
        }
        check(digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) } == CADENCE_INDEX_SHA256) {
            "SPOC cadence supplement failed its pinned digest"
        }
        return targets.associateWith { tic ->
            val fastRows = fast[tic].orEmpty()
            val specialRows = campaigns[tic].orEmpty()
            CadenceInventory(standard[tic].orEmpty(), fastRows.map { it.sector }.distinct().sorted(),
                specialRows.map { it.sector }.distinct().sorted(), fastRows, specialRows)
        }
    }

    /**
     * Resolve explicitly requested standard/fast SPOC products by TIC and
     * sector, without mixing uncertain product revisions or cadence types.
     * Callers must still prove TIMEDEL, TIC, SECTOR and QUALITY in the FITS.
     */
    fun productsForCadence(
        tic: Long, cadence: Int, requiredSector: Int? = null,
        allowed: IntRange? = null, exclude: Int? = null,
    ): List<HunterProduct> {
        require(cadence == 20 || cadence == 120)
        val rows = cadenceInventory(setOf(tic)).getValue(tic)
        val ordinary = if (cadence == 20) rows.fastProducts else {
            snapshotProducts(setOf(tic))[tic].orEmpty() + rows.standardSupplement
        }
        // Special program labels require an explicit request; never blend them
        // into a chronologically numbered search or an automatic holdout.
        val special = if (requiredSector == 1751)
            rows.separatelyNumberedProducts.filter {
                if (cadence == 20) fastFilename.matches(it.filename) else filename.matches(it.filename)
            }
        else emptyList()
        return (ordinary + special).asSequence().filter {
            (requiredSector == null || it.sector == requiredSector) &&
                (allowed == null || it.sector in allowed) && (exclude == null || it.sector != exclude)
        }.groupBy { it.sector }.toSortedMap().values
            .mapNotNull { variants -> variants.distinct().singleOrNull() }
    }

    private fun readProduct(name: String, tic: Long): HunterProduct? {
        val fields = filename.matchEntire(name)?.groupValues ?: return null
        if (fields[2].toLong() != tic) return null
        val sector = fields[1].toInt()
        return if (sector > 0) HunterProduct(tic, sector, name) else null
    }

    /**
     * Seed sectors come from live, validated index intersections and stay assigned to their group.
     * Other valid sectors are assigned strictly before or at/after the first held-out seed.
     * Keep seeds, then pick the nearest sectors to a seed on each side; ties use sector number.
     * No FITS flux, candidate period, validation score, or ephemeris influences this decision.
     */
    fun choose(seed: HunterPair, indexed: Iterable<HunterProduct>): Plan =
        chooseForExperiment(seed, indexed, PRODUCTION_PRODUCTS_PER_GROUP)

    /** Offline comparisons only. Production always calls [choose] and cannot opt into 3+3. */
    fun chooseForExperiment(seed: HunterPair, indexed: Iterable<HunterProduct>, perGroup: Int): Plan {
        require(perGroup in 1..MAX_EXPERIMENT_PRODUCTS_PER_GROUP)
        val seeds = seed.discovery + seed.validation
        require(seed.discovery.size <= perGroup && seed.validation.size <= perGroup)
        require(seeds.all { it.sector in 1..LAST_ORDINARY_SUPPLEMENTAL_SECTOR &&
            readProduct(it.filename, seed.tic) == it })
        val options = indexed.asSequence().filter {
            it.sector in 1..LAST_ORDINARY_SUPPLEMENTAL_SECTOR &&
                it.tic == seed.tic && readProduct(it.filename, seed.tic) == it
        }.groupBy { it.sector }.mapValues { (_, rows) -> rows.distinct() }.toSortedMap()
        val ambiguous = options.filterValues { it.size > 1 }.keys.toList()
        val extra = options.values.mapNotNull { it.singleOrNull() }
            .filter { row -> seeds.none { row.sector == it.sector } }
        val split = seed.validation.first().sector
        fun group(base: List<HunterProduct>, pool: List<HunterProduct>): List<HunterProduct> =
            (base + pool.sortedWith(compareBy<HunterProduct>(
                { p -> base.minOf { s -> kotlin.math.abs(p.sector - s.sector) } },
                HunterProduct::sector,
            )).take(perGroup - base.size)).sortedBy { it.sector }
        return Plan(
            HunterPair(
                group(seed.discovery, extra.filter { it.sector < split }),
                group(seed.validation, extra.filter { it.sector >= split }),
            ),
            options.keys.toList(), ambiguous,
        )
    }
}
