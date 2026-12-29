package com.synthesis

import com.synthesis.engine.astrometry.AstrometryEngine
import com.synthesis.engine.exoplanet.RealTransitPlannerEngine
import com.synthesis.engine.exoplanet.TransitPlannerFilter
import com.synthesis.engine.exoplanet.TransitTwilight
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.*
import org.junit.Test

class TransitPlannerSnapshotTest {
    @Test fun siteZoneTwilightAndOnlyReturnedServerRowsAreCarriedIntoTheSnapshot() = runBlocking {
        var requests = 0
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val query = requireNotNull(chain.request().url.queryParameter("query"))
            requests++
            assertTrue(query.contains("pl_tranmid_systemref = 'BJD-TDB'"))
            val body = when (requests) {
                1 -> """[
{"pl_name":"A test","ra":13,"dec":37,"pl_orbper":2.5,"pl_tranmid":2459000,
"pl_tranmid_systemref":"BJD-TDB","pl_tranmid_reflink":"Ref","pl_orbper_reflink":"Ref",
"pl_trandur":2.0,"pl_trandep":0.2,"sy_vmag":10},
{"pl_name":"B test","ra":13,"dec":37,"pl_orbper":2.5,"pl_tranmid":2459000,
"pl_tranmid_systemref":"BJD-TDB","pl_tranmid_reflink":"Ref","pl_orbper_reflink":"Ref",
"pl_trandur":2.0,"pl_trandep":0.2,"sy_vmag":18}
]"""
                2 -> {
                    assertTrue(query.contains("pl_name > 'B test'"))
                    "[]"
                }
                else -> error("Traversal must end on the empty page")
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        val filter = TransitPlannerFilter(maxVisualMagnitude = 12.0, twilight = TransitTwilight.ASTRONOMICAL)
        val snapshot = RealTransitPlannerEngine(client, AstrometryEngine())
            .computeUpcomingObservableTransits(37.35, 13.95, "manual", lookaheadDays = 1,
                minAltitudeDeg = 31.0, filter = filter, observerZoneId = "Europe/Rome").getOrThrow()
        assertEquals(2, requests)
        assertEquals("manual", snapshot.observerLabel)
        assertEquals("Europe/Rome", snapshot.observerZoneId)
        assertEquals(31.0, snapshot.minMidpointAltitudeDeg, 0.0)
        assertEquals(TransitTwilight.ASTRONOMICAL, snapshot.filter.twilight)
        assertEquals(2, snapshot.archiveRowsRead) // Rows returned by the prefiltered query.
        assertEquals(1, snapshot.planetsEvaluated)
        assertEquals(1, snapshot.archiveRowsRead - snapshot.planetsEvaluated)
    }
}
