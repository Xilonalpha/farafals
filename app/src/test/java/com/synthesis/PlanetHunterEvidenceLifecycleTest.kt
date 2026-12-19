package com.synthesis

import com.google.gson.JsonParser
import com.synthesis.service.worker.PlanetHunterEvidenceExport as Export
import com.synthesis.service.worker.PlanetHunterRunResume as Resume
import org.junit.Assert.*
import org.junit.Test

class PlanetHunterEvidenceLifecycleTest {
    private val hash="a".repeat(64)
    private fun snapshot(review:String?=null,run:String?=null) =
        Export.Snapshot(review,run,"SOUTH_97_98","status cu virgulă, ghilimele \"ok\"",2,if(review==null) 0 else 1,123)
    private val candidate="""{"review":"LOCAL_REPEATED_SIGNAL_ONLY_NOT_A_CONFIRMED_PLANET","tic":42,
        "shaA":"$hash","shaB":"$hash","fileA":"first.fits","fileB":"second.fits","depth":1234.5,
        "B_covered":4,"B_supported":4,"roster":{"archivesSha":"candidate-index","pair":"SOUTH_1_2"}}""".trimIndent()

    @Test fun noResultExportsOnlyProvenanceAndExplicitUnavailableUncertainties() {
        val frozen=snapshot(run="""{"archivesSha":"last-index","lastTic":37}""")
        val json=JsonParser.parseString(Export.json(frozen)).asJsonObject
        assertEquals("NO_REVIEW_AVAILABLE",json["status"].asString)
        assertTrue(json["candidate"].isJsonNull)
        assertTrue(json["period_uncertainty_days"].isJsonNull)
        assertEquals("UNAVAILABLE_NOT_ESTIMATED",json["fap_status"].asString)
        assertEquals("last-index",json["last_run_receipt"].asJsonObject["archivesSha"].asString)
        assertTrue(Export.csv(frozen).contains("ghilimele \"\"ok\"\""))
        assertTrue(Export.csv(frozen).contains("\"last-index\""))
    }
    @Test fun candidateSourceRemainsFrozenWhenNewRollupIsDifferent() {
        val frozen=snapshot(candidate,"""{"archivesSha":"new-index"}""")
        val json=JsonParser.parseString(Export.json(frozen)).asJsonObject
        assertEquals("candidate-index",json["candidate"].asJsonObject["roster"].asJsonObject["archivesSha"].asString)
        assertEquals("new-index",json["last_run_receipt"].asJsonObject["archivesSha"].asString)
        assertEquals("SINTESYS-Hunter-TIC-42.csv",Export.filename(frozen,"csv"))
        val csv=Export.csv(frozen)
        assertTrue(csv.contains("\"candidate-index\"")); assertFalse(csv.contains("new-index"))
        assertTrue(csv.contains("\"1234.5\"")); assertTrue(csv.contains("\"second.fits\""))
        assertTrue(Export.json(snapshot(candidate.replace(hash,"???"))).contains("NO_REVIEW_AVAILABLE"))
    }
    @Test fun interruptedJobReusesFrozenPairAndRemainingQuota() {
        val afterOne=Resume.Checkpoint("SOUTH_1_2",1,0)
        val resumed=Resume.resume(afterOne,"SOUTH_97_98",true,1234)!!
        assertEquals("SOUTH_1_2",resumed.pair); assertEquals(1,resumed.resolved)
        val completed=afterOne.copy(resolved=2,doneAt=1000)
        assertNull(Resume.resume(completed,"SOUTH_97_98",true,Long.MAX_VALUE))
        assertNull(Resume.resume(completed,"SOUTH_97_98",false,2000))
        assertNull(Resume.resume(completed,"SOUTH_97_98",false,500))
        val next=Resume.resume(completed,"SOUTH_97_98",false,2000+Resume.RUN_REPLAY_GUARD_MS)!!
        assertEquals("SOUTH_97_98",next.pair); assertEquals(0,next.resolved)
    }
}
