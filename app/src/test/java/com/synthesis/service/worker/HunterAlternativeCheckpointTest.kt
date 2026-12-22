package com.synthesis.service.worker

import java.nio.file.Files
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class HunterAlternativeCheckpointTest {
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
}
