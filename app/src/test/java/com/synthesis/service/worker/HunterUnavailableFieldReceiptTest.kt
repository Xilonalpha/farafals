package com.synthesis.service.worker

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Synthetic receipt-only fixtures reproducing the unavailable-provider shape.
 * These tests verify byte custody/export, not astrophysical completeness. */
class HunterUnavailableFieldReceiptTest {
    private val unavailable = "UNAVAILABLE_NOT_A_NEGATIVE_CATALOG_CHECK"
    private val notEstimated = "UNAVAILABLE_NOT_ESTIMATED"
    private fun proof(field: JSONObject, candidateEdit: (JSONObject)->Unit = {}): JSONObject {
        fun products(side: String, sector: Int, digest: String) = JSONArray().put(JSONObject()
            .put("filename", "synthetic-$side.fits").put("sha256", digest.repeat(64)).put("sector",sector))
        val a=products("A",1,"a");val b=products("B",2,"b")
        val raw=JSONObject().put("tic",123).put("campaign","INDEX_ROSTER").put("searchPass",1)
            .put("measurement","BLIND_BLS_A_HELDOUT_FIXED_EPHEMERIS_B")
            .put("period",2.3).put("epoch",3000.0).put("duration",1.7)
            .put("B_supported",17).put("B_covered",17).put("catalogDisposition","TCE_REDETECTED")
            .put("catalogCoverage",JSONObject().put("toi",0).put("confirmed",0).put("exoMastTce",1)
                .put("exofopCtoiCount",0).put("exofopCtoiStatus","CHECKED_HOST_ROWS"))
            .put("pixelAndExternalVetting",JSONObject().put("identitySha256","c".repeat(64))
                .put("status","REVIEW_DIAGNOSTICS_ONLY_NOT_CONFIRMED").put("pixels",JSONArray().apply {
                    for ((sector,digest) in listOf(1 to "a",2 to "b")) put(JSONObject()
                        .put("sector",sector).put("status","DOWNLOAD_FAILED")
                        .put("pairedLightCurveSha256",digest.repeat(64)).put("targetPixelSha256",JSONObject.NULL))
                }).put("field",field))
            .put("discoveryProducts",a).put("validationProducts",b)
            .put("fapStatus",notEstimated).put("fppStatus",notEstimated).put("nfppStatus",notEstimated)
        candidateEdit(raw)
        return HunterTargetOutcomeReceipt.prehistoryCandidateEvidence(123,"INDEX_ROSTER","PAIR","input","revision",
            JSONObject().put("source_git_state","HOST_ONLY"),1,raw.toString(),false,a,b)
    }
    private fun summary(proof:JSONObject):JSONObject? {
        val method=HunterTargetOutcomeReceipt::class.java.getDeclaredMethod("prehistorySummary",JSONObject::class.java)
        method.isAccessible=true
        return method.invoke(HunterTargetOutcomeReceipt,proof) as? JSONObject
    }
    @Test fun fieldUnavailableWithoutCatalogRowsRetainsRawCandidate() {
        val evidence=proof(JSONObject().put("status",unavailable))
        assertTrue(HunterTargetOutcomeReceipt.validPrehistoryCandidateEvidenceForExport(evidence))
        val s=checkNotNull(summary(evidence))
        assertTrue(s.has("fieldCatalogs"));assertTrue(s.isNull("fieldCatalogs"))
        assertEquals(unavailable,s.getString("fieldStatus"))
        assertEquals("TCE_REDETECTED",s.getString("catalogDisposition"));assertFalse(s.getBoolean("alertEligible"))
        assertTrue(s.getJSONArray("pixelStatusReceipts").getJSONObject(0).isNull("targetPixelSha256"))
    }
    @Test fun explicitNullUnavailableIsRetainedButMalformedOrCompletedMissingIsRejected() {
        val explicit=proof(JSONObject().put("status",unavailable).put("catalogs",JSONObject.NULL))
        assertTrue(HunterTargetOutcomeReceipt.validPrehistoryCandidateEvidenceForExport(explicit))
        assertTrue(checkNotNull(summary(explicit)).isNull("fieldCatalogs"))
        for (f in listOf(JSONObject(),JSONObject().put("status","POSITIONAL_SCREENING_ONLY"),
            JSONObject().put("status","POSITIONAL_SCREENING_ONLY").put("catalogs",JSONObject.NULL),
            JSONObject().put("status",unavailable).put("catalogs","invalid"),
            JSONObject().put("status",unavailable).put("catalogs",JSONArray().put(7))))
            assertFalse(HunterTargetOutcomeReceipt.validPrehistoryCandidateEvidenceForExport(proof(f)))
    }
    @Test fun completedCatalogRowsStillRetainExactProviderStatusAndCustodyRejectsTampering() {
        val completed=JSONObject().put("status","POSITIONAL_SCREENING_ONLY").put("catalogs",JSONArray().put(
            JSONObject().put("catalog","SIMBAD").put("status","POSITIONAL_RESULTS_UNVERIFIED").put("providerScopeReachedEnd",true)))
        val good=proof(completed)
        assertTrue(HunterTargetOutcomeReceipt.validPrehistoryCandidateEvidenceForExport(good))
        assertEquals("POSITIONAL_RESULTS_UNVERIFIED",checkNotNull(summary(good)).getJSONArray("fieldCatalogs")
            .getJSONObject(0).getString("status"))
        val badHash=proof(JSONObject().put("status",unavailable));badHash.getJSONObject("diagnostic").put("candidateBytesSha256","0".repeat(64))
        assertFalse(HunterTargetOutcomeReceipt.validPrehistoryCandidateEvidenceForExport(badHash))
        assertFalse(HunterTargetOutcomeReceipt.validPrehistoryCandidateEvidenceForExport(proof(JSONObject().put("status",unavailable)) { it.put("fap",0.01) }))
        assertFalse(HunterTargetOutcomeReceipt.validPrehistoryCandidateEvidenceForExport(proof(JSONObject().put("status",unavailable)) { it.put("discoveryProducts",JSONArray()) }))
    }
}
