package com.synthesis.service.worker

import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HunterPrehistoryUnavailableFieldTest {
    private val rawName="reviews/90/900f798c386c3b46fdfd93d6ffcbab72f1824721f22733c6d430292cb1ddbeb1.json"
    private val priorReview="reviews/7a/7a760f25453eb67ca1cb38580f928363e29596f1e77d34e72b850e28aa6008cf.json"
    private val terminalName="terminal-receipt.json"
    private fun sha(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
    private fun fixture():Map<String,ByteArray> {
        val expected=mapOf(rawName to "900f798c386c3b46fdfd93d6ffcbab72f1824721f22733c6d430292cb1ddbeb1",
            priorReview to "7a760f25453eb67ca1cb38580f928363e29596f1e77d34e72b850e28aa6008cf",
            terminalName to "72e502fd45296d79520e4878dd3474bbd0dabd916053743a06ec460a5a56d3d8")
        val bytes=checkNotNull(javaClass.getResourceAsStream("/hunter/public-prehistory-s97s98.zip")).use{it.readBytes()}
        assertEquals("12c0b6ef55e3a45e6d9581e5b0b7ccce56701c2449223329a2a5608e453ec0c2",sha(bytes))
        val out=mutableMapOf<String,ByteArray>()
        ZipInputStream(bytes.inputStream()).use{zin->
            while(true) {
                val entry=zin.nextEntry?:break
                assertTrue(entry.name in expected&&!entry.isDirectory&&!out.containsKey(entry.name))
                val data=zin.readBytes()
                assertEquals(expected[entry.name],sha(data))
                out[entry.name]=data
            }
        }
        assertEquals(expected.keys,out.keys)
        return out
    }
    private fun obj(data:ByteArray)=JSONObject(data.toString(Charsets.UTF_8))
    private fun modify(original:JSONObject, change:(JSONObject)->Unit):JSONObject {
        val copy=JSONObject(original.toString())
        val d=copy.getJSONObject("diagnostic")
        val row=JSONObject(d.getString("candidateRawJson"))
        change(row)
        val raw=row.toString()
        d.put("candidateRawJson",raw).put("candidateBytesSha256",sha(raw.toByteArray(Charsets.UTF_8)))
        return copy
    }
    private fun field(row:JSONObject)=row.getJSONObject("pixelAndExternalVetting").getJSONObject("field")

    @Test fun archivedRealCandidateRetainsExactUnavailableProviderReasonWithoutPromotion() {
        val files=fixture()
        val candidate=obj(files.getValue(rawName))
        // Original worker's raw candidate previously failed the custody gate solely
        // because the explicit producer outcome was not recognized.
        assertEquals("TIC_COORDINATES_UNAVAILABLE",field(JSONObject(candidate.getJSONObject("diagnostic").getString("candidateRawJson"))).getString("status"))
        assertTrue(HunterTargetOutcomeReceipt.validPrehistoryCandidateEvidenceForExport(candidate))
        val record=obj(files.getValue(terminalName))
        assertEquals("PREHISTORY_CANDIDATE_RAW_SCOPE_UNVERIFIED",
            record.getJSONObject("terminalFamilyEndpoint").getJSONArray("linkedReviewVerification").getJSONObject(0).getString("status"))
        val root=kotlin.io.path.createTempDirectory("prehist-public-receipt").toFile()
        try {
            for(n in listOf(rawName,priorReview)) {
                val path=File(root,n.removePrefix("reviews/"))
                path.parentFile!!.mkdirs()
                path.writeBytes(files.getValue(n))
            }
            val rebuilt=HunterTargetOutcomeReceipt.terminalFamilyEndpoint(record,
                record.getJSONObject("analysisLaneTrace"),record.getInt("preHistoryOperationalAlertEligibleCount"),null,root)
            val linked=rebuilt.getJSONArray("linkedReviewVerification")
            val candidates=(0 until linked.length()).map{linked.getJSONObject(it)}.filter{it.optString("reviewLane")=="PREHISTORY_CANDIDATE_RAW"}
            assertEquals(1,candidates.size)
            val link=candidates.single()
            assertEquals("CONTENT_AND_OPERATING_SCOPE_MATCHED_NOT_SCIENTIFIC_COMPLETENESS",link.getString("status"))
            assertEquals("RAW_CANDIDATE_BYTES_AND_OPERATING_SCOPE_VERIFIED",link.getString("candidateProofStatus"))
            val summary=link.getJSONObject("candidateSummary")
            assertEquals("TCE_REDETECTED",summary.getString("catalogDisposition"))
            assertFalse(summary.getBoolean("alertEligible"))
            assertEquals("TIC_COORDINATES_UNAVAILABLE",summary.getString("fieldStatus"))
            for(k in listOf("fieldCrowdingStatus","fieldGaiaRosterSha256","fieldCatalogs"))
                assertTrue("$k explicit unknown",summary.has(k)&&summary.isNull(k))
            assertEquals("UNRESOLVED",rebuilt.getString("status"))
            assertTrue(rebuilt.isNull("completeFamilyMaximum"))
            record.put("terminalFamilyEndpoint",rebuilt)
            val endpoint=HunterTargetOutcomeReceipt.operationalBinaryEndpoint(record)
            assertTrue(endpoint.isNull("binaryDecision"))
            assertFalse(endpoint.getBoolean("calibrationEligible"))
            val reasons=endpoint.getJSONArray("reasons")
            assertTrue((0 until reasons.length()).any{reasons.getString(it)=="SPATIAL_OR_EXTERNAL_PROVIDER_SCOPE_UNVERIFIED"})
            assertEquals("UNAVAILABLE_NOT_ESTIMATED",endpoint.getString("fapStatus"))
            println("REAL_UNKNOWN_FIELD_RAW_CUSTODY_VERIFIED_PROVIDER_GATE_STILL_INCOMPLETE_NO_FAP")
        } finally {root.deleteRecursively()}
    }

    @Test fun onlyExplicitProducerUnavailableStatusesCanCarryUnknownCatalogRoster() {
        val original=obj(fixture().getValue(rawName))
        for(status in listOf("TIC_COORDINATES_UNAVAILABLE","TIMEOUT_NOT_A_NEGATIVE_CATALOG_CHECK","UNAVAILABLE_NOT_A_NEGATIVE_CATALOG_CHECK")){
            assertTrue(status,HunterTargetOutcomeReceipt.validPrehistoryCandidateEvidenceForExport(
                modify(original){field(it).put("status",status).remove("catalogs")}))
            assertTrue(status,HunterTargetOutcomeReceipt.validPrehistoryCandidateEvidenceForExport(
                modify(original){field(it).put("status",status).put("catalogs",JSONObject.NULL)}))
            assertFalse("$status cannot assert a checked empty list",HunterTargetOutcomeReceipt.validPrehistoryCandidateEvidenceForExport(
                modify(original){field(it).put("status",status).put("catalogs",JSONArray())}))
        }
        for(status in listOf("UNKNOWN","", "POSITIONAL_SCREENING_ONLY"))
            assertFalse(status,HunterTargetOutcomeReceipt.validPrehistoryCandidateEvidenceForExport(
                modify(original){field(it).put("status",status).remove("catalogs")}))
        assertFalse(HunterTargetOutcomeReceipt.validPrehistoryCandidateEvidenceForExport(
            modify(original){it.put("fap",0.00001)}))
        assertFalse(HunterTargetOutcomeReceipt.validPrehistoryCandidateEvidenceForExport(
            modify(original){it.getJSONArray("discoveryProducts").getJSONObject(0).put("sha256","f".repeat(64))}))
        val invalid=JSONObject(original.toString())
        invalid.getJSONObject("diagnostic").put("candidateRawJson","{}")
        assertFalse(HunterTargetOutcomeReceipt.validPrehistoryCandidateEvidenceForExport(invalid))
    }
}
