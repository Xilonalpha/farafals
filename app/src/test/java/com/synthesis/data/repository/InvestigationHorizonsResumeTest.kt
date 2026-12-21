package com.synthesis.data.repository

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.time.LocalDate

class InvestigationHorizonsResumeTest {
    @get:Rule val folder = TemporaryFolder()

    private val first = LocalDate.of(2024, 1, 1)
    private val middle = LocalDate.of(2024, 1, 8)
    private val last = LocalDate.of(2024, 1, 15)
    private val scope = HorizonsDailyScope.from("499", "500@399", first.toString(), last.toString(), "1d", "OBSERVER")!!

    private fun fixture(from: LocalDate, to: LocalDate): String =
        java.util.zip.GZIPInputStream(requireNotNull(javaClass.getResourceAsStream(
            "/investigation_horizons_resume/%02d-%02d.txt.gz".format(java.util.Locale.US, from.dayOfMonth, to.dayOfMonth),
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

    @Test fun nonDailyUnpinnedAndNonObserverModesRemainOnOriginalPath() {
        assertNull(HorizonsDailyScope.from("499","500@399",first.toString(),last.toString(),"1min","OBSERVER"))
        assertNull(HorizonsDailyScope.from("499","500@399",first.toString(),last.toString(),"1d","VECTORS"))
        assertNull(HorizonsDailyScope.from("Mars","500@399",first.toString(),last.toString(),"1d","OBSERVER"))
    }
}
