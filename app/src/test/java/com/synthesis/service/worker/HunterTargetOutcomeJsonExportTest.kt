package com.synthesis.service.worker
import com.google.gson.JsonParser
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class HunterTargetOutcomeJsonExportTest {
    @Test fun immutablePrehistoryCandidateProofIsSeparatelyClassifiedAndRawBytesRetained(){
        val root=kotlin.io.path.createTempDirectory("prehistory-export-test").toFile()
        try {
            fun product(file:String,sha:String,sector:Int)=JSONObject().put("filename",file).put("sha256",sha).put("sector",sector)
            val a=JSONArray(listOf(product("a.fits","a".repeat(64),1)))
            val b=JSONArray(listOf(product("b.fits","b".repeat(64),2)))
            val row=JSONObject().put("tic",123).put("campaign","INDEX_ROSTER").put("searchPass",1)
                .put("measurement","BLIND_BLS_A_HELDOUT_FIXED_EPHEMERIS_B").put("period",1.4)
                .put("epoch",3000).put("duration",2.4).put("catalogDisposition","NO_CATALOG_MATCH")
                .put("catalogCoverage",JSONObject()).put("B_supported",3).put("B_covered",3)
                .put("pixelAndExternalVetting",JSONObject().put("identitySha256","c".repeat(64))
                    .put("pixels",JSONArray()).put("field",JSONObject().put("catalogs",JSONArray())))
                .put("discoveryProducts",a).put("validationProducts",b)
                .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED").put("fppStatus","UNAVAILABLE_NOT_ESTIMATED")
                .put("nfppStatus","UNAVAILABLE_NOT_ESTIMATED")
            fun proof(raw:String)=HunterTargetOutcomeReceipt.prehistoryCandidateEvidence(123,"INDEX_ROSTER","PAIR","input",
                "revision",JSONObject(),1,raw,true,a,b)
            val good=proof(row.toString()).toString()
            val hash=HunterSignalHistory.persistUnpromoted(root,good.toByteArray(Charsets.UTF_8))
            val invalid=proof(row.put("fap",0.001).toString()).toString()
            HunterSignalHistory.persistUnpromoted(root,invalid.toByteArray(Charsets.UTF_8))
            val snap=PlanetHunterEvidenceExport.Snapshot(null,null,"","",0,0,1,unpromotedDirectory=root)
            val out=JsonParser.parseString(PlanetHunterEvidenceExport.json(snap)).asJsonObject
            assertEquals(1L,out["unpromoted_signal_receipt_count"].asLong)
            assertEquals(1L,out["unpromoted_signal_rejected_count"].asLong)
            val item=out.getAsJsonArray("unpromoted_signal_receipts").single().asJsonObject
            assertEquals(hash,item["verified_unpromoted_receipt_sha256"].asString)
            assertEquals(good,item["raw_receipt_json"].asString)
            assertEquals("PREHISTORY_CANDIDATE_RAW_EVIDENCE_NOT_A_CONFIRMED_PLANET",item["export_classification"].asString)
            assertTrue(PlanetHunterEvidenceExport.csv(snap).contains("verified_prehistory_candidate_receipt"))
            assertFalse(PlanetHunterEvidenceExport.csv(snap).contains("0.001"))
        } finally {root.deleteRecursively()}
    }

    @Test fun coveragePriorityPlanExportsRankedMembersSeparatelyFromOperationalRoster(){
        val root=kotlin.io.path.createTempDirectory("priority-export-test").toFile()
        try{
            val ids=listOf(1L,2L,3L,4L)
            val a=listOf(setOf(1L,3L),setOf(3L,4L))
            val roster=HunterTargetOutcomeReceipt.rosterIdentity(ids,listOf(5L),"input","campaign","pair",
                "policy","revision",JSONObject(),root).getString("identitySha256")
            val plan=HunterTargetOutcomeReceipt.coveragePriorityPlan(ids,a,"input","campaign","pair",roster,root)
            val hash=plan.getString("identitySha256")
            val snap=PlanetHunterEvidenceExport.Snapshot(null,null,"","",0,0,1,targetOutcomeDirectory=root)
            val json=JsonParser.parseString(PlanetHunterEvidenceExport.json(snap)).asJsonObject
            assertEquals(1L,json["coverage_priority_plan_count"].asLong)
            assertEquals(4L,json["coverage_priority_plan_member_count"].asLong)
            assertEquals(0L,json["coverage_priority_plan_rejected_count"].asLong)
            assertEquals(5L,json["operational_roster_member_count"].asLong)
            val rows=json.getAsJsonArray("coverage_priority_plan_records")
            assertEquals(5,rows.size())
            assertEquals(hash,rows[0].asJsonObject["verified_priority_plan_sha256"].asString)
            assertEquals(listOf(3L,1L,4L,2L),(1 until rows.size()).map{rows[it].asJsonObject.getAsJsonObject("record")["tic"].asLong})
            val csv=PlanetHunterEvidenceExport.csv(snap).trimEnd().split("\r\n").map(::parseCsvLine)
            val header=csv.first()
            assertTrue(csv.drop(1).all{it.size==header.size})
            val priority=csv.drop(1).filter{it[header.indexOf("source_scope")]=="verified_coverage_priority_plan"}
            assertEquals(5,priority.size)
            assertEquals(listOf("3","1","4","2"),priority.drop(1).map{it[header.indexOf("tic")]})
            assertTrue(priority.all{it[header.indexOf("verified_priority_plan_sha256")]==hash})
            assertTrue(priority.all{it[header.indexOf("fap_status")]=="UNAVAILABLE_NOT_ESTIMATED"})
        }finally{root.deleteRecursively()}
    }

    @Test fun exportedRawReceiptHashAndCorruptOversizedAccounting() {
        val root=kotlin.io.path.createTempDirectory("outcome-export-test").toFile()
        try {
            val row=HunterTargetOutcomeReceipt.build(123,"CAMPAIGN","PAIR","abc",JSONObject(),
                JSONObject(),JSONArray(),emptyList(),null,"WORKER_RETURNED_PRECOMMIT","hunter1|A_BELOW_THRESHOLD",
                "hunter1|A_BELOW_THRESHOLD",0,0,0,null)
            val payload=row.toString().toByteArray(Charsets.UTF_8)
            val h=HunterSignalHistory.persistUnpromoted(root,payload)
            val corrupt=java.io.File(root,"00").apply{mkdirs()}
            java.io.File(corrupt,"0".repeat(64)+".json").writeText("corrupted")
            java.io.RandomAccessFile(java.io.File(corrupt,"00"+"1".repeat(62)+".json"),"rw").use{
                it.setLength(8L*1024*1024+1)
            }
            val snap=PlanetHunterEvidenceExport.Snapshot(null,null,"","",0,0,1,targetOutcomeDirectory=root)
            val out=JsonParser.parseString(PlanetHunterEvidenceExport.json(snap)).asJsonObject
            assertEquals(1L,out["target_outcome_receipt_count"].asLong)
            assertEquals(1L,out["target_outcome_rejected_count"].asLong)
            assertEquals(1L,out["target_outcome_oversized_count"].asLong)
            assertTrue(out["target_outcome_directory_present"].asBoolean)
            val v=out.getAsJsonArray("target_outcome_receipts")[0].asJsonObject
            assertEquals(h,v["verified_target_outcome_sha256"].asString)
            assertEquals(row.toString(),v["raw_receipt_json"].asString)
            assertEquals(h,HunterResumableTransport.sha(v["raw_receipt_json"].asString.toByteArray(Charsets.UTF_8)))
            assertFalse(v["fits_bytes_rechecked_on_export"].asBoolean)
            assertEquals("NOT_PERFORMED",v["receipt"].asJsonObject["nullAdjudication"].asString)
            assertEquals("UNRESOLVED_NOT_FULL_WORKER",v["receipt"].asJsonObject["calibrationEndpointStatus"].asString)
        }finally{root.deleteRecursively()}
    }
    /** Parse one CSV record, preserving escaped quotes. The synthetic and
     * historical compact JSON records below have no literal newlines. */
    private fun parseCsvLine(line:String):List<String> {
        val cells=mutableListOf<String>();val value=StringBuilder();var quoted=false;var i=0
        while(i<line.length) { val c=line[i]
            when {
                c=='"' && quoted && i+1<line.length && line[i+1]=='"' -> {value.append('"');i++}
                c=='"' -> quoted=!quoted
                c==',' && !quoted -> {cells.add(value.toString());value.setLength(0)}
                else -> value.append(c)
            };i++
        }
        assertFalse(quoted);cells.add(value.toString());return cells
    }
    @Test fun completeAndPendingOutcomeScoresExportLosslesslyInJsonAndCsv() {
        val root=kotlin.io.path.createTempDirectory("target-outcome-score-export").toFile()
        try {
            val grid=HunterTargetOutcomeReceipt.withCompletedBlsScore(JSONObject().put("band","STANDARD")
                .put("requestedGridPoints",8).put("completedGridPoints",8).put("remainingGridPoints",0)
                .put("executed",true),ByteArray(32){7},3.2,0.0001,"WEIGHTED_FLUX_ERR","NO_SIGNIFICANT_TRANSIT",2200)
            val row=HunterTargetOutcomeReceipt.build(123,"CAMPAIGN","PAIR","abc",JSONObject(),JSONObject(),JSONArray(),
                listOf(grid),null,"WORKER_RETURNED_PRECOMMIT","hunter1|A_BELOW_THRESHOLD",
                "hunter1|A_BELOW_THRESHOLD",0,0,0,null)
            row.put("analysisLaneTrace",HunterTargetOutcomeReceipt.AnalysisTrace().snapshot())
            val old=JSONObject(row.toString()).apply{remove("fppStatus");remove("nfppStatus");remove("observedBlsGridScoreEvidence");remove("analysisLaneTrace")}
            val falseFamily=JSONObject(row.toString()).apply {
                getJSONObject("observedBlsGridScoreEvidence").put("completeSearchFamilyMaximum",3.2)
            }
            val falseFpp=JSONObject(row.toString()).put("fppStatus",0.001)
            fun save(x:JSONObject)=HunterSignalHistory.persistUnpromoted(root,x.toString().toByteArray(Charsets.UTF_8))
            val originals=listOf(row,old).associate { save(it) to it.toString() }
            val falseTrace=JSONObject(row.toString()).apply{getJSONObject("analysisLaneTrace").put("completeFamilyMaximum",3.2)}
            val rejected=listOf(save(falseFamily),save(falseFpp),save(falseTrace))
            val snap=PlanetHunterEvidenceExport.Snapshot(null,null,"","",0,0,1,targetOutcomeDirectory=root)
            val json=JsonParser.parseString(PlanetHunterEvidenceExport.json(snap)).asJsonObject
            assertEquals(2L,json["target_outcome_receipt_count"].asLong)
            assertEquals(3L,json["target_outcome_rejected_count"].asLong)
            val j=json.getAsJsonArray("target_outcome_receipts").associate { e ->
                val v=e.asJsonObject;v["verified_target_outcome_sha256"].asString to v["raw_receipt_json"].asString }
            assertEquals(originals,j)
            val lines=PlanetHunterEvidenceExport.csv(snap).trimEnd().split("\r\n").map(::parseCsvLine)
            val header=lines.first();assertTrue(lines.all { it.size==header.size })
            val records=lines.drop(1).map { header.zip(it).toMap() }
            val restored=records.filter { it["source_scope"]=="verified_target_outcome_receipt" }.associate {
                val hash=it.getValue("verified_target_outcome_sha256");val raw=it.getValue("target_outcome_record_json")
                assertEquals(hash,HunterResumableTransport.sha(raw.toByteArray(Charsets.UTF_8)))
                assertEquals("UNAVAILABLE_NOT_ESTIMATED",it["fap_status"])
                assertEquals("UNAVAILABLE_NOT_ESTIMATED",it["fpp_status"])
                assertEquals("UNAVAILABLE_NOT_ESTIMATED",it["nfpp_status"])
                hash to raw
            }
            assertEquals(originals,restored)
            val audit=records.single { it["evidence_status"]=="TARGET_OUTCOME_EXPORT_DIRECTORY_AUDIT" }
            assertEquals("2",audit["target_outcome_receipt_count"])
            assertEquals("3",audit["target_outcome_rejected_count"])
            for(h in rejected) assertTrue(java.io.File(java.io.File(root,h.take(2)),"$h.json").exists())
            assertFalse(PlanetHunterEvidenceExport.csv(snap).contains("0.001"))
        } finally {root.deleteRecursively()}
    }

    @Test fun nestedTerminalEndpointMustNotInventRankableMaxOrScope() {
        val root=kotlin.io.path.createTempDirectory("terminal-export-test").toFile()
        try {
            val r=HunterTargetOutcomeReceipt.build(123,"CAMPAIGN","PAIR","abc",JSONObject(),JSONObject(),JSONArray(),
                emptyList(),null,"UNRESOLVED_PENDING_GRID",null,null,null,null,null,null)
                .put("unpromotedEvidenceSha256",JSONArray())
            val trace=HunterTargetOutcomeReceipt.AnalysisTrace().snapshot()
            r.put("analysisLaneTrace",trace).put("terminalFamilyEndpoint",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(r,trace,null,null))
            fun save(x:JSONObject)=HunterSignalHistory.persistUnpromoted(root,x.toString().toByteArray(Charsets.UTF_8))
            val valid=save(r)
            fun changed(k:String,v:Any)=JSONObject(r.toString()).apply{getJSONObject("terminalFamilyEndpoint").put(k,v)}
            val rejected=listOf(save(changed("completeFamilyMaximum",0.0)),
                save(changed("rankableStatisticId","STANDARD_BLS_SDE")),
                save(changed("status","COMPLETE")),
                save(changed("inputIdentitySha256","a".repeat(64))),
                save(changed("calibrationEligible",true)),
                save(changed("operationalAlertEligibleBeforeHistoryCount",Long.MAX_VALUE)))
            val snap=PlanetHunterEvidenceExport.Snapshot(null,null,"","",0,0,1,targetOutcomeDirectory=root)
            val out=JsonParser.parseString(PlanetHunterEvidenceExport.json(snap)).asJsonObject
            assertEquals(1L,out["target_outcome_receipt_count"].asLong)
            assertEquals(6L,out["target_outcome_rejected_count"].asLong)
            val row=out.getAsJsonArray("target_outcome_receipts")[0].asJsonObject
            assertEquals(valid,row["verified_target_outcome_sha256"].asString)
            assertEquals(r.toString(),row["raw_receipt_json"].asString)
            val csv=PlanetHunterEvidenceExport.csv(snap)
            assertTrue(csv.contains(valid))
            for(h in rejected){
                assertFalse(csv.contains(h));assertTrue(java.io.File(java.io.File(root,h.take(2)),"$h.json").exists())
            }
        }finally{root.deleteRecursively()}
    }

    @Test fun actualRosterManifestPersistsAndStreamsExactMembershipAndRejectsTamper() {
        val root=kotlin.io.path.createTempDirectory("operational-roster-test").toFile()
        try {
            val writer=JSONObject().put("source_exact_git_commit","a".repeat(40))
            val eligible=(1L..5001L).filter{it%2L==1L}
            val withheld=(1L..5001L).filter{it%2L==0L}
            val r=HunterTargetOutcomeReceipt.rosterIdentity(eligible,withheld,"archives","campaign","pair","policy","revision",writer,root)
            val hash=r.getString("identitySha256")
            assertTrue(r.getBoolean("exactIdListArchivedHere"))
            val f=java.io.File(root,"rosters/$hash.roster")
            assertTrue(f.isFile)
            assertEquals(hash,HunterResumableTransport.sha(f.readBytes()))
            assertEquals(hash,HunterTargetOutcomeReceipt.rosterIdentity(eligible,withheld,"archives","campaign","pair","policy","revision",writer,root).getString("identitySha256"))
            assertEquals(1,checkNotNull(f.parentFile.listFiles()).size)
            val fabricated=java.io.File(root,"rosters/"+"a".repeat(64)+".roster")
            fabricated.writeBytes(f.readBytes().also{it[it.lastIndex]=(it.last().toInt() xor 1).toByte()})
            val snap=PlanetHunterEvidenceExport.Snapshot(null,null,"","",0,0,1,targetOutcomeDirectory=root)
            val json=JsonParser.parseString(PlanetHunterEvidenceExport.json(snap)).asJsonObject
            assertEquals(1L,json["operational_roster_manifest_count"].asLong)
            assertEquals(1L,json["operational_roster_rejected_count"].asLong)
            assertEquals(5001L,json["operational_roster_member_count"].asLong)
            val rows=json.getAsJsonArray("operational_roster_records")
            assertEquals(5002,rows.size())
            val header=rows[0].asJsonObject.getAsJsonObject("record")
            assertEquals("HEADER",header["recordType"].asString)
            assertEquals(eligible.size,header["eligibleCount"].asInt)
            for(i in 1 until rows.size()){
                val row=rows[i].asJsonObject
                assertEquals(hash,row["verified_roster_manifest_sha256"].asString)
                val member=row.getAsJsonObject("record")
                assertEquals(i.toLong(),member["tic"].asLong)
                assertEquals(i%2==1,member["eligible"].asBoolean)
            }
            val csv=PlanetHunterEvidenceExport.csv(snap)
            assertTrue(csv.contains(hash))
            assertTrue(csv.contains("OPERATIONAL_ROSTER_NOT_FROZEN_NULL_CONTROL"))
            assertFalse(csv.contains("a".repeat(64)+".roster"))
            assertThrows(IllegalStateException::class.java){
                HunterTargetOutcomeReceipt.rosterIdentity(eligible,withheld,"cancelled","campaign","pair","policy","revision",writer,root){
                    throw IllegalStateException("cancelled")
                }
            }
            assertFalse(checkNotNull(f.parentFile.listFiles()).any{it.name.endsWith(".part")})
        } finally {root.deleteRecursively()}
    }

    @Test fun allHistoricalRejectedSignalsExportWithExactHashesAndNoInventedFap() {
        val root=kotlin.io.path.createTempDirectory("unpromoted-export-test").toFile()
        try {
            // Explicit synthetic test records: verify archival semantics, not astronomy.
            fun review(tic:Long, reason:String) = JSONObject()
                .put("schema","SINTESYS_HUNTER_UNPROMOTED_V1").put("tic",tic)
                .put("campaign","NO_RECORDED_EVENTS")
                .put("diagnostic",JSONObject().put("reason",reason))
            val old=review(123,"DISCOVERY_GATE")
            val recent=review(456,"MATCHES_PREVIOUS_MASK").put("fapStatus","UNAVAILABLE_NOT_ESTIMATED")
            val originals=listOf(old,recent).associate { r->
                val text=r.toString()
                HunterSignalHistory.persistUnpromoted(root,text.toByteArray(Charsets.UTF_8)) to text
            }
            HunterSignalHistory.persistUnpromoted(root,review(777,"ARTIFICIAL").put("fapStatus",0.001)
                .toString().toByteArray(Charsets.UTF_8))
            val badShard=java.io.File(root,"00").apply{mkdirs()}
            java.io.File(badShard,"0".repeat(64)+".json").writeText("corrupted")
            val snap=PlanetHunterEvidenceExport.Snapshot(null,null,"","",2,0,1,unpromotedDirectory=root)
            val out=JsonParser.parseString(PlanetHunterEvidenceExport.json(snap)).asJsonObject
            assertEquals(2L,out["unpromoted_signal_receipt_count"].asLong)
            assertEquals("UNAVAILABLE_NOT_ESTIMATED",out["fap_status"].asString)
            assertEquals("UNAVAILABLE_NOT_ESTIMATED",out["fpp_status"].asString)
            assertEquals("UNAVAILABLE_NOT_ESTIMATED",out["nfpp_status"].asString)
            assertEquals(3,out["probability_semantics"].asJsonObject.size())
            assertEquals(2L,out["unpromoted_signal_rejected_count"].asLong)
            assertEquals(0,out["exported_signal_count"].asInt)
            val rows=out.getAsJsonArray("unpromoted_signal_receipts")
            val got=rows.associate{e->
                val r=e.asJsonObject
                assertFalse(r["fits_bytes_rechecked_on_export"].asBoolean)
                assertEquals("UNPROMOTED_SIGNAL_REVIEW_NOT_A_CONFIRMED_PLANET",r["export_classification"].asString)
                val raw=r["raw_receipt_json"].asString
                val hash=r["verified_unpromoted_receipt_sha256"].asString
                assertEquals(hash,HunterResumableTransport.sha(raw.toByteArray(Charsets.UTF_8)))
                hash to raw
            }
            assertEquals(originals,got)
            val csv=PlanetHunterEvidenceExport.csv(snap)
            for(h in originals.keys) assertTrue(csv.contains(h))
            assertTrue(csv.contains("MATCHES_PREVIOUS_MASK"))
            assertTrue(csv.contains("DISCOVERY_GATE"))
            assertFalse(csv.contains("ARTIFICIAL"))
            assertTrue(csv.contains("unpromoted_signal_record_json"))
            assertTrue(csv.contains("UNAVAILABLE_NOT_ESTIMATED"))
            assertTrue(java.io.File(badShard,"0".repeat(64)+".json").exists())
        }finally{root.deleteRecursively()}
    }
    @Test fun unsupportedAstrophysicalPosteriorsNeverBecomeTrustedReviewOrTimingHistory() {
        fun review()=JSONObject().put("review",HunterEvidenceIdentity.REVIEW).put("tic",123)
            .put("period",2.5).put("epoch",2000.0).put("duration",2.0)
            .put("shaA","a".repeat(64)).put("shaB","b".repeat(64))
        val valid=review().put("fppStatus","UNAVAILABLE_NOT_ESTIMATED")
            .put("nfppStatus","UNAVAILABLE_NOT_ESTIMATED").put("fpp",JSONObject.NULL)
        assertNotNull(HunterSignalHistory.latestReview(valid.toString()))
        assertNotNull(HunterSignalHistory.latestReview(review().toString())) // valid legacy missing statuses
        val bad=listOf(review().put("fppStatus","CALIBRATED"),review().put("nfpp",0.0),
            review().put("fpp",0.001),review().put("diagnostic",JSONObject().put("NFPP",0.001)),
            review().put("nfpp_status","AVAILABLE"),review().put("fppStatus",JSONObject.NULL))
        for (row in bad) {
            assertNull(HunterSignalHistory.latestReview(row.toString()))
            val snapshot=PlanetHunterEvidenceExport.Snapshot(row.toString(),null,"","",0,0,1)
            assertEquals(0,JsonParser.parseString(PlanetHunterEvidenceExport.json(snapshot)).asJsonObject
                ["exported_signal_count"].asInt)
        }
        val timing=JSONObject().put("tic",123).put("period",2.5).put("epoch",2000.0)
            .put("duration",2.0).put("fpp",0.001)
        assertTrue(HunterSignalHistory.read("[${timing}]",null,expectedTic=123).isEmpty())
        val preserved=HunterSignalHistory.preserveBeforeReplacement(null,timing.toString(),null,123,emptyMap<String,String>())
        assertEquals(1,preserved.size);assertTrue(preserved.keys.single().startsWith("signal_legacy_quarantine_"))
        assertEquals(timing.toString(),preserved.values.single())
        fun mono()=JSONObject().put("tic",123).put("scope",HunterEvidenceIdentity.MONO)
            .put("periodDays",JSONObject.NULL).put("candidateDips",JSONArray().put(JSONObject().put("sector",1)))
        assertTrue(HunterEvidenceIdentity.mono(HunterEvidenceIdentity.obj(mono().toString())!!))
        assertFalse(HunterEvidenceIdentity.mono(HunterEvidenceIdentity.obj(mono().put("nfppStatus","CALIBRATED").toString())!!))
    }

    @Test fun hashVerifiedProbabilityContradictionsAreRetainedButExcludedFromJsonAndCsv() {
        val root=kotlin.io.path.createTempDirectory("posterior-scope-export").toFile()
        try {
            val targets=java.io.File(root,"targets");val un=java.io.File(root,"unpromoted")
            fun save(d:java.io.File,r:JSONObject):String=HunterSignalHistory.persistUnpromoted(d,r.toString().toByteArray(Charsets.UTF_8))
            val target=HunterTargetOutcomeReceipt.build(123,"CAMPAIGN","PAIR","abc",JSONObject(),JSONObject(),
                JSONArray(),emptyList(),null,"WORKER_RETURNED_PRECOMMIT","hunter1|A_BELOW_THRESHOLD",
                "hunter1|A_BELOW_THRESHOLD",0,0,0,null)
            val good=save(targets,target)
            val badTarget=save(targets,JSONObject(target.toString()).put("fpp",0.001))
            fun unpromoted(t:Long)=JSONObject().put("schema","SINTESYS_HUNTER_UNPROMOTED_V1")
                .put("tic",t).put("diagnostic",JSONObject().put("reason","SYNTHETIC_TEST"))
            val valid=save(un,unpromoted(456).put("fppStatus","UNAVAILABLE_NOT_ESTIMATED").put("nfpp",JSONObject.NULL))
            val bad1=save(un,unpromoted(777).put("fppStatus","CALIBRATED"))
            val bad2=save(un,unpromoted(778).apply{getJSONObject("diagnostic").put("nearby_false_positive_probability",0.001)})
            val bad3=save(un,unpromoted(779).put("nfpp",0.0))
            val snap=PlanetHunterEvidenceExport.Snapshot(null,JSONObject().put("FPP",0.001).toString(),"","",0,0,1,
                targetOutcomeDirectory=targets,unpromotedDirectory=un)
            val j=JsonParser.parseString(PlanetHunterEvidenceExport.json(snap)).asJsonObject
            assertEquals(1L,j["target_outcome_receipt_count"].asLong)
            assertEquals(1L,j["target_outcome_rejected_count"].asLong)
            assertEquals(1L,j["unpromoted_signal_receipt_count"].asLong)
            assertEquals(3L,j["unpromoted_signal_rejected_count"].asLong)
            assertTrue(j["last_run_receipt"].isJsonNull)
            val csv=PlanetHunterEvidenceExport.csv(snap)
            assertTrue(csv.contains(good));assertTrue(csv.contains(valid))
            for ((d,h) in listOf(targets to badTarget,un to bad1,un to bad2,un to bad3)) {
                assertFalse(csv.contains(h));val f=java.io.File(java.io.File(d,h.take(2)),"$h.json")
                assertTrue(f.exists());assertEquals(h,HunterResumableTransport.sha(f.readBytes()))
            }
        }finally{root.deleteRecursively()}
    }

}
