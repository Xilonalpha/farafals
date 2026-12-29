package com.synthesis.data.repository

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.time.LocalDate
import java.time.Instant

class InvestigationHorizonsResumeTest {
    @get:Rule val folder = TemporaryFolder()

    private val first = LocalDate.of(2024, 1, 1)
    private val middle = LocalDate.of(2024, 1, 8)
    private val last = LocalDate.of(2024, 1, 15)
    private val scope = HorizonsDailyScope.from("499", "500@399", first.toString(), last.toString(), "1d", "OBSERVER")!!

    private fun fixture(from: LocalDate, to: LocalDate, prefix: String = ""): String =
        java.util.zip.GZIPInputStream(requireNotNull(javaClass.getResourceAsStream(
            "/investigation_horizons_resume/%s%02d-%02d.txt.gz".format(java.util.Locale.US, prefix, from.dayOfMonth, to.dayOfMonth),
        ))).bufferedReader().use { it.readText() }

    @Test fun liveJplFixturesResumeWithoutRefetchAndExactlyMatchMonolithicOfficialResponse() = runBlocking {
        val dir = folder.newFolder()
        val requests = mutableListOf<Pair<LocalDate, LocalDate>>()
        var interrupted = true
        val rows = mutableListOf<String>()
        suspend fun run() = walkResumableHorizonsDaily(dir,scope,fetch = { a,b ->
            if (interrupted && a == middle) throw IOException("deliberate interruption before second transfer")
            requests += a to b
            fixture(a,b).reader()
        }) { rows.add(it) }
        try {
            run()
            fail("Expected interruption")
        } catch (_: IOException) {}
        assertEquals(8, rows.size)
        interrupted = false
        rows.clear()
        val proof = run()
        assertEquals(listOf(first to middle, middle to last), requests)
        assertEquals(HorizonsDailyResume(15,1), proof)
        assertEquals(parseInvestigationHorizonsTable(fixture(first,last), "OBSERVER"), rows)
        assertEquals(15, rows.map { it.substringBefore(',') }.toSet().size)
    }

    @Test fun missingEpochTimescaleMismatchAndChangedOverlapCannotSeal() = runBlocking {
        val variations = listOf<(String) -> String>(
            { text -> text.lineSequence().filterNot { it.trimStart().startsWith("2024-Jan-10 00:00,") }.joinToString("\n") },
            { it.replace("Date__(UT)__HR:MN", "Date__(TT)__HR:MN") },
            { text -> text.lineSequence().joinToString("\n") { if (it.trimStart().startsWith("2024-Jan-08")) "$it invalid" else it } },
        )
        for (mutate in variations) {
            val root = folder.newFolder()
            try {
                walkResumableHorizonsDaily(root,scope,fetch = { a,b ->
                    fixture(a,b).let { if (a == middle) mutate(it) else it }.reader()
                }) {}
                fail("Invalid scientific boundary was accepted")
            } catch (_: IllegalStateException) {}
        }
    }

    @Test fun liveJplVectorsReuseFirstWindowAndExactlyMatchMonolithicTdbRows() = runBlocking {
        val vectors = scope.copy(type = "VECTORS")
        assertNotEquals(vectors.key, scope.key)
        val root = folder.newFolder()
        val rows = mutableListOf<String>()
        val requested = mutableListOf<LocalDate>()
        var failTransfer = true
        suspend fun run() = walkResumableHorizonsDaily(root, vectors, fetch = { a,b ->
            if (a == middle && failTransfer) throw IOException("deliberate interruption")
            requested += a
            fixture(a,b,"vector-").reader()
        }) { rows.add(it) }
        try {
            run()
            fail("Expected interruption")
        } catch (_: IOException) {}
        failTransfer = false
        rows.clear()
        assertEquals(HorizonsDailyResume(15,1), run())
        assertEquals(listOf(first,middle), requested)
        assertEquals(parseInvestigationHorizonsTable(fixture(first,last,"vector-"), "VECTORS"), rows)
    }

    @Test fun vectorsFailClosedOnEpochFrameUnitsAndSeamMutations() = runBlocking {
        val vectors = scope.copy(type = "VECTORS")
        val mutations = listOf<(String) -> String>(
            { it.replaceFirst("2460317.500000000", "2460317.500001000") },
            { it.replace("Ecliptic of J2000.0", "ICRF") },
            { it.replace("KM-S", "AU-D") },
            { it.lineSequence().joinToString("\n") { row -> if (row.startsWith("2460317.500000000")) "$row extrapolated" else row } },
        )
        for (mutate in mutations) {
            val root = folder.newFolder()
            try {
                walkResumableHorizonsDaily(root,vectors,fetch = { a,b ->
                    fixture(a,b,"vector-").let { if (a == middle) mutate(it) else it }.reader()
                }) {}
                fail("Invalid TDB vector segment was accepted")
            } catch (_: IllegalStateException) {}
        }
    }

    @Test fun subdailyActualJplTdbVectorsResumeAndMatchEveryOriginalRow() = runBlocking {
        val split = first.plusDays(1)
        val stop = first.plusDays(2)
        val vectors = HorizonsDailyScope.from("499","500@399",first.toString(),stop.toString(),"30m","VECTORS")!!
        val root = folder.newFolder()
        val rows = mutableListOf<String>()
        val requested = mutableListOf<LocalDate>()
        var failTransfer = true
        suspend fun run() = walkResumableHorizonsDaily(root, vectors, fetch = { a,b ->
            if (a == split && failTransfer) throw IOException("deliberate interruption")
            requested += a
            fixture(a,b,"subdaily-").reader()
        }) { rows.add(it) }
        try {
            run()
            fail("Expected interruption")
        } catch (_: IOException) {}
        assertEquals(49, rows.size)
        failTransfer = false
        rows.clear()
        assertEquals(HorizonsDailyResume(97,1), run())
        assertEquals(listOf(first,split), requested)
        assertEquals(parseInvestigationHorizonsTable(fixture(first,stop,"subdaily-"), "VECTORS"), rows)
        assertNull(HorizonsDailyScope.from("499","500@399",first.toString(),stop.toString(),"7m","VECTORS"))
        assertNull(HorizonsDailyScope.from("499","500@399",first.toString(),stop.toString(),"30m","OBSERVER"))
    }

    @Test fun retrievalTimeSurvivesReplayAndRejectsFutureStaleOrTamperedReceipts() = runBlocking {
        val root = folder.newFolder()
        val from = Instant.parse("2026-12-01T10:00:00Z")
        var now = from
        var fetched = 0
        val notes = mutableListOf<String>()
        suspend fun run() = walkResumableHorizonsDaily(root, scope, fetch = { a,b ->
            fetched++
            fixture(a,b).reader()
        }, clock = { now }, saveSource = {
            if (it.startsWith("JPL daily segment")) notes += it
        }) {}
        assertEquals(0, run().resumedSegments)
        now = from.plusSeconds(60)
        notes.clear()
        assertEquals(2, run().resumedSegments)
        assertEquals(2, fetched)
        assertTrue(notes.all { "retrieved UTC $from, checkpoint replay true" in it })
        val file = root.walk().first { it.name.endsWith(".segment") }
        file.writeText(file.readText().replace(from.toString(), from.minusSeconds(1).toString()))
        assertEquals(1, run().resumedSegments)
        now = from.minusSeconds(60)
        assertEquals(0, run().resumedSegments)
        now = from.plusSeconds(86_400)
        assertEquals(0, run().resumedSegments)
    }

    @Test fun nonDailyUnpinnedAndNonObserverModesRemainOnOriginalPath() {
        assertNull(HorizonsDailyScope.from("499","500@399",first.toString(),last.toString(),"1min","OBSERVER"))
        assertNull(HorizonsDailyScope.from("499","500@399",first.toString(),last.toString(),"1d","ELEMENTS"))
        assertNull(HorizonsDailyScope.from("499","500@399","2024-02-30",last.toString(),"1d","OBSERVER"))
        assertNull(HorizonsDailyScope.from("Mars","500@399",first.toString(),last.toString(),"1d","OBSERVER"))
    }
}
