package com.synthesis.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Entity representing synthesized astronomical research data, findings,
 * and scientific analysis stored locally in Room.
 */
@Entity(tableName = "synthesized_research")
data class SynthesizedResearchEntity(
    @PrimaryKey
    val id: String,
    val title: String,
    val targetName: String,
    val researchCategory: String, // e.g. "EXOPLANET", "SPECTROSCOPY", "STELLAR_VARIABILITY"
    val summary: String,
    val synthesizedDataJson: String,
    val confidenceScore: Float,
    val sourceCount: Int,
    val observerNotes: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val isVerified: Boolean = false,
    val isBookmarked: Boolean = false
)


/** Read-only compatibility interpretation. A stored target label is not an astrometric association.
 * Do not change the stored record: old verification flags, labels, summary and JSON are audit evidence. */
internal data class ResearchSourceIdentityReview(
    val sourceIdentityStatus: String,
    val recordedTargetLabel: String,
    val intendedFitsObject: String? = null,
    val legacy: Boolean
) {
    val displayTarget: String get() = when (sourceIdentityStatus) {
        "LEGACY_PHOTOMETRY_SOURCE_UNVERIFIED" -> "UNVERIFIED_LEGACY_PHOTOMETRY_SOURCE"
        "AMBIGUOUS_AUTOMATIC_SOURCE_UNVERIFIED" -> "UNVERIFIED_RECORDED_SOURCE"
        else -> "UNVERIFIED_VISION_SOURCE"
    }
}

/** Only automatically generated records from the documented Vision / Live Photometry writer.
 * UUID/manual notes, other analysis routes, archive products and explicit tabular imports are not reclassified. */
internal fun researchSourceIdentityReview(entity: SynthesizedResearchEntity): ResearchSourceIdentityReview? {
    val category = entity.researchCategory.uppercase(java.util.Locale.ROOT)
    if (category !in setOf("FITS_SUMMARY", "TELESCOPE_VISION", "LIVE_PHOTOMETRY")) return null
    val prefix = "adv_${category.lowercase(java.util.Locale.ROOT)}_"
    if (!entity.id.startsWith(prefix) || entity.id.removePrefix(prefix).let { it.isEmpty() || it.any { c -> c !in '0'..'9' } }) return null
    fun ambiguous() = ResearchSourceIdentityReview("AMBIGUOUS_AUTOMATIC_SOURCE_UNVERIFIED", entity.targetName, legacy = true)
    // Stream only the fixed top-level provenance keys. Duplicate relevant properties are ambiguous;
    // do not let a JSON object's last key win, and do not materialize unrelated archived arrays.
    val provenanceKeys = setOf("tab", "source_identity_status", "observation_origin", "archive_data_uri",
        "time_origin", "is_real_imported", "fits_object_intended_target")
    val seen = mutableSetOf<String>()
    val strings = mutableMapOf<String, String?>()
    var isRealImported: Boolean? = null
    try {
        com.google.gson.stream.JsonReader(java.io.StringReader(entity.synthesizedDataJson)).use { reader ->
            reader.strictness = com.google.gson.Strictness.STRICT
            reader.beginObject()
            while (reader.hasNext()) {
                val key = reader.nextName()
                if (key !in provenanceKeys) {
                    reader.skipValue()
                    continue
                }
                if (!seen.add(key)) return ambiguous()
                val token = reader.peek()
                if (key == "is_real_imported") {
                    if (token != com.google.gson.stream.JsonToken.BOOLEAN) return ambiguous()
                    isRealImported = reader.nextBoolean()
                } else when (token) {
                    com.google.gson.stream.JsonToken.STRING -> strings[key] = reader.nextString()
                    com.google.gson.stream.JsonToken.NULL -> { reader.nextNull(); strings[key] = null }
                    else -> return ambiguous()
                }
            }
            reader.endObject()
            if (reader.peek() != com.google.gson.stream.JsonToken.END_DOCUMENT) return ambiguous()
        }
    } catch (_: IllegalStateException) {
        return ambiguous()
    } catch (_: java.io.IOException) {
        return ambiguous()
    }
    fun field(name: String): String? = strings[name]
    // Matching automatic ID/category is evidence of this writer, but malformed or contradictory
    // payload route/status cannot establish a definite Vision or trusted source identity.
    val tab = field("tab")
    if (tab == null || !tab.equals(category, ignoreCase = true)) return ambiguous()
    val status = field("source_identity_status")
    if (status == "VISION_SOURCE_UNVERIFIED") {
        return ResearchSourceIdentityReview(status, entity.targetName,
            field("fits_object_intended_target"), legacy = false)
    }
    if ("source_identity_status" in seen && status != "NOT_ASSESSED") return ambiguous()
    // Never invent a FITS OBJECT from a legacy display name, which may have been a fallback.
    if (category != "LIVE_PHOTOMETRY") {
        return ResearchSourceIdentityReview("LEGACY_VISION_SOURCE_UNVERIFIED", entity.targetName, legacy = true)
    }
    val timeOrigin = field("time_origin").orEmpty().trim()
    val origin = field("observation_origin")
    val oldVision = timeOrigin.startsWith("Derived from FITS observation-start time + EXPTIME/2") ||
        timeOrigin.startsWith("Derived from live frame capture UTC timestamps") ||
        timeOrigin.startsWith("FITS observation time missing/unverified") ||
        (timeOrigin.startsWith("Mixed epochs:") && timeOrigin.contains("frames lack usable observation timestamps"))
    val archiveUri = field("archive_data_uri")
    val archiveClaim = origin == "TESS_ARCHIVE" || !archiveUri.isNullOrBlank() || timeOrigin.startsWith("Arhivă MAST/TESS")
    val standardArchiveUri = archiveUri?.matches(Regex("""mast:TESS/product/tess\d{13}-s\d{4}-\d{16}-\d{4}-s_lc\.fits""")) == true
    // Historical records from the actual archive loader are outside the Vision OBJECT defect.
    // A conflicting time-origin or arbitrary URI string alone must not grant verified identity.
    if (archiveClaim) {
        if (!oldVision && standardArchiveUri && (origin == null || origin == "TESS_ARCHIVE")) return null
        return ambiguous()
    }
    if (oldVision) return ResearchSourceIdentityReview("LEGACY_VISION_SOURCE_UNVERIFIED", entity.targetName, legacy = true)
    if (origin == "SYNTHETIC_MODEL" || isRealImported == false) return null
    if (origin == "OBSERVER_DECLARED_OWN_GROUND" || timeOrigin.startsWith("User-supplied BJD_TDB") ||
        timeOrigin.startsWith("User-supplied TESS BTJD") || timeOrigin.startsWith("Relative elapsed minutes") ||
        timeOrigin.startsWith("Exoplanet Watch JSON") || timeOrigin.startsWith("Model sintetic")) return null
    if (status != null) return ambiguous()
    // Older automatic live records without enough source provenance cannot establish *which* route obtained the flux.
    // Mark ambiguity, not a proven Vision origin, a false detection, or a fabricated historic source identity.
    return ResearchSourceIdentityReview("LEGACY_PHOTOMETRY_SOURCE_UNVERIFIED", entity.targetName, legacy = true)
}

internal fun buildResearchClipboardSummary(entity: SynthesizedResearchEntity): String {
    val review = researchSourceIdentityReview(entity)
        ?: return "${entity.title} (${entity.targetName})\n\n${entity.summary}"
    return buildString {
        appendLine(review.displayTarget)
        appendLine("Original record title (not source identity): ${entity.title}")
        appendLine("SOURCE_IDENTITY_STATUS=${review.sourceIdentityStatus}")
        if (review.legacy) appendLine("RECORDED_TARGET_LABEL (not measured source identity): ${review.recordedTargetLabel}")
        review.intendedFitsObject?.let { appendLine("FITS_OBJECT_INTENDED_TARGET (not measured source identity): $it") }
        appendLine("RECORDED_VERIFICATION_FLAG=${entity.isVerified}; source identity is unverified")
        appendLine("Original record summary (not an identity confirmation):")
        append(entity.summary)
    }
}
