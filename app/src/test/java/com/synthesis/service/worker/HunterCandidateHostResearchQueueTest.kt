package com.synthesis.service.worker

import com.synthesis.engine.xilon.HunterSectorPair
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Synthetic custody fixtures only. No astronomical data or FAP claims. */
class HunterCandidateHostResearchQueueTest {
    @get:Rule val folder = TemporaryFolder()
    private val abi = "a".repeat(64)
    private val pair = HunterSectorPair.SOUTH_97_98
    private val entries = listOf(
        HunterCandidateHostPlanEntry(101, pair, "b".repeat(64), 1000),
        HunterCandidateHostPlanEntry(102, pair, "c".repeat(64), 2000),
    )
    private fun plan(e: List<HunterCandidateHostPlanEntry> = entries) =
        HunterCandidateHostQueuePlan(e, abi, HunterCandidateHostQueuePlan.fingerprint(e, abi))

    @Test fun orderAuthorizationNativeAbiAndCapacityAreBound() {
        val p = plan()
        assertNotEquals(p.sha256, plan(entries.reversed()).sha256)
        assertNotEquals(p.sha256, plan(listOf(entries[0].copy(cap=1001), entries[1])).sha256)
        assertNotEquals(p.sha256, plan(listOf(entries[0].copy(authorizationSha256="d".repeat(64)), entries[1])).sha256)
        val otherPair = HunterSectorPair.entries.first { it != pair }
        assertNotEquals(p.sha256, plan(listOf(entries[0].copy(pair=otherPair), entries[1])).sha256)
        assertNotEquals(p.sha256, HunterCandidateHostQueuePlan.fingerprint(entries,"e".repeat(64)))
        assertNotEquals(p.subplan(0),p.subplan(1))
        assertThrows(IllegalArgumentException::class.java) { HunterCandidateHostQueuePlan(entries.reversed(),abi,p.sha256) }
        assertThrows(IllegalArgumentException::class.java) { HunterCandidateHostQueuePlan.fingerprint(listOf(entries[0],entries[0]),abi) }
    }

    @Test fun journalDoesNotAdvanceBeforeVerifiedManifestAndResumesWithoutSkipping() {
        val p=plan(); val f=folder.newFile("queue"); assertTrue(f.delete())
        var j=HunterCandidateHostQueueJournal(f,p)
        val verified = mutableMapOf<String,String>()
        val verify: (HunterCandidateHostPlanEntry,String,String)->Unit = { e,sub,sha ->
            require(sub == p.subplan(entries.indexOf(e)) && verified[sub] == sha)
        }
        val empty=j.load(verify);assertTrue(empty.isEmpty())
        val first="1".repeat(64); val second="2".repeat(64)
        assertThrows(IllegalArgumentException::class.java) { j.append(empty,first,verify) }
        assertTrue(j.load(verify).isEmpty())
        verified[p.subplan(0)]=first
        // A crash after custody but before append leaves the same first entry pending;
        // reopening the journal must not silently skip that entry.
        j=HunterCandidateHostQueueJournal(f,p);assertTrue(j.load(verify).isEmpty())
        j.append(empty,first,verify)
        j=HunterCandidateHostQueueJournal(f,p)
        val one=j.load(verify);assertEquals(1,one.size);assertEquals(p.subplan(0),one.single().subplan)
        assertThrows(IllegalArgumentException::class.java) { j.append(empty,first,verify) }
        assertThrows(IllegalArgumentException::class.java) { j.append(one,second,verify) }
        verified[p.subplan(1)]=second;j.append(one,second,verify)
        assertEquals(2,HunterCandidateHostQueueJournal(f,p).load(verify).size)
        // A changed retained manifest is a hard stop, not an accepted completed row.
        verified[p.subplan(0)]="3".repeat(64)
        assertThrows(IllegalArgumentException::class.java) { j.load(verify) }
    }

    @Test fun corruptJournalAndChangedPlanFailClosed() {
        val p=plan();val f=folder.newFile("queue2");assertTrue(f.delete());val j=HunterCandidateHostQueueJournal(f,p)
        val sha="4".repeat(64);val verify: (HunterCandidateHostPlanEntry,String,String)->Unit={ _,_,v->require(v==sha) }
        j.append(emptyList(),sha,verify)
        assertThrows(IllegalArgumentException::class.java) { HunterCandidateHostQueueJournal(f,plan(entries.reversed())).load(verify) }
        val bytes=f.readBytes();bytes[bytes.lastIndex]=(bytes.last().toInt() xor 1).toByte();f.writeBytes(bytes)
        assertThrows(IllegalArgumentException::class.java) { j.load(verify) }
    }
    @Test fun retainedManifestRechecksEveryFileAndRejectsChangedMissingOrUnsafeEvidence() {
        val root = folder.newFolder("package")
        val receipt = File(root,"terminal-receipt.json").apply { writeText("synthetic receipt") }
        val fitsBytes = "synthetic bytes, not FITS".toByteArray()
        val fitsSha = HunterResumableTransport.sha(fitsBytes)
        val fits = File(root,"fits/$fitsSha.fits").apply { parentFile!!.mkdir(); writeBytes(fitsBytes) }
        val sidecar = File(root,"review.json").apply { writeText("original sidecar") }
        fun item(f: File) = JSONObject().put("path", f.relativeTo(root).invariantSeparatorsPath)
            .put("sha256",HunterResumableTransport.sha(f.readBytes())).put("bytes",f.length())
        val rows=JSONArray(listOf(item(receipt),item(fits),item(sidecar)))
        val manifest=JSONObject().put("files",rows)
            .put("terminalReceiptSha256",HunterResumableTransport.sha(receipt.readBytes()))
            .put("fitsByFilename",JSONObject().put("synthetic.fits",fitsSha))
        verifyCandidateHostManifestFiles(root,manifest,1000)
        // Keep manifest, receipt and file length fixed; alter a linked byte.
        sidecar.writeText("modified sidecar")
        assertThrows(IllegalArgumentException::class.java) { verifyCandidateHostManifestFiles(root,manifest,1000) }
        sidecar.writeText("original sidecar")
        verifyCandidateHostManifestFiles(root,manifest,1000)
        assertTrue(fits.delete())
        assertThrows(IllegalArgumentException::class.java) { verifyCandidateHostManifestFiles(root,manifest,1000) }
        fits.writeBytes(fitsBytes)
        assertThrows(IllegalArgumentException::class.java) { verifyCandidateHostManifestFiles(root,manifest,1) }
        rows.put(item(sidecar))
        assertThrows(IllegalArgumentException::class.java) { verifyCandidateHostManifestFiles(root,manifest,1000) }
        rows.remove(rows.length()-1)
        rows.put(JSONObject().put("path","../escape").put("sha256",fitsSha).put("bytes",1))
        assertThrows(IllegalArgumentException::class.java) { verifyCandidateHostManifestFiles(root,manifest,1000) }
    }

    @Test fun exactCatalogueResponseBindingRejectsMissingWrongOrReplacedSnapshot() {
        val tic=101L
        val responses=JSONArray()
        fun add(kind:String,request:String,sha:String) {
            responses.put(JSONObject().put("tic",tic).put("kind",kind).put("request",request)
                .put("responseSha256",sha).put("path","catalogue-response-v1/${sha.take(2)}/$sha.bin").put("bytes",3))
        }
        val fields=listOf(Triple("NASA_TOI","nasaToiQuery","nasaToiRawSha256"),
            Triple("NASA_CONFIRMED","nasaConfirmedQuery","nasaConfirmedRawSha256"),
            Triple("NASA_TOI_COUNT","nasaToiCountQuery","nasaToiCountRawSha256"),
            Triple("NASA_CONFIRMED_COUNT","nasaConfirmedCountQuery","nasaConfirmedCountRawSha256"),
            Triple("EXOMAST_TCE","tceListUrl","tceListRawSha256"))
        val metadata=JSONObject().put("nasaSourceBytesStatus","ORIGINAL_RESPONSE_BODY_RETAINED_IN_RESEARCH_CUSTODY")
            .put("tceRawResponses",JSONArray())
        for((i,field) in fields.withIndex()) {
            val sha=(i+1).toString().repeat(64);val query="synthetic-"+field.first
            add(field.first,query,sha);metadata.put(field.second,query).put(field.third,sha)
        }
        val ctoiSha="6".repeat(64);add("EXOFOP_CTOI","synthetic ctoi",ctoiSha);metadata.put("ctoiRawSha256",ctoiSha)
        val coverage=JSONObject().put("researchImportedCandidateMetadata",metadata)
            .put("exofopCtoiUrl","synthetic ctoi").put("exoMastTce",0)
        fun lane(name:String)=JSONObject().put("lane",name).put("status","RETURNED_CATALOG_COVERAGE").put("detail",coverage)
        val lanes=JSONArray(listOf(lane("CAMPAIGN_PREFLIGHT"),lane("CATALOG_ASSOCIATION")))
        val record=JSONObject().put("tic",tic).put("analysisLaneTrace",JSONObject().put("lanes",lanes))
        verifyCandidateHostCatalogueBindings(record,responses)
        // Another valid response for the same query cannot stand in for the one used.
        add("NASA_TOI","synthetic-NASA_TOI","7".repeat(64))
        verifyCandidateHostCatalogueBindings(record,responses)
        val wrong=JSONArray(responses.toString());wrong.remove(0)
        assertThrows(IllegalArgumentException::class.java){verifyCandidateHostCatalogueBindings(record,wrong)}
        val other=JSONArray(responses.toString());other.getJSONObject(0).put("tic",102)
        assertThrows(IllegalArgumentException::class.java){verifyCandidateHostCatalogueBindings(record,other)}
        val missing=JSONArray(responses.toString());missing.remove(5)
        assertThrows(IllegalArgumentException::class.java){verifyCandidateHostCatalogueBindings(record,missing)}
        lanes.remove(0)
        assertThrows(IllegalArgumentException::class.java){verifyCandidateHostCatalogueBindings(record,responses)}
    }

    @Test fun catalogueStreamRejectsPartialOversizedAndInterruptedBodies() {
        val temp=folder.newFile("raw-body")
        val bytes="[]".toByteArray()
        val actual=streamCandidateCatalogueBody(bytes.inputStream(),temp,100,2L,{})
        assertArrayEquals(bytes,temp.readBytes())
        assertEquals(HunterResumableTransport.sha(bytes) to 2L,actual)
        assertThrows(java.io.IOException::class.java){
            streamCandidateCatalogueBody(bytes.inputStream(),temp,100,3L,{})}
        assertThrows(java.io.IOException::class.java){
            streamCandidateCatalogueBody(bytes.inputStream(),temp,1,null,{})}
        assertThrows(java.io.IOException::class.java){
            streamCandidateCatalogueBody(ByteArray(0).inputStream(),temp,100,null,{})}
        assertThrows(IllegalStateException::class.java){
            streamCandidateCatalogueBody(bytes.inputStream(),temp,100,null,{error("cancelled")})}
    }

}
