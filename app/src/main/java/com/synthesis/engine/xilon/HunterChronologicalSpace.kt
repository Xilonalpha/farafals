package com.synthesis.engine.xilon

import java.math.BigInteger
import java.security.MessageDigest

/**
 * Exhaustive metadata plan space for a single TIC. A plan picks one variant at most per
 * ordinary sector, with every discovery sector preceding every holdout sector.
 * Unselected sectors are permitted. Plans sharing sectors are NOT independent trials.
 */
internal class HunterChronologicalSpace private constructor(
    private val slots: List<List<HunterProduct>>,
    val ambiguousCadenceSlots: Int,
    val excludedCampaignProducts: Int,
    val identity: String,
) {
    private val zero = BigInteger.ZERO
    private val one = BigInteger.ONE
    private val suffix = Array(slots.size + 1) { Array(3) { zero } }
    val count get() = suffix[0][0]
    val sectorCount get() = slots.size
    val productCount get() = slots.sumOf { it.size }

    init {
        suffix.last()[2] = one // accepted iff both phases have been started
        for (i in slots.indices.reversed()) {
            val m = slots[i].size.toBigInteger()
            val n = suffix[i + 1]
            suffix[i][0] = n[0] + m * n[1]                 // skip or first A
            suffix[i][1] = n[1] + m * (n[1] + n[2])        // skip, continue A, or first B
            suffix[i][2] = (m + one) * n[2]                // skip or continue B
        }
    }

    private data class Choice(val phase: Int, val picked: HunterProduct?, val toHoldout: Boolean = false)

    private fun choices(i: Int, phase: Int) = sequence {
        yield(Choice(phase, null))
        for (p in slots[i]) {
            if (phase <= 1) yield(Choice(1, p))
            if (phase >= 1) yield(Choice(2, p, toHoldout = true))
        }
    }

    /** Stable arbitrary-precision ordinal; uses at most O(sectors) work, never visits prior plans. */
    fun planAt(ordinal: BigInteger): HunterPair {
        require(ordinal.signum() >= 0 && ordinal < count)
        var left = ordinal
        var phase = 0
        val a = mutableListOf<HunterProduct>()
        val b = mutableListOf<HunterProduct>()
        for (i in slots.indices) {
            val selected = choices(i, phase).first { c ->
                val branch = suffix[i + 1][c.phase]
                if (left < branch) true else { left -= branch; false }
            }
            selected.picked?.let { if (selected.toHoldout) b += it else a += it }
            phase = selected.phase
        }
        check(phase == 2 && left == zero)
        return HunterPair(a, b)
    }

    /** A recorded run not in the exact metadata space yields null, never a guessed identity. */
    fun ordinalOf(pair: HunterPair): BigInteger? {
        val expected = (pair.discovery.map { it.sector to Choice(1, it) } +
            pair.validation.map { it.sector to Choice(2, it, true) }).toMap().toMutableMap()
        var phase = 0
        var ordinal = zero
        for (i in slots.indices) {
            val want = expected.remove(slots[i].first().sector) ?: Choice(phase, null)
            var found = false
            for (choice in choices(i, phase)) {
                if (choice == want) { found = true; break }
                ordinal += suffix[i + 1][choice.phase]
            }
            if (!found || suffix[i + 1][want.phase] == zero) return null
            phase = want.phase
        }
        return ordinal.takeIf { expected.isEmpty() && phase == 2 && it < count }
    }

    companion object {
        const val POLICY = "chronological-native-cadence-subsets-v1"
        private val pattern = Regex("""tess\d{13}-s(\d{4})-(\d{16})-\d{4}-(s_lc|a_fast-lc)\.fits""")

        internal fun verifyInventory(standard: List<HunterProduct>, fast: List<HunterProduct>) {
            require((standard + fast).map { it.tic }.distinct().size <= 1)
            fun verify(rows: List<HunterProduct>, cadence: String) {
                for (p in rows) {
                    val m = requireNotNull(pattern.matchEntire(p.filename))
                    require(p.tic > 0 && p.sector > 0 && m.groupValues[1].toInt() == p.sector &&
                        m.groupValues[2].toLong() == p.tic && m.groupValues[3] == cadence) {
                        "FITS identity does not match scoped metadata"
                    }
                }
            }
            verify(standard, "s_lc")
            verify(fast, "a_fast-lc")
        }

        /** Reconstruct the existing metadata enumerator from its exact
         * filename preimage. This does not read photometry or enumerate plans. */
        fun fromFilenamePreimage(tic:Long,standard:List<String>,fast:List<String>):HunterChronologicalSpace {
            require(tic>0)
            fun decode(names:List<String>,cadence:String):List<HunterProduct> {
                require(names.zipWithNext().all { (a,b)->a<b })
                return names.map { name->
                    val m=requireNotNull(pattern.matchEntire(name))
                    require(m.groupValues[2].toLong()==tic && m.groupValues[3]==cadence)
                    HunterProduct(tic,m.groupValues[1].toInt(),name)
                }
            }
            return from(decode(standard,"s_lc"),decode(fast,"a_fast-lc"))
        }

        fun from(standard: List<HunterProduct>, fast: List<HunterProduct>): HunterChronologicalSpace {
            verifyInventory(standard, fast)
            val s = standard.distinct()
            val f = fast.distinct()
            val distinct = s + f
            fun bySector(rows: List<HunterProduct>) = rows
                .filter { it.sector in 1..HunterSectorPlanner.LAST_ORDINARY_SUPPLEMENTAL_SECTOR }
                .groupBy { it.sector }
            val byStd = bySector(s)
            val byFast = bySector(f)
            val slots = (byStd.keys + byFast.keys).sorted().mapNotNull { sector ->
                listOfNotNull(byStd[sector]?.singleOrNull(), byFast[sector]?.singleOrNull())
                    .takeIf { it.isNotEmpty() }
            }
            val ambiguous = byStd.values.count { it.size > 1 } + byFast.values.count { it.size > 1 }
            val excluded = distinct.count { it.sector !in 1..HunterSectorPlanner.LAST_ORDINARY_SUPPLEMENTAL_SECTOR }
            val digest = MessageDigest.getInstance("SHA-256")
            digest.update("$POLICY\n".toByteArray(Charsets.US_ASCII))
            // Include exclusions/collisions, so a changeset cannot reuse an old ordinal receipt.
            for (p in distinct.sortedBy { it.filename }) {
                digest.update("${p.filename}\n".toByteArray(Charsets.US_ASCII))
            }
            val id = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
            return HunterChronologicalSpace(slots, ambiguous, excluded, id)
        }
    }
}
