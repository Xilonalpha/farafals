package com.synthesis.service.worker
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class HunterTargetOutcomeReceiptTest {
    private fun record(event:String,precommit:String?=null,science:String?=null,cursor:String?=null,
                       candidates:Int?=null,saved:Int?=null,alerts:Int?=null,pending:JSONObject?=null)=
        HunterTargetOutcomeReceipt.build(123,"CAMPAIGN","PAIR","abc",JSONObject().put("source_git_state","UNKNOWN"),
            JSONObject().put("discoveryFiles",JSONArray(listOf("test.fits"))),JSONArray(),
            listOf(JSONObject().put("band","STANDARD").put("pass",1).put("requestedGridPoints",10)
                .put("completedGridPoints",10).put("executed",true).put("largeDiagnostic",JSONArray(listOf(1,2,3)))),
            pending,event,science,cursor,candidates,saved,alerts,null,precommitSha=precommit)
    private fun completeGrid(band:String="STANDARD",pass:Int=1):JSONObject = JSONObject()
        .put("band",band).put("pass",pass).put("requestedGridPoints",10)
        .put("completedGridPoints",10).put("remainingGridPoints",0).put("executed",true)
        .put("discoverySpanDays",20.0).put("validationSpanDays",21.0).put("gridDriftDays",0.0001)
    private fun scoreGrid(key:Int,sde:Double?,sr:Double?,band:String="STANDARD",
                          weighting:String="WEIGHTED_FLUX_ERR",pass:Int=1):JSONObject =
        HunterTargetOutcomeReceipt.withCompletedBlsScore(completeGrid(band,pass),ByteArray(32){key.toByte()},
            sde,sr,weighting,"NO_SIGNIFICANT_TRANSIT",2100,1.4,3000.0,2.4,123.0)
    private fun gridRecord(grids:List<JSONObject>,pending:JSONObject?=null) =
        HunterTargetOutcomeReceipt.build(123,"CAMPAIGN","PAIR","abc",JSONObject(),JSONObject(),JSONArray(),
            grids,pending,if(pending==null) "WORKER_RETURNED_PRECOMMIT" else "UNRESOLVED_PENDING_GRID",
            null,null,null,null,null,null)

    @Test fun priorityPlanRetainsEveryEligibleTicWithUnknownPrecisionAndStableIdentity(){
        val root=java.nio.file.Files.createTempDirectory("hunter-priority-test").toFile()
        try{
            val ids=listOf(1L,2L,3L,4L)
            val a=listOf(setOf(1L,3L),setOf(3L,4L))
            val roster=HunterTargetOutcomeReceipt.rosterIdentity(ids,listOf(5L),"input","campaign","pair",
                "policy","revision",JSONObject(),root).getString("identitySha256")
            val p=HunterTargetOutcomeReceipt.coveragePriorityPlan(ids,a,"input","campaign","pair",roster,root)
            assertFalse(p.getBoolean("reordersCurrentCursor"))
            assertFalse(p.getBoolean("usesValidationPhotometry"))
            assertEquals(4,p.getInt("eligibleCount"))
            assertEquals(1,p.getInt("zeroASeedProductCount"))
            assertEquals("UNKNOWN_UNTIL_DISCOVERY_A_FITS_IS_ADMITTED",p.getString("photometricPrecisionStatus"))
            val hash=p.getString("identitySha256")
            val file=java.io.File(root,"priority-plans/$hash.priority")
            val actual=java.security.MessageDigest.getInstance("SHA-256").digest(file.readBytes())
                .joinToString(""){"%02x".format(it)}
            assertEquals(hash,actual)
            java.io.DataInputStream(file.inputStream()).use{input->
                assertEquals("SINTESYS_A_SEED_COVERAGE_PRIORITY_V1",input.readUTF())
                assertEquals("input",input.readUTF())
                assertEquals("campaign",input.readUTF())
                assertEquals("pair",input.readUTF())
                assertEquals(roster,input.readUTF())
                assertEquals(2,input.readInt())
                assertEquals(4,input.readInt())
                val ranked=List(4){input.readLong() to input.readInt()}
                assertEquals(listOf(3L to 2,1L to 1,4L to 1,2L to 0),ranked)
                assertEquals(ids,ranked.map{it.first}.sorted())
                assertEquals(-1,input.read())
            }
            val again=HunterTargetOutcomeReceipt.coveragePriorityPlan(ids,a.map{it.reversed().toSet()},
                "input","campaign","pair",roster,root)
            assertEquals(hash,again.getString("identitySha256"))
            assertEquals(1,java.io.File(root,"priority-plans").listFiles()!!.size)
            val exported=mutableListOf<JSONObject>()
            val verified=HunterTargetOutcomeReceipt.forEachPriorityPlan(root){h,row->
                assertEquals(hash,h);exported+=row
            }
            assertEquals(1L,verified.verified)
            assertEquals(4L,verified.memberRows)
            assertEquals(listOf(3L,1L,4L,2L),exported.drop(1).map{it.getLong("tic")})
            file.appendBytes(byteArrayOf(0))
            val corrupted=HunterTargetOutcomeReceipt.forEachPriorityPlan(root){_,_->fail("Corrupt priority emitted")}
            assertEquals(1L,corrupted.rejected)
            assertEquals(0L,corrupted.verified)
        }finally{root.deleteRecursively()}
    }

    @Test fun completedGridUsesUncensoredScoresAndNeverCombinesLaneStatistics() {
        val standard=scoreGrid(1,2.4,0.01)
        val residual=scoreGrid(2,7.0,0.005,pass=2)
        val short=scoreGrid(3,19.0,0.1,band="SHORT_REVIEW_ONLY")
        val unweighted=scoreGrid(4,21.0,20.0,weighting="UNWEIGHTED_NO_FLUX_ERR")
        val legitimateZero=scoreGrid(5,0.0,0.0,band="ULTRA_REVIEW_ONLY")
        val r=gridRecord(listOf(standard,residual,short,unweighted,legitimateZero,completeGrid()))
        val g=r.getJSONArray("completedGrids").getJSONObject(0)
        assertEquals("01".repeat(32),g.getString("spectrumIdentitySha256"))
        assertEquals("NO_SIGNIFICANT_TRANSIT",g.getString("detectionStatus"))
        assertEquals(2.4,g.getDouble("uncensoredBlsSde"),0.0)
        assertEquals(0.01,g.getDouble("maximumBlsSignalResidue"),0.0)
        assertEquals(123.0,g.getDouble("winnerDepthPpm"),0.0)
        assertEquals(20.0,g.getDouble("discoverySpanDays"),0.0)
        assertEquals("KOTLIN_WEIGHTED_SIGNAL_RESIDUE_V1",g.getString("statisticId"))
        val evidence=r.getJSONObject("observedBlsGridScoreEvidence")
        assertEquals(6,evidence.getInt("gridReceiptCount"))
        assertEquals(5,evidence.getInt("finiteScoredGridReceiptCount"))
        assertEquals(1,evidence.getInt("missingOrInvalidGridScoreReceiptCount"))
        val lanes=evidence.getJSONArray("observedLaneMaxima")
        assertEquals(4,lanes.length())
        val byLane=(0 until lanes.length()).map(lanes::getJSONObject).associateBy {
            it.getString("band") to it.getString("statisticId") }
        val sw=byLane.getValue("STANDARD" to "KOTLIN_WEIGHTED_SIGNAL_RESIDUE_V1")
        assertEquals(2,sw.getInt("observedGridCount"))
        assertEquals(7.0,sw.getDouble("observedMaxUncensoredBlsSde"),0.0)
        assertEquals(0.01,sw.getDouble("observedMaxBlsSignalResidue"),0.0)
        assertEquals(19.0,byLane.getValue("SHORT_REVIEW_ONLY" to "KOTLIN_WEIGHTED_SIGNAL_RESIDUE_V1")
            .getDouble("observedMaxUncensoredBlsSde"),0.0)
        assertEquals(21.0,byLane.getValue("STANDARD" to "KOTLIN_UNWEIGHTED_SIGNAL_RESIDUE_V1")
            .getDouble("observedMaxUncensoredBlsSde"),0.0)
        assertEquals(0.0,byLane.getValue("ULTRA_REVIEW_ONLY" to "KOTLIN_WEIGHTED_SIGNAL_RESIDUE_V1")
            .getDouble("observedMaxUncensoredBlsSde"),0.0)
        assertTrue(evidence.isNull("completeSearchFamilyMaximum"))
        assertEquals("UNRESOLVED_NOT_FULL_WORKER",r.getString("calibrationEndpointStatus"))
        for(key in listOf("fapStatus","fppStatus","nfppStatus")) assertEquals("UNAVAILABLE_NOT_ESTIMATED",r.getString(key))
    }

    @Test fun denseAlternativeIsSeparateEvenWithSameSignalResidueDefinition() {
        val standard=scoreGrid(1,4.0,0.01)
        val dense=HunterTargetOutcomeReceipt.withCompletedBlsScore(completeGrid("DENSE_PHASE_REVIEW_ONLY").put("phaseBins",1024).put("maxWidthBins",100),
            ByteArray(32){2},9.0,0.02,"WEIGHTED_FLUX_ERR","SIGNIFICANT_TRANSIT",2100,
            algorithmRevision="SINTESYS_BLS_DENSE_PHASE_SHADOW_V1")
        val receipt=gridRecord(listOf(standard,dense))
        assertEquals(1024,receipt.getJSONArray("completedGrids").getJSONObject(1).getInt("phaseBins"))
        assertEquals(100,receipt.getJSONArray("completedGrids").getJSONObject(1).getInt("maxWidthBins"))
        val evidence=receipt.getJSONObject("observedBlsGridScoreEvidence")
        val lanes=evidence.getJSONArray("observedLaneMaxima")
        assertEquals(2,lanes.length())
        val byBand=(0 until lanes.length()).map(lanes::getJSONObject).associateBy { it.getString("band") }
        val d=byBand.getValue("DENSE_PHASE_REVIEW_ONLY")
        assertEquals("SINTESYS_BLS_DENSE_PHASE_SHADOW_V1",d.getString("algorithmRevision"))
        assertEquals(9.0,d.getDouble("observedMaxUncensoredBlsSde"),0.0)
        assertEquals(4.0,byBand.getValue("STANDARD").getDouble("observedMaxUncensoredBlsSde"),0.0)
        assertTrue(evidence.isNull("completeSearchFamilyMaximum"))
    }

    @Test fun missingInvalidAndPartialScoresNeverBecomeZero() {
        val invalid=scoreGrid(1,Double.NaN,Double.POSITIVE_INFINITY)
        val nullScore=scoreGrid(2,null,null)
        val partial=HunterTargetOutcomeReceipt.withCompletedBlsScore(
            completeGrid().put("completedGridPoints",4).put("remainingGridPoints",6).put("executed",false),
            ByteArray(32){3},100.0,1.0,"WEIGHTED_FLUX_ERR","NO_SIGNIFICANT_TRANSIT",100)
        val pending=HunterTargetOutcomeReceipt.withBlsSpectrumIdentity(
            JSONObject().put("phase","ASTROPY_REFIT").put("reason","TIME_SLICE")
                .put("completedAlternatives",2).put("requiredAlternatives",12).put("blocked",false),ByteArray(32){4})
        val r=gridRecord(listOf(invalid,nullScore,partial),pending)
        val grids=r.getJSONArray("completedGrids")
        for(i in 0 until grids.length()) {
            val g=grids.getJSONObject(i)
            assertTrue(g.isNull("uncensoredBlsSde"))
            assertTrue(g.isNull("maximumBlsSignalResidue"))
        }
        assertEquals("GRID_NOT_COMPLETE",grids.getJSONObject(2).getString("scoreEvidenceStatus"))
        val p=r.getJSONObject("pendingGrid")
        assertEquals("04".repeat(32),p.getString("spectrumIdentitySha256"))
        assertEquals(2,p.getInt("completedAlternatives"))
        assertEquals(12,p.getInt("requiredAlternatives"))
        assertFalse(p.getBoolean("blocked"))
        val e=r.getJSONObject("observedBlsGridScoreEvidence")
        assertTrue(e.getBoolean("pendingGridOrReviewPresent"))
        assertEquals(3,e.getInt("missingOrInvalidGridScoreReceiptCount"))
        assertEquals(0,e.getJSONArray("observedLaneMaxima").length())
        assertTrue(e.isNull("completeSearchFamilyMaximum"))
        assertThrows(IllegalArgumentException::class.java){
            HunterTargetOutcomeReceipt.withBlsSpectrumIdentity(JSONObject(),ByteArray(31))
        }
    }

    @Test fun duplicateInputsDoNotInventAdditionalTrialsAndConflictsWithholdLaneSummary() {
        val a=scoreGrid(1,2.4,0.01);val b=scoreGrid(1,2.4,0.01)
        val same=gridRecord(listOf(a,b)).getJSONObject("observedBlsGridScoreEvidence")
        assertEquals(1,same.getInt("uniqueFiniteScoredGridInputCount"))
        assertEquals(1,same.getInt("duplicateScoredGridInputCount"))
        assertEquals(0,same.getInt("conflictingScoredGridInputCount"))
        assertEquals(1,same.getJSONArray("observedLaneMaxima").getJSONObject(0).getInt("observedGridCount"))
        val conflicting=gridRecord(listOf(a,scoreGrid(1,2.5,0.01)))
            .getJSONObject("observedBlsGridScoreEvidence")
        assertEquals(1,conflicting.getInt("conflictingScoredGridInputCount"))
        assertEquals(0,conflicting.getJSONArray("observedLaneMaxima").length())
        assertTrue(conflicting.isNull("completeSearchFamilyMaximum"))
    }

    @Test fun resolutionAndRangeConflictsCannotSilentlyShareObservedLane() {
        val standard=scoreGrid(1,2.4,0.01).put("phaseBins",256).put("maxWidthBins",25)
        val denseGeometry=scoreGrid(2,7.0,0.02).put("phaseBins",512).put("maxWidthBins",50)
        val missingGeometry=scoreGrid(3,9.0,0.03)
        val invalidGeometry=scoreGrid(4,99.0,1.0).put("phaseBins",256).put("maxWidthBins",256)
        val evidence=gridRecord(listOf(standard,denseGeometry,missingGeometry,invalidGeometry))
            .getJSONObject("observedBlsGridScoreEvidence")
        val lanes=evidence.getJSONArray("observedLaneMaxima")
        assertEquals(3,lanes.length())
        assertEquals(1,evidence.getInt("missingOrInvalidGridScoreReceiptCount"))
        val byPhase=(0 until lanes.length()).map(lanes::getJSONObject).associateBy {
            if(it.isNull("phaseBins")) 0 else it.getInt("phaseBins") }
        assertEquals(2.4,byPhase.getValue(256).getDouble("observedMaxUncensoredBlsSde"),0.0)
        assertEquals(7.0,byPhase.getValue(512).getDouble("observedMaxUncensoredBlsSde"),0.0)
        assertEquals(9.0,byPhase.getValue(0).getDouble("observedMaxUncensoredBlsSde"),0.0)
        val conflicting=scoreGrid(1,2.4,0.01).put("phaseBins",512).put("maxWidthBins",50)
        val conflict=gridRecord(listOf(standard,conflicting)).getJSONObject("observedBlsGridScoreEvidence")
        assertEquals(1,conflict.getInt("conflictingScoredGridInputCount"))
        assertEquals(0,conflict.getJSONArray("observedLaneMaxima").length())
        val rangeConflict=gridRecord(listOf(standard.put("minimumDays",0.6),
            scoreGrid(1,2.4,0.01).put("phaseBins",256).put("maxWidthBins",25).put("minimumDays",0.35)))
            .getJSONObject("observedBlsGridScoreEvidence")
        assertEquals(1,rangeConflict.getInt("conflictingScoredGridInputCount"))
        assertTrue(rangeConflict.isNull("completeSearchFamilyMaximum"))
    }

    @Test fun operationalRosterDigestBindsOrderingExclusionsAndBuildWithoutClaimingFrozenNulls() {
        val writer=JSONObject().put("source_exact_git_commit","a".repeat(40)).put("state","CLEAN")
        fun roster(a:List<Long> = listOf(1L,5L), b:List<Long> = listOf(3L), rev:String="r1",
                   build:JSONObject=writer,source:String="sha")=
            HunterTargetOutcomeReceipt.rosterIdentity(a,b,source,"campaign","pair","policy",rev,build)
        val r=roster()
        assertEquals(2,r.getInt("eligibleCount"));assertEquals(1,r.getInt("withheldByEbPolicyCount"))
        assertEquals(3L,r.getLong("totalRosterCount"))
        assertFalse(r.getBoolean("exactIdListArchivedHere"))
        fun h(x:JSONObject)=x.getString("identitySha256")
        assertEquals(h(r),h(roster(build=JSONObject().put("state","CLEAN").put("source_exact_git_commit","a".repeat(40)))))
        assertNotEquals(h(r),h(roster(a=listOf(1L,3L),b=listOf(5L))))
        assertNotEquals(h(r),h(roster(rev="r2")))
        assertNotEquals(h(r),h(roster(source="new source")))
        assertNotEquals(h(r),h(roster(build=JSONObject().put("state","DIRTY"))))
        assertThrows(IllegalArgumentException::class.java){roster(a=listOf(5L,1L))}
        assertThrows(IllegalArgumentException::class.java){roster(a=listOf(1L,3L))}
    }
    @Test fun partialAttemptRetainsCompletedGridsAndExplainsUnvisitedLanesWithoutCertifyingFamily() {
        val trace=HunterTargetOutcomeReceipt.AnalysisTrace()
        trace.beginPass(1,true)
        trace.grid(scoreGrid(1,1.3,0.01))
        trace.note("DENSE_PHASE_REVIEW_ONLY","PENDING_GRID",JSONObject().put("completedGridPoints",4))
        trace.reviewReceipt("SHORT_PERIOD","a".repeat(64),"NO_SIGNIFICANT_TRANSIT")
        trace.reviewReceipt("SHORT_PERIOD","b".repeat(64),"SIGNIFICANT_TRANSIT")
        trace.beginPass(2,true)
        val v=trace.snapshot();val lanes=v.getJSONArray("lanes")
        val rows=(0 until lanes.length()).map(lanes::getJSONObject).associateBy { it.getInt("pass") to it.getString("lane") }
        assertEquals("GRID_RETURNED_COMPLETE",rows.getValue(1 to "STANDARD").getString("status"))
        assertEquals("PENDING_GRID",rows.getValue(1 to "DENSE_PHASE_REVIEW_ONLY").getString("status"))
        assertEquals("NOT_APPLICABLE_TO_DECLARED_POLICY",rows.getValue(2 to "DENSE_PHASE_REVIEW_ONLY").getString("status"))
        assertEquals("NOT_REACHED_OR_POLICY_UNRESOLVED",rows.getValue(1 to "SPATIAL_AND_EXTERNAL_VETTING").getString("status"))
        assertEquals(2,rows.getValue(1 to "SHORT_PERIOD").getJSONObject("detail").getJSONArray("receipts").length())
        assertEquals(1,trace.completedGrids().size)
        assertTrue(v.isNull("completeFamilyMaximum"))
        assertEquals("UNRESOLVED_NOT_FULL_WORKER",v.getString("completeFamilyStatus"))
        assertEquals(0,HunterTargetOutcomeReceipt.AnalysisTrace().completedGrids().size)
    }

    @Test fun appendOnlyTransitionHistoryRetainsOverwrittenLaneAndBranchSkip() {
        val trace=HunterTargetOutcomeReceipt.AnalysisTrace()
        trace.beginPass(1,true)
        trace.note("ASTROPY_REFIT","STARTED_OUTCOME_UNRESOLVED")
        trace.note("ASTROPY_REFIT","PENDING_REVIEW",JSONObject().put("completedAlternatives",2))
        trace.note("ASTROPY_REFIT","RANKS_RETURNED",JSONObject().put("returned",12))
        trace.closePass("A_BELOW_THRESHOLD")
        val snap=trace.snapshot();val log=snap.getJSONArray("transitions")
        val states=(0 until log.length()).map(log::getJSONObject)
        assertTrue(states.any{it.getString("status")=="PENDING_REVIEW"})
        assertTrue(states.any{it.getString("lane")=="SPATIAL_AND_EXTERNAL_VETTING"&&
            it.getString("status")=="POLICY_SKIPPED_AFTER_DISCOVERY_GATE"})
        assertEquals((1L..log.length().toLong()).toList(),states.map{it.getLong("ordinal")})
        assertTrue(snap.isNull("completeFamilyMaximum"))
    }

    @Test fun terminalContractOnlyReturnsMaximumForExactCompleteHomogeneousEvidence() {
        val h="a".repeat(64);val p="b".repeat(64);val input="c".repeat(64)
        val a="d".repeat(64);val b="e".repeat(64);val gate="f".repeat(64)
        val score=HunterTargetOutcomeReceipt.RequiredTerminalKind.UNCENSORED_SCORE
        val action=HunterTargetOutcomeReceipt.RequiredTerminalKind.POLICY_ACTION
        fun event(id:String,i:String,k:HunterTargetOutcomeReceipt.RequiredTerminalKind)=
            HunterTargetOutcomeReceipt.RequiredTerminalEvent(id,i,k)
        val c=HunterTargetOutcomeReceipt.FrozenHomogeneousContract("TEST_ONLY",h,input,p,"r1","EXPLICIT_COMMON_SCORE",
            listOf(event("A",a,score),event("B",b,score),event("gate",gate,action)))
        fun evidence(id:String,i:String,v:Double?)=HunterTargetOutcomeReceipt.TerminalEventEvidence(id,i,input,p,"r1",
            if(v==null)"TERMINAL_PREDECLARED_POLICY_ACTION" else "FINITE_UNCENSORED_SCORE",
            if(v==null)null else "EXPLICIT_COMMON_SCORE",v,h)
        val ea=evidence("A",a,0.0);val eb=evidence("B",b,-2.0);val eg=evidence("gate",gate,null)
        fun check(vararg e:HunterTargetOutcomeReceipt.TerminalEventEvidence)=
            HunterTargetOutcomeReceipt.frozenHomogeneousMaximum(c,e.toList())
        val valid=check(ea,eb,eg,eb)
        assertEquals(0.0,valid.getDouble("maximum"),0.0)
        assertEquals("COMPUTED_CONTRACT_MAXIMUM_ONLY",valid.getString("status"))
        assertFalse(valid.getBoolean("calibrationEligible"))
        assertEquals(1,valid.getInt("duplicateEvidenceEvents"))
        assertTrue(check(ea,eg).isNull("maximum"))
        assertTrue(check(ea,eb.copy(statisticId="OTHER_LANE"),eg).isNull("maximum"))
        assertTrue(check(ea,eb.copy(status="UNAVAILABLE"),eg).isNull("maximum"))
        assertTrue(check(ea,eb.copy(uncensoredScore=Double.NaN),eg).isNull("maximum"))
        assertTrue(check(ea,eb,eg.copy(status="INTERRUPTED")).isNull("maximum"))
        assertTrue(check(ea,eb,eb.copy(uncensoredScore=1.0),eg).isNull("maximum"))
        assertTrue(check(ea,eb.copy(productBindingSha256=a),eg).isNull("maximum"))
        assertTrue(check(ea,eb.copy(inputEventIdentitySha256=a),eg).isNull("maximum"))
    }

    @Test fun realOperationalReturnIsNotAFullFamilyMaximumAndReviewScopeIsVerified() {
        val root=java.nio.file.Files.createTempDirectory("hunter-terminal").toFile()
        try {
            val a="a".repeat(64);val b="b".repeat(64);val commit="c".repeat(40)
            fun prov()=JSONObject().put("requestedArchiveMission","TESS")
                .put("fitsMissionIdentityStatus","TESS_PRIMARY_AND_LIGHTCURVE_HEADERS")
                .put("missionCalibrationScope","TESS_ONLY_NOT_CROSS_MISSION_CALIBRATED")
            fun row(lane:String,file:String,sha:String)=JSONObject().put("lane",lane).put("filename",file)
                .put("sha256",sha).put("retainedCadences",5000).put("sector",if(lane=="FITS_A")1 else 2)
                .put("photometricProvenance",prov())
            val writer=JSONObject().put("source_exact_git_commit",commit)
            fun outcome(event:String="WORKER_RETURNED_PRECOMMIT", decision:String="hunter1|A_BELOW_THRESHOLD",
                        products:JSONArray=JSONArray(listOf(row("FITS_A","a.fits",a),row("FITS_B","b.fits",b))))=
                HunterTargetOutcomeReceipt.build(123,"NO_RECORDED_EVENTS","PAIR","input",writer,
                    JSONObject().put("discoveryFiles",JSONArray(listOf("a.fits"))).put("validationFiles",JSONArray(listOf("b.fits"))),
                    products,listOf(scoreGrid(1,0.0,0.0)),null,event,decision,decision,0,0,0,null)
                    .put("unpromotedEvidenceSha256",JSONArray())
            val r=outcome()
            val trace=HunterTargetOutcomeReceipt.AnalysisTrace().also{it.beginPass(1,true);it.grid(scoreGrid(1,0.0,0.0))
                it.closePass("A_BELOW_THRESHOLD")}.snapshot()
            val review=JSONObject().put("tic",123).put("campaign","NO_RECORDED_EVENTS").put("inputIdentity","input")
                .put("inputIdentitySha256",r.getString("inputIdentitySha256")).put("receiptWriterBuild",writer)
                .put("discoveryProducts",JSONArray(listOf(row("FITS_A","a.fits",a))))
                .put("validationProducts",JSONArray(listOf(row("FITS_B","b.fits",b))))
                .put("diagnostic",JSONObject().put("status","NO_SIGNIFICANT_TRANSIT"))
            fun fileForReview(v:JSONObject):Pair<String,java.io.File>{
                val bytes=v.toString().toByteArray()
                val hash=java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
                val f=java.io.File(root,"${hash.take(2)}/$hash.json");f.parentFile!!.mkdirs();f.writeBytes(bytes)
                return hash to f
            }
            val (h,f)=fileForReview(review)
            r.put("unpromotedEvidenceSha256",JSONArray(listOf(h)))
            val e=HunterTargetOutcomeReceipt.terminalFamilyEndpoint(r,trace,0,null,root)
            assertEquals("MATCHED_SELECTED_AND_ADMITTED_PRODUCT_RECEIPTS",e.getString("productBindingStatus"))
            assertEquals("CONTENT_AND_OPERATING_SCOPE_MATCHED_NOT_SCIENTIFIC_COMPLETENESS",
                e.getJSONArray("linkedReviewVerification").getJSONObject(0).getString("status"))
            assertEquals("OBSERVED_DISCOVERY_GATE_NONDETECTION_NOT_FULL_FAMILY_NEGATIVE",e.getString("operationalObservationStatus"))
            assertFalse(e.getBoolean("operationalAlertEligibleBeforeHistory"))
            assertTrue(e.isNull("completeFamilyMaximum"));assertTrue(e.isNull("rankableStatisticId"))
            assertFalse(e.getBoolean("calibrationEligible"))
            val interrupted=HunterTargetOutcomeReceipt.terminalFamilyEndpoint(outcome("UNRESOLVED_PENDING_GRID"),trace,0,null)
            assertEquals("INCOMPLETE",interrupted.getString("status"));assertTrue(interrupted.isNull("operationalAlertEligibleBeforeHistory"))
            val excluded=HunterTargetOutcomeReceipt.terminalFamilyEndpoint(outcome(decision="hunter1|CAMPAIGN_OUT_OF_SCOPE"),trace,0,null)
            assertEquals("OUT_OF_SCOPE",excluded.getString("status"));assertTrue(excluded.isNull("operationalAlertEligibleBeforeHistory"))
            val dup=HunterTargetOutcomeReceipt.terminalFamilyEndpoint(outcome(products=JSONArray(listOf(
                row("FITS_A","a.fits",a),row("FITS_B","b.fits",a)))),trace,0,null)
            assertEquals("INVALID_OR_REUSED_PRODUCT_DIGEST",dup.getString("productBindingStatus"))
            assertTrue(dup.isNull("completeFamilyMaximum"))
            val (wrong,_)=fileForReview(JSONObject(review.toString()).put("tic",999))
            val mismatched=outcome().put("unpromotedEvidenceSha256",JSONArray(listOf(wrong)))
            assertEquals("REVIEW_TARGET_OR_INPUT_SCOPE_MISMATCH",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(
                mismatched,trace,0,null,root).getJSONArray("linkedReviewVerification").getJSONObject(0).getString("status"))
            assertEquals("REVIEW_VERIFICATION_DEFERRED_RESOURCE_PRESSURE",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(
                r,trace,0,null,root,reviewResourcesAvailable={false}).getJSONArray("linkedReviewVerification").getJSONObject(0).getString("status"))
            assertEquals("REVIEW_VERIFICATION_DEFERRED_TIME_SLICE",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(
                r,trace,0,null,root,reviewTimeAvailable={false}).getJSONArray("linkedReviewVerification").getJSONObject(0).getString("status"))
            // Actual research-host receipts have a JSON null build identity.
            // Neither matching JSON null nor matching non-SHA strings certify a source.
            fun reviewBuildStatus(recordWriter:JSONObject,reviewWriter:JSONObject):String {
                val (id,_)=fileForReview(JSONObject(review.toString()).put("receiptWriterBuild",reviewWriter))
                val target=outcome().put("receiptWriterBuild",recordWriter)
                    .put("unpromotedEvidenceSha256",JSONArray(listOf(id)))
                return HunterTargetOutcomeReceipt.terminalFamilyEndpoint(target,trace,0,null,root)
                    .getJSONArray("linkedReviewVerification").getJSONObject(0).getString("status")
            }
            for(value in listOf(JSONObject.NULL,"null","c".repeat(39),123)){
                val bad=JSONObject().put("source_exact_git_commit",value)
                assertEquals("REVIEW_SOURCE_BUILD_UNVERIFIED",reviewBuildStatus(bad,bad))
            }
            assertEquals("REVIEW_SOURCE_BUILD_UNVERIFIED",reviewBuildStatus(writer,
                JSONObject().put("source_exact_git_commit","d".repeat(40))))
            assertEquals("CONTENT_AND_OPERATING_SCOPE_MATCHED_NOT_SCIENTIFIC_COMPLETENESS",
                reviewBuildStatus(writer,writer))
            f.appendText("corrupted")
            assertEquals("REVIEW_CONTENT_DIGEST_MISMATCH",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(
                r,trace,0,null,root).getJSONArray("linkedReviewVerification").getJSONObject(0).getString("status"))
            f.delete()
            assertEquals("REVIEW_FILE_MISSING",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(
                r,trace,0,null,root).getJSONArray("linkedReviewVerification").getJSONObject(0).getString("status"))
        }finally{root.deleteRecursively()}
    }

    @Test fun standardEarlyGateBinaryOnlyWithExactRosterGridAndAllDeclaredLanes(){
        val root=kotlin.io.path.createTempDirectory("binary-endpoint").toFile()
        try {
            val writer=JSONObject().put("source_git_state","CLEAN")
                .put("source_git_head","c".repeat(40)).put("source_exact_git_commit","c".repeat(40))
            val roster=HunterTargetOutcomeReceipt.rosterIdentity(listOf(123L),emptyList(),"input","INDEX_ROSTER",
                "PAIR","policy","revision",writer,root)
            fun row(lane:String, filename:String, digit:String, sector:Int)=JSONObject()
                .put("lane",lane).put("filename",filename).put("sha256",digit.repeat(64))
                .put("retainedCadences",5000).put("sector",sector)
                .put("photometricProvenance",JSONObject().put("requestedArchiveMission","TESS")
                    .put("fitsMissionIdentityStatus","TESS_PRIMARY_AND_LIGHTCURVE_HEADERS")
                    .put("missionCalibrationScope","TESS_ONLY_NOT_CROSS_MISSION_CALIBRATED"))
            val grid=scoreGrid(1,0.0,0.0)
            val t=HunterTargetOutcomeReceipt.AnalysisTrace()
            t.note("MONO_SCREEN","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
            t.note("CAMPAIGN_PREFLIGHT","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
            for(lane in listOf("PHOTOMETRY_A","PHOTOMETRY_B"))
                t.note(lane,"RETURNED_ADMITTED_SERIES",JSONObject().put("cadences",5000),0)
            t.beginPass(1,false)
            t.grid(grid)
            for(lane in listOf("ASTROPY_REFIT","ALTERNATE_REFIT")){
                t.note(lane,"STARTED_OUTCOME_UNRESOLVED")
                t.note(lane,"RANKS_RETURNED",JSONObject().put("requested",2).put("returned",2).put("estimable",2).put("coveredRanks",2))
            }
            t.closePass("A_BELOW_THRESHOLD")
            val r=HunterTargetOutcomeReceipt.build(123,"INDEX_ROSTER","PAIR","input",writer,
                JSONObject().put("discoveryFiles",JSONArray(listOf("tess2026001000000-s0001-0000000000000123-0001-s_lc.fits")))
                    .put("validationFiles",JSONArray(listOf("tess2026002000000-s0002-0000000000000123-0001-s_lc.fits"))).put("operationalRosterIdentity",roster)
                    .put("eligibleRosterOrdinal",0).put("rosterRecordOrdinal",0L).put("eligibleRosterMemberTic",123L)
                    .put("adaptiveSelectionEnabled",false),
                JSONArray(listOf(row("FITS_A","tess2026001000000-s0001-0000000000000123-0001-s_lc.fits","a",1),row("FITS_B","tess2026002000000-s0002-0000000000000123-0001-s_lc.fits","b",2))),
                listOf(grid),null,"WORKER_RETURNED_PRECOMMIT","hunter1|A_BELOW_THRESHOLD",
                "hunter1|A_BELOW_THRESHOLD",0,0,0,null)
                .put("unpromotedEvidenceSha256",JSONArray()).put("analysisLaneTrace",t.snapshot())
                .put("preHistoryOperationalAlertEligibleCount",0)
            val ranks=JSONArray((1..2).map{i->JSONObject().put("rank",i).put("trialPeriodDays",i+0.5)
                .put("outcome","BOX_TESTED").put("box",JSONObject().put("periodDays",i+0.5)
                    .put("fixedBStatus","NOT_RECOVERED").put("coveredB",3).put("supportedB",0).put("B_controlCoverage",true)
                    .put("holdoutStatus","NOT_RECOVERED").put("holdoutCovered",3).put("holdoutSupported",0).put("hasControlCoverage",true)
                    .put("A_morphologyPass",true).put("B_morphologyPass",true))})
            val review=JSONObject().put("schema","SINTESYS_HUNTER_UNPROMOTED_V1")
                .put("seedPair","PAIR").put("analysisRevision","revision").put("tic",123)
                .put("campaign","INDEX_ROSTER").put("inputIdentity","input")
                .put("inputIdentitySha256",r.getString("inputIdentitySha256")).put("receiptWriterBuild",writer)
                .put("searchTermination","A_BELOW_THRESHOLD").put("completedGrids",JSONArray(listOf(grid)))
                .put("diagnostic",JSONObject().put("scope","SHADOW_ALTERNATES_NO_PROMOTION").put("pass",1)
                    .put("reason","DISCOVERY_GATE")
                    .put("discoveryProducts",JSONArray(listOf(row("FITS_A","tess2026001000000-s0001-0000000000000123-0001-s_lc.fits","a",1))))
                    .put("validationProducts",JSONArray(listOf(row("FITS_B","tess2026002000000-s0002-0000000000000123-0001-s_lc.fits","b",2))))
                    .put("alternateRankOutcomes",ranks).put("astropyBls",JSONObject().put("status","COMPLETE")
                        .put("requested",2).put("completedTrials",2).put("evaluated",2).put("trialOutcomes",ranks)))
            fun archive(reviewRow:JSONObject):java.io.File {
                val bytes=reviewRow.toString().toByteArray()
                val hash=java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
                return java.io.File(root,"${hash.take(2)}/$hash.json").also{it.parentFile!!.mkdirs();it.writeBytes(bytes)}
            }
            fun attachReview(target:JSONObject,file:java.io.File){
                target.put("unpromotedEvidenceSha256",JSONArray(listOf(file.nameWithoutExtension)))
                target.put("terminalFamilyEndpoint",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(
                    target,t.snapshot(),0,null,root))
            }
            val file=archive(review)
            attachReview(r,file)
            fun endpoint(row:JSONObject)=HunterTargetOutcomeReceipt.operationalBinaryEndpoint(row)
            val complete=endpoint(r)
            assertEquals(complete.getJSONArray("reasons").toString(),"COMPLETE_FIXED_OPERATIONAL_POLICY",complete.getString("status"))
            assertEquals(0,complete.getInt("binaryDecision"))
            assertFalse(complete.getBoolean("calibrationEligible"))
            assertTrue(complete.isNull("completeFamilyMaximum"))
            r.put("operationalBinaryEndpoint",complete)
            assertTrue(HunterTargetOutcomeReceipt.validOperationalBinaryForExport(JSONObject(r.toString())))
            fun altered(change:(JSONObject)->Unit):JSONObject=JSONObject(r.toString()).also(change)
            val invalid=listOf(
                altered{it.put("event","UNRESOLVED_PENDING_GRID")},
                altered{it.put("preHistoryOperationalAlertEligibleCount",1).put("workerCandidateCountBeforeHistory",1)},
                altered{it.getJSONObject("selectedPlan").put("eligibleRosterMemberTic",999)},
                altered{it.getJSONObject("selectedPlan").put("adaptiveSelectionEnabled",true)},
                altered{it.getJSONObject("analysisLaneTrace").getJSONArray("transitions").remove(0)},
                altered{it.getJSONArray("completedGrids").getJSONObject(0).put("uncensoredBlsSde",9.0)},
                altered{it.put("unpromotedEvidenceSha256",JSONArray(listOf("d".repeat(64))))})
            for(bad in invalid){
                assertTrue(endpoint(bad).isNull("binaryDecision"))
                assertFalse(HunterTargetOutcomeReceipt.validOperationalBinaryForExport(bad))
            }
            val partialReview=JSONObject(review.toString())
            partialReview.getJSONObject("diagnostic").getJSONArray("alternateRankOutcomes").getJSONObject(0)
                .put("outcome","NO_ESTIMABLE_BOX").remove("box")
            val missingRank=JSONObject(r.toString());attachReview(missingRank,archive(partialReview))
            assertTrue(endpoint(missingRank).isNull("binaryDecision"))
            val uncoveredReview=JSONObject(review.toString())
            uncoveredReview.getJSONObject("diagnostic").getJSONArray("alternateRankOutcomes").getJSONObject(0)
                .getJSONObject("box").put("hasControlCoverage",false)
            val uncovered=JSONObject(r.toString());attachReview(uncovered,archive(uncoveredReview))
            assertTrue(endpoint(uncovered).isNull("binaryDecision"))
            val wrongPair=JSONObject(r.toString());attachReview(wrongPair,archive(JSONObject(review.toString()).put("seedPair","wrong")))
            assertTrue(endpoint(wrongPair).isNull("binaryDecision"))
            file.appendText("corrupted")
            val corrupt=JSONObject(r.toString());attachReview(corrupt,file)
            assertTrue(endpoint(corrupt).isNull("binaryDecision"))
            // The same early final branch after one accepted residual pass.
            // Synthetic provider receipts exercise strict terminal semantics;
            // this is not astronomical or live-provider evidence.
            val t2=HunterTargetOutcomeReceipt.AnalysisTrace()
            t2.note("MONO_SCREEN","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
            t2.note("CAMPAIGN_PREFLIGHT","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
            for(lane in listOf("PHOTOMETRY_A","PHOTOMETRY_B"))
                t2.note(lane,"RETURNED_ADMITTED_SERIES",JSONObject().put("cadences",5000),0)
            val second=scoreGrid(2,0.0,0.0,pass=2)
            val ranksDetail=JSONObject().put("requested",2).put("returned",2).put("estimable",2).put("coveredRanks",2)
            t2.beginPass(1,false); t2.grid(grid)
            t2.note("ASTROPY_REFIT","RANKS_RETURNED",ranksDetail)
            t2.note("ALTERNATE_REFIT","NOT_APPLICABLE_TO_NOMINATION_POLICY",
                JSONObject().put("reason","NON_NATIVE_HARMONIC_REVIEW_DISABLED"))
            t2.note("CATALOG_ASSOCIATION","RETURNED_CATALOG_COVERAGE",JSONObject().put("toi",0)
                .put("confirmed",0).put("exoMastTce",0).put("exofopCtoiCount",0).put("exofopCtoiStatus","CHECKED_HOST_ROWS"))
            t2.note("STANDARD_FIXED_B_AND_MORPHOLOGY","NUMERICAL_GATE_RETURNED",JSONObject()
                .put("B_status","REPEATED").put("B_covered",3).put("B_supported",3).put("gateFailure",JSONObject.NULL))
            val field=JSONObject().put("reviewStatus","REVIEW_DIAGNOSTICS_ONLY_NOT_CONFIRMED")
                .put("identitySha256","c".repeat(64)).put("reviewBytesSha256","d".repeat(64))
                .put("fieldStatus","POSITIONAL_SCREENING_ONLY").put("fieldCrowdingStatus","PASS")
                .put("fieldGaiaRosterSha256","e".repeat(64))
                .put("pixelStatusReceipts",JSONArray(listOf("a","b").map{digit->JSONObject()
                    .put("status","NEAR_TARGET").put("pairedLightCurveSha256",digit.repeat(64)).put("sector",if(digit=="a")1 else 2)
                    .put("targetPixelSha256","f".repeat(64))}))
                .put("fieldCatalogs",JSONArray(listOf("SIMBAD","VizieR Gaia DR3","AAVSO VSX via VizieR",
                    "ASAS-SN via VizieR","Exoplanet.eu","ESO ObsCore pointings").map{name->JSONObject()
                    .put("catalog",name).put("status","POSITIONAL_RESULTS_UNVERIFIED").put("providerScopeReachedEnd",true)}))
            t2.note("SPATIAL_AND_EXTERNAL_VETTING","RETURNED_REVIEW",field)
            fun proofFor(campaignName:String,disposition:String,eligible:Boolean):Pair<java.io.File,JSONObject>{
                val aProducts=JSONArray(listOf(row("FITS_A","tess2026001000000-s0001-0000000000000123-0001-s_lc.fits","a",1)))
                val bProducts=JSONArray(listOf(row("FITS_B","tess2026002000000-s0002-0000000000000123-0001-s_lc.fits","b",2)))
                val catalog=JSONObject().put("toi",0).put("confirmed",0).put("exoMastTce",0)
                    .put("exofopCtoiCount",0).put("exofopCtoiStatus","CHECKED_HOST_ROWS")
                val spatial=JSONObject().put("identitySha256",field.getString("identitySha256"))
                    .put("status",field.getString("reviewStatus")).put("pixels",field.getJSONArray("pixelStatusReceipts"))
                    .put("field",JSONObject().put("status",field.getString("fieldStatus"))
                        .put("crowdingStatus",field.getString("fieldCrowdingStatus"))
                        .put("gaiaRosterSha256",field.getString("fieldGaiaRosterSha256"))
                        .put("catalogs",field.getJSONArray("fieldCatalogs")))
                val raw=JSONObject().put("tic",123).put("campaign",campaignName).put("searchPass",1)
                    .put("measurement","BLIND_BLS_A_HELDOUT_FIXED_EPHEMERIS_B").put("period",1.4)
                    .put("epoch",3000).put("duration",2.4).put("B_supported",3).put("B_covered",3)
                    .put("catalogDisposition",disposition).put("catalogCoverage",catalog)
                    .put("pixelAndExternalVetting",spatial).put("discoveryProducts",aProducts).put("validationProducts",bProducts)
                    .put("fapStatus","UNAVAILABLE_NOT_ESTIMATED").put("fppStatus","UNAVAILABLE_NOT_ESTIMATED")
                    .put("nfppStatus","UNAVAILABLE_NOT_ESTIMATED").toString()
                val proof=HunterTargetOutcomeReceipt.prehistoryCandidateEvidence(123,campaignName,"PAIR","input","revision",
                    writer,1,raw,eligible,aProducts,bProducts)
                assertTrue(HunterTargetOutcomeReceipt.validPrehistoryCandidateEvidenceForExport(proof))
                val proofFile=archive(proof)
                val traceDetail=JSONObject().put("tic",123).put("pass",1).put("period",1.4).put("epoch",3000)
                    .put("duration",2.4).put("catalogDisposition",disposition).put("alertEligible",eligible)
                    .put("candidateBytesSha256",proof.getJSONObject("diagnostic").getString("candidateBytesSha256"))
                    .put("candidateProofSha256",proofFile.nameWithoutExtension)
                return proofFile to traceDetail
            }
            val (standardProof,standardProofDetail)=proofFor("INDEX_ROSTER","NO_CATALOG_MATCH",true)
            t2.note("PREHISTORY_CANDIDATE","CANDIDATE_RETURNED",standardProofDetail)
            t2.note("RESIDUAL_CONTINUATION","MASK_DATA_POLICY_EVALUATED",JSONObject().put("gateA","WITHIN").put("gateB","WITHIN")
                .put("remainingA",4500).put("remainingB",4400).put("maskBasis","LOCAL_A_EPHEMERIS")
                .put("mask",JSONObject().put("periodDays",1.4).put("epochBtjd",3000).put("durationHours",2.4)))
            t2.closePass("RESIDUAL_MASK_POLICY_WITHIN",true)
            t2.beginPass(2,false);t2.grid(second)
            for(lane in listOf("ASTROPY_REFIT","ALTERNATE_REFIT"))t2.note(lane,"RANKS_RETURNED",ranksDetail)
            t2.closePass("A_BELOW_THRESHOLD")
            val positive=JSONObject(r.toString()).put("analysisLaneTrace",t2.snapshot())
                .put("completedGrids",JSONArray(listOf(grid,second)))
                .put("workerCandidateCountBeforeHistory",1).put("preHistoryOperationalAlertEligibleCount",1)
            val finalReview=JSONObject(review.toString()).put("completedGrids",JSONArray(listOf(grid,second)))
            finalReview.getJSONObject("diagnostic").put("pass",2)
            val finalFile=archive(finalReview)
            positive.put("unpromotedEvidenceSha256",JSONArray(listOf(standardProof.nameWithoutExtension,finalFile.nameWithoutExtension)))
            positive.put("terminalFamilyEndpoint",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(
                positive,t2.snapshot(),1,null,root))
            val pEndpoint=endpoint(positive)
            assertEquals(pEndpoint.getJSONArray("reasons").toString(),"COMPLETE_FIXED_OPERATIONAL_POLICY",pEndpoint.getString("status"))
            assertEquals(1,pEndpoint.getInt("binaryDecision"))
            // Corrupt provider completion is incomplete, not a negative event.
            val badProvider=JSONObject(positive.toString())
            val laneRows=badProvider.getJSONObject("analysisLaneTrace").getJSONArray("lanes")
            for(i in 0 until laneRows.length()){
                val lane=laneRows.getJSONObject(i)
                if(lane.optString("lane")=="SPATIAL_AND_EXTERNAL_VETTING"&&lane.optInt("pass")==1)
                    lane.getJSONObject("detail").getJSONArray("fieldCatalogs").getJSONObject(0)
                        .put("providerScopeReachedEnd",false)
            }
            assertTrue(endpoint(badProvider).isNull("binaryDecision"))
            val missingProof=JSONObject(positive.toString()).put("unpromotedEvidenceSha256",JSONArray(listOf(finalFile.nameWithoutExtension)))
            missingProof.put("terminalFamilyEndpoint",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(
                missingProof,t2.snapshot(),1,null,root))
            assertTrue(endpoint(missingProof).isNull("binaryDecision"))
            val alteredProof=JSONObject(standardProof.readText())
            alteredProof.getJSONObject("diagnostic").put("candidateRawJson","{}")
            assertFalse(HunterTargetOutcomeReceipt.validPrehistoryCandidateEvidenceForExport(alteredProof))
            positive.put("operationalBinaryEndpoint",pEndpoint)
            assertTrue(HunterTargetOutcomeReceipt.validOperationalBinaryForExport(JSONObject(positive.toString())))
            val independent=HunterTargetOutcomeReceipt.OperationalExportVerifier(root,root)
            assertTrue(HunterTargetOutcomeReceipt.validOperationalBinaryForExport(JSONObject(positive.toString()),independent))
            val corruptedRaw=standardProof.readBytes()
            standardProof.appendText("corrupted")
            assertFalse(HunterTargetOutcomeReceipt.validOperationalBinaryForExport(JSONObject(positive.toString()),independent))
            standardProof.writeBytes(corruptedRaw)
            val manifest=java.io.File(root,"rosters/${roster.getString("identitySha256")}.roster")
            val manifestBytes=manifest.readBytes();manifest.appendBytes(byteArrayOf(0))
            assertFalse(HunterTargetOutcomeReceipt.validOperationalBinaryForExport(JSONObject(positive.toString()),independent))
            manifest.writeBytes(manifestBytes)

            // Native first-pass closure with finite standard, short, ultra
            // and dense grids, explicit no-nomination skips, and its archived
            // dense A-only receipt. All evidence is synthetic policy testing.
            val nativeCampaign="NO_RECORDED_EVENTS"
            val nt=HunterTargetOutcomeReceipt.AnalysisTrace()
            nt.note("MONO_SCREEN","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
            nt.note("CAMPAIGN_PREFLIGHT","RETURNED_CATALOG_COVERAGE",JSONObject().put("toi",0)
                .put("confirmed",0).put("exoMastTce",0).put("exofopCtoiCount",0).put("exofopCtoiStatus","CHECKED_HOST_ROWS"),0)
            for(lane in listOf("PHOTOMETRY_A","PHOTOMETRY_B"))
                nt.note(lane,"RETURNED_ADMITTED_SERIES",JSONObject().put("cadences",5000),0)
            fun noBox(key:Int,band:String)=HunterTargetOutcomeReceipt.withCompletedBlsScore(
                completeGrid(band),ByteArray(32){key.toByte()},0.0,0.0,"WEIGHTED_FLUX_ERR","NO_SIGNIFICANT_TRANSIT",2100)
            val short=noBox(3,"SHORT_REVIEW_ONLY")
            val ultra=noBox(4,"ULTRA_REVIEW_ONLY")
            val dense=noBox(5,"DENSE_PHASE_REVIEW_ONLY")
            val nGrids=listOf(short,ultra,noBox(6,"STANDARD"),dense)
            nt.beginPass(1,true)
            for(g in nGrids)nt.grid(g)
            for(lane in listOf("SHORT_FIXED_B_REVIEW","ULTRA_FIXED_B_REVIEW"))
                nt.note(lane,"NO_ESTIMABLE_NOMINATION",JSONObject().put("completedGridPoints",10).put("requiredGridPoints",10))
            val nRow=JSONObject(r.toString()).put("campaign",nativeCampaign)
                .put("completedGrids",JSONArray(nGrids))
            nRow.getJSONObject("selectedPlan").put("operationalRosterIdentity",
                HunterTargetOutcomeReceipt.rosterIdentity(listOf(123L),emptyList(),"input",nativeCampaign,"PAIR","policy","revision",writer,root))
            val nReview=JSONObject(review.toString()).put("campaign",nativeCampaign).put("completedGrids",JSONArray(nGrids))
            val denseReview=JSONObject(nReview.toString()).put("reviewLane","DENSE_PHASE_A_ONLY_NOMINATION")
                .put("reviewPass",1)
            denseReview.remove("searchTermination")
            denseReview.put("diagnostic",JSONObject().put("scope","DENSE_PHASE_REVIEW_ONLY")
                .put("status","NO_SIGNIFICANT_TRANSIT").put("spectrumIdentitySha256",dense.getString("spectrumIdentitySha256"))
                .put("requestedGridPoints",10).put("completedGridPoints",10).put("nominationUsesHoldoutFlux",false)
                .put("discoveryProducts",JSONArray(listOf(row("FITS_A","tess2026001000000-s0001-0000000000000123-0001-s_lc.fits","a",1))))
                .put("validationProducts",JSONArray(listOf(row("FITS_B","tess2026002000000-s0002-0000000000000123-0001-s_lc.fits","b",2)))))
            val denseFile=archive(denseReview)
            nt.reviewReceipt("DENSE_PHASE_A_ONLY_NOMINATION",denseFile.nameWithoutExtension,"NO_SIGNIFICANT_TRANSIT")
            nt.note("DENSE_PHASE_FIXED_B_REVIEW","NO_ESTIMABLE_NOMINATION",JSONObject()
                .put("nominationSha256",denseFile.nameWithoutExtension))
            val ineligible=JSONObject().put("seedPresent",false).put("discoverySectors",1)
                .put("validationSectors",1).put("discoveryExcludedErrorRows",0).put("validationExcludedErrorRows",0)
            for(lane in listOf("COHERENT_A_ONLY_NOMINATION","COHERENT_FIXED_B_REVIEW"))
                nt.note(lane,"NOT_APPLICABLE_TO_NOMINATION_POLICY",ineligible)
            for(lane in listOf("ASTROPY_REFIT","ALTERNATE_REFIT"))nt.note(lane,"RANKS_RETURNED",ranksDetail)
            nt.closePass("A_BELOW_THRESHOLD")
            val nFile=archive(nReview)
            nRow.put("analysisLaneTrace",nt.snapshot()).put("unpromotedEvidenceSha256",
                JSONArray(listOf(denseFile.nameWithoutExtension,nFile.nameWithoutExtension)))
            nRow.put("terminalFamilyEndpoint",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(nRow,nt.snapshot(),0,null,root))
            val nEndpoint=endpoint(nRow)
            assertEquals(nEndpoint.getJSONArray("reasons").toString(),"COMPLETE_FIXED_OPERATIONAL_POLICY",nEndpoint.getString("status"))
            assertEquals(0,nEndpoint.getInt("binaryDecision"))
            val missingDense=JSONObject(nRow.toString()).put("unpromotedEvidenceSha256",JSONArray(listOf(nFile.nameWithoutExtension)))
            assertTrue(endpoint(missingDense).isNull("binaryDecision"))
            // Native positive first pass with complete harmonic comparison
            // and explicit residual continuation, then a second A-gate stop.
            val nativeMulti=HunterTargetOutcomeReceipt.AnalysisTrace()
            nativeMulti.note("MONO_SCREEN","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
            nativeMulti.note("CAMPAIGN_PREFLIGHT","RETURNED_CATALOG_COVERAGE",JSONObject().put("toi",0)
                .put("confirmed",0).put("exoMastTce",0).put("exofopCtoiCount",0).put("exofopCtoiStatus","CHECKED_HOST_ROWS"),0)
            for(lane in listOf("PHOTOMETRY_A","PHOTOMETRY_B"))
                nativeMulti.note(lane,"RETURNED_ADMITTED_SERIES",JSONObject().put("cadences",5000),0)
            val nmGrids=listOf(short,ultra,grid,dense,second)
            nativeMulti.beginPass(1,true)
            for(g in nmGrids.take(4))nativeMulti.grid(g)
            for(lane in listOf("SHORT_FIXED_B_REVIEW","ULTRA_FIXED_B_REVIEW"))
                nativeMulti.note(lane,"NO_ESTIMABLE_NOMINATION",JSONObject().put("completedGridPoints",10).put("requiredGridPoints",10))
            nativeMulti.reviewReceipt("DENSE_PHASE_A_ONLY_NOMINATION",denseFile.nameWithoutExtension,"NO_SIGNIFICANT_TRANSIT")
            nativeMulti.note("DENSE_PHASE_FIXED_B_REVIEW","NO_ESTIMABLE_NOMINATION",JSONObject()
                .put("nominationSha256",denseFile.nameWithoutExtension))
            val coherentReview=JSONObject(denseReview.toString()).put("reviewLane","COHERENT_A_ONLY_NOMINATION")
            coherentReview.getJSONObject("diagnostic").put("scope","SHADOW_ONLY_NO_PROMOTION")
                .put("status","NO_POSITIVE_BOX").put("trialPeriods",100).put("nominationUsesHoldoutFlux",false)
            val coherentFile=archive(coherentReview)
            nativeMulti.reviewReceipt("COHERENT_A_ONLY_NOMINATION",coherentFile.nameWithoutExtension,"NO_POSITIVE_BOX")
            nativeMulti.note("COHERENT_FIXED_B_REVIEW","NO_ESTIMABLE_NOMINATION")
            val (nativeProof,nativeProofDetail)=proofFor(nativeCampaign,"NO_CATALOG_MATCH",true)
            val t2Rows=t2.snapshot().getJSONArray("lanes")
            for(i in 0 until t2Rows.length()){
                val lane=t2Rows.getJSONObject(i)
                if(lane.optInt("pass")==1&&lane.optString("lane") in setOf("ASTROPY_REFIT","CATALOG_ASSOCIATION",
                    "STANDARD_FIXED_B_AND_MORPHOLOGY","SPATIAL_AND_EXTERNAL_VETTING","PREHISTORY_CANDIDATE","RESIDUAL_CONTINUATION"))
                    nativeMulti.note(lane.getString("lane"),lane.getString("status"),
                        if(lane.optString("lane")=="PREHISTORY_CANDIDATE")nativeProofDetail else lane.optJSONObject("detail"))
            }
            nativeMulti.note("ALTERNATE_REFIT","NOT_APPLICABLE_TO_NOMINATION_POLICY",JSONObject().put("reason","HARMONIC_NOT_ALL_FAVOR"))
            nativeMulti.note("HARMONIC_MODEL_REVIEW","FIXED_A_MODEL_REVIEW_RETURNED",JSONObject()
                .put("groupReview","NOT_ALL_FAVOR_HARMONIC").put("alternativeSearchTriggered",false)
                .put("sectors",JSONArray(listOf("a","b").map{digit->JSONObject()
                    .put("sector",if(digit=="a")1 else 2).put("fitsSha256",digit.repeat(64))
                    .put("harmonicMinusBoxWhiteLogLikelihood",if(digit=="a")1.0 else -1.0)})))
            nativeMulti.closePass("RESIDUAL_MASK_POLICY_WITHIN",true)
            nativeMulti.beginPass(2,true)
            nativeMulti.grid(second)
            for((lane,fixed) in listOf("SHORT_REVIEW_ONLY" to "SHORT_FIXED_B_REVIEW","ULTRA_REVIEW_ONLY" to "ULTRA_FIXED_B_REVIEW")){
                nativeMulti.note(lane,"NO_ELIGIBLE_WINDOW",JSONObject().put("reason","DECLARED_PERIOD_WINDOW_UNAVAILABLE"))
                nativeMulti.note(fixed,"NOT_RUN_NO_ELIGIBLE_WINDOW")
            }
            for(lane in listOf("ASTROPY_REFIT","ALTERNATE_REFIT"))nativeMulti.note(lane,"RANKS_RETURNED",ranksDetail)
            nativeMulti.closePass("A_BELOW_THRESHOLD")
            val nm=JSONObject(nRow.toString()).put("analysisLaneTrace",nativeMulti.snapshot())
                .put("completedGrids",JSONArray(nmGrids)).put("workerCandidateCountBeforeHistory",1)
                .put("preHistoryOperationalAlertEligibleCount",1)
            val nmFinal=JSONObject(nReview.toString()).put("completedGrids",JSONArray(nmGrids))
            nmFinal.getJSONObject("diagnostic").put("pass",2)
            val nmFile=archive(nmFinal)
            nm.put("unpromotedEvidenceSha256",JSONArray(listOf(denseFile.nameWithoutExtension,coherentFile.nameWithoutExtension,nativeProof.nameWithoutExtension,nmFile.nameWithoutExtension)))
            nm.put("terminalFamilyEndpoint",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(nm,nativeMulti.snapshot(),1,null,root))
            val nmEndpoint=endpoint(nm)
            assertEquals(nmEndpoint.getJSONArray("reasons").toString(),"COMPLETE_FIXED_OPERATIONAL_POLICY",nmEndpoint.getString("status"))
            assertEquals(1,nmEndpoint.getInt("binaryDecision"))
            val incompleteHarmonic=JSONObject(nm.toString())
            val nmLanes=incompleteHarmonic.getJSONObject("analysisLaneTrace").getJSONArray("lanes")
            for(i in 0 until nmLanes.length()){
                val lane=nmLanes.getJSONObject(i)
                if(lane.optString("lane")=="HARMONIC_MODEL_REVIEW")
                    lane.getJSONObject("detail").getJSONArray("sectors").getJSONObject(0)
                        .put("harmonicMinusBoxWhiteLogLikelihood",JSONObject.NULL)
            }
            assertTrue(endpoint(incompleteHarmonic).isNull("binaryDecision"))
            // The actual production adaptive policy selects one A/B plan
            // before photometry. A complete selected attempt is not exhaustive
            // coverage of the combinatorial metadata space.
            val adaptiveRow=JSONObject(nm.toString())
            adaptiveRow.getJSONObject("selectedPlan").put("adaptiveSelectionEnabled",true)
            val actualPlan=JSONObject().put("policy","chronological-nearest-anchor-v1").put("source","synthetic planner metadata fixture")
                .put("manifestSha256","a".repeat(64)).put("cadenceSupplementSha256","b".repeat(64))
                .put("alternateCutStatus","RESEARCH_NOT_EVALUATED")
                .put("discoveryFiles",JSONArray(listOf("tess2026001000000-s0001-0000000000000123-0001-s_lc.fits"))).put("validationFiles",JSONArray(listOf("tess2026002000000-s0002-0000000000000123-0001-s_lc.fits")))
                .put("discoverySectors",JSONArray(listOf(1))).put("validationSectors",JSONArray(listOf(2)))
                .put("indexedSectors",JSONArray(listOf(1,2,3))).put("unprocessedIndexed120sSectors",JSONArray(listOf(3)))
                .put("maximumFits",4).put("selectedPlanCompletedGridCount",nmGrids.size)
                .put("chronologicalMetadataSpace",JSONObject().put("policy","chronological-native-cadence-subsets-v1")
                    .put("scope","METADATA_ONLY_NOT_OBSERVED_OR_SCORED").put("identitySha256","c".repeat(64))
                    .put("plansDecimal","20").put("currentProductionPlanOrdinalDecimal","7")
                    .put("plansWithAtLeastOneCompletedGridInThisAttempt",1))
            adaptiveRow.put("terminalFamilyEndpoint",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(
                adaptiveRow,nativeMulti.snapshot(),1,actualPlan,root))
            val adaptiveEndpoint=endpoint(adaptiveRow)
            assertEquals(adaptiveEndpoint.getJSONArray("reasons").toString(),"COMPLETE_FIXED_OPERATIONAL_POLICY",adaptiveEndpoint.getString("status"))
            assertEquals(1,adaptiveEndpoint.getInt("binaryDecision"))
            assertEquals(nmEndpoint.getString("unitIdentitySha256"),adaptiveEndpoint.getString("unitIdentitySha256"))
            assertNotEquals(nmEndpoint.getString("attemptPlanIdentitySha256"),adaptiveEndpoint.getString("attemptPlanIdentitySha256"))
            assertEquals("SELECTED_PRODUCTION_PLAN_ONLY_OTHER_METADATA_NOT_SEARCHED",adaptiveEndpoint.getString("adaptiveScope"))
            val wrongOrdinal=JSONObject(adaptiveRow.toString())
            wrongOrdinal.getJSONObject("terminalFamilyEndpoint").getJSONObject("adaptivePlan")
                .getJSONObject("chronologicalMetadataSpace").put("currentProductionPlanOrdinalDecimal","20")
            assertTrue(endpoint(wrongOrdinal).isNull("binaryDecision"))
            val wrongFile=JSONObject(adaptiveRow.toString())
            wrongFile.getJSONObject("terminalFamilyEndpoint").getJSONObject("adaptivePlan")
                .put("discoveryFiles",JSONArray(listOf("wrong.fits")))
            assertTrue(endpoint(wrongFile).isNull("binaryDecision"))
            // Exact duplicate terminal: the actual second standard trial
            // matches a previously applied residual mask, never an arbitrary
            // history/TIC match. The existing prehistory positive is retained.
            val dt=HunterTargetOutcomeReceipt.AnalysisTrace()
            dt.note("MONO_SCREEN","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
            dt.note("CAMPAIGN_PREFLIGHT","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
            for(lane in listOf("PHOTOMETRY_A","PHOTOMETRY_B"))
                dt.note(lane,"RETURNED_ADMITTED_SERIES",JSONObject().put("cadences",5000),0)
            dt.beginPass(1,false); dt.grid(grid)
            for(i in 0 until t2Rows.length()){
                val lane=t2Rows.getJSONObject(i)
                if(lane.optInt("pass")==1&&lane.optString("lane") in setOf("ASTROPY_REFIT","ALTERNATE_REFIT","CATALOG_ASSOCIATION",
                    "STANDARD_FIXED_B_AND_MORPHOLOGY","SPATIAL_AND_EXTERNAL_VETTING","PREHISTORY_CANDIDATE","RESIDUAL_CONTINUATION"))
                    dt.note(lane.getString("lane"),lane.getString("status"),lane.optJSONObject("detail"))
            }
            dt.closePass("RESIDUAL_MASK_POLICY_WITHIN",true)
            dt.beginPass(2,false);dt.grid(second)
            val masks=JSONArray(listOf(JSONObject().put("periodDays",1.4).put("epochBtjd",3000).put("durationHours",2.4)
                .put("multiplier",1).put("relativePeriodError",0.0).put("phaseErrorDays",0.0)))
            val dominant=JSONObject().put("trialPeriodDays",1.4).put("epochBtjd",3000).put("durationHours",2.4)
            dt.note("DUPLICATE_MASK_POLICY","MATCHED_PREVIOUS_MASK",JSONObject().put("matchedMasks",masks).put("dominantTrial",dominant))
            dt.closePass("DUPLICATE_REVIEW")
            val dr=JSONObject(positive.toString()).put("analysisLaneTrace",dt.snapshot())
                .put("workerScientificDecision","hunter1|DUPLICATE_REVIEW")
            val dReview=JSONObject(review.toString()).put("searchTermination","DUPLICATE_REVIEW")
                .put("completedGrids",JSONArray(listOf(grid,second)))
            dReview.getJSONObject("diagnostic").put("scope","DUPLICATE_RESIDUAL_ORBITAL_REVIEW_NOT_PROMOTED")
                .put("reason","MATCHES_PREVIOUS_MASK").put("pass",2).put("matchedMasks",masks).put("dominantTrial",dominant)
                .put("alternativeStatus","NOT_EVALUATED_AFTER_DUPLICATE_MASK")
            val dFile=archive(dReview)
            dr.put("unpromotedEvidenceSha256",JSONArray(listOf(standardProof.nameWithoutExtension,dFile.nameWithoutExtension)))
            dr.put("terminalFamilyEndpoint",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(dr,dt.snapshot(),1,null,root))
            val dEndpoint=endpoint(dr)
            assertEquals(dEndpoint.getJSONArray("reasons").toString(),"COMPLETE_FIXED_OPERATIONAL_POLICY",dEndpoint.getString("status"))
            assertEquals(1,dEndpoint.getInt("binaryDecision"))
            val wrongMask=JSONObject(dr.toString())
            val dLanes=wrongMask.getJSONObject("analysisLaneTrace").getJSONArray("lanes")
            for(i in 0 until dLanes.length()){
                val lane=dLanes.getJSONObject(i)
                if(lane.optString("lane")=="DUPLICATE_MASK_POLICY")
                    lane.getJSONObject("detail").getJSONArray("matchedMasks").getJSONObject(0).put("periodDays",2.8)
            }
            assertTrue(endpoint(wrongMask).isNull("binaryDecision"))
            // Accepted local harmonic-only catalog match intentionally stops
            // masking (ordinary prior catalogued orbital event, not an alert).
            val ht=HunterTargetOutcomeReceipt.AnalysisTrace()
            ht.note("MONO_SCREEN","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
            ht.note("CAMPAIGN_PREFLIGHT","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
            for(lane in listOf("PHOTOMETRY_A","PHOTOMETRY_B"))
                ht.note(lane,"RETURNED_ADMITTED_SERIES",JSONObject().put("cadences",5000),0)
            ht.beginPass(1,false);ht.grid(grid)
            val (harmonicProof,harmonicProofDetail)=proofFor("INDEX_ROSTER","HARMONIC_REVIEW",false)
            for(i in 0 until t2Rows.length()){
                val lane=t2Rows.getJSONObject(i)
                if(lane.optInt("pass")==1&&lane.optString("lane") in setOf("ASTROPY_REFIT","ALTERNATE_REFIT","CATALOG_ASSOCIATION",
                    "STANDARD_FIXED_B_AND_MORPHOLOGY","SPATIAL_AND_EXTERNAL_VETTING","PREHISTORY_CANDIDATE")){
                    val detail=JSONObject(lane.getJSONObject("detail").toString())
                    ht.note(lane.getString("lane"),lane.getString("status"),
                        if(lane.optString("lane")=="PREHISTORY_CANDIDATE")harmonicProofDetail else detail)
                }
            }
            val harmonicMatches=JSONArray(listOf(JSONObject().put("source","EXOMAST_TCE").put("event","s0001-s0002:TCE_1")
                .put("sha256","1".repeat(64)).put("periodDays",2.8).put("epochBtjd",3000).put("durationHours",2.4)
                .put("multiple",2).put("localPeriodIsLonger",false).put("atLeastTwoLongCyclesWithPairedTimingCoverage",true)
                .put("predictedLongEvents",3).put("relativePeriodError",0.0).put("phaseErrorDays",0.0).put("phaseToleranceDays",0.05)))
            ht.note("RESIDUAL_CONTINUATION","POLICY_STOPPED_HARMONIC_ONLY",JSONObject()
                .put("reason","HARMONIC_ONLY_NO_RESIDUAL_MASK").put("trustedCatalogMatches",harmonicMatches)
                .put("dominantTrial",dominant))
            ht.closePass("HARMONIC_REVIEW")
            val hr=JSONObject(positive.toString()).put("analysisLaneTrace",ht.snapshot())
                .put("workerScientificDecision","hunter1|HARMONIC_REVIEW").put("completedGrids",JSONArray(listOf(grid)))
                .put("preHistoryOperationalAlertEligibleCount",0)
            val hReview=JSONObject(review.toString()).put("searchTermination","HARMONIC_REVIEW")
            hReview.getJSONObject("diagnostic").put("scope","RESIDUAL_MASK_DECISION_NOT_A_NEW_PLANET")
                .put("reason","HARMONIC_ONLY_NO_RESIDUAL_MASK").put("pass",1).put("dominantTrial",dominant)
                .put("trustedCatalogMatches",harmonicMatches).put("localNumericalDecision",JSONObject.NULL)
            val hFile=archive(hReview)
            hr.put("unpromotedEvidenceSha256",JSONArray(listOf(harmonicProof.nameWithoutExtension,hFile.nameWithoutExtension)))
            hr.put("terminalFamilyEndpoint",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(hr,ht.snapshot(),0,null,root))
            val hEndpoint=endpoint(hr)
            assertEquals(hEndpoint.getJSONArray("reasons").toString(),"COMPLETE_FIXED_OPERATIONAL_POLICY",hEndpoint.getString("status"))
            assertEquals(0,hEndpoint.getInt("binaryDecision"))
            val residualStop=JSONObject(hr.toString()).put("workerScientificDecision","hunter1|RESIDUAL_INSUFFICIENT")
            val stopEndpoint=endpoint(residualStop)
            assertTrue(stopEndpoint.isNull("binaryDecision"))
            assertTrue(stopEndpoint.getJSONArray("reasons").toString().contains("RESIDUAL_COVERAGE_INCOMPLETE_NOT_A_BINARY_NEGATIVE"))
            val badHarmonic=JSONObject(hr.toString())
            val hLanes=badHarmonic.getJSONObject("analysisLaneTrace").getJSONArray("lanes")
            for(i in 0 until hLanes.length()){
                val lane=hLanes.getJSONObject(i)
                if(lane.optString("lane")=="RESIDUAL_CONTINUATION")
                    lane.getJSONObject("detail").getJSONArray("trustedCatalogMatches").getJSONObject(0)
                        .put("atLeastTwoLongCyclesWithPairedTimingCoverage",false)
            }
            assertTrue(endpoint(badHarmonic).isNull("binaryDecision"))
            // Fully observed B non-recovery is a terminal operational stop,
            // not a scientific null. Missing controls never become zero.
            val bt=HunterTargetOutcomeReceipt.AnalysisTrace()
            bt.note("MONO_SCREEN","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
            bt.note("CAMPAIGN_PREFLIGHT","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
            for(lane in listOf("PHOTOMETRY_A","PHOTOMETRY_B"))
                bt.note(lane,"RETURNED_ADMITTED_SERIES",JSONObject().put("cadences",5000),0)
            bt.beginPass(1,false);bt.grid(grid)
            for(lane in listOf("ASTROPY_REFIT","ALTERNATE_REFIT"))bt.note(lane,"RANKS_RETURNED",ranksDetail)
            bt.note("CATALOG_ASSOCIATION","RETURNED_CATALOG_COVERAGE",JSONObject().put("toi",0)
                .put("confirmed",0).put("exoMastTce",0).put("exofopCtoiCount",0).put("exofopCtoiStatus","CHECKED_HOST_ROWS"))
            bt.note("STANDARD_FIXED_B_AND_MORPHOLOGY","NUMERICAL_GATE_RETURNED",JSONObject()
                .put("B_status","NOT_RECOVERED").put("B_covered",3).put("B_supported",0)
                .put("B_controlCoverage",true).put("B_controlHits",0).put("requiredEvents",3)
                .put("gateFailure","hunter1|B_NOT_RECOVERED"))
            bt.note("TERMINAL_LOCAL_GATE","LOCAL_B_GATE_STOP_NO_MASK",JSONObject().put("gateFailure","B_NOT_RECOVERED")
                .put("canContinue",false).put("eclipseReviewScope","NOT_APPLICABLE"))
            for(lane in listOf("SPATIAL_AND_EXTERNAL_VETTING","RESIDUAL_CONTINUATION"))
                bt.note(lane,"POLICY_SKIPPED_AFTER_LOCAL_B_GATE",JSONObject().put("reason","B_NOT_RECOVERED"))
            bt.closePass("B_NOT_RECOVERED")
            val br=JSONObject(r.toString()).put("analysisLaneTrace",bt.snapshot())
                .put("workerScientificDecision","hunter1|B_NOT_RECOVERED")
            val bReview=JSONObject(review.toString()).put("searchTermination","B_NOT_RECOVERED")
            bReview.getJSONObject("diagnostic").put("reason","B_NOT_RECOVERED")
                .put("maskedHoldoutEvidence",JSONObject().put("baseline",JSONObject().put("status","NOT_RECOVERED")
                    .put("covered",3).put("supported",0).put("control",0)))
            val bFile=archive(bReview)
            br.put("unpromotedEvidenceSha256",JSONArray(listOf(bFile.nameWithoutExtension)))
            br.put("terminalFamilyEndpoint",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(br,bt.snapshot(),0,null,root))
            val bEndpoint=endpoint(br)
            assertEquals(bEndpoint.getJSONArray("reasons").toString(),"COMPLETE_FIXED_OPERATIONAL_POLICY",bEndpoint.getString("status"))
            assertEquals(0,bEndpoint.getInt("binaryDecision"))
            val missingControl=JSONObject(br.toString())
            val bLanes=missingControl.getJSONObject("analysisLaneTrace").getJSONArray("lanes")
            for(i in 0 until bLanes.length()){
                val lane=bLanes.getJSONObject(i)
                if(lane.optString("lane")=="STANDARD_FIXED_B_AND_MORPHOLOGY")
                    lane.getJSONObject("detail").put("B_controlCoverage",false)
            }
            assertTrue(endpoint(missingControl).isNull("binaryDecision"))
            // Failed local recovery may mask only a verified earlier catalogue
            // alias under INDEX_ROSTER. No candidate or alert is invented.
            val kt=HunterTargetOutcomeReceipt.AnalysisTrace()
            kt.note("MONO_SCREEN","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
            kt.note("CAMPAIGN_PREFLIGHT","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
            for(lane in listOf("PHOTOMETRY_A","PHOTOMETRY_B"))
                kt.note(lane,"RETURNED_ADMITTED_SERIES",JSONObject().put("cadences",5000),0)
            kt.beginPass(1,false);kt.grid(grid)
            val knownCat=JSONObject().put("toi",0).put("confirmed",0).put("exoMastTce",1)
                .put("exofopCtoiCount",0).put("exofopCtoiStatus","CHECKED_HOST_ROWS")
            kt.note("CATALOG_ASSOCIATION","RETURNED_CATALOG_COVERAGE",knownCat)
            kt.note("STANDARD_FIXED_B_AND_MORPHOLOGY","NUMERICAL_GATE_RETURNED",JSONObject()
                .put("B_status","NOT_RECOVERED").put("B_covered",3).put("B_supported",0)
                .put("B_controlCoverage",true).put("B_controlHits",0).put("requiredEvents",3)
                .put("gateFailure","hunter1|B_NOT_RECOVERED"))
            val priorAlias=JSONArray(listOf(JSONObject(harmonicMatches.getJSONObject(0).toString())
                .put("event","s0001-s0001:TCE_1").put("fitLastSector",1)
                .put("firstHoldoutSector",2).put("catalogFitPredatesHoldout",true)))
            val rejected=JSONObject(review.toString()).put("reviewLane","REJECTED_RESIDUAL_PASS").put("reviewPass",1)
            rejected.remove("searchTermination")
            rejected.put("diagnostic",JSONObject().put("scope","RESIDUAL_MASK_DECISION_NOT_A_NEW_PLANET")
                .put("reason","LOCAL_GATE_FAILED_PRIOR_EVENT_MASK_POLICY").put("pass",1)
                .put("localNumericalDecision","hunter1|B_NOT_RECOVERED").put("dominantTrial",dominant)
                .put("catalogCoverage",knownCat).put("maskEligibleMatches",priorAlias).put("trustedCatalogMatches",priorAlias)
                .put("B_status","NOT_RECOVERED").put("B_covered",3).put("B_supported",0)
                .put("discoveryProducts",JSONArray(listOf(row("FITS_A","tess2026001000000-s0001-0000000000000123-0001-s_lc.fits","a",1))))
                .put("validationProducts",JSONArray(listOf(row("FITS_B","tess2026002000000-s0002-0000000000000123-0001-s_lc.fits","b",2)))))
            val rejectedFile=archive(rejected)
            kt.reviewReceipt("REJECTED_RESIDUAL_PASS",rejectedFile.nameWithoutExtension,JSONObject.NULL)
            kt.note("KNOWN_MASK_POLICY","VERIFIED_PRIOR_CATALOG_MASK_SELECTED",JSONObject()
                .put("proofSha256",rejectedFile.nameWithoutExtension).put("localNumericalDecision","hunter1|B_NOT_RECOVERED")
                .put("firstHoldoutSector",2).put("maskBasis","PRIOR_CATALOG_ALIAS").put("dominantTrial",dominant)
                .put("maskEligibleMatches",priorAlias).put("trustedCatalogMatches",priorAlias))
            for(lane in listOf("ASTROPY_REFIT","ALTERNATE_REFIT","SPATIAL_AND_EXTERNAL_VETTING"))
                kt.note(lane,"POLICY_SKIPPED_AFTER_KNOWN_CATALOG_MASK",JSONObject().put("reason","LOCAL_GATE_FAILED_PRIOR_EVENT_MASK_POLICY"))
            kt.note("RESIDUAL_CONTINUATION","MASK_DATA_POLICY_EVALUATED",JSONObject().put("gateA","WITHIN").put("gateB","WITHIN")
                .put("remainingA",4500).put("remainingB",4400).put("maskBasis","PRIOR_CATALOG_ALIAS")
                .put("mask",JSONObject().put("periodDays",2.8).put("epochBtjd",3000).put("durationHours",2.4)))
            kt.closePass("RESIDUAL_MASK_POLICY_WITHIN",true)
            kt.beginPass(2,false);kt.grid(second)
            for(lane in listOf("ASTROPY_REFIT","ALTERNATE_REFIT"))kt.note(lane,"RANKS_RETURNED",ranksDetail)
            kt.closePass("A_BELOW_THRESHOLD")
            val kr=JSONObject(r.toString()).put("analysisLaneTrace",kt.snapshot())
                .put("completedGrids",JSONArray(listOf(grid,second)))
                .put("unpromotedEvidenceSha256",JSONArray(listOf(rejectedFile.nameWithoutExtension,finalFile.nameWithoutExtension)))
            kr.put("terminalFamilyEndpoint",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(kr,kt.snapshot(),0,null,root))
            val kEndpoint=endpoint(kr)
            assertEquals(kEndpoint.getJSONArray("reasons").toString(),"COMPLETE_FIXED_OPERATIONAL_POLICY",kEndpoint.getString("status"))
            assertEquals(0,kEndpoint.getInt("binaryDecision"))
            val invalidPrior=JSONObject(kr.toString())
            val kRows=invalidPrior.getJSONObject("analysisLaneTrace").getJSONArray("lanes")
            for(i in 0 until kRows.length()){
                val lane=kRows.getJSONObject(i)
                if(lane.optString("lane")=="KNOWN_MASK_POLICY")
                    lane.getJSONObject("detail").getJSONArray("maskEligibleMatches").getJSONObject(0).put("fitLastSector",2)
            }
            assertTrue(endpoint(invalidPrior).isNull("binaryDecision"))
            // Explicit measured eclipse and intervening-thirds alias stops;
            // native first-pass occultation/provider paths remain uncertified.
            for(kind in listOf("A_ECLIPSE_WARNING","HARMONIC_REVIEW")){
                val et=HunterTargetOutcomeReceipt.AnalysisTrace()
                et.note("MONO_SCREEN","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
                et.note("CAMPAIGN_PREFLIGHT","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
                for(lane in listOf("PHOTOMETRY_A","PHOTOMETRY_B"))
                    et.note(lane,"RETURNED_ADMITTED_SERIES",JSONObject().put("cadences",5000),0)
                et.beginPass(1,false);et.grid(grid)
                for(lane in listOf("ASTROPY_REFIT","ALTERNATE_REFIT"))et.note(lane,"RANKS_RETURNED",ranksDetail)
                et.note("CATALOG_ASSOCIATION","RETURNED_CATALOG_COVERAGE",JSONObject().put("toi",0)
                    .put("confirmed",0).put("exoMastTce",0).put("exofopCtoiCount",0).put("exofopCtoiStatus","CHECKED_HOST_ROWS"))
                et.note("STANDARD_FIXED_B_AND_MORPHOLOGY","NUMERICAL_GATE_RETURNED",JSONObject()
                    .put("B_status","REPEATED").put("B_covered",3).put("B_supported",3)
                    .put("B_controlCoverage",true).put("B_controlHits",0).put("requiredEvents",3)
                    .put("A_oddEvenMeasured",if(kind=="A_ECLIPSE_WARNING")4.0 else 0.1)
                    .put("A_secondaryMeasured",0.0).put("B_oddEvenMeasured",0.1).put("B_secondaryMeasured",0.0)
                    .put("A_morphologyPass",kind!="A_ECLIPSE_WARNING").put("B_morphologyPass",true)
                    .put("thirdAliasConflictReached",kind=="HARMONIC_REVIEW").put("gateFailure","hunter1|$kind"))
                if(kind=="A_ECLIPSE_WARNING")et.note("ECLIPSE_PHYSICS_POLICY","NOT_APPLICABLE_TO_DECLARED_POLICY",
                    JSONObject().put("scope","NOT_APPLICABLE").put("status",JSONObject.NULL))
                et.note("TERMINAL_LOCAL_GATE","LOCAL_B_GATE_STOP_NO_MASK",JSONObject().put("gateFailure",kind)
                    .put("canContinue",false).put("eclipseReviewScope","NOT_APPLICABLE"))
                for(lane in listOf("SPATIAL_AND_EXTERNAL_VETTING","RESIDUAL_CONTINUATION"))
                    et.note(lane,"POLICY_SKIPPED_AFTER_LOCAL_B_GATE",JSONObject().put("reason",kind))
                et.closePass(kind)
                val er=JSONObject(r.toString()).put("analysisLaneTrace",et.snapshot()).put("workerScientificDecision","hunter1|$kind")
                val eReview=JSONObject(review.toString()).put("searchTermination",kind)
                eReview.getJSONObject("diagnostic").put("reason",if(kind=="HARMONIC_REVIEW")"BOTH_INTERVENING_THIRDS_REPEAT_A_B" else kind)
                    .put("maskedHoldoutEvidence",JSONObject().put("baseline",JSONObject().put("status","REPEATED")
                        .put("covered",3).put("supported",3).put("control",0)))
                val eFile=archive(eReview)
                er.put("unpromotedEvidenceSha256",JSONArray(listOf(eFile.nameWithoutExtension)))
                er.put("terminalFamilyEndpoint",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(er,et.snapshot(),0,null,root))
                val eEndpoint=endpoint(er)
                assertEquals(eEndpoint.getJSONArray("reasons").toString(),"COMPLETE_FIXED_OPERATIONAL_POLICY",eEndpoint.getString("status"))
                assertEquals(0,eEndpoint.getInt("binaryDecision"))
                val unknown=JSONObject(er.toString())
                val eRows=unknown.getJSONObject("analysisLaneTrace").getJSONArray("lanes")
                for(i in 0 until eRows.length()){
                    val lane=eRows.getJSONObject(i)
                    if(lane.optString("lane")=="STANDARD_FIXED_B_AND_MORPHOLOGY")
                        lane.getJSONObject("detail").put("A_oddEvenMeasured",JSONObject.NULL)
                }
                assertTrue(endpoint(unknown).isNull("binaryDecision"))
            }
            // Native first-pass eclipse review, using the exact bundled
            // passband and actual Kotlin conditional model. Provider/pixel
            // rows below are explicitly synthetic test fixtures, not data.
            val nativeEclipseTrace=HunterTargetOutcomeReceipt.AnalysisTrace()
            nativeEclipseTrace.note("MONO_SCREEN","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
            nativeEclipseTrace.note("CAMPAIGN_PREFLIGHT","RETURNED_CATALOG_COVERAGE",JSONObject().put("toi",0)
                .put("confirmed",0).put("exoMastTce",0).put("exofopCtoiCount",0).put("exofopCtoiStatus","CHECKED_HOST_ROWS"),0)
            for(lane in listOf("PHOTOMETRY_A","PHOTOMETRY_B"))
                nativeEclipseTrace.note(lane,"RETURNED_ADMITTED_SERIES",JSONObject().put("cadences",5000),0)
            nativeEclipseTrace.beginPass(1,true)
            val eclipseGrids=nmGrids.take(4)
            for(g in eclipseGrids)nativeEclipseTrace.grid(g)
            for(lane in listOf("SHORT_FIXED_B_REVIEW","ULTRA_FIXED_B_REVIEW"))
                nativeEclipseTrace.note(lane,"NO_ESTIMABLE_NOMINATION",JSONObject().put("completedGridPoints",10).put("requiredGridPoints",10))
            nativeEclipseTrace.reviewReceipt("DENSE_PHASE_A_ONLY_NOMINATION",denseFile.nameWithoutExtension,"NO_SIGNIFICANT_TRANSIT")
            nativeEclipseTrace.note("DENSE_PHASE_FIXED_B_REVIEW","NO_ESTIMABLE_NOMINATION",JSONObject()
                .put("nominationSha256",denseFile.nameWithoutExtension))
            nativeEclipseTrace.reviewReceipt("COHERENT_A_ONLY_NOMINATION",coherentFile.nameWithoutExtension,"NO_POSITIVE_BOX")
            nativeEclipseTrace.note("COHERENT_FIXED_B_REVIEW","NO_ESTIMABLE_NOMINATION")
            for(lane in listOf("ASTROPY_REFIT","ALTERNATE_REFIT"))nativeEclipseTrace.note(lane,"RANKS_RETURNED",ranksDetail)
            nativeEclipseTrace.note("CATALOG_ASSOCIATION","RETURNED_CATALOG_COVERAGE",JSONObject().put("toi",0)
                .put("confirmed",0).put("exoMastTce",0).put("exofopCtoiCount",0).put("exofopCtoiStatus","CHECKED_HOST_ROWS"))
            val gateE=JSONObject().put("B_status","REPEATED").put("B_covered",3).put("B_supported",3)
                .put("B_controlCoverage",true).put("B_controlHits",0).put("requiredEvents",3)
                .put("A_oddEvenMeasured",4.0).put("A_secondaryMeasured",2.0).put("B_oddEvenMeasured",0.1).put("B_secondaryMeasured",1.0)
                .put("A_morphologyPass",false).put("B_morphologyPass",true)
                .put("primaryDepthPpm",123.0).put("A_secondaryDepthPpm",15.0).put("A_secondaryConditionalErrorPpm",2.0)
                .put("B_secondaryDepthPpm",-1.0).put("B_secondaryConditionalErrorPpm",2.0)
                .put("gateFailure","hunter1|A_ECLIPSE_WARNING")
            nativeEclipseTrace.note("STANDARD_FIXED_B_AND_MORPHOLOGY","NUMERICAL_GATE_RETURNED",gateE)
            val selectedProof=JSONArray(listOf(
                JSONObject().put("tic",123).put("group","A").put("sector",1)
                    .put("filename","tess2026001000000-s0001-0000000000000123-0001-s_lc.fits").put("sha256","a".repeat(64)),
                JSONObject().put("tic",123).put("group","B").put("sector",2)
                    .put("filename","tess2026002000000-s0002-0000000000000123-0001-s_lc.fits").put("sha256","b".repeat(64))))
            val fixed=JSONObject().put("tic",123).put("periodDays",1.4).put("epochBtjd",3000.0).put("durationHours",2.4)
            fun exactSha(text:String)=java.security.MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
                .joinToString(""){"%02x".format(it)}
            val vettingId=exactSha(buildString{
                append("hunter-vetting-v4-rectangular|123|1.4|3000.0|2.4")
                for(i in 0 until selectedProof.length()){
                    val q=selectedProof.getJSONObject(i)
                    append("|${q.getString("group")}:${q.getInt("sector")}:${q.getString("filename")}:${q.getString("sha256")}")
                }
            })
            val occultationId=exactSha(buildString{
                append("hunter-occultation-v1|").append(vettingId)
                for(v in listOf(123.0,15.0,2.0,-1.0,2.0))append('|').append(v.toBits().toString(16))
            })
            val passbandFile=listOf("src/main/assets/science/tess-response-function-v2.0.csv",
                "app/src/main/assets/science/tess-response-function-v2.0.csv",
                "repo/app/src/main/assets/science/tess-response-function-v2.0.csv")
                .map{java.io.File(it)}.first{it.isFile}
            val csv=passbandFile.readText()
            val passband=csv.lineSequence().map{it.trim()}.filter{it.isNotBlank()&&!it.startsWith("#")}.map{
                val f=it.split(',')
                com.synthesis.engine.xilon.HunterOccultationPhysics.PassbandPoint(f[0].toDouble(),f[1].toDouble())
            }.toList()
            val providerRow=JSONObject().put("ID","123").put("version","8.2").put("mass",1.0).put("rad",1.0)
                .put("Teff",6000.0).put("e_mass",0.1).put("e_rad",0.1).put("e_Teff",100.0).put("contratio",0.1)
            val provider=JSONObject().put("status","COMPLETE").put("data",JSONArray(listOf(providerRow))).toString()
            val query=JSONObject().put("service","Mast.Catalogs.Filtered.Tic").put("format","json")
                .put("params",JSONObject().put("columns","ID,version,mass,e_mass,rad,e_rad,Teff,e_Teff,contratio")
                    .put("filters",JSONArray(listOf(JSONObject().put("paramName","ID").put("values",JSONArray(listOf("123"))))))).toString()
            val star=com.synthesis.engine.xilon.HunterOccultationPhysics.Star(1.0,1.0,6000.0)
            val fit=requireNotNull(com.synthesis.engine.xilon.HunterOccultationPhysics.evaluate(1.4,123e-6,15e-6,star,passband))
            val range=com.synthesis.engine.xilon.HunterOccultationPhysics.albedoRange(1.4,123e-6,15e-6,2e-6,star,0.1,0.1)
            val model=JSONObject().put("aOverRConditional",fit.aOverR).put("boxRadiusEarthConditional",fit.radiusEarth)
                .put("reflectionOnlyAlbedoProxy",fit.reflectionOnlyAlbedo)
                .put("albedoConditionalReportedErrorBoxLower",range?.lower?:JSONObject.NULL)
                .put("albedoConditionalReportedErrorBoxUpper",range?.upper?:JSONObject.NULL)
                .put("bolometricTemperatureProxyNotTessBrightnessK",fit.bolometricTemperatureProxy)
                .put("equilibriumKAssumingBondAlbedo03Redistributed",fit.equilibriumT03)
                .put("tessBlackbodyBrightnessTemperatureK",fit.tessBlackbodyBrightnessTemperature?:JSONObject.NULL)
                .put("illustrativeThermalPlusReflectionEnvelopePpm",fit.illustrativeTessOccultationEnvelope?.times(1e6)?:JSONObject.NULL)
                .put("dr25ThreeScalarSubcriteriaOnly",fit.reflectionOnlyAlbedo>0&&fit.reflectionOnlyAlbedo<1&&fit.radiusEarth<30&&15.0<.1*123.0)
                .put("dr25FullCriterion","NOT_EVALUABLE_IMPACT_PARAMETER_NOT_FITTED")
            val physics=JSONObject().put("receiptSchema","HUNTER_OCCULTATION_SOURCE_PROOF_V2")
                .put("scope","CONDITIONAL_OCCULTATION_PHYSICS_NO_VETO_OVERRIDE").put("fap","UNAVAILABLE_NOT_ESTIMATED")
                .put("impactParameterStatus","NOT_FITTED").put("identitySha256",occultationId)
                .put("checkpointKey","$occultationId-occultation-proof-v2")
                .put("fixedEphemeris",fixed).put("selectedProducts",selectedProof)
                .put("status","CONDITIONAL_MODEL_EVALUATED_NOT_CONFIRMATION")
                .put("primaryBoxDepthPpm",123.0).put("A_secondaryDepthPpm",15.0).put("A_secondaryConditionalErrorPpm",2.0)
                .put("B_secondaryDepthPpm",-1.0).put("B_secondaryConditionalErrorPpm",2.0)
                .put("providerScope","DECODED_MAST_TIC_JSON_NOT_HTTP_BODY").put("ticQueryJson",query)
                .put("ticProviderResponseJson",provider).put("ticProviderResponseSha256",exactSha(provider))
                .put("ticSource","MAST Mast.Catalogs.Filtered.Tic").put("ticVersion","8.2")
                .put("massSolar",1.0).put("radiusSolar",1.0).put("temperatureK",6000.0)
                .put("massReportedErrorSolar",0.1).put("radiusReportedErrorSolar",0.1)
                .put("temperatureReportedErrorK",100.0).put("ticContaminationRatio",0.1)
                .put("passbandScope","EXACT_BUNDLED_RESPONSE_BYTES").put("responseCsvUtf8",csv)
                .put("responseSha256",exactSha(csv)).put("responseSource","NASA HEASARC TESS response v2.0")
                .put("A",model).put("B",JSONObject.NULL)
            // Exercise the actual pure producer called by the Android
            // vetting engine, independently compare its result to the fixture,
            // then use its exact bytes in the native terminal proof.
            val produced=HunterTargetOutcomeReceipt.occultationModelEvidence(JSONObject(),123,1.4,123.0,
                15.0,2.0,-1.0,2.0,query,provider){passbandFile.readBytes()}
            assertEquals("CONDITIONAL_MODEL_EVALUATED_NOT_CONFIRMATION",produced.getString("status"))
            assertEquals(HunterTargetOutcomeReceipt.canonicalEvidenceSha256(model),
                HunterTargetOutcomeReceipt.canonicalEvidenceSha256(produced.getJSONObject("A")))
            assertEquals(exactSha(csv),produced.getString("responseSha256"))
            for(k in produced.keys().asSequence().toList())physics.put(k,produced.opt(k))
            val wrongTic=HunterTargetOutcomeReceipt.occultationModelEvidence(JSONObject(),999,1.4,123.0,
                15.0,2.0,-1.0,2.0,query,provider){error("wrong TIC must not read passband")}
            assertEquals("TIC_IDENTITY_MISMATCH",wrongTic.getString("status"))
            val wrongBand=HunterTargetOutcomeReceipt.occultationModelEvidence(JSONObject(),123,1.4,123.0,
                15.0,2.0,-1.0,2.0,query,provider){byteArrayOf(1,2,3)}
            assertEquals("PASSBAND_INTEGRITY_FAILED",wrongBand.getString("status"))
            val gaiaIds=listOf("123456789012345678","123456789012345679")
            val gaiaMd=java.security.MessageDigest.getInstance("SHA-256")
            for(id in gaiaIds)gaiaMd.update(java.nio.ByteBuffer.allocate(8).putLong(id.toLong()).array())
            val gaiaSha=gaiaMd.digest().joinToString(""){"%02x".format(it)}
            val catalogEvidence=JSONArray(com.synthesis.engine.xilon.InternationalCatalogAudit.sources(10.0,0.0).map{src->
                val rows=JSONArray(listOf(JSONArray(listOf("synthetic-positional-test-row")).toString()))
                JSONObject().put("catalog",src.name).put("endpoint",src.urls.first()).put("query",src.query)
                    .put("status","POSITIONAL_RESULTS_UNVERIFIED").put("providerScopeReachedEnd",true)
                    .put("providerRowsScope","PARSED_RETAINED_POSITIONAL_ROWS_NOT_RAW_HTTP_BODY")
                    .put("returnedRows",1).put("retainedRows",1).put("unusableRows",0).put("checkedAtMillis",1)
                    .put("retainedRowJson",rows).put("retainedRowsSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(rows))
            })
            val rawPixels=JSONArray((0 until selectedProof.length()).map{i->
                val q=selectedProof.getJSONObject(i)
                JSONObject().put("group",q.getString("group")).put("sector",q.getInt("sector"))
                    .put("pairedLightCurveSha256",q.getString("sha256")).put("targetPixelSha256","f".repeat(64))
                    .put("targetPixelUri","mast:TESS/product/"+q.getString("filename").removeSuffix("_lc.fits")+"_tp.fits")
                    .put("status","NEAR_TARGET").put("rows",100).put("usableRows",90).put("collectedPixels",9)
                    .put("optimalAperturePixels",5).put("transitWindows",3).put("controlWindows",3)
                    .put("centroidOffsetPixels",0.2).put("controlCentroidOffsetPixels",JSONObject.NULL)
            })
            val rawSpatial=JSONObject().put("schema","HUNTER_SPATIAL_AND_FIELD_REVIEW_V2")
                .put("status","REVIEW_DIAGNOSTICS_ONLY_NOT_CONFIRMED").put("fixedEphemerisSource","DISCOVERY_GROUP_A_ONLY")
                .put("fieldEvidenceScope","PARSED_POSITIONAL_PROVIDER_ROWS_NOT_ORBITAL_ASSOCIATION")
                .put("fap","UNAVAILABLE_NOT_ESTIMATED").put("identitySha256",vettingId)
                .put("fixedEphemeris",fixed).put("selectedProducts",selectedProof).put("pixels",rawPixels)
                .put("field",JSONObject().put("status","POSITIONAL_SCREENING_ONLY").put("tic","123")
                    .put("positionSource","MAST TIC ID EXACT").put("raDeg",10.0).put("decDeg",0.0)
                    .put("gaiaRosterScope","EXACT_ORDERED_SOURCE_IDS_NOT_SOURCE_PHOTOMETRIC_VALUES")
                    .put("gaiaRelease","DR3").put("gaiaSourceIds",JSONArray(gaiaIds)).put("gaiaNeighbours",2)
                    .put("gaiaTargetSourceId",gaiaIds.first()).put("gaiaRosterSha256",gaiaSha)
                    .put("crowdingStatus","WARN").put("crowdingRatio",0.1).put("ruwe",1.0).put("ruweStatus","PASS")
                    .put("catalogs",catalogEvidence))
            val nativeScope="PHYSICS_AND_SPATIAL_REVIEW_ONLY"
            nativeEclipseTrace.note("SPATIAL_AND_EXTERNAL_VETTING","RETURNED_REVIEW",JSONObject()
                .put("identitySha256",vettingId).put("fieldGaiaRosterSha256",gaiaSha)
                .put("canonicalReviewSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(rawSpatial)))
            nativeEclipseTrace.note("ECLIPSE_PHYSICS_POLICY","REVIEW_RETURNED",JSONObject().put("scope",nativeScope)
                .put("status",physics.getString("status")).put("responseSha256",exactSha(csv))
                .put("canonicalReviewSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(physics)))
            nativeEclipseTrace.note("TERMINAL_LOCAL_GATE","LOCAL_B_GATE_STOP_NO_MASK",JSONObject()
                .put("gateFailure","A_ECLIPSE_WARNING").put("canContinue",false).put("eclipseReviewScope",nativeScope))
            nativeEclipseTrace.note("RESIDUAL_CONTINUATION","POLICY_SKIPPED_AFTER_LOCAL_B_GATE",JSONObject().put("reason","A_ECLIPSE_WARNING"))
            nativeEclipseTrace.closePass("A_ECLIPSE_WARNING")
            val en=JSONObject(nRow.toString()).put("workerScientificDecision","hunter1|A_ECLIPSE_WARNING")
                .put("analysisLaneTrace",nativeEclipseTrace.snapshot()).put("completedGrids",JSONArray(eclipseGrids))
            val enReview=JSONObject(nReview.toString()).put("searchTermination","A_ECLIPSE_WARNING")
                .put("completedGrids",JSONArray(eclipseGrids))
            enReview.getJSONObject("diagnostic").put("reason","A_ECLIPSE_WARNING").put("eclipseWarningRetained",true)
                .put("eclipseWarningReviewScope",nativeScope).put("occultationPhysicsReview",physics)
                .put("pixelAndExternalVetting",rawSpatial)
                .put("maskedHoldoutEvidence",JSONObject().put("baseline",JSONObject().put("status","REPEATED")
                    .put("covered",3).put("supported",3).put("control",0)))
            fun linkedEclipse(raw:JSONObject):JSONObject {
                val f=archive(raw)
                val attempt=JSONObject(en.toString()).put("unpromotedEvidenceSha256",JSONArray(listOf(
                    denseFile.nameWithoutExtension,coherentFile.nameWithoutExtension,f.nameWithoutExtension)))
                return attempt.put("terminalFamilyEndpoint",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(
                    attempt,nativeEclipseTrace.snapshot(),0,null,root))
            }
            val validEclipse=endpoint(linkedEclipse(enReview))
            assertEquals(validEclipse.getJSONArray("reasons").toString(),"COMPLETE_FIXED_OPERATIONAL_POLICY",validEclipse.getString("status"))
            assertEquals(0,validEclipse.getInt("binaryDecision"))
            val mutations=listOf<(JSONObject)->Unit>(
                {it.getJSONObject("diagnostic").getJSONObject("occultationPhysicsReview").put("responseCsvUtf8","wrong")},
                {val ph=it.getJSONObject("diagnostic").getJSONObject("occultationPhysicsReview")
                    val wrong=JSONObject(provider);wrong.getJSONArray("data").getJSONObject(0).put("ID","999")
                    ph.put("ticProviderResponseJson",wrong.toString()).put("ticProviderResponseSha256",exactSha(wrong.toString()))},
                {it.getJSONObject("diagnostic").getJSONObject("occultationPhysicsReview").getJSONObject("A").put("aOverRConditional",999.0)},
                {it.getJSONObject("diagnostic").getJSONObject("pixelAndExternalVetting").getJSONArray("pixels")
                    .getJSONObject(0).put("status","INSUFFICIENT")},
                {it.getJSONObject("diagnostic").getJSONObject("pixelAndExternalVetting").getJSONObject("field")
                    .getJSONArray("catalogs").getJSONObject(0).put("providerScopeReachedEnd",false)},
                {it.getJSONObject("diagnostic").getJSONObject("pixelAndExternalVetting").getJSONObject("field")
                    .put("gaiaSourceIds",JSONArray(listOf(gaiaIds.first())))}
            )
            for(m in mutations){
                val bad=JSONObject(enReview.toString());m(bad)
                assertTrue(endpoint(linkedEclipse(bad)).isNull("binaryDecision"))
            }
            val derivative=JSONObject(r.toString()).put("event","CURSOR_COMMITTED")
            assertEquals(complete.getString("unitIdentitySha256"),endpoint(derivative).getString("unitIdentitySha256"))
            assertEquals(0,endpoint(derivative).getInt("binaryDecision"))
        } finally { root.deleteRecursively() }
    }

    @Test fun noSignalIsNotCalibratedNegative() {
        val x=record("WORKER_RETURNED_PRECOMMIT",science="hunter1|A_BELOW_THRESHOLD",cursor="hunter1|A_BELOW_THRESHOLD",candidates=0,saved=0,alerts=0)
        assertEquals(0,x.getInt("workerCandidateCountBeforeHistory"))
        assertEquals("UNRESOLVED_NOT_FULL_WORKER",x.getString("calibrationEndpointStatus"))
        assertEquals("NOT_PERFORMED",x.getString("nullAdjudication"))
        assertEquals("UNAVAILABLE_NOT_ESTIMATED",x.getString("fapStatus"))
        assertEquals("UNAVAILABLE_NOT_ESTIMATED",x.getString("fppStatus"))
        assertEquals("UNAVAILABLE_NOT_ESTIMATED",x.getString("nfppStatus"))
        assertFalse(x.getJSONArray("completedGrids").getJSONObject(0).has("largeDiagnostic"))
    }
    @Test fun dedupNotificationAndCommitRemainSeparate() {
        val p=record("WORKER_RETURNED_PRECOMMIT",science="hunter1|REVIEW_SAVED",cursor="hunter1|DUPLICATE_REVIEW",candidates=1,saved=0,alerts=0)
        assertTrue(p.isNull("relatedPrecommitSha256"))
        val c=record("CURSOR_COMMITTED","a".repeat(64),"hunter1|REVIEW_SAVED","hunter1|DUPLICATE_REVIEW",1,0,0)
        assertEquals("a".repeat(64),c.getString("relatedPrecommitSha256"))
        assertEquals("hunter1|REVIEW_SAVED",c.getString("workerScientificDecision"))
        assertEquals("hunter1|DUPLICATE_REVIEW",c.getString("cursorDisposition"))
        assertEquals("NOT_ASSERTED",c.getString("notificationDelivery"))
        assertThrows(IllegalArgumentException::class.java){record("CURSOR_COMMITTED")}
        assertThrows(IllegalArgumentException::class.java){record("WORKER_RETURNED_PRECOMMIT",candidates=1,saved=2)}
    }
    @Test fun pendingUnknownsRemainNullAndGridIncomplete() {
        val x=record("UNRESOLVED_PENDING_GRID",pending=JSONObject().put("requestedGridPoints",10)
            .put("completedGridPoints",4).put("executed",false).put("reason","BUDGET"))
        assertTrue(x.isNull("workerCandidateCountBeforeHistory"))
        assertTrue(x.isNull("workerScientificDecision"))
        assertEquals(4,x.getJSONObject("pendingGrid").getInt("completedGridPoints"))
        assertFalse(x.getJSONObject("pendingGrid").getBoolean("executed"))
    }
    @Test fun receiptReaderChecksDigestAndPreservesCorruptBytes() {
        val root=kotlin.io.path.createTempDirectory("outcomes-test").toFile()
        try {
            val payload=record("WORKER_RETURNED_PRECOMMIT").toString().toByteArray(Charsets.UTF_8)
            val h=java.security.MessageDigest.getInstance("SHA-256").digest(payload).joinToString(""){"%02x".format(it)}
            val shard=java.io.File(root,h.take(2)).apply{mkdirs()}
            java.io.File(shard,"$h.json").writeBytes(payload)
            java.io.File(shard,h.take(2)+"0".repeat(62)+".json").writeText("corrupted")
            val output=mutableListOf<String>()
            val r=HunterTargetOutcomeReceipt.forEachVerified(root){hash,raw->output+=raw;hash==h}
            assertEquals(1L,r.verified);assertEquals(1L,r.rejected)
            assertEquals(1,output.size)
            assertEquals("SINTESYS_HUNTER_TARGET_OUTCOME_V1",JSONObject(output[0]).getString("schema"))
            assertThrows(java.io.IOException::class.java){
                HunterTargetOutcomeReceipt.forEachVerified(root){_,_->throw java.io.IOException("writer failed")}
            }
        }finally{root.deleteRecursively()}
    }
    @Test fun exactCursorPrecommitRecoveryIsIdempotentAndDoesNotInventScience() {
        val root=kotlin.io.path.createTempDirectory("recover-target-outcome").toFile()
        try {
            val p=record("WORKER_RETURNED_PRECOMMIT",science="hunter1|A_BELOW_THRESHOLD",
                cursor="hunter1|A_BELOW_THRESHOLD",candidates=0,saved=0,alerts=0)
            val payload=p.toString().toByteArray(Charsets.UTF_8)
            val hash=java.security.MessageDigest.getInstance("SHA-256").digest(payload).joinToString(""){"%02x".format(it)}
            val f=java.io.File(java.io.File(root,hash.take(2)).apply{mkdirs()},"$hash.json")
            f.writeBytes(payload)
            fun recover(tic:Long=123, digest:String="abc") = HunterTargetOutcomeReceipt.committedFromPrecommit(
                root,hash,tic,"CAMPAIGN","PAIR",digest)
            val a=recover()
            assertArrayEquals(a,recover())
            val terminal=JSONObject(a.toString(Charsets.UTF_8))
            assertEquals("CURSOR_COMMITTED",terminal.getString("event"))
            assertEquals(hash,terminal.getString("relatedPrecommitSha256"))
            assertEquals("hunter1|A_BELOW_THRESHOLD",terminal.getString("workerScientificDecision"))
            assertEquals("UNAVAILABLE_NOT_ESTIMATED",terminal.getString("fapStatus"))
            assertEquals("NOT_ASSERTED",terminal.getString("notificationDelivery"))
            assertArrayEquals(payload,f.readBytes())
            assertThrows(java.io.IOException::class.java){recover(tic=124)}
            assertThrows(java.io.IOException::class.java){recover(digest="changed")}
            f.appendText("corrupted")
            assertThrows(java.io.IOException::class.java){recover()}
            f.delete()
            assertThrows(java.io.IOException::class.java){recover()}
        } finally {root.deleteRecursively()}
    }

    @Test fun realApi35Tic15363900ReceiptIsPermanentRegression() {
        val resource="/hunter/tic15363900/android-api35-7a1dad9-outcome.json"
        val bytes=checkNotNull(javaClass.getResourceAsStream(resource)).use{it.readBytes()}
        val sha=java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
        assertEquals("d4a5004b7f926863cb3c1f43457fbb2f9f5a3246e5f18fcb9b65bf883c6989f2",sha)
        val r=JSONObject(bytes.toString(Charsets.UTF_8))
        assertEquals(15363900L,r.getLong("tic"))
        assertEquals("NO_RECORDED_EVENTS",r.getString("campaign"))
        assertEquals("SOUTH_9_12",r.getString("seedPair"))
        assertEquals("CURSOR_COMMITTED",r.getString("event"))
        assertEquals("7a1dad9a6c8437bca33b61371b2abea6af2f786c",
            r.getJSONObject("receiptWriterBuild").getString("source_exact_git_commit"))
        val plan=r.getJSONObject("selectedPlan")
        assertEquals(11278,plan.getInt("seedTargetCount"))
        val products=r.getJSONArray("verifiedProducts")
        assertEquals(2,products.length())
        assertEquals(setOf(10,11),(0 until products.length()).map{products.getJSONObject(it).getInt("sector")}.toSet())
        assertEquals(26533,(0 until products.length()).sumOf{products.getJSONObject(it).getInt("retainedCadences")})
        val grids=r.getJSONArray("completedGrids")
        assertEquals(3,grids.length())
        assertEquals(6884,(0 until grids.length()).sumOf{grids.getJSONObject(it).getInt("completedGridPoints")})
        for(i in 0 until grids.length()) {
            val g=grids.getJSONObject(i)
            assertTrue(g.getBoolean("executed"))
            assertEquals(g.getLong("requestedGridPoints"),g.getLong("completedGridPoints"))
            assertEquals(0,g.getInt("remainingGridPoints"))
        }
        assertEquals(0,r.getInt("savedAfterHistoryCount"))
        assertEquals("hunter1|A_BELOW_THRESHOLD",r.getString("workerScientificDecision"))
        assertEquals("NOT_PERFORMED",r.getString("nullAdjudication"))
        assertEquals("UNAVAILABLE_NOT_ESTIMATED",r.getString("fapStatus"))
    }

    @Test fun orderedReadbackRetainsScopeWithoutInventingZeroOrFamilyScore() {
        val key=ByteArray(32){it.toByte()}
        val keyHex=key.joinToString(""){"%02x".format(it)}
        fun grid(max:Double):JSONObject {
            val r=JSONObject().put("band","STANDARD").put("pass",1)
                .put("phaseBins",256).put("maxWidthBins",25)
                .put("minimumDays",.6).put("maximumDays",8.0).put("requestedGridPoints",4)
                .put("completedGridPoints",4).put("remainingGridPoints",0).put("executed",true)
            val scope=JSONObject().put("schema","HUNTER_EXECUTED_GRID_SCOPE_V1")
                .put("bindingStatus","PRODUCER_BOUND_SELECTED_EXECUTION_SCOPE_NOT_INDEPENDENTLY_RECONSTRUCTED")
                .put("discoveryGridInputSha256",keyHex).put("validationSeriesIdentitySha256","a".repeat(64))
                .put("targetInputIdentitySha256","b".repeat(64)).put("selectedProductPlanSha256","c".repeat(64))
                .put("appliedMaskSequenceSha256","d".repeat(64)).put("appliedMaskCount",0)
                .put("requestedGridPoints",4).put("band","STANDARD")
                .put("algorithmRevision","SINTESYS_BLS_256_PHASE_V1").put("pass",1)
                .put("phaseBins",256).put("maxWidthBins",25)
                .put("minimumPeriodBits",.6.toRawBits().toString()).put("maximumPeriodBits",8.0.toRawBits().toString())
                .put("residualDiscoveryCadences",100).put("residualValidationCadences",200)
            r.put("gridExecutionScope",scope).put("gridExecutionScopeSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(scope))
            return HunterTargetOutcomeReceipt.withCompletedBlsScore(r,key,2.0,max,
                "WEIGHTED_FLUX_ERR","NO_SIGNIFICANT_TRANSIT",100)
        }
        fun evidence(max:Double,ordinal:Int)=com.synthesis.engine.xilon.HunterFileSpectrum.CompletedOrderEvidence(
            4,"e".repeat(64),"f".repeat(64),"0".repeat(64),ordinal,max)
        val positive=HunterTargetOutcomeReceipt.withOrderedGridReadback(grid(.01),evidence(.01,2))
        val small=HunterTargetOutcomeReceipt.compactGrid(positive)
        val proof=small.getJSONObject("orderedScoreReadback")
        assertEquals(.01,proof.getDouble("observedPositiveGridMaximum"),0.0)
        assertEquals(4,proof.getInt("evaluatedOrdinals"))
        assertTrue(proof.isNull("completeSearchFamilyMaximum"))
        assertFalse(proof.getBoolean("calibrationEligible"))
        assertTrue(small.has("gridExecutionScopeSha256"))
        assertFalse(proof.getBoolean("independentRawReadbackAfterCursorDeletionAvailable"))
        // Independently parsed nested objects retain value semantics, not references.
        val reordered=JSONObject(small.toString())
        val originalScope=reordered.getJSONObject("gridExecutionScope")
        val reverseScope=JSONObject()
        originalScope.keys().asSequence().toList().reversed().forEach{reverseScope.put(it,originalScope.get(it))}
        reordered.put("gridExecutionScope",reverseScope)
        assertTrue(HunterTargetOutcomeReceipt.sameGridEvidenceFields(small,reordered))
        val changedDigest=JSONObject(reordered.toString())
        changedDigest.getJSONObject("orderedScoreReadback").put("ordinalScoreSha256","1".repeat(64))
        assertFalse(HunterTargetOutcomeReceipt.sameGridEvidenceFields(small,changedDigest))
        val falseZero=JSONObject(small.toString()).put("scoreEvidenceStatus","GRID_ZERO_CONVENTION_ESTIMABILITY_UNAVAILABLE")
        val falseZeroCounts=gridRecord(listOf(falseZero)).getJSONObject("observedBlsGridScoreEvidence")
        assertEquals(0,falseZeroCounts.getInt("recordedCompleteOrderGridCount"))
        assertEquals(0,falseZeroCounts.getInt("operationalTestedUnrankableZeroGridCount"))
        val rehashedWrongScope=JSONObject(small.toString())
        val wrongScope=rehashedWrongScope.getJSONObject("gridExecutionScope").put("pass",2)
        rehashedWrongScope.put("gridExecutionScopeSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(wrongScope))
        assertEquals(0,gridRecord(listOf(rehashedWrongScope)).getJSONObject("observedBlsGridScoreEvidence")
            .getInt("recordedCompleteOrderGridCount"))
        val explicitNull=JSONObject(reordered.toString()).put("selectedRankRoster",JSONObject.NULL)
        assertFalse(HunterTargetOutcomeReceipt.sameGridEvidenceFields(small,explicitNull))
        val zero=HunterTargetOutcomeReceipt.withOrderedGridReadback(grid(0.0),evidence(0.0,-1))
        assertTrue(zero.isNull("maximumBlsSignalResidue"))
        assertEquals("GRID_ZERO_CONVENTION_ESTIMABILITY_UNAVAILABLE",zero.getString("scoreEvidenceStatus"))
        assertEquals(0.0,zero.getJSONObject("orderedScoreReadback").getDouble("engineRawMaximumConvention"),0.0)
        assertTrue(zero.getJSONObject("orderedScoreReadback").isNull("observedPositiveGridMaximum"))
        val counts=gridRecord(listOf(zero)).getJSONObject("observedBlsGridScoreEvidence")
        assertEquals(0,counts.getInt("finiteScoredGridReceiptCount"))
        assertEquals(1,counts.getInt("recordedCompleteOrderGridCount"))
        assertEquals(1,counts.getInt("operationalTestedUnrankableZeroGridCount"))
        assertTrue(counts.isNull("completeSearchFamilyMaximum"))
        assertThrows(IllegalArgumentException::class.java) {
            HunterTargetOutcomeReceipt.withOrderedGridReadback(grid(.01),evidence(.02,2))
        }
        val changed=grid(.01)
        changed.getJSONObject("gridExecutionScope").put("pass",2)
        assertThrows(IllegalArgumentException::class.java) {
            HunterTargetOutcomeReceipt.withOrderedGridReadback(changed,evidence(.01,2))
        }
        val incomplete=grid(.01).put("executed",false).put("completedGridPoints",3).put("remainingGridPoints",1)
        assertThrows(IllegalArgumentException::class.java) {
            HunterTargetOutcomeReceipt.withOrderedGridReadback(incomplete,evidence(.01,2))
        }
        val periods=listOf(1.0,2.0,3.0)
        val exact=HunterResumableTransport.sha(periods.joinToString("\n"){it.toRawBits().toString()}.toByteArray(Charsets.UTF_8))
        assertEquals(exact,HunterTargetOutcomeReceipt.orderedRankPeriodsSha256(periods))
        assertNotEquals(exact,HunterTargetOutcomeReceipt.orderedRankPeriodsSha256(periods.reversed()))
    }

    @Test fun sealedUnrankableZeroRetainsOperationalBinaryNotRank(){
        val root=kotlin.io.path.createTempDirectory("binary-endpoint").toFile()
        try {
            val writer=JSONObject().put("source_git_state","CLEAN")
                .put("source_git_head","c".repeat(40)).put("source_exact_git_commit","c".repeat(40))
            val roster=HunterTargetOutcomeReceipt.rosterIdentity(listOf(123L),emptyList(),"input","INDEX_ROSTER",
                "PAIR","policy","revision",writer,root)
            fun row(lane:String, filename:String, digit:String, sector:Int)=JSONObject()
                .put("lane",lane).put("filename",filename).put("sha256",digit.repeat(64))
                .put("retainedCadences",5000).put("sector",sector)
                .put("photometricProvenance",JSONObject().put("requestedArchiveMission","TESS")
                    .put("fitsMissionIdentityStatus","TESS_PRIMARY_AND_LIGHTCURVE_HEADERS")
                    .put("missionCalibrationScope","TESS_ONLY_NOT_CROSS_MISSION_CALIBRATED"))
            val originalGrid=scoreGrid(1,0.0,0.0).put("phaseBins",256).put("maxWidthBins",25)
                .put("minimumDays",.6).put("maximumDays",8.0)
                .put("winnerPeriodDays",JSONObject.NULL).put("winnerEpochBtjd",JSONObject.NULL)
                .put("winnerDurationHours",JSONObject.NULL).put("winnerDepthPpm",JSONObject.NULL)
            val scope=JSONObject().put("schema","HUNTER_EXECUTED_GRID_SCOPE_V1")
                .put("bindingStatus","PRODUCER_BOUND_SELECTED_EXECUTION_SCOPE_NOT_INDEPENDENTLY_RECONSTRUCTED")
                .put("discoveryGridInputSha256",originalGrid.getString("spectrumIdentitySha256"))
                .put("validationSeriesIdentitySha256","a".repeat(64))
                .put("targetInputIdentitySha256","b".repeat(64)).put("selectedProductPlanSha256","c".repeat(64))
                .put("appliedMaskSequenceSha256","d".repeat(64)).put("appliedMaskCount",0)
                .put("requestedGridPoints",10).put("band","STANDARD")
                .put("algorithmRevision","SINTESYS_BLS_256_PHASE_V1").put("pass",1)
                .put("phaseBins",256).put("maxWidthBins",25)
                .put("minimumPeriodBits",.6.toRawBits().toString()).put("maximumPeriodBits",8.0.toRawBits().toString())
                .put("residualDiscoveryCadences",2100).put("residualValidationCadences",2100)
            originalGrid.put("gridExecutionScope",scope)
                .put("gridExecutionScopeSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(scope))
            val grid=HunterTargetOutcomeReceipt.withOrderedGridReadback(originalGrid,
                com.synthesis.engine.xilon.HunterFileSpectrum.CompletedOrderEvidence(
                    10,"e".repeat(64),"f".repeat(64),"0".repeat(64),-1,0.0))
            assertTrue(grid.isNull("maximumBlsSignalResidue"))
            val t=HunterTargetOutcomeReceipt.AnalysisTrace()
            t.note("MONO_SCREEN","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
            t.note("CAMPAIGN_PREFLIGHT","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
            for(lane in listOf("PHOTOMETRY_A","PHOTOMETRY_B"))
                t.note(lane,"RETURNED_ADMITTED_SERIES",JSONObject().put("cadences",5000),0)
            t.beginPass(1,false)
            t.grid(grid)
            for(lane in listOf("ASTROPY_REFIT","ALTERNATE_REFIT")){
                t.note(lane,"STARTED_OUTCOME_UNRESOLVED")
                t.note(lane,"RANKS_RETURNED",JSONObject().put("requested",2).put("returned",2).put("estimable",2).put("coveredRanks",2))
            }
            t.closePass("A_BELOW_THRESHOLD")
            val r=HunterTargetOutcomeReceipt.build(123,"INDEX_ROSTER","PAIR","input",writer,
                JSONObject().put("discoveryFiles",JSONArray(listOf("tess2026001000000-s0001-0000000000000123-0001-s_lc.fits")))
                    .put("validationFiles",JSONArray(listOf("tess2026002000000-s0002-0000000000000123-0001-s_lc.fits"))).put("operationalRosterIdentity",roster)
                    .put("eligibleRosterOrdinal",0).put("rosterRecordOrdinal",0L).put("eligibleRosterMemberTic",123L)
                    .put("adaptiveSelectionEnabled",false),
                JSONArray(listOf(row("FITS_A","tess2026001000000-s0001-0000000000000123-0001-s_lc.fits","a",1),row("FITS_B","tess2026002000000-s0002-0000000000000123-0001-s_lc.fits","b",2))),
                listOf(grid),null,"WORKER_RETURNED_PRECOMMIT","hunter1|A_BELOW_THRESHOLD",
                "hunter1|A_BELOW_THRESHOLD",0,0,0,null)
                .put("unpromotedEvidenceSha256",JSONArray()).put("analysisLaneTrace",t.snapshot())
                .put("preHistoryOperationalAlertEligibleCount",0)
            val ranks=JSONArray((1..2).map{i->JSONObject().put("rank",i).put("trialPeriodDays",i+0.5)
                .put("outcome","BOX_TESTED").put("box",JSONObject().put("periodDays",i+0.5)
                    .put("fixedBStatus","NOT_RECOVERED").put("coveredB",3).put("supportedB",0).put("B_controlCoverage",true)
                    .put("holdoutStatus","NOT_RECOVERED").put("holdoutCovered",3).put("holdoutSupported",0).put("hasControlCoverage",true)
                    .put("A_morphologyPass",true).put("B_morphologyPass",true))})
            val review=JSONObject().put("schema","SINTESYS_HUNTER_UNPROMOTED_V1")
                .put("seedPair","PAIR").put("analysisRevision","revision").put("tic",123)
                .put("campaign","INDEX_ROSTER").put("inputIdentity","input")
                .put("inputIdentitySha256",r.getString("inputIdentitySha256")).put("receiptWriterBuild",writer)
                .put("searchTermination","A_BELOW_THRESHOLD").put("completedGrids",JSONArray(listOf(grid)))
                .put("diagnostic",JSONObject().put("scope","SHADOW_ALTERNATES_NO_PROMOTION").put("pass",1)
                    .put("reason","DISCOVERY_GATE")
                    .put("discoveryProducts",JSONArray(listOf(row("FITS_A","tess2026001000000-s0001-0000000000000123-0001-s_lc.fits","a",1))))
                    .put("validationProducts",JSONArray(listOf(row("FITS_B","tess2026002000000-s0002-0000000000000123-0001-s_lc.fits","b",2))))
                    .put("alternateRankOutcomes",ranks).put("astropyBls",JSONObject().put("status","COMPLETE")
                        .put("requested",2).put("completedTrials",2).put("evaluated",2).put("trialOutcomes",ranks)))
            fun archive(reviewRow:JSONObject):java.io.File {
                val bytes=reviewRow.toString().toByteArray()
                val hash=java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
                return java.io.File(root,"${hash.take(2)}/$hash.json").also{it.parentFile!!.mkdirs();it.writeBytes(bytes)}
            }
            fun attachReview(target:JSONObject,file:java.io.File){
                target.put("unpromotedEvidenceSha256",JSONArray(listOf(file.nameWithoutExtension)))
                target.put("terminalFamilyEndpoint",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(
                    target,t.snapshot(),0,null,root))
            }
            val file=archive(review)
            attachReview(r,file)
            fun endpoint(row:JSONObject)=HunterTargetOutcomeReceipt.operationalBinaryEndpoint(row)
            val complete=endpoint(r)
            assertEquals(complete.getJSONArray("reasons").toString(),"COMPLETE_FIXED_OPERATIONAL_POLICY",complete.getString("status"))
            assertEquals(0,complete.getInt("binaryDecision"))
            assertFalse(complete.getBoolean("calibrationEligible"))
            assertTrue(complete.isNull("completeFamilyMaximum"))
            assertTrue(r.getJSONObject("observedBlsGridScoreEvidence").isNull("completeSearchFamilyMaximum"))
            assertEquals(0,r.getJSONObject("observedBlsGridScoreEvidence").getInt("finiteScoredGridReceiptCount"))
            val changed=JSONObject(r.toString())
            changed.getJSONArray("completedGrids").getJSONObject(0)
                .getJSONObject("orderedScoreReadback").put("ordinalScoreSha256","1".repeat(64))
            assertTrue(endpoint(changed).isNull("binaryDecision"))
        } finally {root.deleteRecursively()}
    }


    @Test fun terminalPrecommitRawGridCustodyReopensAfterCheckpointDeletionAndRejectsMissingBytes(){
        val root=kotlin.io.path.createTempDirectory("terminal-raw-grid-custody").toFile()
        try {
            val checkpoint=java.io.File(root,"checkpoint").apply{mkdirs()}
            val archiveRoot=java.io.File(root,"outcomes")
            val manifest=java.io.File(checkpoint,"score.spectrum")
            val key=ByteArray(32){1}
            val (seal,archive)=com.synthesis.engine.xilon.HunterFileSpectrum(manifest,key,10).use { spectrum ->
                repeat(10){spectrum.append(if(it==2||it==3).03 else .01)}
                spectrum.commit(10,com.synthesis.engine.xilon.TessFitsLightCurveEngine.BlsPeak(2,.03,0,1,.01))
                val proof=checkNotNull(spectrum.completedOrderEvidence())
                proof to spectrum.archiveCompletedOrder(archiveRoot,proof)
            }
            val grid=scoreGrid(1,8.0,.03).put("phaseBins",256).put("maxWidthBins",25)
                .put("minimumDays",.6).put("maximumDays",8.0)
            val scope=JSONObject().put("schema","HUNTER_EXECUTED_GRID_SCOPE_V1")
                .put("bindingStatus","PRODUCER_BOUND_SELECTED_EXECUTION_SCOPE_NOT_INDEPENDENTLY_RECONSTRUCTED")
                .put("discoveryGridInputSha256",grid.getString("spectrumIdentitySha256"))
                .put("validationSeriesIdentitySha256","a".repeat(64))
                .put("targetInputIdentitySha256","b".repeat(64)).put("selectedProductPlanSha256","c".repeat(64))
                .put("appliedMaskSequenceSha256","d".repeat(64)).put("appliedMaskCount",0)
                .put("requestedGridPoints",10).put("band","STANDARD")
                .put("algorithmRevision","SINTESYS_BLS_256_PHASE_V1").put("pass",1)
                .put("phaseBins",256).put("maxWidthBins",25)
                .put("minimumPeriodBits",.6.toRawBits().toString()).put("maximumPeriodBits",8.0.toRawBits().toString())
                .put("residualDiscoveryCadences",2100).put("residualValidationCadences",2100)
            grid.put("gridExecutionScope",scope)
                .put("gridExecutionScopeSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(scope))
            HunterTargetOutcomeReceipt.withOrderedGridReadback(grid,seal,archive)
            val receipt=grid.getJSONObject("orderedScoreReadback")
            assertEquals("INDEPENDENT_CONTENT_ADDRESSED_RAW_ARCHIVE_V1",receipt.getString("sourceBytesRetention"))
            assertTrue(receipt.getBoolean("independentRawReadbackAfterCursorDeletionAvailable"))
            assertTrue(receipt.isNull("completeSearchFamilyMaximum"))
            assertFalse(receipt.getBoolean("calibrationEligible"))
            val record=gridRecord(listOf(grid)).put("rawGridCustodyProtocol","HUNTER_BLS_RETAINED_RAW_V1")
            assertEquals(1,HunterTargetOutcomeReceipt.verifyDurableGridCustody(archiveRoot,record))
            val pre=HunterSignalHistory.persistUnpromoted(archiveRoot,record.toString().toByteArray(Charsets.UTF_8))
            assertTrue(checkpoint.deleteRecursively())
            val committed=JSONObject(HunterTargetOutcomeReceipt.committedFromPrecommit(
                archiveRoot,pre,123,"CAMPAIGN","PAIR","abc").toString(Charsets.UTF_8))
            assertEquals("CURSOR_COMMITTED",committed.getString("event"))
            assertEquals(pre,committed.getString("relatedPrecommitSha256"))
            assertEquals(1,HunterTargetOutcomeReceipt.verifyDurableGridCustody(archiveRoot,committed))
            val bad=JSONObject(record.toString())
            bad.getJSONArray("completedGrids").getJSONObject(0).getJSONObject("orderedScoreReadback")
                .getJSONObject("rawArchive").put("bytes",archive.bytes+1)
            assertThrows(java.io.IOException::class.java){
                HunterTargetOutcomeReceipt.verifyDurableGridCustody(archiveRoot,bad)
            }
            val archived=archiveRoot.walkTopDown().single{it.name.endsWith(".bin")}
            assertTrue(archived.delete())
            assertThrows(java.io.IOException::class.java){
                HunterTargetOutcomeReceipt.committedFromPrecommit(archiveRoot,pre,123,"CAMPAIGN","PAIR","abc")
            }
            // A historical producer-only receipt must never become raw custody.
            val legacy=JSONObject(record.toString())
            legacy.remove("rawGridCustodyProtocol")
            assertThrows(java.io.IOException::class.java){
                HunterTargetOutcomeReceipt.verifyDurableGridCustody(archiveRoot,legacy)
            }
        }finally{root.deleteRecursively()}
    }

    @Test fun cadencePreimageDigestsPreserveOrderOptionalCadenceIdsAndCancellation() {
        val t=doubleArrayOf(1.0,2.0,3.0)
        val ids=longArrayOf(100,101,103)
        val raw=java.io.ByteArrayOutputStream()
        java.io.DataOutputStream(raw).use{out->
            out.writeUTF("HUNTER_CADENCE_IDENTITY_ORDER_V1")
            out.writeInt(3);out.writeBoolean(true)
            repeat(3){i->out.writeLong(t[i].toRawBits());out.writeLong(ids[i])}
        }
        val expected=HunterResumableTransport.sha(raw.toByteArray())
        assertEquals(expected,HunterTargetOutcomeReceipt.cadenceOrderSha256(t,ids))
        assertNotEquals(expected,HunterTargetOutcomeReceipt.cadenceOrderSha256(t,null))
        assertNotEquals(expected,HunterTargetOutcomeReceipt.cadenceOrderSha256(t.reversedArray(),ids.reversedArray()))
        val retained=t.map{com.synthesis.engine.xilon.RawFitsCadence(it,1.0,0.0,.01)}
        assertEquals(HunterTargetOutcomeReceipt.cadenceOrderSha256(t,null),HunterTargetOutcomeReceipt.cadenceOrderSha256(retained))
        assertThrows(IllegalArgumentException::class.java){
            HunterTargetOutcomeReceipt.cadenceOrderSha256(t,longArrayOf(100))
        }
        assertThrows(java.util.concurrent.CancellationException::class.java){
            HunterTargetOutcomeReceipt.cadenceOrderSha256(t,ids){throw java.util.concurrent.CancellationException()}
        }
    }

    /** Explicit synthetic receipt metadata fixture, not real FITS or a
     * claim of an independently verified photometric preimage. */
    private fun metadataPreimageFixture():Triple<JSONObject,JSONObject,JSONObject> {
        val tic=123L
        fun filename(sector:Int)="tess2026001000000-s%04d-0000000000000123-0001-s_lc.fits".format(java.util.Locale.ROOT,sector)
        val a=filename(1);val extra=filename(2);val b=filename(3)
        val standard=listOf(a,extra,b).sorted()
        val space=com.synthesis.engine.xilon.HunterChronologicalSpace.fromFilenamePreimage(tic,standard,emptyList())
        val pair=com.synthesis.engine.xilon.HunterPair(
            com.synthesis.engine.xilon.HunterProduct(tic,1,a),com.synthesis.engine.xilon.HunterProduct(tic,3,b))
        val ordinal=checkNotNull(space.ordinalOf(pair))
        val coverage=com.synthesis.engine.xilon.HunterSurveyCoverage.planGridCoverage(space.count,ordinal,2)
        fun product(name:String,sector:Int,lane:String,digit:String,retained:Int)=JSONObject()
            .put("lane",lane).put("filename",name).put("sector",sector).put("sha256",digit.repeat(64))
            .put("retainedCadences",retained).put("photometricProvenance",JSONObject()
                .put("requestedArchiveMission","TESS").put("missionCalibrationScope","TESS_ONLY_NOT_CROSS_MISSION_CALIBRATED")
                .put("fitsMissionIdentityStatus","TESS_PRIMARY_AND_LIGHTCURVE_HEADERS")
                .put("excludedErrorRows",0).put("admittedRowsBeforeDetrend",retained)
                .put("cadenceIdentityEvidence",JSONObject()
                    .put("schema","HUNTER_CADENCE_IDENTITY_PRODUCER_DIGESTS_V1")
                    .put("scope","PARSER_SURVIVORS_MEASURED_ROWS_AND_RETAINED_TIME_ORDER_NOT_RAW_FITS_ROW_MASK")
                    .put("parserCadenceNumbersPresent",true).put("measuredCadenceNumbersPresent",true)
                    .put("parserSurvivorCount",retained).put("measuredAdmittedCount",retained)
                    .put("retainedDetrendedCount",retained).put("parserSurvivorOrderSha256","4".repeat(64))
                    .put("measuredAdmittedOrderSha256","5".repeat(64)).put("retainedDetrendedTimeOrderSha256","6".repeat(64))
                    .put("originalFitsRowOrdinalPreimage",JSONObject.NULL)))
        val pa=product(a,1,"FITS_A","a",100);val pb=product(b,3,"FITS_B","b",120)
        // Actual outer product order, not verified FITS bytes.
        fun identity(p:JSONObject)=JSONObject().put("sector",p.getInt("sector"))
            .put("filename",p.getString("filename")).put("sha256",p.getString("sha256"))
        val productScope=JSONObject().put("scope","SELECTED_AB_PRODUCTS_IN_EXECUTION_ORDER_V1")
            .put("tic",tic).put("campaign","INDEX_ROSTER").put("seedPair","PAIR")
            .put("discoveryProducts",JSONArray(listOf(identity(pa)))).put("validationProducts",JSONArray(listOf(identity(pb))))
        val productSha=HunterTargetOutcomeReceipt.canonicalEvidenceSha256(productScope)
        val mask=JSONObject().put("periodDays",2.0).put("epochBtjd",30.0).put("durationHours",2.0)
        val maskBits=JSONObject().put("tic",tic).put("periodBits",2.0.toRawBits().toString())
            .put("epochBits",30.0.toRawBits().toString()).put("durationHoursBits",2.0.toRawBits().toString())
        fun grid(pass:Int,remainA:Int,remainB:Int,masks:JSONArray):JSONObject {
            val key=ByteArray(32){pass.toByte()}
            val keyHex=key.joinToString(""){"%02x".format(it)}
            val scope=JSONObject().put("schema","HUNTER_EXECUTED_GRID_SCOPE_V1")
                .put("bindingStatus","PRODUCER_BOUND_SELECTED_EXECUTION_SCOPE_NOT_INDEPENDENTLY_RECONSTRUCTED")
                .put("tic",tic).put("campaign","INDEX_ROSTER").put("seedPair","PAIR")
                .put("targetInputIdentitySha256",HunterResumableTransport.sha("input".toByteArray()))
                .put("selectedProductPlanSha256",productSha).put("appliedMaskCount",masks.length())
                .put("appliedMaskSequenceSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(masks))
                .put("pass",pass).put("band","STANDARD").put("algorithmRevision","SINTESYS_BLS_256_PHASE_V1")
                .put("phaseBins",256).put("maxWidthBins",25).put("minimumPeriodBits",.6.toRawBits().toString())
                .put("maximumPeriodBits",8.0.toRawBits().toString()).put("requestedGridPoints",4)
                .put("residualDiscoveryCadences",remainA).put("residualValidationCadences",remainB)
                .put("discoveryGridInputSha256",keyHex).put("validationSeriesIdentitySha256","c".repeat(64))
                .put("residualDiscoveryCadenceOrderSha256","1".repeat(64))
                .put("residualValidationCadenceOrderSha256","2".repeat(64))
                .put("residualCadencePreimageStatus","PRODUCER_ORDER_DIGESTS_ONLY_ORIGINAL_ROW_BYTES_UNAVAILABLE")
            val base=JSONObject().put("band","STANDARD").put("pass",pass).put("phaseBins",256).put("maxWidthBins",25)
                .put("minimumDays",.6).put("maximumDays",8.0).put("requestedGridPoints",4)
                .put("completedGridPoints",4).put("remainingGridPoints",0).put("executed",true)
                .put("gridExecutionScope",scope).put("gridExecutionScopeSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(scope))
            val scored=HunterTargetOutcomeReceipt.withCompletedBlsScore(base,key,2.0,.01,
                "WEIGHTED_FLUX_ERR","NO_SIGNIFICANT_TRANSIT",remainA)
            return HunterTargetOutcomeReceipt.withOrderedGridReadback(scored,
                com.synthesis.engine.xilon.HunterFileSpectrum.CompletedOrderEvidence(
                    4,"d".repeat(64),"e".repeat(64),"f".repeat(64),1,.01))
        }
        val g1=grid(1,100,120,JSONArray())
        val g2=grid(2,90,110,JSONArray(listOf(maskBits)))
        val trace=HunterTargetOutcomeReceipt.AnalysisTrace()
        trace.note("PHOTOMETRY_A","RETURNED_ADMITTED_SERIES",JSONObject().put("cadences",100),0)
        trace.note("PHOTOMETRY_B","RETURNED_ADMITTED_SERIES",JSONObject().put("cadences",120),0)
        trace.beginPass(1,false);trace.grid(g1)
        trace.note("RESIDUAL_CONTINUATION","MASK_DATA_POLICY_EVALUATED",JSONObject().put("gateA","WITHIN")
            .put("gateB","WITHIN").put("remainingA",90).put("remainingB",110)
            .put("mask",mask).put("maskBits",maskBits))
        trace.closePass("RESIDUAL_MASK_POLICY_WITHIN",true)
        trace.beginPass(2,false);trace.grid(g2);trace.closePass("A_BELOW_THRESHOLD")
        val plan=JSONObject().put("discoveryFiles",JSONArray(listOf(a))).put("validationFiles",JSONArray(listOf(b)))
            .put("adaptiveSelectionEnabled",true)
        val record=HunterTargetOutcomeReceipt.build(tic,"INDEX_ROSTER","PAIR","input",JSONObject(),plan,
            JSONArray(listOf(pa,pb)),listOf(g1,g2),null,"WORKER_RETURNED_PRECOMMIT",
            "hunter1|A_BELOW_THRESHOLD",null,0,0,0,null).put("analysisLaneTrace",trace.snapshot())
        val adaptive=JSONObject().put("discoveryFiles",JSONArray(listOf(a))).put("validationFiles",JSONArray(listOf(b)))
            .put("discoverySectors",JSONArray(listOf(1))).put("validationSectors",JSONArray(listOf(3)))
            .put("selectedPlanCompletedGridCount",2)
            .put("chronologicalMetadataSpace",JSONObject()
                .put("policy",com.synthesis.engine.xilon.HunterChronologicalSpace.POLICY)
                .put("scope","METADATA_ONLY_NOT_OBSERVED_OR_SCORED")
                .put("metadataFilenamePreimage",JSONObject().put("schema","HUNTER_CHRONOLOGICAL_FILENAME_PREIMAGE_V1")
                    .put("scope","EXACT_DISTINCT_SORTED_METADATA_INPUTS_NOT_OBSERVATIONS")
                    .put("standardFilenames",JSONArray(standard)).put("fastFilenames",JSONArray()))
                .put("identitySha256",space.identity).put("sectorCount",space.sectorCount)
                .put("distinctCadenceProducts",space.productCount).put("ambiguousCadenceSlotsNotSelected",space.ambiguousCadenceSlots)
                .put("clockOrCampaignProductsNotSelected",space.excludedCampaignProducts)
                .put("plansDecimal",space.count.toString()).put("currentProductionPlanOrdinalDecimal",ordinal.toString())
                .put("plansWithAtLeastOneCompletedGridInThisAttempt",coverage.completedMetadataPlans)
                .put("plansWithoutACompletedGridInThisAttemptDecimal",coverage.metadataPlansWithoutFullGrid.toString()))
        return Triple(record,trace.snapshot(),adaptive)
    }

    @Test fun reconstructsProductMaskAndAdaptiveOrdinalMetadataButNotOriginalRows() {
        val (record,trace,adaptive)=metadataPreimageFixture()
        fun verify(r:JSONObject=record,t:JSONObject=trace,p:JSONObject=adaptive)=
            HunterTargetOutcomeReceipt.gridInputMetadataPreimage(r,t,p)
        val result=verify()
        assertEquals("OUTER_METADATA_PREIMAGES_MATCHED_NOT_PHOTOMETRIC_PREIMAGE",result.getString("status"))
        assertEquals(2,result.getInt("matchedGridMetadataCount"))
        assertEquals("ADAPTIVE_SELECTED_METADATA_ORDINAL_RECONSTRUCTED",result.getJSONObject("adaptiveMetadataPreimage").getString("status"))
        assertTrue(result.isNull("independentRawFitsPreimage"))
        assertTrue(result.isNull("independentResidualCadenceAndFluxPreimage"))
        assertTrue(result.isNull("completeSearchFamilyMaximum"))
        assertFalse(result.getBoolean("calibrationEligible"))
        val changed=JSONObject(record.toString())
        changed.getJSONArray("verifiedProducts").getJSONObject(0).put("sha256","7".repeat(64))
        assertEquals(0,verify(r=changed).getInt("matchedGridMetadataCount"))
        val badMask=JSONObject(trace.toString())
        val lanes=badMask.getJSONArray("lanes")
        for(i in 0 until lanes.length()){
            val lane=lanes.getJSONObject(i)
            if(lane.optInt("pass")==1&&lane.optString("lane")=="RESIDUAL_CONTINUATION")
                lane.getJSONObject("detail").getJSONObject("maskBits").put("periodBits",3.0.toRawBits().toString())
        }
        assertEquals(1,verify(t=badMask).getInt("matchedGridMetadataCount"))
        // Tamper both decoded mask and exact raw bits, then rehash the grid
        // producer scope. Original transition commitment must still reject.
        val collusiveTrace=JSONObject(trace.toString())
        val collusiveLanes=collusiveTrace.getJSONArray("lanes")
        var newBits:JSONObject?=null
        for(i in 0 until collusiveLanes.length()){
            val lane=collusiveLanes.getJSONObject(i)
            if(lane.optInt("pass")==1&&lane.optString("lane")=="RESIDUAL_CONTINUATION"){
                val detail=lane.getJSONObject("detail")
                detail.getJSONObject("mask").put("periodDays",3.0)
                newBits=detail.getJSONObject("maskBits").put("periodBits",3.0.toRawBits().toString())
            }
        }
        val collusiveRecord=JSONObject(record.toString())
        val second=collusiveRecord.getJSONArray("completedGrids").getJSONObject(1)
        val secondScope=second.getJSONObject("gridExecutionScope")
        secondScope.put("appliedMaskSequenceSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(
            JSONArray(listOf(checkNotNull(newBits)))))
        second.put("gridExecutionScopeSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(secondScope))
        assertEquals(1,verify(r=collusiveRecord,t=collusiveTrace).getInt("matchedGridMetadataCount"))
        val badAdaptive=JSONObject(adaptive.toString())
        badAdaptive.getJSONObject("chronologicalMetadataSpace").getJSONObject("metadataFilenamePreimage")
            .getJSONArray("standardFilenames").remove(1)
        assertEquals("ADAPTIVE_METADATA_SPACE_MISMATCH",verify(p=badAdaptive)
            .getJSONObject("adaptiveMetadataPreimage").getString("status"))
        val badOrdinal=JSONObject(adaptive.toString())
        val badSpace=badOrdinal.getJSONObject("chronologicalMetadataSpace")
        val n=java.math.BigInteger(badSpace.getString("plansDecimal"))
        val oldOrdinal=java.math.BigInteger(badSpace.getString("currentProductionPlanOrdinalDecimal"))
        badSpace.put("currentProductionPlanOrdinalDecimal",oldOrdinal.add(java.math.BigInteger.ONE).mod(n).toString())
        assertEquals("ADAPTIVE_SELECTED_PLAN_SCOPE_MISMATCH",verify(p=badOrdinal)
            .getJSONObject("adaptiveMetadataPreimage").getString("status"))
        val noInventory=JSONObject(adaptive.toString())
        noInventory.getJSONObject("chronologicalMetadataSpace").remove("metadataFilenamePreimage")
        assertEquals("ADAPTIVE_FILENAME_PREIMAGE_NOT_RETAINED",verify(p=noInventory)
            .getJSONObject("adaptiveMetadataPreimage").getString("status"))
        val endpoint=HunterTargetOutcomeReceipt.terminalFamilyEndpoint(record,trace,0,adaptive)
        assertTrue(endpoint.isNull("completeFamilyMaximum"))
        assertFalse(endpoint.getBoolean("calibrationEligible"))
        record.put("preHistoryOperationalAlertEligibleCount",0)
        record.put("terminalFamilyEndpoint",endpoint)
        assertTrue(HunterTargetOutcomeReceipt.validTerminalEndpointForExport(record))
        endpoint.getJSONObject("gridInputMetadataPreimageBinding").put("matchedGridMetadataCount",99)
        assertFalse(HunterTargetOutcomeReceipt.validTerminalEndpointForExport(record))
    }

    @Test fun descriptiveTerminalObservationBindsOriginalCountAndAvailability() {
        val (record,trace,adaptive)=metadataPreimageFixture()
        // One retained candidate can be a known catalogue signal, not an
        // alert. This mirrors the public TCE-redetection receipt structure.
        record.put("workerCandidateCountBeforeHistory",1)
            .put("preHistoryOperationalAlertEligibleCount",0)
        val endpoint=HunterTargetOutcomeReceipt.terminalFamilyEndpoint(record,trace,0,adaptive)
        record.put("terminalFamilyEndpoint",endpoint)
        assertEquals(0,endpoint.getInt("operationalAlertEligibleBeforeHistoryCount"))
        assertTrue(HunterTargetOutcomeReceipt.validTerminalEndpointForExport(record))
        fun changed(edit:(JSONObject,JSONObject)->Unit):JSONObject {
            val r=JSONObject(record.toString())
            edit(r,r.getJSONObject("terminalFamilyEndpoint"))
            return r
        }
        val forgedAlert=changed{_,e->e.put("operationalAlertEligibleBeforeHistoryCount",1)
            .put("operationalAlertEligibleBeforeHistory",true)
            .put("operationalObservationStatus","WORKER_REVIEW_ALERT_ELIGIBLE_BEFORE_HISTORY")}
        assertFalse(HunterTargetOutcomeReceipt.validTerminalEndpointForExport(forgedAlert))
        assertFalse(HunterTargetOutcomeReceipt.validTerminalEndpointForExport(changed{_,e->
            e.put("operationalObservationStatus","OBSERVED_FIXED_B_NONPROMOTION_NOT_FULL_FAMILY_NEGATIVE")}))
        assertFalse(HunterTargetOutcomeReceipt.validTerminalEndpointForExport(changed{_,e->
            e.put("operationalAlertEligibleBeforeHistoryCount",JSONObject.NULL)
                .put("operationalAlertEligibleBeforeHistory",JSONObject.NULL)
                .put("operationalObservationStatus","UNAVAILABLE_OR_OUT_OF_SCOPE")}))
        assertFalse(HunterTargetOutcomeReceipt.validTerminalEndpointForExport(changed{r,_->
            r.put("preHistoryOperationalAlertEligibleCount",JSONObject.NULL)}))
        assertFalse(HunterTargetOutcomeReceipt.validTerminalEndpointForExport(changed{r,_->
            r.remove("preHistoryOperationalAlertEligibleCount")}))
        assertFalse(HunterTargetOutcomeReceipt.validTerminalEndpointForExport(changed{r,_->
            r.put("preHistoryOperationalAlertEligibleCount","0")}))
        val missing=JSONObject(record.toString()).put("preHistoryOperationalAlertEligibleCount",JSONObject.NULL)
        missing.put("terminalFamilyEndpoint",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(missing,trace,null,adaptive))
        assertTrue(missing.getJSONObject("terminalFamilyEndpoint").isNull("operationalAlertEligibleBeforeHistoryCount"))
        assertTrue(HunterTargetOutcomeReceipt.validTerminalEndpointForExport(missing))
        val fabricatedZero=JSONObject(missing.toString())
        fabricatedZero.getJSONObject("terminalFamilyEndpoint").put("operationalAlertEligibleBeforeHistoryCount",0)
            .put("operationalAlertEligibleBeforeHistory",false)
        assertFalse(HunterTargetOutcomeReceipt.validTerminalEndpointForExport(fabricatedZero))
    }

    @Test fun reconstructsReturnedSelectedRankOrdinalsAndSealedPayloadsWithoutSearching() {
        val (record,_,_)=metadataPreimageFixture()
        val grid=record.getJSONArray("completedGrids").getJSONObject(0)
        val scope=grid.getJSONObject("gridExecutionScope")
        val order=grid.getJSONObject("orderedScoreReadback").getString("ordinalScoreSha256")
        fun roster(periods:List<Double>):Pair<JSONArray,JSONObject>{
            val digest=HunterTargetOutcomeReceipt.orderedRankPeriodsSha256(periods)
            val keyHex=grid.getString("spectrumIdentitySha256")
            val gridHash=HunterResumableTransport.sha(ByteArray(32){keyHex.substring(it*2,it*2+2).toInt(16).toByte()})
            val planId=HunterResumableTransport.sha(buildString{
                append("HUNTER_SHADOW_REVIEW_V2\n");append(gridHash.length).append(':').append(gridHash).append('\n')
                append(1).append('\n').append("ASTROPY_NATIVE_REVIEW").append('\n')
                periods.forEach{append(it.toRawBits()).append('\n')}
            }.toByteArray())
            val validation=scope.getString("validationSeriesIdentitySha256")
            val journal=HunterResumableTransport.sha(
                "HUNTER_A_SEALED_REVIEW_V3\n$planId\n$validation\nASTROPY_FIXED_LOGLIKELIHOOD_V1".toByteArray())
            grid.put("selectedRankRoster",JSONObject()
                .put("scope","A_NOMINATIONS_ONLY_NOT_EXECUTION_OR_INDEPENDENT_SEARCH")
                .put("nativeRequestedRanks",periods.size).put("nativeOrderedPeriodBitsSha256",digest))
            val rows=JSONArray(periods.mapIndexed{i,p->
                val score=nativeRankNomination(com.synthesis.engine.xilon.AstropyBls.Fit(p,.25,.012,.0003,.05,21.0,10.0))
                val payload=JSONObject().put("revision","HUNTER_A_SEALED_REVIEW_V3").put("identity",journal)
                    .put("stage","A").put("rank",i+1).put("periodBits",p.toRawBits().toString())
                    .put("row",score).toString()
                JSONObject().put("rank",i+1).put("trialPeriodDays",p).put("rankJournalIdentitySha256",journal)
                    .put("aSealPayload",payload).put("aSealSha256",HunterResumableTransport.sha(payload.toByteArray()))
                    .put("discoveryScore",score)
            })
            val summary=JSONObject().put("lane","ASTROPY_FIXED_LOGLIKELIHOOD_V1")
                .put("scope","SELECTED_A_RANKS_ONLY_NOT_FULL_SEARCH_FAMILY").put("calibrationEligible",false)
                .put("completeSearchFamilyMaximum",JSONObject.NULL).put("retainedASealsInReturnedRanks",periods.size)
                .put("requestedRanks",periods.size).put("returnedRanks",periods.size)
                .put("orderedRequestedPeriodBitsSha256",digest)
                .put("originGridInputSha256",grid.getString("spectrumIdentitySha256"))
                .put("originGridExecutionScopeSha256",grid.getString("gridExecutionScopeSha256"))
                .put("originGridOrdinalScoreSha256",order).put("rankJournalIdentitySha256",journal)
                .put("discoveryRankPlanIdentitySha256",planId)
                .put("validationSeriesIdentitySha256",scope.getString("validationSeriesIdentitySha256"))
            return rows to summary
        }
        val (rows,summary)=roster(listOf(8.0,.6))
        val checked=HunterTargetOutcomeReceipt.selectedRankPreimage(grid,rows,summary,true)
        assertEquals("RETURNED_SELECTED_RANK_PREIMAGE_AND_A_SEALS_RECONSTRUCTED",checked.getString("status"))
        val raw=java.io.ByteArrayOutputStream()
        java.io.DataOutputStream(raw).use{out->
            out.write("HUNTER_SELECTED_RANK_GRID_ORDINALS_V1\n".toByteArray())
            out.write(grid.getString("spectrumIdentitySha256").toByteArray(Charsets.US_ASCII))
            out.writeInt(0);out.writeLong(8.0.toRawBits());out.writeInt(3);out.writeLong(.6.toRawBits())
        }
        assertEquals(HunterResumableTransport.sha(raw.toByteArray()),checked.getString("selectedGridOrdinalAndPeriodBitsSha256"))
        assertFalse(checked.getBoolean("rawPhotometryPreimageVerified"))
        val bad=JSONArray(rows.toString());bad.getJSONObject(0).put("aSealPayload","tampered")
        assertEquals("SELECTED_RANK_A_SEAL_DIGEST_MISMATCH",HunterTargetOutcomeReceipt.selectedRankPreimage(grid,bad,summary,true).getString("status"))
        val wrongScope=JSONObject(summary.toString()).put("scope","FULL_FAMILY")
        assertEquals("SELECTED_RANK_RECEIPT_SCOPE_OR_COUNT_MISMATCH",
            HunterTargetOutcomeReceipt.selectedRankPreimage(grid,rows,wrongScope,true).getString("status"))
        val badJournal=JSONObject(summary.toString()).put("discoveryRankPlanIdentitySha256","8".repeat(64))
        assertEquals("SELECTED_RANK_JOURNAL_PREIMAGE_MISMATCH",
            HunterTargetOutcomeReceipt.selectedRankPreimage(grid,rows,badJournal,true).getString("status"))
        assertEquals("SELECTED_RANK_RECEIPTS_UNAVAILABLE_OR_NOT_RUN",
            HunterTargetOutcomeReceipt.selectedRankPreimage(grid,null,summary,true).getString("status"))
        val (offGrid,offSummary)=roster(listOf(1.0,.6))
        assertEquals("SELECTED_RANK_PERIOD_NOT_UNIQUE_OR_NOT_ON_EXECUTED_GRID",
            HunterTargetOutcomeReceipt.selectedRankPreimage(grid,offGrid,offSummary,true).getString("status"))
    }



    @Test fun researchCaptureRetainsOriginalBytesAndFailsClosedOnMissingOrCorruptCustody(){
        val tmp=kotlin.io.path.createTempDirectory("research-capture").toFile()
        try {
            val source=java.io.File(tmp,"input.fits")
            val payload=ByteArray(97){it.toByte()}
            source.writeBytes(payload)
            val sha=java.security.MessageDigest.getInstance("SHA-256").digest(payload)
                .joinToString(""){"%02x".format(it)}
            fun capture(name:String,cap:Long=4096)=HunterResearchCustodyCapture(42L,java.io.File(tmp,name),cap)
            val ignored=capture("ignored")
            ignored.requireAppPrivateRoot(tmp)
            assertTrue(ignored.acceptsOnlyRemainingFrame(listOf(10L,42L),10L))
            assertFalse(ignored.acceptsOnlyRemainingFrame(listOf(41L,42L),10L))
            assertFalse(ignored.acceptsOnlyRemainingFrame(listOf(42L,43L),10L))
            assertFalse(ignored.acceptsOnlyRemainingFrame(listOf(42L),42L))
            assertThrows(IllegalArgumentException::class.java){ignored.requireAppPrivateRoot(java.io.File(tmp,"other"))}
            ignored.captureFits(43L,"target.fits",sha,payload.size.toLong(),source)
            assertFalse(java.io.File(tmp,"ignored/fits").exists())
            val good=capture("good")
            good.captureFits(42L,"target.fits",sha,payload.size.toLong(),source)
            good.captureFits(42L,"target.fits",sha,payload.size.toLong(),source)
            val retained=java.io.File(tmp,"good/fits/$sha.fits")
            assertArrayEquals(payload,retained.readBytes())
            assertNull(good.failure)
            assertTrue(source.delete())
            assertArrayEquals(payload,retained.readBytes())
            val missing=capture("missing")
            missing.captureFits(42L,"target.fits",sha,payload.size.toLong(),source)
            assertEquals("FITS_CUSTODY_FAILED",missing.failure)
            assertFalse(java.io.File(tmp,"missing/manifest.json").exists())
            source.writeBytes(payload)
            val cap=capture("cap",96)
            cap.captureFits(42L,"target.fits",sha,payload.size.toLong(),source)
            assertEquals("FITS_CUSTODY_FAILED",cap.failure)
            assertFalse(java.io.File(tmp,"cap/manifest.json").exists())
            retained.writeBytes(ByteArray(97))
            good.captureFits(42L,"target.fits",sha,payload.size.toLong(),source)
            assertEquals("FITS_CUSTODY_FAILED",good.failure)
            assertFalse(java.io.File(tmp,"good/manifest.json").exists())
            val conflict=capture("conflict")
            conflict.captureFits(42L,"target.fits",sha,payload.size.toLong(),source)
            conflict.captureFits(42L,"target.fits","a".repeat(64),payload.size.toLong(),source)
            assertEquals("FITS_CUSTODY_FAILED",conflict.failure)
            val partial=capture("partial")
            assertThrows(java.io.IOException::class.java){
                partial.captureTerminal(JSONObject().put("tic",42L).put("event","WORKER_RETURNED_PRECOMMIT")
                    .toString().toByteArray(),tmp,tmp)
            }
            assertEquals("TERMINAL_CUSTODY_FAILED",partial.failure)
            assertFalse(java.io.File(tmp,"partial/manifest.json").exists())
            val noGrid=capture("no-grid")
            assertThrows(java.io.IOException::class.java){
                noGrid.captureTerminal(JSONObject().put("tic",42L).put("event","CURSOR_COMMITTED")
                    .put("relatedPrecommitSha256","a".repeat(64))
                    .put("pendingGrid",JSONObject.NULL).toString().toByteArray(),tmp,tmp)
            }
            assertEquals("TERMINAL_CUSTODY_FAILED",noGrid.failure)
            assertFalse(java.io.File(tmp,"no-grid/manifest.json").exists())
        } finally { tmp.deleteRecursively() }
    }

    @Test fun researchCapturePublishesOnlyExactLinkedSyntheticByteCustody(){
        val tmp=kotlin.io.path.createTempDirectory("research-capture-complete").toFile()
        try {
            val outcomes=java.io.File(tmp,"outcomes").apply{mkdirs()}
            val checkpoint=java.io.File(tmp,"checkpoint").apply{mkdirs()}
            val key=ByteArray(32){7}
            fun sha(bytes:ByteArray)=java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
                .joinToString(""){"%02x".format(it)}
            val keyHex=key.joinToString(""){"%02x".format(it)}
            val (seal,archive,status)=com.synthesis.engine.xilon.HunterFileSpectrum(
                java.io.File(checkpoint,"score.spectrum"),key,10).use{spectrum->
                spectrum.enableWindowCountJournal()
                repeat(10){i->spectrum.appendWindowCounts(if(i==2).03 else 0.0,2,0,false)}
                spectrum.commit(10,com.synthesis.engine.xilon.TessFitsLightCurveEngine.BlsPeak(2,.03,0,1,.01))
                val ordered=checkNotNull(spectrum.completedOrderEvidence())
                val status=checkNotNull(spectrum.completedWindowCountEvidence())
                val stored=spectrum.archiveCompletedOrder(outcomes,ordered)
                spectrum.archiveCompletedWindowCounts(outcomes,ordered,stored,status)
                Triple(ordered,stored,status)
            }
            val grid=completeGrid("STANDARD",1).put("phaseBins",256).put("maxWidthBins",25)
                .put("minimumDays",.6).put("maximumDays",8.0)
            val scope=JSONObject().put("schema","HUNTER_EXECUTED_GRID_SCOPE_V1")
                .put("bindingStatus","PRODUCER_BOUND_SELECTED_EXECUTION_SCOPE_NOT_INDEPENDENTLY_RECONSTRUCTED")
                .put("discoveryGridInputSha256",keyHex).put("validationSeriesIdentitySha256","a".repeat(64))
                .put("targetInputIdentitySha256","b".repeat(64)).put("selectedProductPlanSha256","c".repeat(64))
                .put("appliedMaskSequenceSha256","d".repeat(64)).put("appliedMaskCount",0)
                .put("requestedGridPoints",10).put("band","STANDARD")
                .put("algorithmRevision","SINTESYS_BLS_256_PHASE_V1").put("pass",1)
                .put("phaseBins",256).put("maxWidthBins",25)
                .put("minimumPeriodBits",.6.toRawBits().toString()).put("maximumPeriodBits",8.0.toRawBits().toString())
                .put("residualDiscoveryCadences",2100).put("residualValidationCadences",2100)
            grid.put("gridExecutionScope",scope).put("gridExecutionScopeSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(scope))
            HunterTargetOutcomeReceipt.withCompletedBlsScore(grid,key,2.0,.03,"WEIGHTED_FLUX_ERR","NO_SIGNIFICANT_TRANSIT",2100)
            HunterTargetOutcomeReceipt.withOrderedGridReadback(grid,seal,archive)
            val desc=com.synthesis.engine.xilon.HunterFileSpectrum.windowStatusArchiveDescriptor(seal,status)
            HunterTargetOutcomeReceipt.withRetainedWindowStatus(grid,status,desc)

            // Synthetic bytes only: validates custody, not FITS parser, astronomy or worker parity.
            val original=byteArrayOf(1,2,3,4)
            val source=java.io.File(tmp,"synthetic.fits").apply{writeBytes(original)}
            val originalSha=sha(original)
            val rosterBytes="synthetic roster bytes".toByteArray()
            val rosterSha=sha(rosterBytes)
            java.io.File(outcomes,"rosters").mkdir()
            java.io.File(outcomes,"rosters/$rosterSha.roster").writeBytes(rosterBytes)
            val reviews=java.io.File(tmp,"reviews").apply{mkdirs()}
            // The current custody verifier parses every linked review as JSON.
            // Synthetic placeholder remains explicitly non-scientific.
            val reviewBytes=JSONObject().put("scope","SYNTHETIC_CUSTODY_TEST_ONLY").toString().toByteArray()
            val reviewSha=sha(reviewBytes)
            java.io.File(reviews,reviewSha.take(2)).mkdir()
            java.io.File(reviews,"${reviewSha.take(2)}/$reviewSha.json").writeBytes(reviewBytes)
            val rec=gridRecord(listOf(grid)).put("tic",42L)
                .put("pendingGrid",JSONObject.NULL).put("rawGridCustodyProtocol","HUNTER_BLS_RETAINED_RAW_V1")
                .put("rawWindowStatusCustodyProtocol","HUNTER_BLS_RETAINED_WINDOW_COUNTS_V1")
                .put("verifiedProducts",JSONArray().put(JSONObject().put("filename","synthetic.fits")
                    .put("lane","DISCOVERY").put("sha256",originalSha).put("downloadBytes",original.size)))
                .put("unpromotedEvidenceSha256",JSONArray().put(reviewSha))
                .put("selectedPlan",JSONObject().put("operationalRosterIdentity",JSONObject().put("identitySha256",rosterSha)))
                .put("analysisLaneTrace",JSONObject().put("lanes",JSONArray()))
            // Use the actual cursor receipt derivation from its immutable precommit,
            // not a fabricated CURSOR_COMMITTED event.
            val precommit=rec.toString().toByteArray()
            val precommitSha=sha(precommit)
            java.io.File(outcomes,precommitSha.take(2)).mkdir()
            java.io.File(outcomes,"${precommitSha.take(2)}/$precommitSha.json").writeBytes(precommit)
            val receipt=HunterTargetOutcomeReceipt.committedFromPrecommit(outcomes,precommitSha,42L,"CAMPAIGN","PAIR","abc")
            val receiptSha=sha(receipt)
            java.io.File(outcomes,receiptSha.take(2)).mkdir()
            java.io.File(outcomes,"${receiptSha.take(2)}/$receiptSha.json").writeBytes(receipt)
            val destination=java.io.File(tmp,"capture")
            val capture=HunterResearchCustodyCapture(42L,destination,1_000_000L)
            capture.captureFits(42L,"synthetic.fits",originalSha,original.size.toLong(),source)
            assertTrue(source.delete())
            capture.captureTerminal(receipt,outcomes,reviews)
            assertNull(capture.failure)
            val manifest=JSONObject(java.io.File(destination,"manifest.json").readText())
            assertEquals(6,manifest.getJSONArray("files").length())
            assertEquals(receiptSha,manifest.getString("terminalReceiptSha256"))
            assertEquals(1,manifest.getInt("verifiedGridCount"))
            assertFalse(manifest.getBoolean("originalInputReplayVerified"))
            assertFalse(manifest.getBoolean("calibrationEligible"))
            assertTrue(manifest.isNull("completeFamilyMaximum"))
            for(i in 0 until manifest.getJSONArray("files").length()){
                val row=manifest.getJSONArray("files").getJSONObject(i)
                val bytes=java.io.File(destination,row.getString("path")).readBytes()
                assertEquals(row.getString("sha256"),sha(bytes))
                assertEquals(row.getLong("bytes"),bytes.size.toLong())
            }
            // Simulate process loss after the first real raw archive has been
            // moved, before the manifest, using actual synthetic-grid readback.
            // Private construction here deliberately bypasses only JNI binding;
            // this fixture has no native lanes and no astronomical observation.
            val resumableRoot=java.io.File(tmp,"hunter-replay-linked")
            val captureClass=HunterResearchCustodyCapture::class.java
            fun restore(reopen:Boolean):HunterResearchCustodyCapture {
                val ctor=captureClass.getDeclaredConstructor(Long::class.javaPrimitiveType,java.io.File::class.java,
                    Long::class.javaPrimitiveType,String::class.java,String::class.java,Boolean::class.javaPrimitiveType)
                ctor.isAccessible=true
                val out=ctor.newInstance(42L,resumableRoot,1_000_000L,"e".repeat(64),"f".repeat(64),reopen)
                val f=captureClass.getDeclaredMethod(if(reopen)"restoreIndex" else "publishIndex")
                f.isAccessible=true;f.invoke(out)
                return out
            }
            source.writeBytes(original)
            val interrupted=restore(false)
            interrupted.captureFits(42L,"synthetic.fits",originalSha,original.size.toLong(),source)
            val handoff=interrupted.terminalHandoffIdentity(42L,"CAMPAIGN","PAIR","abc",precommitSha)
            val scoreId=archive.identitySha256
            val copiedScore=java.io.File(resumableRoot,"ordered-grid-v1/${scoreId.take(2)}/$scoreId.bin")
            val manifestFile=java.io.File(resumableRoot,"manifest.json")
            class SimulatedProcessLoss:RuntimeException()
            assertThrows(SimulatedProcessLoss::class.java){
                interrupted.captureTerminal(receipt,outcomes,reviews){
                    if(copiedScore.isFile)throw SimulatedProcessLoss()
                }
            }
            assertTrue(copiedScore.isFile)
            assertFalse(manifestFile.exists())
            val beforeScore=copiedScore.readBytes()
            val reopened=restore(true)
            assertEquals(handoff,reopened.terminalHandoffIdentity(42L,"CAMPAIGN","PAIR","abc",precommitSha))
            reopened.captureTerminal(receipt,outcomes,reviews)
            assertNull(reopened.failure)
            assertArrayEquals(beforeScore,copiedScore.readBytes())
            val terminalManifest=manifestFile.readBytes()
            val verifiedManifest=JSONObject(terminalManifest.toString(Charsets.UTF_8))
            assertEquals(receiptSha,verifiedManifest.getString("terminalReceiptSha256"))
            assertEquals(6,verifiedManifest.getJSONArray("files").length())
            assertFalse(verifiedManifest.getBoolean("calibrationEligible"))
            assertTrue(verifiedManifest.isNull("completeFamilyMaximum"))
            for(i in 0 until verifiedManifest.getJSONArray("files").length()){
                val row=verifiedManifest.getJSONArray("files").getJSONObject(i)
                val bytes=java.io.File(resumableRoot,row.getString("path")).readBytes()
                assertEquals(row.getString("sha256"),sha(bytes))
                assertEquals(row.getLong("bytes"),bytes.size.toLong())
            }
            // Repeat after manifest publication (but before cursor pointer clear).
            val afterManifest=restore(true)
            afterManifest.requireOpenCapture(allowTerminalRecovery=true)
            afterManifest.captureTerminal(receipt,outcomes,reviews)
            assertArrayEquals(terminalManifest,manifestFile.readBytes())
            // Corrupt manifest cannot be accepted, replaced or mistaken for
            // a fully completed scientific terminal statistic.
            val corrupted=terminalManifest.copyOf().also{it[0]=(it[0].toInt() xor 1).toByte()}
            manifestFile.writeBytes(corrupted)
            val corrupt=restore(true)
            assertThrows(java.io.IOException::class.java){corrupt.captureTerminal(receipt,outcomes,reviews)}
            assertEquals("TERMINAL_CUSTODY_FAILED",corrupt.failure)
            assertArrayEquals(corrupted,manifestFile.readBytes())

            val missing=HunterResearchCustodyCapture(42L,java.io.File(tmp,"missing-linked"),1_000_000L)
            source.writeBytes(original)
            missing.captureFits(42L,"synthetic.fits",originalSha,original.size.toLong(),source)
            val statusId=desc.identitySha256
            assertTrue(java.io.File(outcomes,"ordered-window-counts-v1/${statusId.take(2)}/$statusId.bin").delete())
            assertThrows(java.io.IOException::class.java){missing.captureTerminal(receipt,outcomes,reviews)}
            assertEquals("TERMINAL_CUSTODY_FAILED",missing.failure)
            assertFalse(java.io.File(tmp,"missing-linked/manifest.json").exists())
        } finally { tmp.deleteRecursively() }
    }

    @Test fun independentlyRetainedGridWordsExposeTypedLocalMaximaNoFamilyRank(){
        val root=kotlin.io.path.createTempDirectory("typed-local-grid-readback").toFile()
        try {
            val archiveRoot=java.io.File(root,"outcomes")
            val checkpoint=java.io.File(root,"checkpoint").apply{mkdirs()}
            fun makeGrid(pass:Int,mode:String):JSONObject {
                val key=ByteArray(32){pass.toByte()}
                val peakScore=if(mode=="POSITIVE"||mode=="UNTRUSTWORTHY") .03 else 0.0
                val manifest=java.io.File(checkpoint,"score-$pass.spectrum")
                val (seal,archive,status)=com.synthesis.engine.xilon.HunterFileSpectrum(manifest,key,10).use{spectrum->
                    spectrum.enableWindowCountJournal()
                    repeat(10){i->
                        when {
                            peakScore>0.0&&i in 2..3 -> spectrum.appendWindowCounts(peakScore,2,0,false)
                            mode=="UNTRUSTWORTHY"&&i==4 -> spectrum.append(0.0)
                            mode=="UNTRUSTWORTHY"&&i==5 -> spectrum.appendWindowCounts(0.0,0,1,true)
                            mode=="ABSENT" -> spectrum.appendWindowCounts(0.0,0,0,false)
                            else -> spectrum.appendWindowCounts(0.0,1,0,false)
                        }
                    }
                    val peak=if(peakScore>0.0)com.synthesis.engine.xilon.TessFitsLightCurveEngine.BlsPeak(2,.03,0,1,.01)
                    else com.synthesis.engine.xilon.TessFitsLightCurveEngine.BlsPeak(-1,0.0,0,1,0.0)
                    spectrum.commit(10,peak)
                    val ordered=checkNotNull(spectrum.completedOrderEvidence())
                    val status=checkNotNull(spectrum.completedWindowCountEvidence())
                    val stored=spectrum.archiveCompletedOrder(archiveRoot,ordered)
                    spectrum.archiveCompletedWindowCounts(archiveRoot,ordered,stored,status)
                    Triple(ordered,stored,status)
                }
                val desc=com.synthesis.engine.xilon.HunterFileSpectrum.windowStatusArchiveDescriptor(seal,status)
                val grid=completeGrid("STANDARD",pass).put("phaseBins",256).put("maxWidthBins",25)
                    .put("minimumDays",.6).put("maximumDays",8.0)
                val keyHex=key.joinToString(""){"%02x".format(it)}
                val scope=JSONObject().put("schema","HUNTER_EXECUTED_GRID_SCOPE_V1")
                    .put("bindingStatus","PRODUCER_BOUND_SELECTED_EXECUTION_SCOPE_NOT_INDEPENDENTLY_RECONSTRUCTED")
                    .put("discoveryGridInputSha256",keyHex).put("validationSeriesIdentitySha256","a".repeat(64))
                    .put("targetInputIdentitySha256","b".repeat(64)).put("selectedProductPlanSha256","c".repeat(64))
                    .put("appliedMaskSequenceSha256","d".repeat(64)).put("appliedMaskCount",pass-1)
                    .put("requestedGridPoints",10).put("band","STANDARD")
                    .put("algorithmRevision","SINTESYS_BLS_256_PHASE_V1").put("pass",pass)
                    .put("phaseBins",256).put("maxWidthBins",25)
                    .put("minimumPeriodBits",.6.toRawBits().toString()).put("maximumPeriodBits",8.0.toRawBits().toString())
                    .put("residualDiscoveryCadences",2100).put("residualValidationCadences",2100)
                grid.put("gridExecutionScope",scope).put("gridExecutionScopeSha256",
                    HunterTargetOutcomeReceipt.canonicalEvidenceSha256(scope))
                HunterTargetOutcomeReceipt.withCompletedBlsScore(grid,key,2.0,peakScore,
                    "WEIGHTED_FLUX_ERR","NO_SIGNIFICANT_TRANSIT",2100)
                HunterTargetOutcomeReceipt.withOrderedGridReadback(grid,seal,archive)
                HunterTargetOutcomeReceipt.withRetainedWindowStatus(grid,status,desc)
                return grid
            }
            val positive=makeGrid(1,"POSITIVE")
            val zero=makeGrid(2,"ZERO")
            val absent=makeGrid(3,"ABSENT")
            val bad=makeGrid(4,"UNTRUSTWORTHY")
            fun record(grids:List<JSONObject>)=gridRecord(grids)
                .put("rawGridCustodyProtocol","HUNTER_BLS_RETAINED_RAW_V1")
                .put("rawWindowStatusCustodyProtocol","HUNTER_BLS_RETAINED_WINDOW_COUNTS_V1")
            val all=record(listOf(positive,zero,absent,bad))
            val saved=all.toString()
            assertTrue(checkpoint.deleteRecursively())
            val read=HunterTargetOutcomeReceipt.verifiedLocalGridScoreReadback(archiveRoot,all)
            assertEquals(saved,all.toString())
            assertEquals(4,read.getInt("verifiedGridCount"))
            assertEquals(2,read.getInt("measuredLocalMaximumCount"))
            assertEquals(1,read.getInt("structuralNoWindowCount"))
            assertEquals(1,read.getInt("unavailableLocalMaximumCount"))
            assertEquals("LOCAL_GRID_READBACK_UNAVAILABLE_OR_PARTIAL",read.getString("status"))
            val rows=read.getJSONArray("grids")
            assertEquals("MEASURED_POSITIVE_RAW_MAXIMUM",rows.getJSONObject(0).getString("localScoreStatus"))
            assertEquals(.03,rows.getJSONObject(0).getDouble("localRawMaximum"),0.0)
            assertEquals(2,rows.getJSONObject(0).getInt("firstPositiveMaximumOrdinal"))
            assertEquals("MEASURED_ESTIMABLE_ZERO_RAW_MAXIMUM",rows.getJSONObject(1).getString("localScoreStatus"))
            assertEquals(0.0,rows.getJSONObject(1).getDouble("localRawMaximum"),0.0)
            assertTrue(rows.getJSONObject(1).isNull("firstPositiveMaximumOrdinal"))
            assertEquals("NO_ESTIMABLE_WINDOW_STRUCTURAL_BOTTOM",rows.getJSONObject(2).getString("localScoreStatus"))
            assertTrue(rows.getJSONObject(2).isNull("localRawMaximum"))
            assertEquals("UNAVAILABLE_UNTRUSTWORTHY_OR_UNKNOWN_ORDINAL",rows.getJSONObject(3).getString("localScoreStatus"))
            assertTrue(rows.getJSONObject(3).isNull("localRawMaximum"))
            assertTrue(read.isNull("completeFamilyMaximum"))
            assertTrue(read.isNull("rankableStatisticId"))
            assertFalse(read.getBoolean("calibrationEligible"))
            assertEquals("UNAVAILABLE_NOT_ESTIMATED",read.getString("fapStatus"))
            for(i in 0 until rows.length()){
                assertTrue(rows.getJSONObject(i).isNull("rankableStatistic"))
                assertFalse(rows.getJSONObject(i).getBoolean("independentRawInputReplayVerified"))
            }
            assertEquals("LOCAL_GRID_READBACK_COMPLETE_NOT_FAMILY",
                HunterTargetOutcomeReceipt.verifiedLocalGridScoreReadback(archiveRoot,record(listOf(positive,zero,absent))).getString("status"))
            // Legacy score-only custody cannot become an estimable local maximum.
            val old=JSONObject(positive.toString()).apply{remove("windowCountCheckpointEvidence")}
            val legacy=record(listOf(old)).apply{remove("rawWindowStatusCustodyProtocol")}
            val legacyRead=HunterTargetOutcomeReceipt.verifiedLocalGridScoreReadback(archiveRoot,legacy)
            assertEquals("UNAVAILABLE_WINDOW_STATUS",legacyRead.getJSONArray("grids").getJSONObject(0).getString("localScoreStatus"))
            assertTrue(legacyRead.getJSONArray("grids").getJSONObject(0).isNull("localRawMaximum"))
            assertThrows(java.io.IOException::class.java){
                HunterTargetOutcomeReceipt.verifiedLocalGridScoreReadback(archiveRoot,record(listOf(positive,positive)))
            }
            // Missing published status bytes must not expose even a positive raw maximum.
            val hash=positive.getJSONObject("windowCountCheckpointEvidence").getJSONObject("rawStatusArchive").getString("identitySha256")
            val statusFile=java.io.File(archiveRoot,"ordered-window-counts-v1/${hash.take(2)}/$hash.bin")
            assertTrue(statusFile.delete())
            assertThrows(java.io.IOException::class.java){
                HunterTargetOutcomeReceipt.verifiedLocalGridScoreReadback(archiveRoot,all)
            }
        }finally{root.deleteRecursively()}
    }


    @Test fun terminalRetainedStatusProtocolRejectsFalseLabelsAndMissingLinkedArchive(){
        val root=kotlin.io.path.createTempDirectory("terminal-status-custody").toFile()
        try {
            val checkpoint=java.io.File(root,"checkpoint").apply{mkdirs()}
            val archiveRoot=java.io.File(root,"outcomes")
            val manifest=java.io.File(checkpoint,"score.spectrum")
            val key=ByteArray(32){1}
            val (seal,archive,status)=com.synthesis.engine.xilon.HunterFileSpectrum(manifest,key,10).use{spectrum->
                spectrum.enableWindowCountJournal()
                repeat(10){i->when(i){
                    2,3->spectrum.appendWindowCounts(.03,2,0,false)
                    4->spectrum.appendWindowCounts(0.0,0,0,false)
                    5->spectrum.appendWindowCounts(0.0,0,1,true)
                    6->spectrum.append(0.0)
                    else->spectrum.appendWindowCounts(0.0,1,0,false)
                }}
                spectrum.commit(10,com.synthesis.engine.xilon.TessFitsLightCurveEngine.BlsPeak(2,.03,0,1,.01))
                val ordered=checkNotNull(spectrum.completedOrderEvidence())
                val status=checkNotNull(spectrum.completedWindowCountEvidence())
                val archive=spectrum.archiveCompletedOrder(archiveRoot,ordered)
                spectrum.archiveCompletedWindowCounts(archiveRoot,ordered,archive,status)
                Triple(ordered,archive,status)
            }
            val statusArchive=com.synthesis.engine.xilon.HunterFileSpectrum.windowStatusArchiveDescriptor(seal,status)
            val grid=scoreGrid(1,8.0,.03).put("phaseBins",256).put("maxWidthBins",25)
                .put("minimumDays",.6).put("maximumDays",8.0)
            val scope=JSONObject().put("schema","HUNTER_EXECUTED_GRID_SCOPE_V1")
                .put("bindingStatus","PRODUCER_BOUND_SELECTED_EXECUTION_SCOPE_NOT_INDEPENDENTLY_RECONSTRUCTED")
                .put("discoveryGridInputSha256",grid.getString("spectrumIdentitySha256"))
                .put("validationSeriesIdentitySha256","a".repeat(64))
                .put("targetInputIdentitySha256","b".repeat(64)).put("selectedProductPlanSha256","c".repeat(64))
                .put("appliedMaskSequenceSha256","d".repeat(64)).put("appliedMaskCount",0)
                .put("requestedGridPoints",10).put("band","STANDARD")
                .put("algorithmRevision","SINTESYS_BLS_256_PHASE_V1").put("pass",1)
                .put("phaseBins",256).put("maxWidthBins",25)
                .put("minimumPeriodBits",.6.toRawBits().toString()).put("maximumPeriodBits",8.0.toRawBits().toString())
                .put("residualDiscoveryCadences",2100).put("residualValidationCadences",2100)
            grid.put("gridExecutionScope",scope)
                .put("gridExecutionScopeSha256",HunterTargetOutcomeReceipt.canonicalEvidenceSha256(scope))
            HunterTargetOutcomeReceipt.withOrderedGridReadback(grid,seal,archive)
            HunterTargetOutcomeReceipt.withRetainedWindowStatus(grid,status,statusArchive)
            val proof=grid.getJSONObject("windowCountCheckpointEvidence")
            assertEquals("INDEPENDENT_RAW_STATUS_ARCHIVE_VERIFIED",proof.getString("status"))
            assertTrue(proof.isNull("rankableStatistic"))
            assertFalse(proof.getBoolean("calibrationEligible"))
            assertFalse(proof.getBoolean("allOrdinalsStatusKnownAndArithmeticValid"))
            assertEquals(1,proof.getInt("unknownOrdinals"))
            assertEquals(1,proof.getInt("untrustworthyOrdinals"))
            assertEquals(1,proof.getInt("arithmeticInvalidOrdinals"))
            assertEquals(1,proof.getInt("nonrepresentableWindowOrdinals"))
            val record=gridRecord(listOf(grid)).put("rawGridCustodyProtocol","HUNTER_BLS_RETAINED_RAW_V1")
                .put("rawWindowStatusCustodyProtocol","HUNTER_BLS_RETAINED_WINDOW_COUNTS_V1")
            fun copy()=JSONObject(record.toString())
            fun copiedGrid(r:JSONObject)=r.getJSONArray("completedGrids").getJSONObject(0)
            fun copiedProof(r:JSONObject)=copiedGrid(r).getJSONObject("windowCountCheckpointEvidence")
            assertEquals(1,HunterTargetOutcomeReceipt.verifyDurableGridCustody(archiveRoot,record))
            val pre=HunterSignalHistory.persistUnpromoted(archiveRoot,record.toString().toByteArray(Charsets.UTF_8))
            assertTrue(checkpoint.deleteRecursively())
            val committed=JSONObject(HunterTargetOutcomeReceipt.committedFromPrecommit(
                archiveRoot,pre,123,"CAMPAIGN","PAIR","abc").toString(Charsets.UTF_8))
            assertEquals(pre,committed.getString("relatedPrecommitSha256"))
            assertEquals(1,HunterTargetOutcomeReceipt.verifyDurableGridCustody(archiveRoot,committed))
            fun reject(change:(JSONObject)->Unit){
                val bad=copy();change(bad)
                assertThrows(java.io.IOException::class.java){
                    HunterTargetOutcomeReceipt.verifyDurableGridCustody(archiveRoot,bad)
                }
            }
            reject{copiedProof(it).put("unknownOrdinals",0)}
            reject{copiedProof(it).put("arithmeticInvalidOrdinals",2)}
            reject{copiedProof(it).put("finiteInformationWindows",999)}
            reject{copiedProof(it).put("allOrdinalsStatusKnownAndArithmeticValid",true)}
            reject{copiedProof(it).put("rankableStatistic",0.0)}
            reject{copiedProof(it).getJSONObject("rawStatusArchive").put("scoreArchiveIdentitySha256","9".repeat(64))}
            reject{copiedGrid(it).remove("windowCountCheckpointEvidence")}
            reject{it.remove("rawWindowStatusCustodyProtocol")}
            reject{it.remove("rawGridCustodyProtocol")}
            reject{it.remove("rawWindowStatusCustodyProtocol");it.remove("rawGridCustodyProtocol")}
            fun rejectLinkedMissingMarker(r:JSONObject){
                val badLink=HunterSignalHistory.persistUnpromoted(archiveRoot,r.toString().toByteArray(Charsets.UTF_8))
                assertThrows(java.io.IOException::class.java){
                    HunterTargetOutcomeReceipt.committedFromPrecommit(archiveRoot,badLink,123,"CAMPAIGN","PAIR","abc")
                }
            }
            // Removing both outer markers must not hide a nested V2 claim
            // during linked precommit recovery. Either missing marker fails.
            rejectLinkedMissingMarker(copy().apply{remove("rawWindowStatusCustodyProtocol")})
            rejectLinkedMissingMarker(copy().apply{remove("rawGridCustodyProtocol")})
            rejectLinkedMissingMarker(copy().apply{remove("rawWindowStatusCustodyProtocol");remove("rawGridCustodyProtocol")})
            // Actual AnalysisTrace.grid() duplicates the authoritative compact
            // grid into a lane detail. It must not survive as an orphan claim.
            val trace=HunterTargetOutcomeReceipt.AnalysisTrace()
            trace.beginPass(1,false);trace.grid(grid)
            val traced=copy().put("analysisLaneTrace",trace.snapshot())
            assertEquals(1,HunterTargetOutcomeReceipt.verifyDurableGridCustody(archiveRoot,traced))
            fun rejectTrace(r:JSONObject){
                assertThrows(java.io.IOException::class.java){
                    HunterTargetOutcomeReceipt.verifyDurableGridCustody(archiveRoot,r)
                }
                rejectLinkedMissingMarker(r)
            }
            val orphan=JSONObject(traced.toString())
            orphan.getJSONArray("completedGrids").remove(0)
            rejectTrace(orphan)
            rejectTrace(JSONObject(orphan.toString()).apply{
                remove("rawWindowStatusCustodyProtocol");remove("rawGridCustodyProtocol")
            })
            val mismatch=JSONObject(traced.toString())
            val lanes=mismatch.getJSONObject("analysisLaneTrace").getJSONArray("lanes")
            val standard=(0 until lanes.length()).map{lanes.getJSONObject(it)}
                .single{it.optString("lane")=="STANDARD"}
            standard.getJSONObject("detail").getJSONObject("windowCountCheckpointEvidence")
                .put("unknownOrdinals",99)
            rejectTrace(mismatch)
            val badStatus=JSONObject(traced.toString())
            val badLanes=badStatus.getJSONObject("analysisLaneTrace").getJSONArray("lanes")
            (0 until badLanes.length()).map{badLanes.getJSONObject(it)}
                .single{it.optString("lane")=="STANDARD"}.put("status","GRID_RETURNED_INCOMPLETE")
            rejectTrace(badStatus)
            val unavailable=copy()
            HunterTargetOutcomeReceipt.withRetainedWindowStatus(copiedGrid(unavailable),null,null)
            assertEquals(1,HunterTargetOutcomeReceipt.verifyDurableGridCustody(archiveRoot,unavailable))
            assertEquals("UNAVAILABLE_LEGACY_OR_UNVERIFIED_PREFIX",copiedProof(unavailable).getString("status"))
            assertTrue(copiedProof(unavailable).isNull("rawStatusArchive"))
            // An unavailable V2 declaration still requires both protocols.
            val noMarkers=JSONObject(unavailable.toString()).apply{
                remove("rawWindowStatusCustodyProtocol");remove("rawGridCustodyProtocol")
            }
            assertThrows(java.io.IOException::class.java){HunterTargetOutcomeReceipt.verifyDurableGridCustody(archiveRoot,noMarkers)}
            rejectLinkedMissingMarker(noMarkers)
            copiedProof(unavailable).put("estimableZeroOrdinals",0)
            assertThrows(java.io.IOException::class.java){HunterTargetOutcomeReceipt.verifyDurableGridCustody(archiveRoot,unavailable)}
            val statusFile=archiveRoot.walkTopDown().single{it.name==statusArchive.identitySha256+".bin"}
            assertTrue(statusFile.delete())
            assertThrows(java.io.IOException::class.java){
                HunterTargetOutcomeReceipt.committedFromPrecommit(archiveRoot,pre,123,"CAMPAIGN","PAIR","abc")
            }
            // Historical score-only records retain their original scope; they
            // cannot be promoted to a new status archive on readback.
            val legacy=copy().apply{remove("rawWindowStatusCustodyProtocol")}
            copiedGrid(legacy).remove("windowCountCheckpointEvidence")
            assertEquals(1,HunterTargetOutcomeReceipt.verifyDurableGridCustody(archiveRoot,legacy))
        }finally{root.deleteRecursively()}
    }

    @Test fun conditionalOpportunityUsesExactClosedReceiptRouteWithoutInventingFamilyRank() {
        val root=kotlin.io.path.createTempDirectory("binary-endpoint").toFile()
        try {
            val writer=JSONObject().put("source_git_state","CLEAN")
                .put("source_git_head","c".repeat(40)).put("source_exact_git_commit","c".repeat(40))
            val roster=HunterTargetOutcomeReceipt.rosterIdentity(listOf(123L),emptyList(),"input","INDEX_ROSTER",
                "PAIR","policy","revision",writer,root)
            fun row(lane:String, filename:String, digit:String, sector:Int)=JSONObject()
                .put("lane",lane).put("filename",filename).put("sha256",digit.repeat(64))
                .put("retainedCadences",5000).put("sector",sector)
                .put("photometricProvenance",JSONObject().put("requestedArchiveMission","TESS")
                    .put("fitsMissionIdentityStatus","TESS_PRIMARY_AND_LIGHTCURVE_HEADERS")
                    .put("missionCalibrationScope","TESS_ONLY_NOT_CROSS_MISSION_CALIBRATED"))
            val grid=scoreGrid(1,0.0,0.0)
            val t=HunterTargetOutcomeReceipt.AnalysisTrace()
            t.note("MONO_SCREEN","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
            t.note("CAMPAIGN_PREFLIGHT","NOT_APPLICABLE_TO_DECLARED_POLICY",atPass=0)
            for(lane in listOf("PHOTOMETRY_A","PHOTOMETRY_B"))
                t.note(lane,"RETURNED_ADMITTED_SERIES",JSONObject().put("cadences",5000),0)
            t.beginPass(1,false)
            t.grid(grid)
            for(lane in listOf("ASTROPY_REFIT","ALTERNATE_REFIT")){
                t.note(lane,"STARTED_OUTCOME_UNRESOLVED")
                t.note(lane,"RANKS_RETURNED",JSONObject().put("requested",2).put("returned",2).put("estimable",2).put("coveredRanks",2))
            }
            t.closePass("A_BELOW_THRESHOLD")
            val r=HunterTargetOutcomeReceipt.build(123,"INDEX_ROSTER","PAIR","input",writer,
                JSONObject().put("discoveryFiles",JSONArray(listOf("tess2026001000000-s0001-0000000000000123-0001-s_lc.fits")))
                    .put("validationFiles",JSONArray(listOf("tess2026002000000-s0002-0000000000000123-0001-s_lc.fits"))).put("operationalRosterIdentity",roster)
                    .put("eligibleRosterOrdinal",0).put("rosterRecordOrdinal",0L).put("eligibleRosterMemberTic",123L)
                    .put("adaptiveSelectionEnabled",false),
                JSONArray(listOf(row("FITS_A","tess2026001000000-s0001-0000000000000123-0001-s_lc.fits","a",1),row("FITS_B","tess2026002000000-s0002-0000000000000123-0001-s_lc.fits","b",2))),
                listOf(grid),null,"WORKER_RETURNED_PRECOMMIT","hunter1|A_BELOW_THRESHOLD",
                "hunter1|A_BELOW_THRESHOLD",0,0,0,null)
                .put("unpromotedEvidenceSha256",JSONArray()).put("analysisLaneTrace",t.snapshot())
                .put("preHistoryOperationalAlertEligibleCount",0)
            val ranks=JSONArray((1..2).map{i->JSONObject().put("rank",i).put("trialPeriodDays",i+0.5)
                .put("outcome","BOX_TESTED").put("box",JSONObject().put("periodDays",i+0.5)
                    .put("fixedBStatus","NOT_RECOVERED").put("coveredB",3).put("supportedB",0).put("B_controlCoverage",true)
                    .put("holdoutStatus","NOT_RECOVERED").put("holdoutCovered",3).put("holdoutSupported",0).put("hasControlCoverage",true)
                    .put("A_morphologyPass",true).put("B_morphologyPass",true))})
            val review=JSONObject().put("schema","SINTESYS_HUNTER_UNPROMOTED_V1")
                .put("seedPair","PAIR").put("analysisRevision","revision").put("tic",123)
                .put("campaign","INDEX_ROSTER").put("inputIdentity","input")
                .put("inputIdentitySha256",r.getString("inputIdentitySha256")).put("receiptWriterBuild",writer)
                .put("searchTermination","A_BELOW_THRESHOLD").put("completedGrids",JSONArray(listOf(grid)))
                .put("diagnostic",JSONObject().put("scope","SHADOW_ALTERNATES_NO_PROMOTION").put("pass",1)
                    .put("reason","DISCOVERY_GATE")
                    .put("discoveryProducts",JSONArray(listOf(row("FITS_A","tess2026001000000-s0001-0000000000000123-0001-s_lc.fits","a",1))))
                    .put("validationProducts",JSONArray(listOf(row("FITS_B","tess2026002000000-s0002-0000000000000123-0001-s_lc.fits","b",2))))
                    .put("alternateRankOutcomes",ranks).put("astropyBls",JSONObject().put("status","COMPLETE")
                        .put("requested",2).put("completedTrials",2).put("evaluated",2).put("trialOutcomes",ranks)))
            fun archive(reviewRow:JSONObject):java.io.File {
                val bytes=reviewRow.toString().toByteArray()
                val hash=java.security.MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it)}
                return java.io.File(root,"${hash.take(2)}/$hash.json").also{it.parentFile!!.mkdirs();it.writeBytes(bytes)}
            }
            fun attachReview(target:JSONObject,file:java.io.File){
                target.put("unpromotedEvidenceSha256",JSONArray(listOf(file.nameWithoutExtension)))
                target.put("terminalFamilyEndpoint",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(
                    target,t.snapshot(),0,null,root))
            }
            val file=archive(review)
            attachReview(r,file)
            fun endpoint(row:JSONObject)=HunterTargetOutcomeReceipt.operationalBinaryEndpoint(row)
            val oldBinary=endpoint(r)
            var opportunity:JSONObject?=null
            val binary=HunterTargetOutcomeReceipt.operationalBinaryEndpoint(r){opportunity=it}
            val table=checkNotNull(opportunity)
            assertEquals(oldBinary.toString(),binary.toString())
            assertEquals(binary.getJSONArray("reasons").toString(),"COMPLETE_FIXED_OPERATIONAL_POLICY",binary.getString("status"))
            assertTrue(table.getBoolean("operationalReceiptRouteClosed"))
            fun lane(name:String)= (0 until table.getJSONArray("lanes").length())
                .map{table.getJSONArray("lanes").getJSONObject(it)}
                .single{it.optString("lane")==name&&it.optInt("pass")==1}
            assertEquals("VERIFIED_STRUCTURAL_ABSENCE_ON_CLOSED_RECEIPT_ROUTE",
                lane("STANDARD_FIXED_B_AND_MORPHOLOGY").getString("category"))
            assertEquals("NOT_PART_OF_DECLARED_POLICY",lane("SHORT_REVIEW_ONLY").getString("category"))
            assertEquals("EXECUTED_GRID_RECEIPT_LINKED_NOT_SOURCE_REPLAY",lane("STANDARD").getString("category"))
            assertEquals("LOCAL_RAW_STATUS_UNAVAILABLE_OR_DECLARATION_INVALID",lane("STANDARD").getString("localRawStatus"))
            assertTrue(table.isNull("completeFamilyMaximum"))
            assertTrue(table.isNull("independentRawFitsAndCadencePreimage"))
            assertTrue(table.isNull("independentSourceSearchReplay"))
            assertTrue(table.isNull("frozenDevelopmentControlScoreMapping"))
            assertFalse(table.getBoolean("calibrationEligible"))
            r.put("operationalBinaryEndpoint",binary).put("conditionalTerminalOpportunity",table)
            assertTrue(HunterTargetOutcomeReceipt.validOperationalBinaryForExport(JSONObject(r.toString())))
            val tampered=JSONObject(r.toString())
            tampered.getJSONObject("conditionalTerminalOpportunity").put("operationalReceiptRouteClosed",false)
            assertFalse(HunterTargetOutcomeReceipt.validOperationalBinaryForExport(tampered))
            val needed=JSONObject(r.toString())
            needed.getJSONObject("analysisLaneTrace").getJSONArray("transitions").remove(0)
            var partial:JSONObject?=null
            assertTrue(HunterTargetOutcomeReceipt.operationalBinaryEndpoint(needed){partial=it}.isNull("binaryDecision"))
            assertFalse(checkNotNull(partial).getBoolean("operationalReceiptRouteClosed"))
            val partialLanes=checkNotNull(partial).getJSONArray("lanes")
            val skipped=(0 until partialLanes.length()).map{partialLanes.getJSONObject(it)}
                .single{it.optInt("pass")==1&&it.optString("lane")=="STANDARD_FIXED_B_AND_MORPHOLOGY"}
            assertEquals("REQUIRED_OR_CONDITIONAL_LANE_UNAVAILABLE_UNVISITED_OR_UNVERIFIED",skipped.getString("category"))
        } finally {root.deleteRecursively()}
    }

    @Test fun conditionalOpportunitySeparatesAdaptivePassesAndContradictoryBandAbsence() {
        val (record,trace,adaptive)=metadataPreimageFixture()
        record.getJSONObject("selectedPlan").put("adaptiveSelectionEnabled",true)
        record.put("terminalFamilyEndpoint",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(record,trace,0,adaptive))
        fun opportunity(r:JSONObject):JSONObject {
            var value:JSONObject?=null
            HunterTargetOutcomeReceipt.operationalBinaryEndpoint(r){value=it}
            return checkNotNull(value)
        }
        fun lane(table:JSONObject,pass:Int,name:String):JSONObject {
            val rows=table.getJSONArray("lanes")
            return (0 until rows.length()).map{rows.getJSONObject(it)}
                .single{it.optInt("pass")==pass&&it.optString("lane")==name}
        }
        val table=opportunity(record)
        assertFalse(table.getBoolean("operationalReceiptRouteClosed"))
        assertEquals("EXECUTED_GRID_RECEIPT_LINKED_NOT_SOURCE_REPLAY",lane(table,1,"STANDARD").getString("category"))
        assertEquals("EXECUTED_GRID_RECEIPT_LINKED_NOT_SOURCE_REPLAY",lane(table,2,"STANDARD").getString("category"))
        assertEquals("NOT_PART_OF_DECLARED_POLICY",lane(table,2,"DENSE_PHASE_REVIEW_ONLY").getString("category"))
        assertEquals("REQUIRED_OR_CONDITIONAL_LANE_UNAVAILABLE_UNVISITED_OR_UNVERIFIED",
            lane(table,2,"STANDARD_FIXED_B_AND_MORPHOLOGY").getString("category"))
        val standard=scoreGrid(1,4.0,.01)
        val nativeTrace=HunterTargetOutcomeReceipt.AnalysisTrace().apply{
            beginPass(1,true);grid(standard)
            note("SHORT_REVIEW_ONLY","NO_ELIGIBLE_WINDOW",JSONObject().put("reason","DECLARED_PERIOD_WINDOW_UNAVAILABLE"))
            note("SHORT_FIXED_B_REVIEW","NOT_RUN_NO_ELIGIBLE_WINDOW")
            closePass("A_BELOW_THRESHOLD")
        }
        val native=gridRecord(listOf(standard)).put("campaign","NO_RECORDED_EVENTS")
            .put("workerScientificDecision","hunter1|A_BELOW_THRESHOLD").put("analysisLaneTrace",nativeTrace.snapshot())
        val contradicted=opportunity(native)
        assertEquals("REQUIRED_WINDOW_ABSENCE_CONTRADICTS_DECLARED_SPANS",lane(contradicted,1,"SHORT_REVIEW_ONLY").getString("category"))
        assertTrue(lane(contradicted,1,"SHORT_FIXED_B_REVIEW").getBoolean("bandWindowAvailableFromDeclaredSpans"))
        assertFalse(contradicted.getBoolean("calibrationEligible"))
    }

    @Test fun standardWindowGateExplicitlyOmitsOtherwiseAvailableNativeShortBand() {
        val trace=HunterTargetOutcomeReceipt.AnalysisTrace().apply{
            beginPass(1,true)
            note("STANDARD","NO_ELIGIBLE_WINDOW",JSONObject()
                .put("reason","STANDARD_PERIOD_WINDOW_UNAVAILABLE").put("discoverySpanDays",1.0).put("validationSpanDays",1.0))
            closePass("RESIDUAL_INSUFFICIENT")
        }
        val r=gridRecord(emptyList()).put("campaign","NO_RECORDED_EVENTS")
            .put("workerScientificDecision","hunter1|RESIDUAL_INSUFFICIENT").put("analysisLaneTrace",trace.snapshot())
        var value:JSONObject?=null
        val binary=HunterTargetOutcomeReceipt.operationalBinaryEndpoint(r){value=it}
        val table=checkNotNull(value)
        assertTrue(binary.isNull("binaryDecision"));assertFalse(table.getBoolean("calibrationEligible"))
        val rows=table.getJSONArray("lanes")
        for(name in listOf("SHORT_REVIEW_ONLY","SHORT_FIXED_B_REVIEW","ULTRA_REVIEW_ONLY","ULTRA_FIXED_B_REVIEW")){
            val row=(0 until rows.length()).map{rows.getJSONObject(it)}.single{it.optInt("pass")==1&&it.optString("lane")==name}
            assertEquals("STANDARD_WINDOW_GATE_SKIPPED_AVAILABLE_BAND_FROM_DECLARED_SPANS",row.getString("category"))
            assertTrue(row.getBoolean("bandWindowAvailableFromDeclaredSpans"))
            assertFalse(row.getBoolean("predecessorReceiptRouteVerified"))
            assertTrue(row.isNull("rankableStatistic"))
        }
        assertTrue(table.isNull("completeFamilyMaximum"))
    }
}

