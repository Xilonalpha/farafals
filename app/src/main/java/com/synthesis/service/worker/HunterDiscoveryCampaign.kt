package com.synthesis.service.worker

/** Campaign identity is not a classification of a planet. */
internal enum class HunterDiscoveryCampaign {
    INDEX_ROSTER, NO_RECORDED_EVENTS, KNOWN_HOST_RESIDUALS, SINGLE_DIP_REVIEW, UNCONFIRMED_HOST_RESIDUALS_RESEARCH;

    val researchOnly: Boolean get() = this == UNCONFIRMED_HOST_RESIDUALS_RESEARCH

    /** Scientific review revision, independent of the source-population digest.
     * A new review must not inherit a cursor from the pre-Astropy/covariance cohort.
     * Single-dip search is unchanged; do not repeat it solely for periodic review upgrades. */
    fun checkpoint(base: String): String = if (this == SINGLE_DIP_REVIEW) previousCheckpoint(base)
        else previousCheckpoint(base) + PERIODIC_REVIEW_REVISION + "_"

    fun previousCheckpoint(base: String): String = when (this) {
        INDEX_ROSTER -> base + "physical_depth_v1_"
        SINGLE_DIP_REVIEW -> base + "campaign_" + name + "_"
        // A cursor meaning “standard band checked” cannot imply the short band was reviewed.
        NO_RECORDED_EVENTS, KNOWN_HOST_RESIDUALS, UNCONFIRMED_HOST_RESIDUALS_RESEARCH -> base + "campaign_" + name + "_native_review_v4_"
    }

    fun eligibility(membership: HunterCatalogueMembership): CampaignEligibility = when (this) {
        INDEX_ROSTER, SINGLE_DIP_REVIEW -> CampaignEligibility.ELIGIBLE
        KNOWN_HOST_RESIDUALS -> if (membership.confirmed > 0) CampaignEligibility.ELIGIBLE
            else CampaignEligibility.OUT_OF_SCOPE
        UNCONFIRMED_HOST_RESIDUALS_RESEARCH -> when {
            membership.confirmed > 0 || membership.knownCandidateHostLabels > 0 -> CampaignEligibility.OUT_OF_SCOPE
            membership.ctoi == null || membership.candidateToi == null || membership.candidateCtoi == null -> CampaignEligibility.CATALOG_INCOMPLETE
            membership.candidateToi > 0 || membership.candidateCtoi > 0 -> CampaignEligibility.ELIGIBLE
            else -> CampaignEligibility.OUT_OF_SCOPE
        }
        NO_RECORDED_EVENTS -> when {
            membership.toi > 0 || membership.confirmed > 0 || membership.tce > 0 ||
                (membership.ctoi ?: 0) > 0 -> CampaignEligibility.OUT_OF_SCOPE
            membership.ctoi == null -> CampaignEligibility.CATALOG_INCOMPLETE
            else -> CampaignEligibility.ELIGIBLE
        }
    }

    companion object {
        val operationalEntries get() = entries.filterNot { it.researchOnly }
        const val PERIODIC_REVIEW_REVISION = "dense_phase_coherent_controls_review_v3"
        fun fromStored(raw: String?): HunterDiscoveryCampaign = entries.firstOrNull { it.name == raw } ?: INDEX_ROSTER
    }
}
/** A successful HTTP/JSON response alone does not establish that a TAP table
 * was complete. Check the same predicate independently; this is a count
 * consistency check, not a transactional snapshot or proof of a physical null. */
internal fun hunterCatalogCountMatches(receivedRows: Int, counts: List<Long?>): Boolean =
    receivedRows >= 0 && counts.size == 1 && counts.single() == receivedRows.toLong()

internal enum class CampaignEligibility { ELIGIBLE, OUT_OF_SCOPE, CATALOG_INCOMPLETE }
internal data class HunterCatalogueMembership(
    val toi: Int, val confirmed: Int, val tce: Int, val ctoi: Int?,
    val candidateToi: Int? = null, val candidateCtoi: Int? = null,
    val knownCandidateHostLabels: Int = 0,
) {
    init {
        require(toi >= 0 && confirmed >= 0 && tce >= 0 && (ctoi == null || ctoi >= 0))
        require(candidateToi == null || candidateToi in 0..toi)
        require(candidateCtoi == null || (ctoi != null && candidateCtoi in 0..ctoi))
        require(knownCandidateHostLabels >= 0)
    }
}

/** Institutional source identifiers, without personal contributor fields or free-text notes.
 * ExoFOP documents a BJD epoch, not its TDB scale. A period/epoch in these rows
 * must never be treated as an exact BTJD match or used as a blind-search input. */
internal object HunterCtoi {
    const val BASE = "https://exofop.ipac.caltech.edu/tess/download_ctoi.php"
    data class Row(val id: String, val periodDays: Double?, val epochBjd: Double?, val durationHours: Double?,
                   private val annotation: HunterCandidateCatalogueAnnotation? = null) {
        val promotedToi: String? get() = annotation?.relatedEventId
        val discoverySource: String? get() = annotation?.discoverySource
        val userDisposition: String? get() = annotation?.userDisposition
        val tfopwgDisposition: String? get() = annotation?.tfopwgDisposition
        val timingAnnotation: HunterCandidateTimingAnnotation? get() = annotation?.timing
        val isUnconfirmedCandidate: Boolean? get() = annotation?.isUnconfirmedCandidate
        val isKnownOrConfirmed: Boolean get() = annotation?.isKnownOrConfirmed == true

        /** Only experimental rows have the audited catalogue metadata. */
        fun candidateCatalogueAnnotation(expectedTic: Long): HunterCandidateCatalogueAnnotation {
            val value = requireNotNull(annotation) { "Experimental CTOI metadata unavailable." }
            require(value.tic == expectedTic && value.eventId == id)
            return value
        }
    }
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

    /**
     * Experimental catalogue interpretation only. Keep the legacy parser
     * unchanged for earlier frozen campaigns. Require recognized headers and
     * complete rows; malformed/missing metadata is not evidence of absence.
     * All timing fields use a BJD label with unspecified time scale.
     */
    fun parseExperimental(body: String, expectedTic: Long): List<Row> {
        require(expectedTic > 0)
        val lines = body.lineSequence().filter { it.isNotBlank() }.iterator()
        require(lines.hasNext())
        val header = lines.next().removePrefix("\uFEFF").split('|').map(String::trim)
        require(header.take(3) == listOf("TIC ID", "CTOI", "Promoted to TOI"))
        fun col(vararg names: String): Int =
            header.indices.filter { header[it] in names }.singleOrNull() ?: errorHeader()
        val discoveryCol = col("Discovery Data Source", "Discovery")
        val userCol = col("User Disposition")
        val wgCol = col("TFOPWG Disposition")
        val periodCol = col("Period (days)")
        val periodErrorCol = col("Period (days) Error")
        val epochCol = col("Transit Epoch (BJD)")
        val epochErrorCol = col("Transit Epoch (BJD) err")
        val durationCol = col("Duration (hrs)")
        val durationErrorCol = col("Duration (hrs) Error")
        val depthCol = col("Depth ppm")
        val depthErrorCol = col("Depth ppm Error")
        val seen = mutableSetOf<String>()
        return buildList {
            while (lines.hasNext()) {
                // Pipe response fields may not shift; reject an ambiguous row
                // instead of interpreting the wrong columns as orbital metadata.
                val row = lines.next().split('|')
                require(row.size == header.size) { "Ambiguous CTOI pipe record." }
                require(row[0].trim().toLongOrNull() == expectedTic)
                val id = canonicalCtoiLabel(row[1], expectedTic) ?: throw IllegalArgumentException("Invalid CTOI label.")
                require(seen.add(id)) { "Duplicate CTOI label; catalogue completeness unresolved." }
                fun optional(i: Int) = row[i].trim().takeIf(String::isNotEmpty)
                val promotion = optional(2)
                val promoted = promotion?.let { canonicalToiLabel(it)
                    ?: throw IllegalArgumentException("Invalid CTOI promoted TOI label.") }
                val timing = HunterCandidateTimingAnnotation(
                    exoFopQuantity(row[periodCol], row[periodErrorCol]),
                    exoFopQuantity(row[epochCol], row[epochErrorCol]),
                    exoFopQuantity(row[durationCol], row[durationErrorCol]),
                    exoFopQuantity(row[depthCol], row[depthErrorCol])
                )
                val annotation = HunterCandidateCatalogueAnnotation(expectedTic, id,
                    HunterCandidateCatalogueSource.EXOFOP_CTOI,
                    promoted,
                    if (promoted == null) HunterCatalogueAliasStatus.NOT_REPORTED else HunterCatalogueAliasStatus.REPORTED_LABEL_ONLY,
                    optional(discoveryCol), optional(userCol), optional(wgCol), timing)
                add(Row(id, timing.periodDays.value, timing.epochBjd.value, timing.durationHours.value, annotation))
            }
        }
    }

    private fun errorHeader(): Nothing = throw IllegalArgumentException("Missing or duplicate CTOI metadata column.")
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
