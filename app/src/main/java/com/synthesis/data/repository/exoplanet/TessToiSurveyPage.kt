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

/** Page size may change without redoing work; any scientific criteria change restarts coverage. */
internal fun toiSurveyCoverageKey(criteria: TessSurveyCriteria): String =
    listOf("toi-cast-text-keyset-v2", criteria.maxTmag, criteria.minSnr, criteria.minDepthPpm,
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
