package com.synthesis.data.repository.exoplanet

import com.synthesis.domain.model.exoplanet.TessSurveyCriteria

// TAP_SCHEMA declares TOI as char. Preserve its original text; use the same numeric
// CAST in ORDER BY and WHERE to avoid mixed lexical/numeric comparisons.
private val toiSurveyKey = Regex("[0-9]{1,9}[.][0-9]{1,3}")
internal fun validToiSurveyKey(key: String) = toiSurveyKey.matches(key)
private fun compareToiKeys(left: String, right: String): Int {
    val numeric = java.math.BigDecimal(left).compareTo(java.math.BigDecimal(right))
    return if (numeric != 0) numeric else left.compareTo(right)
}

/** Numeric keyset order, preserving the original signal suffix in the checkpoint. */
internal fun toiSurveyPageQuery(criteria: TessSurveyCriteria, afterToi: String?): String {
    require(criteria.isValid())
    require(afterToi == null || validToiSurveyKey(afterToi))
    val dwarf = if (criteria.dwarfStarsOnly) "and st_rad <= 1.3" else ""
    val disposition = if (criteria.unvettedNonToiPreferred) "and tfopwg_disp in ('PC','APC')" else ""
    val cursor = afterToi?.let { "and (cast(toi as float) > $it OR (cast(toi as float) = $it AND toi > '$it'))" }.orEmpty()
    return """
        select top ${criteria.scanBatchSize} toi, toi as archive_toi_key,tid,tfopwg_disp,pl_rade,pl_eqt,st_tmag,st_rad,pl_orbper,pl_trandep,pl_trandurh
        from toi
        where toi is not null and st_tmag <= ${criteria.maxTmag}
          and pl_trandep >= ${criteria.minDepthPpm}
          and pl_trandep < 1000000
          and pl_orbper > 0 and pl_trandurh > 0 and st_rad > 0
          $dwarf
          $disposition
          $cursor
        order by cast(toi as float) asc, toi asc
    """.trimIndent()
}

internal fun toiSurveyBoundedQuery(criteria: TessSurveyCriteria, interval: ToiInterval): String =
    toiSurveyPageQuery(criteria, null)
        .replaceFirst("select top ${criteria.scanBatchSize} ", "select ")
        .replace("\norder by", "\n${interval.adql()}\norder by")

/** Page size may change without redoing work; any scientific criteria change restarts coverage. */
internal fun toiSurveyCoverageKey(criteria: TessSurveyCriteria): String =
    listOf("toi-counted-interval-v3", criteria.maxTmag, criteria.minSnr, criteria.minDepthPpm,
        criteria.dwarfStarsOnly, criteria.unvettedNonToiPreferred).joinToString("|")

internal fun nextToiSurveyCursor(previous: String?, keys: List<String?>): String? {
    var last: String? = null
    for (nullable in keys) {
        val key = checkNotNull(nullable) { "NASA TOI page has a missing pagination key" }
        check(validToiSurveyKey(key) && (previous == null || compareToiKeys(key, previous) > 0) &&
            (last == null || compareToiKeys(key, last) >= 0)) { "NASA TOI page did not advance in declared numeric order" }
        last = key
    }
    return last
}

/** Interval coordinates in thousandths of a TOI number, not in row offsets. */
internal data class ToiInterval(val start: Long, val endExclusive: Long) {
    init { require(start >= 0L && start < endExclusive && endExclusive <= 1_000_000_000_000L) }
    fun contains(key: String) = toiMilli(key) in start until endExclusive
}

internal fun toiMilli(key: String): Long {
    require(validToiSurveyKey(key))
    return java.math.BigDecimal(key).movePointRight(3).longValueExact()
}

internal fun ToiInterval.adql(): String {
    fun decimal(milli: Long) = java.math.BigDecimal.valueOf(milli, 3).toPlainString()
    return "and cast(toi as float) >= ${decimal(start)} and cast(toi as float) < ${decimal(endExclusive)}"
}

/** Return the first nonempty bounded leaf, proving empty prefixes by counts, not by short pages. */
internal suspend fun nextCountedToiInterval(
    pending: ToiInterval,
    remaining: Long,
    batchSize: Int,
    count: suspend (ToiInterval) -> Long
): Pair<ToiInterval, Long> {
    require(remaining > 0 && batchSize > 0)
    var interval = pending
    var candidates = remaining
    while (candidates > batchSize) {
        check(interval.endExclusive - interval.start > 1L) { "Indivisible TOI number exceeds batch budget" }
        val midpoint = interval.start + (interval.endExclusive - interval.start) / 2L
        val left = ToiInterval(interval.start, midpoint)
        val leftCount = count(left)
        check(leftCount in 0..candidates) { "TOI split count contradicts parent interval" }
        if (leftCount > 0L) {
            interval = left
            candidates = leftCount
        } else {
            interval = ToiInterval(midpoint, interval.endExclusive)
        }
    }
    return interval to candidates
}
