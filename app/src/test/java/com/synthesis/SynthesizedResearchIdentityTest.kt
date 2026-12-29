package com.synthesis

import com.synthesis.data.local.entity.SynthesizedResearchEntity
import com.synthesis.data.local.entity.researchSourceIdentityReview
import com.synthesis.data.local.entity.buildResearchClipboardSummary
import com.synthesis.ui.screens.buildStructuredResearchExport
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Artificial historical-schema fixtures reproducing the pre-fix automatic writer, never observations. */
class SynthesizedResearchIdentityTest {
    private fun old(category: String, payload: String, verified: Boolean = true, target: String = "WASP-104",
                    id: String = "adv_${category.lowercase(java.util.Locale.ROOT)}_123") = SynthesizedResearchEntity(
        id, "Raport Laborator", target, category, "Original recorded target label $target", payload,
        confidenceScore = 0.91f, sourceCount = 1, timestamp = 123L, isVerified = verified, isBookmarked = true
    )

    @Test fun historicalFitsRecordWithLegacyTrueFlagCannotPresentAsVerifiedSource() {
        val raw = """{"module":"FITS Summary","tab":"FITS_SUMMARY","summary":"Legacy target WASP-104","saved_at_ms":123,"sources":["LOCAL_FITS_FRAMES"],"models_and_context":[],"is_verified":true,"frames_processed":3}"""
        val row = old("FITS_SUMMARY", raw)
        val snapshot = row.copy()
        val review = researchSourceIdentityReview(row)!!
        assertEquals("LEGACY_VISION_SOURCE_UNVERIFIED", review.sourceIdentityStatus)
        assertEquals("UNVERIFIED_VISION_SOURCE", review.displayTarget)
        assertEquals("WASP-104", review.recordedTargetLabel)
        assertNull(review.intendedFitsObject) // original label is not proof of header or measured target
        val out = JSONObject(buildStructuredResearchExport(row))
        assertTrue(out.isNull("target_name"))
        assertFalse(out.getBoolean("is_verified"))
        assertEquals("UNVERIFIED",out.getString("verification_status"))
        assertEquals("LEGACY_VISION_SOURCE_UNVERIFIED",out.getString("source_identity_status"))
        assertEquals("WASP-104",out.getString("legacy_recorded_target_label"))
        assertTrue(out.getBoolean("recorded_is_verified"))
        assertEquals("UNASSESSED_SOURCE_IDENTITY",out.getString("confidence_type"))
        assertTrue(out.isNull("confidence_value"))
        assertEquals(raw,out.getString("recorded_payload_json_raw"))
        assertFalse(out.getJSONObject("payload").getBoolean("is_verified"))
        assertEquals(row.summary,out.getString("summary"))
        assertEquals("ORIGINAL_TITLE_AND_SUMMARY_NOT_SOURCE_IDENTITY_PROOF",out.getString("recorded_text_role"))
        assertTrue(buildResearchClipboardSummary(row).contains("Original record title (not source identity): ${row.title}"))
        assertTrue(buildResearchClipboardSummary(row).contains("RECORDED_TARGET_LABEL (not measured source identity): WASP-104"))
        assertTrue(buildResearchClipboardSummary(row).contains("RECORDED_VERIFICATION_FLAG=true; source identity is unverified"))
        assertEquals(snapshot,row)
    }

    @Test fun definiteVisionTransferAndIncompleteLegacyPhotometryStayDistinct() {
        val definite = old("LIVE_PHOTOMETRY", """{"tab":"LIVE_PHOTOMETRY","is_real_imported":true,"observation_origin":"UNKNOWN","time_origin":"Derived from FITS observation-start time + EXPTIME/2 for all 3 frames (JD_TT mid-exposure, no target Roemer BJD correction)","points_count":3}""")
        val ambiguous = old("LIVE_PHOTOMETRY", """{"tab":"LIVE_PHOTOMETRY","is_real_imported":true,"points_count":3}""",target="Old unknown origin")
        assertEquals("LEGACY_VISION_SOURCE_UNVERIFIED",researchSourceIdentityReview(definite)?.sourceIdentityStatus)
        assertEquals("LEGACY_PHOTOMETRY_SOURCE_UNVERIFIED",researchSourceIdentityReview(ambiguous)?.sourceIdentityStatus)
        val out = JSONObject(buildStructuredResearchExport(ambiguous))
        assertFalse(out.getBoolean("is_verified"))
        assertFalse(out.has("fits_object_intended_target"))
        assertEquals("Old unknown origin",out.getString("legacy_recorded_target_label"))
    }

    @Test fun explicitNegativeControlsAreNotReclassified() {
        val controls = listOf(
            old("LIVE_PHOTOMETRY", """{"tab":"LIVE_PHOTOMETRY","is_real_imported":true,"observation_origin":"TESS_ARCHIVE","archive_data_uri":"mast:TESS/product/tess2019357164649-s0020-0000000086396382-0165-s_lc.fits"}""", target="Verified archive"),
            old("LIVE_PHOTOMETRY", """{"tab":"LIVE_PHOTOMETRY","is_real_imported":true,"time_origin":"User-supplied BJD_TDB timestamps; Named columns; no extra detrending"}""", target="Declared tabular import"),
            old("LIVE_PHOTOMETRY", """{"tab":"LIVE_PHOTOMETRY","is_real_imported":false,"observation_origin":"SYNTHETIC_MODEL"}""",target="Declared synthetic fixture"),
            old("TELESCOPE_VISION", """{"tab":"TELESCOPE_VISION"}""",id="manual-note-uuid",target="Manual record"),
            old("EXOPLANET", """{"catalog_status":"UNVERIFIED"}""",target="TIC 141913165"),
            old("MAST_SYNC", """{"catalog_status":"UNVERIFIED"}""",target="TIC 167418703"),
            old("LIVE_PHOTOMETRY", """{"tab":"LIVE_PHOTOMETRY","source_identity_status":"NOT_ASSESSED","observation_origin":"TESS_ARCHIVE","archive_data_uri":"mast:TESS/product/tess2019357164649-s0020-0000000086396382-0165-s_lc.fits"}""",target="Current archive")
        )
        for (row in controls) {
            assertNull(row.id,researchSourceIdentityReview(row))
            val out = JSONObject(buildStructuredResearchExport(row))
            assertEquals(row.targetName,out.getString("target_name"))
            assertTrue(out.getBoolean("is_verified"))
            assertFalse(out.has("source_identity_status"))
            assertFalse(out.has("recorded_payload_json_raw"))
            assertEquals("${row.title} (${row.targetName})\n\n${row.summary}",buildResearchClipboardSummary(row))
        }
    }

    @Test fun explicitCurrentVisionMarkerAndMalformedLegacyPayloadStayFailClosed() {
        val current = old("TELESCOPE_VISION", """{"tab":"TELESCOPE_VISION","source_identity_status":"VISION_SOURCE_UNVERIFIED","fits_object_intended_target":"WASP-104"}""",target="UNVERIFIED_VISION_SOURCE")
        assertFalse(researchSourceIdentityReview(current)!!.legacy)
        val out = JSONObject(buildStructuredResearchExport(current))
        assertEquals("WASP-104",out.getString("fits_object_intended_target"))
        assertFalse(out.getBoolean("is_verified"))
        assertFalse(out.has("legacy_recorded_target_label"))
        val malformed = old("FITS_SUMMARY", "{ truncated raw historical JSON")
        val invalid = JSONObject(buildStructuredResearchExport(malformed))
        assertEquals(malformed.synthesizedDataJson,invalid.getString("recorded_payload_json_raw"))
        assertFalse(invalid.getBoolean("is_verified"))
        assertTrue(invalid.isNull("target_name"))
    }

    @Test fun contradictoryOrUnknownAutoProvenanceNeverGrantsVerifiedIdentity() {
        val ambiguous = listOf(
            old("TELESCOPE_VISION", """{"tab":"TELESCOPE_VISION","source_identity_status":"FUTURE_EXPLICIT_CATALOG_MATCH"}""",target="Unknown source status"),
            old("FITS_SUMMARY", """{"tab":"NASA_ARCHIVE"}""",target="Conflicting route"),
            old("FITS_SUMMARY", """{"tab":123}""",target="Malformed route"),
            old("FITS_SUMMARY", """{"tab":"FITS_SUMMARY","source_identity_status":null}""",target="Malformed status"),
            old("LIVE_PHOTOMETRY", """{"tab":"LIVE_PHOTOMETRY","source_identity_status":"NOT_ASSESSED","is_real_imported":true}""",target="No documented route"),
            old("LIVE_PHOTOMETRY", """{"tab":"LIVE_PHOTOMETRY","observation_origin":"TESS_ARCHIVE","archive_data_uri":"arbitrary legacy label"}""",target="Unsubstantiated archive marker"),
            old("LIVE_PHOTOMETRY", """{"tab":"LIVE_PHOTOMETRY","observation_origin":"TESS_ARCHIVE","archive_data_uri":"mast:TESS/product/tess2019357164649-s0020-0000000086396382-0165-s_lc.fits","time_origin":"Derived from FITS observation-start time + EXPTIME/2 for all 3 frames"}""",target="Conflicting archive and vision provenance")
        )
        for (row in ambiguous) {
            val review = researchSourceIdentityReview(row)!!
            assertEquals("AMBIGUOUS_AUTOMATIC_SOURCE_UNVERIFIED",review.sourceIdentityStatus)
            assertNull(review.intendedFitsObject)
            assertTrue(row.isVerified)
            val out = JSONObject(buildStructuredResearchExport(row))
            assertFalse(out.getBoolean("is_verified"))
            assertTrue(out.isNull("target_name"))
            assertEquals(row.synthesizedDataJson,out.getString("recorded_payload_json_raw"))
        }
    }


    @Test fun duplicateTopLevelProvenanceNeverSelectsAConvenientLastValue() {
        val duplicates = listOf(
            """{"tab":"NASA_ARCHIVE","tab":"LIVE_PHOTOMETRY"}""",
            """{"tab":"LIVE_PHOTOMETRY","source_identity_status":"UNKNOWN","source_identity_status":"NOT_ASSESSED"}""",
            """{"tab":"LIVE_PHOTOMETRY","observation_origin":"UNKNOWN","observation_origin":"TESS_ARCHIVE"}""",
            """{"tab":"LIVE_PHOTOMETRY","archive_data_uri":"bad","archive_data_uri":"mast:TESS/product/tess2019357164649-s0020-0000000086396382-0165-s_lc.fits"}""",
            """{"tab":"LIVE_PHOTOMETRY","time_origin":"Derived from FITS observation-start time + EXPTIME/2","time_origin":"User-supplied BJD_TDB timestamps"}""",
            """{"tab":"LIVE_PHOTOMETRY","is_real_imported":true,"is_real_imported":false}""",
            """{"tab":"LIVE_PHOTOMETRY","source_identity_status":"VISION_SOURCE_UNVERIFIED","fits_object_intended_target":"A","fits_object_intended_target":"B"}"""
        )
        for (raw in duplicates) {
            val row=old("LIVE_PHOTOMETRY",raw)
            assertEquals("AMBIGUOUS_AUTOMATIC_SOURCE_UNVERIFIED",researchSourceIdentityReview(row)?.sourceIdentityStatus)
            val out=JSONObject(buildStructuredResearchExport(row))
            assertFalse(out.getBoolean("is_verified"))
            assertTrue(out.isNull("target_name"))
            assertEquals(raw,out.getString("recorded_payload_json_raw"))
        }
        // Same word in unrelated nested metadata is not a top-level provenance conflict.
        val ordinary = old("LIVE_PHOTOMETRY", """{"tab":"LIVE_PHOTOMETRY","time_origin":"User-supplied BJD_TDB timestamps","notes":{"tab":"one","tab":"two"}}""")
        assertNull(researchSourceIdentityReview(ordinary))
    }

}
