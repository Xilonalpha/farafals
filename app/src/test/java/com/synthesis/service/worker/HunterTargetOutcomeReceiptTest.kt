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
            it.getString("status")=="NOT_VISITED_BEFORE_PASS_BRANCH_END"})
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
            f.appendText("corrupted")
            assertEquals("REVIEW_CONTENT_DIGEST_MISMATCH",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(
                r,trace,0,null,root).getJSONArray("linkedReviewVerification").getJSONObject(0).getString("status"))
            f.delete()
            assertEquals("REVIEW_FILE_MISSING",HunterTargetOutcomeReceipt.terminalFamilyEndpoint(
                r,trace,0,null,root).getJSONArray("linkedReviewVerification").getJSONObject(0).getString("status"))
        }finally{root.deleteRecursively()}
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
}
