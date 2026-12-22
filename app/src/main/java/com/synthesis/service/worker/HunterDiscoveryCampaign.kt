package com.synthesis.service.worker

/** Campaign identity is not a classification of a planet. */
internal enum class HunterDiscoveryCampaign {
    INDEX_ROSTER, NO_RECORDED_EVENTS, KNOWN_HOST_RESIDUALS, SINGLE_DIP_REVIEW;

    /** Scientific review revision, independent of the source-population digest.
     * A new review must not inherit a cursor from the pre-Astropy/covariance cohort.
     * Single-dip search is unchanged; do not repeat it solely for periodic review upgrades. */
    fun checkpoint(base: String): String = if (this == SINGLE_DIP_REVIEW) previousCheckpoint(base)
        else previousCheckpoint(base) + PERIODIC_REVIEW_REVISION + "_"

    fun previousCheckpoint(base: String): String = when (this) {
        INDEX_ROSTER -> base + "physical_depth_v1_"
        SINGLE_DIP_REVIEW -> base + "campaign_" + name + "_"
        // A cursor meaning “standard band checked” cannot imply the short band was reviewed.
        NO_RECORDED_EVENTS, KNOWN_HOST_RESIDUALS -> base + "campaign_" + name + "_native_review_v4_"
    }

    fun eligibility(membership: HunterCatalogueMembership): CampaignEligibility = when (this) {
        INDEX_ROSTER, SINGLE_DIP_REVIEW -> CampaignEligibility.ELIGIBLE
        KNOWN_HOST_RESIDUALS -> if (membership.confirmed > 0) CampaignEligibility.ELIGIBLE
            else CampaignEligibility.OUT_OF_SCOPE
        NO_RECORDED_EVENTS -> when {
            membership.toi > 0 || membership.confirmed > 0 || membership.tce > 0 ||
                (membership.ctoi ?: 0) > 0 -> CampaignEligibility.OUT_OF_SCOPE
            membership.ctoi == null -> CampaignEligibility.CATALOG_INCOMPLETE
            else -> CampaignEligibility.ELIGIBLE
        }
    }

    companion object {
        const val PERIODIC_REVIEW_REVISION = "astropy_covariance_occultation_masked_holdout_v2"
        fun fromStored(raw: String?): HunterDiscoveryCampaign = entries.firstOrNull { it.name == raw } ?: INDEX_ROSTER
    }
}
/** A successful HTTP/JSON response alone does not establish that a TAP table
 * was complete. Check the same predicate independently; this is a count
 * consistency check, not a transactional snapshot or proof of a physical null. */
internal fun hunterCatalogCountMatches(receivedRows: Int, counts: List<Long?>): Boolean =
    receivedRows >= 0 && counts.size == 1 && counts.single() == receivedRows.toLong()

internal enum class CampaignEligibility { ELIGIBLE, OUT_OF_SCOPE, CATALOG_INCOMPLETE }
internal data class HunterCatalogueMembership(val toi: Int, val confirmed: Int, val tce: Int, val ctoi: Int?) {
    init { require(toi >= 0 && confirmed >= 0 && tce >= 0 && (ctoi == null || ctoi >= 0)) }
}

/** Institutional source identifiers, without personal contributor fields or free-text notes.
 * ExoFOP documents a BJD epoch, not its TDB scale. A period/epoch in these rows
 * must never be treated as an exact BTJD match or used as a blind-search input. */
internal object HunterCtoi {
    const val BASE = "https://exofop.ipac.caltech.edu/tess/download_ctoi.php"
    data class Row(val id: String, val periodDays: Double?, val epochBjd: Double?, val durationHours: Double?)
    fun url(tic: Long): String {
        require(tic > 0)
        return "$BASE?ctoi=$tic&output=pipe"
    }
    fun parse(body: String, expectedTic: Long): List<Row> {
        val lines = body.lineSequence().filter { it.isNotBlank() }.iterator()
        require(lines.hasNext())
        val header = lines.next().removePrefix("\uFEFF").split('|').map(String::trim)
        require(header.take(3) == listOf("TIC ID", "CTOI", "Promoted to TOI"))
        fun col(name: String): Int = header.indexOf(name).also { require(it >= 0 && header.lastIndexOf(name) == it) }
        val periodCol = col("Period (days)")
        val epochCol = col("Transit Epoch (BJD)")
        val durationCol = col("Duration (hrs)")
        return buildList {
            while (lines.hasNext()) {
                // The relevant values precede contributor notes, which are not parsed or persisted.
                val row = lines.next().split('|', limit = maxOf(periodCol, epochCol, durationCol) + 2)
                require(row.size > maxOf(periodCol, epochCol, durationCol))
                require(row[0].trim().toLongOrNull() == expectedTic)
                val id = row[1].trim()
                require(id.matches(Regex("${expectedTic}\\.[0-9]{2,3}")))
                fun positive(i: Int) = row[i].trim().toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
                add(Row(id, positive(periodCol), positive(epochCol), positive(durationCol)))
            }
        }.distinct()
    }
}

/** Identity claims are about a signal, never about whether a host TIC is in a table. */
internal enum class HunterSignalAssessment {
    EXACT_CONFIRMED_RECOVERY, EXACT_UNCONFIRMED_TCE_RECOVERY, HARMONIC_REVIEW,
    HOST_EVENT_NOT_COMPARABLE, ADDITIONAL_SIGNAL_REVIEW, UNMATCHED_IN_CHECKED_SOURCES, INCOMPLETE_CHECKS
}
internal fun assessHunterSignal(
    exactConfirmed: Boolean, exactTce: Boolean, harmonic: Boolean, confirmedHost: Boolean,
    unresolvedHostEvents: Boolean, ctoiCheckCompleted: Boolean
): HunterSignalAssessment = when {
    exactConfirmed -> HunterSignalAssessment.EXACT_CONFIRMED_RECOVERY
    exactTce -> HunterSignalAssessment.EXACT_UNCONFIRMED_TCE_RECOVERY
    harmonic -> HunterSignalAssessment.HARMONIC_REVIEW
    !ctoiCheckCompleted -> HunterSignalAssessment.INCOMPLETE_CHECKS
    unresolvedHostEvents -> HunterSignalAssessment.HOST_EVENT_NOT_COMPARABLE
    confirmedHost -> HunterSignalAssessment.ADDITIONAL_SIGNAL_REVIEW
    else -> HunterSignalAssessment.UNMATCHED_IN_CHECKED_SOURCES
}
