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
}
