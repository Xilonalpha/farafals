package com.synthesis.service.worker

import java.nio.file.Files
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HunterAlternativeCheckpointTest {
    @Test fun researchActualOriginalInvocationAndCompanionRetained() {
        val path=checkNotNull(System.getProperty("sintesys.research.boundAbiPath"))
        val abi=checkNotNull(System.getProperty("sintesys.research.boundAbiSha256"))
        val astropy=com.synthesis.engine.xilon.AstropyBls
        astropy.bindResearchHostLibrary(java.io.File(path),abi)
        val rows=List(96){i->com.synthesis.engine.xilon.RawFitsCadence(i*.125,1.0,0.0,.5)}
        val prepared=checkNotNull(astropy.prepare(rows))
        val input=prepared.researchInputSha256V2 {}
        val root=Files.createTempDirectory("native-original-invocation").toFile()
        try {
            val lane="ASTROPY_FIXED_LOGLIKELIHOOD_V1"
            val worker=HunterAlternativeCheckpoint(root,"grid",1,"ASTROPY_NATIVE_REVIEW",listOf(2.0))
            var calls=0
            val progress=worker.resumeSealedWithResearch("d".repeat(64),lane,{},{false},
                {error("legacy fallback must not execute")},{error("flat A has no B box")}) { period->
                var original:List<Long>?=null
                val fit=prepared.fitObserved(period,{}) { words->calls++;original=words }
                nativeRankNomination(fit) to {
                    assertTrue(root.walkTopDown().any{it.name=="0-A.json"})
                    nativeAInvocationEvidenceV2(period,abi,input,original,prepared.measureFixedRankStatusV1(period))
                }
            }
            assertTrue(progress.complete)
            assertEquals(1,calls)
            val receipt=nativeSidecarFromOriginalSealV2(progress,0,abi,input)
            assertTrue(receipt.getBoolean("legacyParity"))
            assertEquals("MEASURED_FINITE_ZERO",receipt.getString("status"))
            assertEquals("ACTUAL_LEGACY_NOMINATION_POWER_RETURN",receipt.getString("originalWordsOrigin"))
            assertEquals("0",receipt.getString("rawScoreBits"))
            println("ORIGINAL_JNI_INVOCATION_AND_SEPARATE_COMPANION_RETAINED_NO_WORKER_NO_FAP")
        } finally {root.deleteRecursively()}
    }

    @Test fun researchOriginalReceiptSurvivesSliceWithoutRefitAndCorruptSealCannotBeRewritten() {
        val root=Files.createTempDirectory("native-research-resume").toFile()
        val baseline=Files.createTempDirectory("native-research-resume-baseline").toFile()
        try {
            val lane="ASTROPY_FIXED_LOGLIKELIHOOD_V1"
            val validation="d".repeat(64)
            val abi="e".repeat(64)
            val input="f".repeat(64)
            val periods=listOf(1.0,2.0)
            fun work(dir:java.io.File=root)=HunterAlternativeCheckpoint(dir,"grid",1,"ASTROPY_NATIVE_REVIEW",periods)
            var expired=false
            var nominalCalls=0
            var companionCalls=0
            fun nominate(p:Double):Pair<JSONObject,()->JSONObject?> {
                nominalCalls++
                return nativeRankNomination(null) to {
                    companionCalls++
                    val words=List(7){0L}
                    val typed=com.synthesis.engine.xilon.AstropyBls.FixedRankStatus("MEASURED_FINITE_ZERO",
                        com.synthesis.engine.xilon.AstropyBls.StatusCounts(10,0,0,10,0,10,10),
                        0.0,0.0,null,words)
                    if(p==1.0)expired=true
                    nativeAInvocationEvidenceV2(p,abi,input,words,typed)
                }
            }
            val partial=work().resumeSealedWithResearch(validation,lane,{},{expired},
                {error("legacy fallback must not execute")},{error("no B box")},::nominate)
            assertFalse(partial.complete)
            assertEquals(1,nominalCalls)
            assertEquals(1,companionCalls)
            fun find(name:String)=root.walkTopDown().single{it.name==name}
            val a0=find("0-A.json").readBytes()
            val research0=find("0-research-a.json").readBytes()
            expired=false
            val complete=work().resumeSealedWithResearch(validation,lane,{},{expired},
                {error("legacy fallback must not execute")},{error("no B box")},::nominate)
            assertTrue(complete.complete)
            assertEquals(2,nominalCalls)
            assertEquals(2,companionCalls)
            val receipts=checkNotNull(complete.researchAReceipts)
            assertEquals("RECOVERED_PRIOR_INVOCATION",checkNotNull(receipts[0]).getString("receiptRecovery"))
            assertEquals("CREATED_THIS_INVOCATION",checkNotNull(receipts[1]).getString("receiptRecovery"))
            assertArrayEquals(a0,find("0-A.json").readBytes())
            assertArrayEquals(research0,find("0-research-a.json").readBytes())
            for(i in periods.indices) {
                val sidecar=nativeSidecarFromOriginalSealV2(complete,i,abi,input)
                assertEquals("MEASURED_FINITE_ZERO",sidecar.getString("status"))
                assertEquals("0",sidecar.getString("rawScoreBits"))
                assertThrows(IllegalArgumentException::class.java){
                    nativeSidecarFromOriginalSealV2(complete,i,abi,"c".repeat(64))
                }
            }
            assertTrue(work(baseline).resumeSealed(validation,lane,{},{false},
                {nativeRankNomination(null)},{error("no B box")}).complete)
            for(i in periods.indices)for(stage in listOf("A","B")){
                val name="$i-$stage.json"
                assertArrayEquals(baseline.walkTopDown().single{it.name==name}.readBytes(),find(name).readBytes())
            }
            find("0-A.json").writeText("corrupt")
            assertThrows(java.io.IOException::class.java){
                work().resumeSealedWithResearch(validation,lane,{},{false},
                    {error("legacy fallback")},{error("no B box")},::nominate)
            }
            // Even another nonresearch invocation cannot overwrite an A seal
            // while historical original-invocation evidence is present.
            assertThrows(java.io.IOException::class.java){
                work().resumeSealed(validation,lane,{},{false},
                    {error("must not refit")},{error("no B box")})
            }
            assertEquals(2,nominalCalls)
            assertEquals(2,companionCalls)
            assertEquals("corrupt",find("0-A.json").readText())
            assertArrayEquals(research0,find("0-research-a.json").readBytes())
        } finally {root.deleteRecursively();baseline.deleteRecursively()}
    }

    @Test fun researchNativeSidecarSeparatesZeroStructureAndNonrepresentableWithoutChangingASeal() {
        val root=Files.createTempDirectory("native-research-sidecar").toFile()
        try {
            val lane="ASTROPY_FIXED_LOGLIKELIHOOD_V1"
            val periods=listOf(1.0,2.0,3.0)
            val abi="e".repeat(64)
            val fit=com.synthesis.engine.xilon.AstropyBls.Fit(3.0,.25,.012,.0003,.07,21.0,10.0)
            val worker=HunterAlternativeCheckpoint(root,"grid",1,"ASTROPY_NATIVE_REVIEW",periods)
            val initial=worker.resumeSealed("d".repeat(64),lane,{}, {false},
                {nativeRankNomination(fit.takeIf{candidate->candidate.period==it})},
                {g->evaluateSealedNativeTrial(g,syntheticRows(),syntheticRows(10.0),{}) {_,_,_,_->true}})
            val words=List(7){0L}
            val nonrepresentableWords=List(7){(it+1).toLong()}
            val zero=com.synthesis.engine.xilon.AstropyBls.FixedRankStatus("MEASURED_FINITE_ZERO",
                com.synthesis.engine.xilon.AstropyBls.StatusCounts(10,0,0,10,0,10,10),
                0.0,0.0,null,words)
            val noWindow=com.synthesis.engine.xilon.AstropyBls.FixedRankStatus("NO_ESTIMABLE_WINDOW",
                com.synthesis.engine.xilon.AstropyBls.StatusCounts(10,10,0,0,0,0,0),
                null,0.0,null,words)
            val nonrepresentable=com.synthesis.engine.xilon.AstropyBls.FixedRankStatus("NONREPRESENTABLE_WINDOW_SCORE_UNAVAILABLE",
                com.synthesis.engine.xilon.AstropyBls.StatusCounts(10,1,1,8,2,6,0),
                null,21.0,fit,nonrepresentableWords)
            val before=initial.outcomes.map{it.toString()}
            val zeroSide=nativeResearchRankSidecarV1(initial,0,abi,zero,words)
            assertEquals("MEASURED_FINITE_ZERO",zeroSide.getString("status"))
            assertEquals("0",zeroSide.getString("rawScoreBits"))
            assertEquals("NO_ESTIMABLE_BOX",initial.outcomes[0].getString("outcome"))
            val structural=nativeResearchRankSidecarV1(initial,1,abi,noWindow,words)
            assertEquals("NO_ESTIMABLE_WINDOW",structural.getString("status"))
            assertTrue(structural.isNull("rawScoreBits"))
            val nonrep=nativeResearchRankSidecarV1(initial,2,abi,nonrepresentable,nonrepresentableWords)
            assertEquals("NONREPRESENTABLE_WINDOW_SCORE_UNAVAILABLE",nonrep.getString("status"))
            assertTrue(nonrep.isNull("rawScoreBits"));assertEquals("BOX_TESTED",initial.outcomes[2].getString("outcome"))
            val mismatch=nativeResearchRankSidecarV1(initial,0,abi,zero,List(7){1L})
            assertFalse(mismatch.getBoolean("legacyParity"));assertTrue(mismatch.isNull("rawScoreBits"))
            assertEquals(before,initial.outcomes.map{it.toString()})
            val resume=worker.resumeSealed("d".repeat(64),lane,{}, {false},
                {error("A must not refit")},{error("B must not refit")})
            assertEquals(before,resume.outcomes.map{it.toString()})
            val old=HunterAlternativeCheckpoint.Progress(initial.outcomes,initial.required)
            assertThrows(IllegalStateException::class.java){nativeResearchRankSidecarV1(old,0,abi,zero,words)}
            val corrupt=JSONObject(initial.outcomes[0].toString()).put("aSealSha256","0".repeat(64))
            assertThrows(IllegalArgumentException::class.java){
                nativeResearchRankSidecarV1(initial.copy(outcomes=listOf(corrupt)+initial.outcomes.drop(1)),0,abi,zero,words)
            }
        } finally {root.deleteRecursively()}
    }

    /** Fresh host JVM only; explicitly pin the loader input. No FITS/worker/FAP. */
    @Test fun researchNativeHostBindingMeasuresActualSealedFlatRank() {
        val path=System.getProperty("sintesys.research.boundAbiPath") ?: return
        val abi=checkNotNull(System.getProperty("sintesys.research.boundAbiSha256"))
        val astropy=com.synthesis.engine.xilon.AstropyBls
        astropy.bindResearchHostLibrary(java.io.File(path),abi)
        assertEquals(abi,astropy.boundResearchHostAbiSha256())
        val rows=List(96){i->com.synthesis.engine.xilon.RawFitsCadence(i*.125,1.0,0.0,.5)}
        val prepared=checkNotNull(astropy.prepare(rows))
        val root=Files.createTempDirectory("native-research-host-binding").toFile()
        try {
            val period=2.0
            val lane="ASTROPY_FIXED_LOGLIKELIHOOD_V1"
            val p=HunterAlternativeCheckpoint(root,"grid",1,"ASTROPY_NATIVE_REVIEW",listOf(period))
                .resumeSealed("d".repeat(64),lane,{}, {false},
                    {nativeRankNomination(prepared.fit(it))},{error("flat A cannot nominate B geometry")})
            val typed=nativeResearchRankSidecarV1(p,0,abi,prepared.measureFixedRankStatusV1(period),
                prepared.legacyRawWordsForStatusParityV1(period))
            assertTrue(typed.getBoolean("legacyParity"))
            assertEquals("MEASURED_FINITE_ZERO",typed.getString("status"))
            assertEquals("0",typed.getString("rawScoreBits"))
            assertEquals("NO_ESTIMABLE_BOX",p.outcomes.single().getString("outcome"))
            assertThrows(IllegalArgumentException::class.java){astropy.bindResearchHostLibrary(java.io.File(path),abi)}
            println("ACTUAL_BOUND_NATIVE_SEALED_RANK_ZERO_PARITY_PASS_NO_WORKER_NO_FAP")
        } finally {root.deleteRecursively()}
    }

    @Test fun actualNativeWindowStatusRetainsLegacyBitsAndDistinguishesZero(){
        val mode=System.getProperty("sintesys.research.nativeStatusMode")
        val astropy=com.synthesis.engine.xilon.AstropyBls
        fun row(t:Double,flux:Double)=com.synthesis.engine.xilon.RawFitsCadence(t,1.0,flux,.5)
        val period=2.0
        val flat=List(96){i->row(i*.125,0.0)}
        val flatPrepared=astropy.prepare(flat)
        if(mode==null){
            // Ordinary Android/JVM suite: host status ABI is not required.
            // If legacy JNI is available, the missing status symbol is explicit.
            flatPrepared?.let{
                assertEquals("UNAVAILABLE_NATIVE_STATUS_ABI",it.measureFixedRankStatusV1(period).status)
            }
            return
        }
        val prepared=checkNotNull(flatPrepared){"Exact original JNI backend unavailable"}
        if(mode=="legacy-only"){
            assertNotNull(prepared.legacyRawWordsForStatusParityV1(period))
            val status=prepared.measureFixedRankStatusV1(period)
            assertEquals("UNAVAILABLE_NATIVE_STATUS_ABI",status.status)
            assertNull(status.counts);assertNull(status.rawScore)
            assertTrue(nativeRankStatusEvidenceV1(period,status).isNull("windowCounts"))
            println("ORIGINAL_JNI_MISSING_STATUS_ABI_FAIL_CLOSED_PASS")
            return
        }
        assertEquals("status-v1",mode)
        val deadline=System.nanoTime()+15_000_000_000L
        fun checkBudget(){if(System.nanoTime()-deadline>=0L)
            throw java.util.concurrent.CancellationException("Native status synthetic budget")}
        // Independent expected opportunity count (vendor phase bin domain,
        // not an assumption about data coverage/estimability).
        val bin=(period/256.0)/10.0
        val bins=kotlin.math.ceil(period/bin).toInt()+10
        val expected=(1..25).sumOf{k->bins-kotlin.math.round((period*k/256.0)/bin).toInt()+1}.toLong()
        fun verify(rows:List<com.synthesis.engine.xilon.RawFitsCadence>,status:String):
            com.synthesis.engine.xilon.AstropyBls.FixedRankStatus{
            checkBudget()
            val p=checkNotNull(astropy.prepare(rows,::checkBudget))
            val m=p.measureFixedRankStatusV1(period,::checkBudget)
            assertEquals(status,m.status)
            val counts=checkNotNull(m.counts)
            assertEquals(expected,counts.opportunities)
            assertEquals(counts.opportunities,counts.noInformation+counts.nonrepresentable+counts.finiteInformation)
            assertEquals(counts.finiteInformation,counts.brightOnly+counts.eligibleDip)
            assertTrue(counts.exactZeroDip in 0..counts.eligibleDip)
            // Compare all seven original returned IEEE-754 words, including
            // null (original JNI result unavailable), and original Kotlin Fit.
            assertEquals(p.legacyRawWordsForStatusParityV1(period),m.legacyRawWords)
            fun fitBits(f:com.synthesis.engine.xilon.AstropyBls.Fit?)=f?.let{
                listOf(it.period,it.epoch,it.depth,it.error,it.durationDays,it.likelihood,it.snr).map{v->v.toRawBits()}
            }
            assertEquals(fitBits(p.fit(period,::checkBudget)),fitBits(m.legacyFit))
            val evidence=nativeRankStatusEvidenceV1(period,m)
            assertEquals("HUNTER_ASTROPY_FIXED_RANK_STATUS_RESEARCH_V1",evidence.getString("schema"))
            assertEquals(m.status,evidence.getString("measurementStatus"))
            assertFalse(evidence.getBoolean("usesHoldoutFlux"))
            assertFalse(evidence.getBoolean("calibrationEligible"))
            assertTrue(evidence.isNull("completeFamilyMaximum"))
            assertEquals(expected,evidence.getJSONObject("windowCounts").getLong("opportunities"))
            if(m.rawScore==null)assertTrue(evidence.isNull("rawScore"))
            else assertEquals(m.rawScore.toRawBits(),evidence.getDouble("rawScore").toRawBits())
            return m
        }
        val zero=verify(flat,"MEASURED_FINITE_ZERO")
        assertEquals(0.0,checkNotNull(zero.rawScore),0.0)
        assertTrue(checkNotNull(zero.counts).exactZeroDip>0L)
        assertEquals(0L,checkNotNull(zero.counts).brightOnly)
        assertNull(zero.legacyFit) // legacy positive-depth filter unchanged
        val positive=verify(List(96){i->row(i*.125,if(i%16==3||i%16==4)-.03125 else 0.0)},
            "MEASURED_FINITE_POSITIVE")
        assertTrue(checkNotNull(positive.rawScore)>0.0)
        assertNotNull(positive.legacyFit)
        assertTrue(checkNotNull(positive.counts).brightOnly>0L)
        val uncovered=verify(List(3){row(0.0,0.0)},"NO_ESTIMABLE_WINDOW")
        assertEquals(expected,checkNotNull(uncovered.counts).noInformation)
        assertNull(uncovered.rawScore)
        val overflow=verify(List(11){i->row(i*.125,if(i==3)Double.MAX_VALUE/2 else 0.0)},
            "NONREPRESENTABLE_WINDOW_SCORE_UNAVAILABLE")
        assertTrue(checkNotNull(overflow.counts).nonrepresentable>0L)
        assertNull(overflow.rawScore)
        val invalid=prepared.measureFixedRankStatusV1(1e-20,::checkBudget)
        assertEquals("INVALID_NATIVE_INPUT",invalid.status)
        assertNull(invalid.counts);assertNull(invalid.rawScore)
        assertNull(prepared.legacyRawWordsForStatusParityV1(1e-20))
        assertEquals("INVALID_PERIOD",prepared.measureFixedRankStatusV1(Double.NaN,::checkBudget).status)
        assertNull(astropy.prepare(listOf(flat.first(),com.synthesis.engine.xilon.RawFitsCadence(1.0,1.0,0.0,null))))
        println("ACTUAL_VENDOR_STATUS_AND_LEGACY_RAW_PARITY_PASS_NO_WORKER_NO_FAP")
    }

    @Test fun resumesExactRankRosterAcrossTimeSlicesAndScopeChanges() {
        val root = Files.createTempDirectory("hunter-alternatives").toFile()
        try {
            val periods = listOf(2.0, 4.0, 8.0)
            fun worker(identity: String = "sha-A-B", planned: List<Double> = periods) =
                HunterAlternativeCheckpoint(root, identity, 2, "DISCOVERY_GATE", planned)
            fun scored(period: Double): JSONObject? = period.takeUnless { it == 4.0 }?.let {
                JSONObject().put("period",it).put("B_supported",2)
            }
            val none = worker().resume({}, { true }) { error("must yield before evaluating the first trial") }
            assertFalse(none.complete)
            assertEquals(0,none.outcomes.size)
            val work = arrayListOf<Double>()
            val partial = worker().resume({}, { work.size == 1 }) { work += it; scored(it) }
            assertFalse(partial.complete)
            assertEquals(periods.take(1),work)
            val afterStop = worker().resume({}, { false }) {
                throw HunterAlternativeCheckpoint.SliceExpired()
            }
            assertEquals(1, afterStop.outcomes.size)
            val done = worker().resume({}, { false }) { work += it; scored(it) }
            assertTrue(done.complete)
            assertEquals(periods,work)
            assertEquals("NO_ESTIMABLE_BOX",done.outcomes[1].getString("outcome"))
            assertFalse(done.outcomes[1].has("box"))
            val uninterrupted = worker("uninterrupted").resume({}, { false }, ::scored)
            assertEquals(uninterrupted.outcomes.map { it.toString() },done.outcomes.map { it.toString() })
            assertEquals(3,done.required)
            assertEquals(0,worker("revised-FITS").resume({}, {true}) { error("old proof leaked") }.outcomes.size)
            assertEquals(0,worker(planned=periods.reversed()).resume({}, {true}) { error("old rank leaked") }.outcomes.size)
        } finally { root.deleteRecursively() }
    }

    @Test fun corruptRankMustBeRecomputedBeforeCompletion() {
        val root = Files.createTempDirectory("hunter-alternatives").toFile()
        try {
            fun worker() = HunterAlternativeCheckpoint(root,"sha-A-B",1,"DISCOVERY_GATE",listOf(2.0,4.0))
            assertTrue(worker().resume({}, { false }) { JSONObject().put("period",it) }.complete)
            val rank0 = root.walkTopDown().single { it.name == "0.json" }
            rank0.writeText(rank0.readText().replace("\"period\":2", "\"period\":7"))
            assertFalse(worker().resume({}, { true }) { error("no computation allowed") }.complete)
            val calls = mutableListOf<Double>()
            val corrected = worker().resume({}, { false }) { calls += it; JSONObject().put("period",it) }
            assertTrue(corrected.complete)
            assertEquals(listOf(2.0), calls)
            assertEquals(2.0, corrected.outcomes[0].getJSONObject("box").getDouble("period"),0.0)
        } finally { root.deleteRecursively() }
    }

    @Test fun nativeEvidenceRetainsLowerRankRepeatWithoutSelectingOnB() {
        val root = Files.createTempDirectory("hunter-native-all-trials").toFile()
        try {
            val periods = listOf(4.0,4.1,8.0)
            fun worker() = HunterAlternativeCheckpoint(root,"sha-A-B",1,"ASTROPY_NATIVE_REVIEW",periods)
            fun fit(period: Double): JSONObject? = when(period) {
                4.0 -> JSONObject().put("periodDays",period).put("logLikelihood",100.0)
                    .put("fixedBStatus","CONTROL_ALERT").put("promotion",true)
                4.1 -> JSONObject().put("periodDays",period).put("logLikelihood",80.0)
                    .put("fixedBStatus","REPEATED")
                else -> null
            }
            val work = arrayListOf<Double>()
            val partial = worker().resume({}, {work.size == 1}) { work += it; fit(it) }
            assertFalse(partial.complete)
            assertThrows(IllegalArgumentException::class.java) {
                summarizeNativeTrialEvidence(JSONObject(),partial)
            }
            val complete = worker().resume({}, {false}) {work += it; fit(it)}
            assertEquals(periods,work)
            val summary = summarizeNativeTrialEvidence(JSONObject().put("promotion",false),complete)
            assertEquals("PARTIAL",summary.getString("status"))
            assertEquals(2,summary.getInt("evaluated"))
            assertEquals(3,summary.getInt("completedTrials"))
            assertEquals(4.0,summary.getDouble("periodDays"),0.0)
            assertEquals("CONTROL_ALERT",summary.getString("fixedBStatus"))
            assertFalse(summary.getBoolean("promotion"))
            assertEquals("REPEATED",summary.getJSONArray("trialOutcomes").getJSONObject(1)
                .getJSONObject("box").getString("fixedBStatus"))
            assertEquals("NO_ESTIMABLE_BOX",summary.getJSONArray("trialOutcomes").getJSONObject(2)
                .getString("outcome"))
            assertEquals(0,HunterAlternativeCheckpoint(root,"sha-A-B",1,"DISCOVERY_GATE",periods)
                .resume({},{true}) {error("cross-engine proof leaked")}.outcomes.size)
        } finally { root.deleteRecursively() }
    }

    @Test fun exactByteCommitDoesNotRequireJsonPropertyOrder() {
        val root = Files.createTempDirectory("hunter-many-fields").toFile()
        try {
            fun worker() = HunterAlternativeCheckpoint(root,"sha-A-B",1,"ASTROPY_NATIVE_REVIEW",listOf(1.0))
            val many = JSONObject()
            // 30 distinct keys force org.json map rehashing on the JVM.
            for(i in 0 until 30) many.put("trial_field_$i",i.toDouble()/7)
            assertTrue(worker().resume({},{false}) {many}.complete)
            val read = worker().resume({},{false}) {error("durable proof lost")}.outcomes.single().getJSONObject("box")
            for(i in 0 until 30) assertEquals(i.toDouble()/7,read.getDouble("trial_field_$i"),0.0)
        } finally {root.deleteRecursively()}
    }

    // Actual numerical evaluator on explicitly synthetic cadences; no MAST or JNI.
    private fun actualEngine(): com.synthesis.engine.xilon.TessFitsLightCurveEngine {
        val api = java.lang.reflect.Proxy.newProxyInstance(
            com.synthesis.data.remote.api.MastPortalApi::class.java.classLoader,
            arrayOf(com.synthesis.data.remote.api.MastPortalApi::class.java)
        ) { _, _, _ -> error("synthetic test must not access network") } as com.synthesis.data.remote.api.MastPortalApi
        return com.synthesis.engine.xilon.TessFitsLightCurveEngine(api, okhttp3.OkHttpClient())
    }

    private fun syntheticRows(start: Double = 0.0): List<com.synthesis.engine.xilon.RawFitsCadence> =
        List(400) { i ->
            val t = start + i * .013
            val f = if (kotlin.math.abs(Math.IEEEremainder(t-.25,1.0)) < .035) -.012 else .0001 * (i%7)
            com.synthesis.engine.xilon.RawFitsCadence(t,1+f,f,.0003)
        }

    @Test fun actualFixedRefitExposesMeasuredZeroAndUnavailableSeparately() {
        val e=actualEngine()
        val rows=syntheticRows()
        val positive=checkNotNull(e.refitFixedBoxScoreForReview(rows,1.0) {})
        assertFalse(positive.isSignificant)
        assertEquals(0.0,positive.sde,0.0)
        assertTrue(checkNotNull(positive.maximumSignalResidue)>0.0)
        assertEquals(positive.diagnosticBox,e.refitFixedBoxForReview(rows,1.0) {})
        val raw=fixedRankNomination(positive)
        assertEquals("FINITE_UNCENSORED_SCORE",raw.getString("scoreStatus"))
        assertEquals(positive.maximumSignalResidue!!,raw.getDouble("rawScore"),0.0)
        assertEquals("ESTIMABLE_A_BOX",raw.getString("boxStatus"))
        assertFalse(raw.getBoolean("usesHoldoutFlux"))
        val samePhase=List(20){i->com.synthesis.engine.xilon.RawFitsCadence(
            i.toDouble(),1.0+i*.0001,i*.0001,.0003)}
        val noWindow=checkNotNull(e.refitFixedBoxScoreForReview(samePhase,1.0) {})
        assertEquals(0.0,checkNotNull(noWindow.maximumSignalResidue),0.0)
        assertEquals(0,checkNotNull(noWindow.fixedTrialEstimableWindows))
        val convention=fixedRankNomination(noWindow)
        assertTrue(convention.isNull("rawScore"))
        assertEquals(0.0,convention.getDouble("engineRawScoreConvention"),0.0)
        assertEquals("EXECUTED_NO_ESTIMABLE_WINDOW_ZERO_CONVENTION",convention.getString("engineStatus"))
        // Nonconstant balanced flux in two occupied phase bins gives a real
        // evaluated zero contrast, distinct from an unestimable template.
        val balanced=List(20){i->
            val phase=if(i%2==0)0.0 else .5
            val t=(i/2).toDouble()+phase
            val f=if((i/2)%2==0) .001 else -.001
            com.synthesis.engine.xilon.RawFitsCadence(t,1.0+f,f,.0003)
        }
        val measuredZero=checkNotNull(e.refitFixedBoxScoreForReview(balanced,1.0) {})
        assertTrue(checkNotNull(measuredZero.fixedTrialEstimableWindows)>0)
        assertEquals(0.0,checkNotNull(measuredZero.maximumSignalResidue),0.0)
        assertNull(measuredZero.diagnosticBox)
        val zero=fixedRankNomination(measuredZero)
        assertEquals("FINITE_UNCENSORED_SCORE",zero.getString("scoreStatus"))
        assertEquals("NO_ESTIMABLE_BOX_WITH_MEASURED_SCORE",zero.getString("boxStatus"))
        assertEquals(0.0,zero.getDouble("rawScore"),0.0)
        // Finite inputs can still overflow a normalized contrast square.
        // Such a trial retains the engine convention but no rankable raw value.
        val extreme=balanced.map {
            val f=if((it.btjd%1.0)==0.0) 1e200 else -1e200
            it.copy(rawFlux=1.0+f,detrendedFlux=f,fluxError=1.0)
        }
        val overflow=checkNotNull(e.refitFixedBoxScoreForReview(extreme,1.0) {})
        assertTrue(checkNotNull(overflow.fixedTrialNonrepresentableWindows)>0)
        val invalidNumeric=fixedRankNomination(overflow)
        assertTrue(invalidNumeric.isNull("rawScore"))
        assertEquals("EXECUTED_NONREPRESENTABLE_WINDOW_SCORE_UNAVAILABLE",invalidNumeric.getString("engineStatus"))
        val flat=rows.map{it.copy(rawFlux=1.0,detrendedFlux=0.0)}
        val unavailable=fixedRankNomination(e.refitFixedBoxScoreForReview(flat,1.0) {})
        assertEquals("SCORE_UNAVAILABLE",unavailable.getString("scoreStatus"))
        assertTrue(unavailable.isNull("rawScore"))
        assertTrue(unavailable.isNull("rawScoreBits"))
        assertTrue(nativeRankNomination(null).isNull("rawScore"))
    }

    @Test fun actualRankASealPrecedesBAndSurvivesSliceAndCorruption() {
        val root=Files.createTempDirectory("hunter-sealed-rank").toFile()
        try {
            val e=actualEngine();val discovery=syntheticRows();val holdout=syntheticRows(10.0)
            val lane="KOTLIN_FIXED_SIGNAL_RESIDUE_V1";val bIdentity="a".repeat(64)
            fun work()=HunterAlternativeCheckpoint(root,"grid",1,"DISCOVERY_GATE",listOf(1.0))
            var aCalls=0;var bCalls=0;var expire=false
            fun nominate(period:Double):JSONObject {
                aCalls++
                return fixedRankNomination(e.refitFixedBoxScoreForReview(discovery,period) {}).also{expire=true}
            }
            fun held(geometry:JSONObject):JSONObject {
                bCalls++
                assertTrue(root.walkTopDown().any{it.name=="0-A.json"})
                return evaluateSealedKotlinTrial(geometry,discovery,holdout,{}) { data,p,t,h ->
                    val shape=e.computeOddEvenAndSecondary(data,p,t,h)
                    com.synthesis.engine.xilon.PlanetHunterPolicy.passesVeto(shape.oddEvenSigmaDiff,shape.secondarySnr)
                }
            }
            val partial=work().resumeSealed(bIdentity,lane,{}, {expire},::nominate,::held)
            assertFalse(partial.complete);assertEquals(1,aCalls);assertEquals(0,bCalls)
            assertEquals("SELECTED_RANK_REVIEW_INCOMPLETE",partial.discoveryScoreEvidence().getString("status"))
            expire=false
            val done=work().resumeSealed(bIdentity,lane,{}, {expire},{error("A must not refit")},::held)
            assertTrue(done.complete);assertEquals(1,bCalls)
            val result=done.outcomes.single()
            val payload=result.getString("aSealPayload")
            assertEquals(result.getString("aSealSha256"),HunterResumableTransport.sha(payload.toByteArray(Charsets.UTF_8)))
            val nomination=JSONObject(payload).getJSONObject("row")
            assertEquals(nomination.getDouble("rawScore"),result.getJSONObject("discoveryScore").getDouble("rawScore"),0.0)
            assertEquals("ALL_SELECTED_RANK_RAW_SCORES_RETAINED",done.discoveryScoreEvidence().getString("status"))
            assertTrue(done.discoveryScoreEvidence().isNull("completeSearchFamilyMaximum"))
            assertTrue(work().resumeSealed(bIdentity,lane,{}, {true},{error("already sealed A")},{error("already sealed B")}).complete)
            // Damage B while recomputing its envelope hash: semantic checks, not
            // merely hash mismatch, must reject an impossible returned row.
            val bFile=root.walkTopDown().single{it.name=="0-B.json"}
            val bad=JSONObject(bFile.readText().substringAfter('\n'))
            bad.getJSONObject("row").getJSONObject("box").put("holdoutSupported",Int.MAX_VALUE)
            val badPayload=bad.toString()
            bFile.writeText(HunterResumableTransport.sha(badPayload.toByteArray(Charsets.UTF_8))+"\n"+badPayload)
            assertFalse(work().resumeSealed(bIdentity,lane,{}, {true},{error("A already sealed")},{error("slice expired")}).complete)
            assertTrue(work().resumeSealed(bIdentity,lane,{}, {false},{error("A already sealed")},::held).complete)
            assertEquals(2,bCalls)
            // A payload tampering must not permit recovery of dependent B.
            val aFile=root.walkTopDown().single{it.name=="0-A.json"}
            aFile.writeText(aFile.readText()+" ")
            assertFalse(work().resumeSealed(bIdentity,lane,{}, {true},{error("A invalid but slice expired")},{error("B dependent")}).complete)
            assertFalse(work().resumeSealed("b".repeat(64),lane,{}, {true},{error("different B identity")},{error("different B identity")}).complete)
        } finally {root.deleteRecursively()}
    }

    @Test fun unavailableRankAndNativeNoBoxDoNotBecomeZeroOrReuseOldJournal() {
        val root=Files.createTempDirectory("hunter-sealed-scope").toFile()
        try {
            fun work()=HunterAlternativeCheckpoint(root,"grid",1,"ASTROPY_NATIVE_REVIEW",listOf(1.0))
            assertTrue(work().resume({}, {false}) {JSONObject().put("period",it)}.complete)
            val lane="ASTROPY_FIXED_LOGLIKELIHOOD_V1";val b="c".repeat(64)
            assertFalse(work().resumeSealed(b,lane,{}, {true},{error("V2 not valid V3")},{error("no B")}).complete)
            val r=work().resumeSealed(b,lane,{}, {false},{nativeRankNomination(null)},{error("unavailable A has no B")})
            assertTrue(r.complete)
            assertEquals("NO_ESTIMABLE_BOX",r.outcomes.single().getString("outcome"))
            assertEquals("NOT_RUN_NO_ESTIMABLE_A_BOX",r.outcomes.single().getString("holdoutEvaluation"))
            assertTrue(r.outcomes.single().getJSONObject("discoveryScore").isNull("rawScore"))
            val scores=r.discoveryScoreEvidence()
            assertEquals(0,scores.getInt("finiteRawScoreRanks"))
            assertEquals(1,scores.getInt("unavailableRawScoreRanks"))
            assertEquals("SELECTED_RANK_SCORES_UNAVAILABLE_OR_PARTIAL",scores.getString("status"))
            assertTrue(root.walkTopDown().any{it.name=="0.json"})
        } finally {root.deleteRecursively()}
    }

    @Test fun invalidBAndCancellationCannotProduceCompletedRank() {
        val root=Files.createTempDirectory("hunter-sealed-invalid").toFile()
        try {
            val lane="ASTROPY_FIXED_LOGLIKELIHOOD_V1";val b="d".repeat(64)
            fun work(periods:List<Double> = listOf(1.0))=HunterAlternativeCheckpoint(root,"grid",1,"ASTROPY_NATIVE_REVIEW",periods)
            fun nominate(p:Double)=nativeRankNomination(com.synthesis.engine.xilon.AstropyBls.Fit(
                p,.25,.012,.0003,.07,21.0,10.0))
            assertThrows(java.util.concurrent.CancellationException::class.java){
                work().resumeSealed(b,lane,{}, {false},{throw java.util.concurrent.CancellationException()},{error("B before A")})
            }
            assertFalse(root.walkTopDown().any{it.name.endsWith("-A.json")})
            assertThrows(IllegalArgumentException::class.java){
                work().resumeSealed(b,lane,{}, {false},::nominate){g->
                    JSONObject(g.toString()).put("fixedBStatus","REPEATED").put("coveredB",2)
                        .put("supportedB",3).put("controlB",0).put("B_controlCoverage",true)
                        .put("B_phaseControls",org.json.JSONArray()).put("A_morphologyPass",true)
                        .put("B_morphologyPass",true)
                }
            }
            assertTrue(root.walkTopDown().any{it.name=="0-A.json"})
            assertFalse(root.walkTopDown().any{it.name=="0-B.json"})
            val discovery=syntheticRows();val holdout=syntheticRows(10.0)
            val done=work().resumeSealed(b,lane,{}, {false},{error("A refitted")}){
                evaluateSealedNativeTrial(it,discovery,holdout,{}) {_,_,_,_->true}
            }
            assertTrue(done.complete)
            assertEquals(21.0,done.outcomes.single().getJSONObject("discoveryScore").getDouble("rawScore"),0.0)
            assertThrows(IllegalArgumentException::class.java){work(listOf(1.0,1.0))}
        } finally {root.deleteRecursively()}
    }

    @Test fun coherentRawGainExposedOnlyAfterCompletedLocalSearch() {
        val rows=syntheticRows()
        val result=com.synthesis.engine.xilon.HunterCoherentShadow.searchSingleDiscovery(
            rows,1.0,.6,2.0,.07)
        assertEquals("SHADOW_LOCAL_ONLY",result.state)
        assertEquals(checkNotNull(result.best).improvement,checkNotNull(result.maximumConditionalWhiteGain),0.0)
        assertTrue(checkNotNull(result.evaluatedFiniteInformationTemplates)>0)
        val flat=rows.map{it.copy(rawFlux=1.0,detrendedFlux=0.0)}
        val measuredZero=com.synthesis.engine.xilon.HunterCoherentShadow.searchSingleDiscovery(flat,1.0,.6,2.0,.07)
        assertEquals("NO_POSITIVE_BOX",measuredZero.state)
        assertTrue(checkNotNull(measuredZero.evaluatedFiniteInformationTemplates)>0)
        assertEquals(0.0,checkNotNull(measuredZero.maximumConditionalWhiteGain),0.0)
        fun cluster(start:Double)=List(40){ i ->
            val t=start+i*1e-8
            com.synthesis.engine.xilon.RawFitsCadence(t,1.0,0.0,.0003)
        }
        val noTemplate=com.synthesis.engine.xilon.HunterCoherentShadow.search(
            cluster(0.0),cluster(1.2),1.0,.6,2.0,doubleArrayOf(.07))
        assertEquals("NO_POSITIVE_BOX",noTemplate.state)
        assertEquals(0L,checkNotNull(noTemplate.evaluatedFiniteInformationTemplates))
        assertNull(noTemplate.maximumConditionalWhiteGain)
        val invalid=com.synthesis.engine.xilon.HunterCoherentShadow.searchSingleDiscovery(
            rows.take(1),1.0,.6,2.0,.07)
        assertNull(invalid.maximumConditionalWhiteGain)
    }
}
