package com.synthesis.service.worker

import com.synthesis.data.remote.dto.TessObjectOfInterestDto
import java.math.BigDecimal
import java.math.RoundingMode
import org.json.JSONObject

/**
 * Metadata for catalogue annotation/target selection only. Unlike HunterEphemeris,
 * this type deliberately exposes no BTJD conversion or masking operation.
 *
 * ExoFOP CTOI and NASA TOI document a Transit Epoch/Midpoint (BJD) but do not
 * establish the time scale. BJD alone is not BJD-TDB.
 */
internal const val NASA_UNCONFIRMED_TIMING_COLUMNS =
    "tid,toi,ctoi_alias,tfopwg_disp,pl_orbper,pl_orbpererr1,pl_orbpererr2,pl_orbperlim," +
        "pl_tranmid,pl_tranmiderr1,pl_tranmiderr2,pl_tranmidlim," +
        "pl_trandurh,pl_trandurherr1,pl_trandurherr2,pl_trandurhlim," +
        "pl_trandep,pl_trandeperr1,pl_trandeperr2,pl_trandeplim"

internal data class HunterReportedCatalogueQuantity(
    val value: Double?,
    /** ExoFOP publishes one reported error, without a confidence-level guarantee. */
    val reportedSingleError: Double? = null,
    /** NASA publishes two signed reported error bounds. Do not silently symmetrize. */
    val reportedPlusError: Double? = null,
    val reportedMinusError: Double? = null,
    val limitFlag: Int? = null,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("value", value ?: JSONObject.NULL)
        .put("reportedSingleError", reportedSingleError ?: JSONObject.NULL)
        .put("reportedPlusError", reportedPlusError ?: JSONObject.NULL)
        .put("reportedMinusError", reportedMinusError ?: JSONObject.NULL)
        .put("limitFlag", limitFlag ?: JSONObject.NULL)
}

/** Period-only evidence for catalogue review; never reconstruct phase from an
 * unspecified BJD time scale. Compare the five direct/integer orientations
 * corresponding to the existing HunterTceMatcher 1..3 heuristic, without
 * making its tolerance a new veto. A reported interval is descriptive, not
 * a confidence interval. A missing measurement or local error stays unknown. */
internal fun candidateCataloguePeriodRelations(
    first: HunterReportedCatalogueQuantity, second: HunterReportedCatalogueQuantity,
): JSONObject {
    fun positive(x: Double?) = x?.takeIf { it.isFinite() && it > 0 }?.let(BigDecimal::valueOf)
    fun bounds(q: HunterReportedCatalogueQuantity): Pair<BigDecimal, BigDecimal>? {
        val v = positive(q.value) ?: return null
        val single = positive(q.reportedSingleError)
        val minus: BigDecimal
        val plus: BigDecimal
        if (single != null && q.limitFlag == null && q.reportedMinusError == null && q.reportedPlusError == null) {
            minus = single; plus = single
        } else {
            if (q.limitFlag != 0) return null
            minus = positive(q.reportedMinusError?.let { -it }) ?: return null
            plus = positive(q.reportedPlusError) ?: return null
        }
        val lo = v.subtract(minus)
        return if (lo.signum() > 0) lo to v.add(plus) else null
    }
    val a = positive(first.value); val b = positive(second.value)
    val ax = bounds(first); val bx = bounds(second)
    val rows = org.json.JSONArray()
    for ((n,d) in listOf(1 to 1, 2 to 1, 1 to 2, 3 to 1, 1 to 3)) {
        fun scale(x: BigDecimal, factor: Int) = x.multiply(BigDecimal.valueOf(factor.toLong()))
        val left = a?.let { scale(it,d) }; val right = b?.let { scale(it,n) }
        val delta = if (left != null && right != null)
            left.subtract(right).abs().divide(left.max(right), java.math.MathContext.DECIMAL128).toDouble() else null
        val overlap = if (ax != null && bx != null)
            scale(ax.first,d).max(scale(bx.first,n)) <= scale(ax.second,d).min(scale(bx.second,n)) else null
        rows.put(JSONObject().put("firstToSecondRatioNumerator",n).put("firstToSecondRatioDenominator",d)
            .put("nominalRelativePeriodDifference",delta ?: JSONObject.NULL)
            .put("reportedIntervalsOverlap",overlap ?: JSONObject.NULL))
    }
    return JSONObject().put("scope","PERIOD_ONLY_NO_PHASE_NO_CALIBRATED_CONFIDENCE")
        .put("relations",rows).put("canMask",false).put("canSupportExactOrbitalAssociation",false)
        .put("periodUncertaintyFirstAvailable",ax!=null).put("periodUncertaintySecondAvailable",bx!=null)
}

internal data class HunterCandidateTimingAnnotation(
    val periodDays: HunterReportedCatalogueQuantity,
    val epochBjd: HunterReportedCatalogueQuantity,
    val durationHours: HunterReportedCatalogueQuantity,
    val depthPpm: HunterReportedCatalogueQuantity,
) {
    val epochBasis: String get() = "BJD_UNSPECIFIED_TIME_SCALE"
    val canMask: Boolean get() = false
    val canSupportExactOrbitalAssociation: Boolean get() = false
    fun toJson(): JSONObject = JSONObject()
        .put("periodDays", periodDays.toJson())
        .put("epochBjd", epochBjd.toJson())
        .put("durationHours", durationHours.toJson())
        .put("depthPpm", depthPpm.toJson())
        .put("epochBasis", epochBasis)
        .put("canMask", canMask)
        .put("canSupportExactOrbitalAssociation", canSupportExactOrbitalAssociation)
        .put("uncertaintyUse", "REPORTED_ONLY_NOT_CALIBRATED_NOT_PROPAGATED_ACROSS_TIME_SCALES")
}

internal enum class HunterCandidateCatalogueSource { EXOFOP_CTOI, NASA_TOI }
internal enum class HunterCatalogueAliasStatus { NOT_REPORTED, REPORTED_LABEL_ONLY, UNRESOLVED }

internal data class HunterCandidateCatalogueAnnotation(
    val tic: Long,
    val eventId: String,
    val source: HunterCandidateCatalogueSource,
    /** Alias label, never evidence of orbital or astronomical identity on its own. */
    val relatedEventId: String?,
    val aliasStatus: HunterCatalogueAliasStatus,
    val discoverySource: String?,
    val userDisposition: String?,
    val tfopwgDisposition: String?,
    val timing: HunterCandidateTimingAnnotation,
) {
    /**
     * A source declaration of host-selection eligibility, NOT a valid planet or
     * independent recovery. Lack of a disposition is not equivalent to PC.
     * An explicit unpromoted user PC is a community declaration; the absent
     * working-group label means it has not been declared by that working group.
     */
    val isUnconfirmedCandidate: Boolean? get() {
        val wg = tfopwgDisposition
        val user = userDisposition
        val candidate = setOf("PC", "APC")
        val nonCandidate = setOf("CP", "KP", "FP", "FA")
        if (source == HunterCandidateCatalogueSource.NASA_TOI) return when (wg) {
            in candidate -> true
            in nonCandidate -> false
            else -> null
        }
        if (discoverySource == null) return null
        if (!discoverySource.equals("TESS", ignoreCase = true)) return false
        if (wg != null && wg !in candidate && wg !in nonCandidate) return null
        if (user != null && user !in candidate && user !in nonCandidate) return null
        if ((wg in candidate && user in nonCandidate) || (wg in nonCandidate && user in candidate &&
                user != "PC")) return null
        // PC submitted initially may subsequently be reclassified by the working
        // group. Preserve both fields; current explicit WG exclusion wins here.
        if (wg in nonCandidate || user in nonCandidate) return false
        if (wg in candidate) return true
        if (user == "PC" && aliasStatus == HunterCatalogueAliasStatus.NOT_REPORTED) return true
        return null // promoted with missing WG disposition must be reconciled in TOI roster
    }
    val isKnownOrConfirmed: Boolean get() =
        tfopwgDisposition in setOf("CP", "KP") || userDisposition in setOf("CP", "KP")

    fun toJson(): JSONObject = JSONObject()
        .put("tic", tic)
        .put("source", source.name)
        .put("eventId", eventId)
        .put("relatedEventId", relatedEventId ?: JSONObject.NULL)
        .put("aliasStatus", aliasStatus.name)
        .put("discoverySource", discoverySource ?: JSONObject.NULL)
        .put("userDisposition", userDisposition ?: JSONObject.NULL)
        .put("tfopwgDisposition", tfopwgDisposition ?: JSONObject.NULL)
        .put("isUnconfirmedCandidateDeclaration", isUnconfirmedCandidate ?: JSONObject.NULL)
        .put("isKnownOrConfirmedDeclaration", isKnownOrConfirmed)
        .put("timing", timing.toJson())
        .put("classification", "IMPORTED_CATALOGUE_ANNOTATION_NOT_A_HUNTER_DETECTION")
}

internal fun canonicalToiLabel(raw: String?): String? =
    raw?.trim()?.removePrefix("TOI ")?.takeIf { it.matches(Regex("[1-9][0-9]*\\.[0-9]{2}")) }

internal fun canonicalToiLabel(raw: Double?): String? =
    raw?.takeIf { it.isFinite() && it > 0.0 }?.let {
        runCatching { BigDecimal.valueOf(it).setScale(2, RoundingMode.UNNECESSARY).toPlainString() }
            .getOrNull()?.let { decimal -> canonicalToiLabel(decimal) }
    }

internal fun canonicalCtoiLabel(raw: String?, tic: Long): String? =
    raw?.trim()?.removePrefix("TIC ")?.takeIf { tic > 0 && it.matches(Regex("$tic\\.[0-9]{2,3}")) }

private fun finitePositive(value: Double?): Double? = value?.takeIf { it.isFinite() && it > 0.0 }
private fun archiveQuantity(value: Double?, plus: Double?, minus: Double?, limit: Int?) =
    HunterReportedCatalogueQuantity(finitePositive(value),
        reportedPlusError = plus?.takeIf { it.isFinite() && it >= 0.0 },
        reportedMinusError = minus?.takeIf { it.isFinite() && it <= 0.0 }, limitFlag = limit)

internal fun exoFopQuantity(value: String?, reportedError: String?) =
    HunterReportedCatalogueQuantity(finitePositive(value?.trim()?.toDoubleOrNull()),
        reportedSingleError = reportedError?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0.0 })

internal fun TessObjectOfInterestDto.candidateCatalogueAnnotation(expectedTic: Long): HunterCandidateCatalogueAnnotation? {
    if (expectedTic <= 0 || tid != expectedTic) return null
    val event = canonicalToiLabel(toi) ?: return null
    val candidateAlias = canonicalCtoiLabel(ctoiAlias, expectedTic)
    val aliasStatus = when {
        ctoiAlias.isNullOrBlank() -> HunterCatalogueAliasStatus.NOT_REPORTED
        candidateAlias != null -> HunterCatalogueAliasStatus.REPORTED_LABEL_ONLY
        else -> HunterCatalogueAliasStatus.UNRESOLVED
    }
    return HunterCandidateCatalogueAnnotation(expectedTic, event, HunterCandidateCatalogueSource.NASA_TOI,
        candidateAlias, aliasStatus, null, null, tfopwgDisp?.trim()?.takeIf(String::isNotEmpty),
        HunterCandidateTimingAnnotation(
            archiveQuantity(plOrbPer, periodErrorPlus, periodErrorMinus, periodLimit),
            archiveQuantity(transitMidpointBjd, epochErrorPlus, epochErrorMinus, epochLimit),
            archiveQuantity(plTranDurH, durationErrorPlus, durationErrorMinus, durationLimit),
            archiveQuantity(plTranDep, depthErrorPlus, depthErrorMinus, depthLimit)
        ))
}
