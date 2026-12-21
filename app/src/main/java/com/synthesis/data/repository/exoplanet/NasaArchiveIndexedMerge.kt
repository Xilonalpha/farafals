package com.synthesis.data.repository.exoplanet

import com.synthesis.domain.model.ExoplanetCandidate
import com.synthesis.domain.model.TfopwgDisposition
import kotlin.math.abs
import kotlin.math.max

/** Domain contract for a bounded working set; persisted keys rather than candidate lists. */
internal interface NasaArchiveMergeIndex {
    fun forEach(table: String, visit: (ExoplanetCandidate) -> Unit)
    fun forKey(table: String, column: String, key: String, visit: (ExoplanetCandidate) -> Unit)
    fun offerToi(confirmed: String, toi: String)
    fun uniqueToi(confirmed: String): ExoplanetCandidate?
    fun useAlias(alias: String)
    fun aliasUsed(alias: String): Boolean
    fun circumbinaryHost(tic: String): Boolean
}

internal fun mergeNasaArchiveIndexed(index: NasaArchiveMergeIndex, checkActive: () -> Unit = {}, emit: (ExoplanetCandidate) -> Unit) {
    fun compatible(a: ExoplanetCandidate, b: ExoplanetCandidate): Boolean {
        val p = a.orbitalPeriodDays.archivePositive() ?: return false
        val q = b.orbitalPeriodDays.archivePositive() ?: return false
        return abs(p - q) / max(p, q) <= 0.01
    }
    fun match(row: ExoplanetCandidate, table: String, column: String, key: String?,
              keep: (ExoplanetCandidate) -> Boolean = { true }): ExoplanetCandidate? {
        if (key == null) return null
        var item: ExoplanetCandidate? = null
        var ambiguous = false
        index.forKey(table, column, key) {
            checkActive()
            if (keep(it) && compatible(row, it)) {
                if (item != null) ambiguous = true else item = it
            }
        }
        return item.takeUnless { ambiguous }
    }
    index.forEach("toi") { row ->
        checkActive()
        if (row.disposition in setOf(TfopwgDisposition.CP, TfopwgDisposition.KP) && row.officialToiId != null) {
            match(row, "pscomppars", "tic", row.ticId.archiveTicDigits())?.archiveObjectKey?.let {
                index.offerToi(it, requireNotNull(row.archiveObjectKey))
            }
        }
    }
    index.forEach("pscomppars") { p ->
        checkActive()
        val k = match(p, "cumulative", "name_key", p.candidateName.archivePlanetNameKey()) {
            it.disposition == TfopwgDisposition.CONFIRMED
        }
        val t = index.uniqueToi(requireNotNull(p.archiveObjectKey))
        k?.officialKoiId?.let { index.useAlias("KOI:$it") }
        t?.officialToiId?.let { index.useAlias("TOI:$it") }
        emit(p.copy(officialToiId=t?.officialToiId, officialKoiId=k?.officialKoiId, kicId=k?.kicId,
            parameterReferences=p.parameterReferences + listOfNotNull(
                t?.officialToiId?.let { "toi_alias" to "$it • NASA TOI matched by TIC and unique consistent confirmed period" },
                k?.officialKoiId?.let { "kepid" to "$it • NASA Kepler cumulative confirmed name and consistent period" }
            )))
    }
    index.forEach("toi") { row ->
        checkActive()
        if (!index.aliasUsed("TOI:${row.officialToiId}")) {
            val circumbinary = row.ticId.archiveTicDigits()?.let(index::circumbinaryHost) == true
            emit(if (circumbinary) row.copy(isCircumbinary=true,isInHabitableZone=false,hzStatus="UNKNOWN") else row)
        }
    }
    index.forEach("cumulative") { row ->
        checkActive()
        if (!index.aliasUsed("KOI:${row.officialKoiId}")) emit(row)
    }
}
