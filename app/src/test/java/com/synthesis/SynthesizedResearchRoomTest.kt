package com.synthesis

import androidx.room.Room
import com.synthesis.data.local.SynthesisDatabase
import com.synthesis.data.local.entity.SynthesizedResearchEntity
import com.synthesis.data.repository.SynthesizedResearchRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [36], manifest = Config.NONE)
class SynthesizedResearchRoomTest {
    private suspend fun withDatabase(block: suspend (SynthesisDatabase) -> Unit) {
        val db = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), SynthesisDatabase::class.java).build()
        try {
            block(db)
        } finally {
            db.close()
        }
    }

    private fun report(id: String, title: String = "Other", target: String = "", summary: String = "",
                       bookmark: Boolean = false, details: String = "{}") =
        SynthesizedResearchEntity(id, title, target, "EXOPLANET", summary, details, 0f, 0, timestamp = 42L, isBookmarked = bookmark)

    @Test fun literalSearchPreservesAccentsAndEscapesNoCharacters() { runBlocking {
        withDatabase { database ->
            val repo = SynthesizedResearchRepository(database.synthesizedResearchDao())
            repo.saveAllResearch(listOf(
                report("a", "précision 90%"), report("b", target = "TIC_001"),
                report("c", summary = "ȘTIINȚĂ Straße \\ analysis"),
                report("d", "precision 900", "TICX001"), report("e", target = "O'Brien"),
            ))
            suspend fun ids(query: String) = repo.readArchivePage(query, "exoplanet", false, 0).rows.map { it.id }
            assertEquals(listOf("a"), ids("%"))
            assertEquals(listOf("b"), ids("_"))
            assertEquals(listOf("c"), ids("\\"))
            assertEquals(listOf("c"), ids("știință"))
            assertEquals(listOf("a"), ids("PRÉCISION"))
            assertEquals(listOf("e"), ids("'"))
            assertEquals(emptyList<String>(), ids("%_"))
        }
    } }

    @Test fun paginationDoesNotLoseMatchesAcrossChunksAtTheSameTimestamp() { runBlocking {
        withDatabase { database ->
            val repo = SynthesizedResearchRepository(database.synthesizedResearchDao())
            val json = """{"details":"${"s".repeat(4_000)}"}"""
            val n = 2_041
            val completed = ArrayList<String>()
            for (batch in (1..n).chunked(125)) repo.saveAllResearch(batch.map {
                report("row-%05d".format(java.util.Locale.ROOT, it), if (it % 11 == 0) "Q% marker" else "Other", details = json)
            })
            var index = 0L
            while (true) {
                val p = repo.readArchivePage("q%", null, false, index)
                assertEquals((n / 11).toLong(), p.totalMatches)
                assertTrue(p.rows.size <= 40)
                assertTrue(p.rows.all { it.synthesizedDataJson == json })
                completed.addAll(p.rows.map { it.id })
                if (!p.hasNext) break
                index++
            }
            assertEquals((1..n).filter { it % 11 == 0 }.reversed().map { "row-%05d".format(java.util.Locale.ROOT, it) }, completed)
            val last = repo.readArchivePage("q%", null, false, Long.MAX_VALUE)
            assertEquals(index, last.index)
            assertFalse(last.hasNext)
            val unsearched = repo.readArchivePage("", null, false, 51)
            assertEquals(n.toLong(), unsearched.totalMatches)
            assertEquals(1, unsearched.rows.size)
            assertEquals("row-00001", unsearched.rows.single().id)
        }
    } }

    @Test fun concurrentBookmarkActionsDoNotLoseFlipsAndInvalidateSameCount() { runBlocking {
        withDatabase { database ->
            val repo = SynthesizedResearchRepository(database.synthesizedResearchDao())
            val original = report("a", "Literal %", details = "{\"proof\":true}")
            repo.saveResearch(original)
            assertTrue((1..101).map {
                async(Dispatchers.Default) { repo.toggleBookmark(original.id) }
            }.awaitAll().all { it })
            assertEquals(original.copy(isBookmarked = true), repo.getResearchById(original.id).first())
            val changes = Channel<Boolean>(Channel.CONFLATED)
            val watcher = launch {
                repo.archiveCount.collect {
                    val page = repo.readArchivePage("%", null, true, 0)
                    changes.send(page.totalMatches == 1L)
                }
            }
            try {
                assertTrue(withTimeout(4_000) { changes.receive() })
                assertTrue(repo.toggleBookmark(original.id))
                assertFalse(withTimeout(4_000) { changes.receive() })
                assertEquals(original, repo.getResearchById(original.id).first())
                assertFalse(repo.toggleBookmark("missing"))
            } finally { watcher.cancelAndJoin() }
        }
    } }
    @Test fun legacyFabricatedSeedsStayHiddenBeforeBackgroundCleanup() { runBlocking {
        withDatabase { database ->
            val dao = database.synthesizedResearchDao()
            val fake = com.synthesis.data.local.dao.legacyFabricatedResearchIds
            assertEquals(4, fake.distinct().size)
            val legitimate = "synth_roman_rl2026_extra"
            dao.insertAll(fake.map { report(it, "kept-out legacy marker", bookmark = true) } +
                report(legitimate, "kept-out legacy marker", bookmark = true))
            assertEquals(1L, dao.observeArchiveCount().first())
            for (id in fake) {
                assertNull(dao.getResearchById(id).first())
                assertEquals(0, dao.toggleBookmark(id))
            }
            assertEquals(listOf(legitimate), dao.loadSelectedPage(fake + legitimate).map { it.id })
            for (query in listOf("", "legacy marker")) {
                val page = dao.readArchivePage(query, null, bookmarkedOnly = true, requestedPage = 0)
                assertEquals(1L, page.totalMatches)
                assertEquals(listOf(legitimate), page.rows.map { it.id })
            }
        }
    } }

    @Test fun legacyIdentityReviewDoesNotRewriteRoomRowsOrBreakSearchAndBookmarks() { runBlocking {
        withDatabase { database ->
            val repo = SynthesizedResearchRepository(database.synthesizedResearchDao())
            val legacy = SynthesizedResearchEntity("adv_fits_summary_123", "Historic FITS", "WASP-104",
                "FITS_SUMMARY", "Legacy recorded target", """{"tab":"FITS_SUMMARY","is_verified":true,"frames_processed":3}""",
                0.9f, 1, timestamp = 123L, isVerified = true)
            repo.saveResearch(legacy)
            val row = repo.readArchivePage("WASP-104", null, false, 0).rows.single()
            assertEquals(legacy,row)
            val reviewed = com.synthesis.data.local.entity.researchSourceIdentityReview(row)!!
            assertEquals("LEGACY_VISION_SOURCE_UNVERIFIED",reviewed.sourceIdentityStatus)
            val exported = org.json.JSONObject(com.synthesis.ui.screens.buildStructuredResearchExport(row))
            assertFalse(exported.getBoolean("is_verified"))
            assertEquals(legacy.synthesizedDataJson,exported.getString("recorded_payload_json_raw"))
            assertEquals(legacy,repo.getResearchById(legacy.id).first())
            assertTrue(repo.toggleBookmark(legacy.id))
            assertEquals(legacy.copy(isBookmarked = true),repo.readArchivePage("WASP-104",null,true,0).rows.single())
            assertEquals(legacy.copy(isBookmarked = true),repo.getResearchById(legacy.id).first())
        }
    } }

}
