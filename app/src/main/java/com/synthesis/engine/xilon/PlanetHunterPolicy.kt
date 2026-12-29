package com.synthesis.engine.xilon

/** Static, reproducible STScI/Mission archive series; never treated as an all-sky census. */
internal enum class HunterSectorPair(
    val discovery: List<Int>, val validation: List<Int>, val adaptive: Boolean = false,
) {
    SOUTH_1_2(listOf(1), listOf(2)),
    SOUTH_64_69(listOf(64), listOf(69)),
    SOUTH_97_98(listOf(97), listOf(98)),
    SOUTH_9_12(listOf(9, 10), listOf(11, 12)),
    SOUTH_3_30(listOf(3, 4), listOf(5, 30)),
    SOUTH_ADAPTIVE_10_11(listOf(10), listOf(11), adaptive = true);

    val a: Int get() = discovery.first()
    val b: Int get() = validation.first()
    val label: String get() = discovery.joinToString("+") + " → " + validation.joinToString("+")
    val multi: Boolean get() = discovery.size > 1 || validation.size > 1
}
internal data class HunterProduct(val tic: Long, val sector: Int, val filename: String) {
    val url: String get() = "https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F$filename"
}
internal data class HunterPair(val discovery: List<HunterProduct>, val validation: List<HunterProduct>) {
    constructor(a: HunterProduct, b: HunterProduct) : this(listOf(a), listOf(b))

    val a: HunterProduct get() = discovery.first()
    val b: HunterProduct get() = validation.first()
    val tic: Long get() = a.tic
    val multi: Boolean get() = discovery.size > 1 || validation.size > 1

    init {
        require(discovery.isNotEmpty() && validation.isNotEmpty())
        val products = discovery + validation
        require(products.all { it.tic == tic } &&
            (1 until products.size).all { products[it-1].sector < products[it].sector })
    }
}

internal object PlanetHunterPolicy {
    const val BATCH_SIZE = 2
    private val lc = Regex("tess[0-9]{13}-s([0-9]{4})-([0-9]{16})-[0-9]{4}-s_lc[.]fits")

    fun index(text: String, sector: Int, minimum: Int = 1000): Map<Long,HunterProduct> =
        index(text.reader(), sector, minimum)

    /** Fixed-size overlap preserves every possible split of a fixed-width SPOC filename,
     * even if the script contains no line breaks. Never execute commands in the script. */
    fun index(reader: java.io.Reader, sector: Int, minimum: Int = 1000,
              active: () -> Unit = {}): Map<Long,HunterProduct> {
        val overlap = "tess2018206045859-s0001-0000000000000001-0100-s_lc.fits".length - 1
        val buffer = CharArray(65536 + overlap)
        val unique = linkedMapOf<Long,HunterProduct>()
        val ambiguous = hashSetOf<Long>()
        val pattern = lc.toPattern()
        var kept = 0
        while (true) {
            active()
            val n = reader.read(buffer, kept, buffer.size - kept)
            if (n < 0) break
            val used = kept + n
            val m = pattern.matcher(String(buffer,0,used))
            while (m.find()) {
                if (m.group(1).toInt() != sector) continue
                val tic = m.group(2).toLong()
                if (tic <= 0 || tic in ambiguous) continue
                val prior = unique[tic]
                if (prior == null) unique[tic] = HunterProduct(tic,sector,m.group())
                else if (prior.filename != m.group()) {
                    unique.remove(tic)
                    ambiguous.add(tic)
                }
            }
            kept = minOf(overlap,used)
            buffer.copyInto(buffer,0,used-kept,used)
        }
        require(unique.size >= minimum) { "Indexul SPOC pentru sectorul $sector este incomplet." }
        return unique
    }

    fun batch(
        a: Map<Long,HunterProduct>, b: Map<Long,HunterProduct>, afterTic: Long,
        allow: (Long) -> Boolean = { true },
    ): List<HunterPair> = a.keys.asSequence().filter { it > afterTic && it in b && allow(it) }.sorted()
        .take(BATCH_SIZE).map { HunterPair(a.getValue(it),b.getValue(it)) }.toList()

    fun ebCatalog(text: String, minimum: Int = 4000): Set<Long> {
        val lines = text.lineSequence().filter { it.isNotBlank() }.iterator()
        require(lines.hasNext())
        val header = lines.next().removePrefix("\uFEFF").split(",")
        require(header.take(2) == listOf("tess_id","signal_id") && header.lastOrNull() == "sectors")
        val ids = mutableSetOf<Long>()
        var count = 0
        while (lines.hasNext()) {
            val row=lines.next()
            // The first two documented fields are unquoted integer identifiers;
            // subsequent CSV fields may contain quoted commas that are not needed.
            val i = row.indexOf(',')
            val j = row.indexOf(',',i+1)
            require(i > 0 && j > i)
            val tic = row.substring(0,i).toLongOrNull() ?: error("TIC invalid în catalogul TESS-EBs.")
            val signal = row.substring(i+1,j).toIntOrNull() ?: error("Semnal EB invalid.")
            require(tic > 0 && signal > 0)
            ids.add(tic)
            count++
        }
        require(count >= minimum && ids.size >= minimum)
        return ids
    }

    fun passesVeto(oddEven: Double?, secondary: Double?): Boolean =
        oddEven != null && oddEven.isFinite() && oddEven in 0.0..3.0 &&
            secondary != null && secondary.isFinite() && secondary < 3.0


    // Reason only: no alteration to passesVeto or any threshold.
    fun morphologyEvidenceStatus(oddEven: Double?, secondary: Double?): String = when {
        passesVeto(oddEven,secondary) -> "PASS"
        oddEven != null && oddEven.isFinite() && oddEven>3.0 ||
            secondary != null && secondary.isFinite() && secondary>=3.0 -> "MEASURED_THRESHOLD_BREACH_NOT_EB_CONFIRMATION"
        else -> "MORPHOLOGY_UNAVAILABLE_OR_INVALID"
    }

    fun repeatPass(status: String, covered: Int, supported: Int, controlsCovered: Boolean, control: Int): Boolean =
        status == "REPEATED" && covered >= 3 && supported == covered && controlsCovered && control == 0
}
