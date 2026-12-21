package com.synthesis.engine.xilon

import java.io.InputStream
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
        require(seeds.all { readProduct(it.filename, seed.tic) == it })
        val options = indexed.asSequence().filter {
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
