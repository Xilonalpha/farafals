package com.synthesis.engine.xilon

/** Plans from pinned metadata only. Different windows can reuse data; this is not a set of independent tests. */
internal object HunterChronologicalWindows {
    enum class CadencePolicy { STANDARD_ONLY, FAST_ONLY, PREFER_STANDARD, PREFER_FAST }

    data class Window(
        val policy: CadencePolicy,
        val discovery: List<HunterProduct>,
        val holdout: List<HunterProduct>,
    )

    /** List one representative per ordinary sector. Do not select among conflicting revisions by flux. */
    fun ordered(
        standard: List<HunterProduct>,
        fast: List<HunterProduct>,
        policy: CadencePolicy,
    ): List<HunterProduct> {
        val targets = (standard + fast).map { it.tic }.distinct()
        require(targets.size <= 1)
        require(standard.all { it.filename.endsWith("-s_lc.fits") })
        require(fast.all { it.filename.endsWith("-a_fast-lc.fits") })
        fun candidateRows(rows: List<HunterProduct>) = rows
            .filter { it.sector in 1..HunterSectorPlanner.LAST_ORDINARY_SUPPLEMENTAL_SECTOR }
            .groupBy { it.sector }.mapValues { (_, rows) -> rows.distinct() }
        val s = candidateRows(standard)
        val f = candidateRows(fast)
        return (s.keys + f.keys).sorted().mapNotNull { sector ->
            val sd = s[sector]?.singleOrNull()
            val fd = f[sector]?.singleOrNull()
            when (policy) {
                CadencePolicy.STANDARD_ONLY -> sd
                CadencePolicy.FAST_ONLY -> fd
                // Distinguish an unavailable cadence from conflicting revisions:
                // the other cadence, if unambiguous, does not pick those revisions.
                CadencePolicy.PREFER_STANDARD -> sd ?: fd
                CadencePolicy.PREFER_FAST -> fd ?: sd
            }
        }
    }

    /** All chronological boundaries for each preregistered policy, no flux-driven selection. */
    fun windows(standard: List<HunterProduct>, fast: List<HunterProduct>): Sequence<Window> = sequence {
        val seen = mutableSetOf<List<HunterProduct>>()
        for (policy in CadencePolicy.entries) {
            val rows = ordered(standard, fast, policy)
            if (rows.size < 2 || !seen.add(rows)) continue
            for (split in 1 until rows.size) {
                yield(Window(policy, rows.subList(0, split), rows.subList(split, rows.size)))
            }
        }
    }
}
