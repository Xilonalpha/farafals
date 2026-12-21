package com.synthesis

import androidx.room.Room
import com.synthesis.data.local.SynthesisDatabase
import com.synthesis.data.local.entity.PureTicEntity
import com.synthesis.data.repository.xilon.readPinnedPureTicRoster
import com.synthesis.domain.model.xilon.PureTicCandidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [36], manifest = Config.NONE)
class PureTicRoomRosterTest {
    @Rule @JvmField val folder = TemporaryFolder()

    private fun entity(tic: String, key: String, name: String, stamp: Long, live: Boolean = true) = PureTicEntity(
        ticId = tic, name = name, sector = "1", apparentMag = 10.0, estimatedPeriodDays = null,
        transitDurationHours = 2.0, transitDepthPpm = 1200.0, stellarTeffK = 5000.0,
        stellarRadiusSun = 1.0, stellarMassSun = 1.0, distancePc = 30.0, discoveryOrigin = "test",
        whyNoToi = "", potentialPlanetaryType = "", isInHabitableZone = false, scientificPriority = "",
        scientificNotes = "", isLiveIngested = live, ingestionTimestamp = stamp, sourceKey = key
    )

    private fun legacy(dbRows: List<PureTicEntity>, bundled: List<PureTicCandidate>): List<PureTicCandidate> {
        val live = dbRows.filter { it.isLiveIngested }.map { it.toDomainModel() }
        val keys = live.map { it.candidateKey }.toSet()
        val missing = bundled.filter { s -> s.candidateKey !in keys && live.none { it.ticId == s.ticId && it.name == s.name } }
        return (live + missing).distinctBy { it.candidateKey }.sortedByDescending { it.ingestionTimestamp }
    }

    private fun database() = Room.inMemoryDatabaseBuilder(
        RuntimeEnvironment.getApplication(), SynthesisDatabase::class.java
    ).build()

    @Test fun physicalPagesMatchAllLegacyIdentityAndSeedSuppressionCases() = runBlocking {
        val db = database()
        try {
            val dao = db.pureTicDao()
            dao.insertAll(listOf(
                entity("old", "duplicate", "Old physical row", 20),
                entity("new", "duplicate", "Newest logical winner", 30),
                entity("tie-first", "tie", "First tie", 11),
                entity("tie-second", "tie", "Second tie", 11),
                entity("seed", "old-stale", "Obsolete database seed", 200, false),
                entity("blank", "", "Implicit fallback key", 25),
            ) + List(240) { n -> entity("live-$n", "key-$n", "Live $n", n.toLong()) })
            val bundled = listOf(
                entity("other", "duplicate", "Suppressed by logical key", 100, false),
                entity("old", "alternate", "Old physical row", 99, false),
                entity("fresh", "revived", "New shipped seed", 11, false),
                entity("fresh-2", "revived", "Duplicate shipped seed", 16, false),
            ).map { it.toDomainModel() }
            val oracle = legacy(dao.getAll(), bundled)
            val actual = readPinnedPureTicRoster(db, folder.root, bundled, pageSize = 7, normalize = { it }) { it.toList() }
            assertEquals(oracle, actual)
            assertFalse(actual.any { it.name == "Old physical row" || it.name == "Obsolete database seed" })
            assertTrue(actual.any { it.name == "First tie" })
            assertFalse(actual.any { it.name == "Second tie" })
            assertTrue(folder.root.listFiles().isNullOrEmpty())
        } finally { db.close() }
    }

    @Test fun concurrentWriteCannotChangeRemainingPagesOfPinnedRead() = runBlocking {
        val db = database()
        try {
            val dao = db.pureTicDao()
            dao.insertAll(List(40) { n -> entity("live-$n", "key-$n", "Live $n", n.toLong()) })
            val baseline = legacy(dao.getAll(), emptyList())
            val normalizeStarted = CountDownLatch(1)
            val writeStarted = CountDownLatch(1)
            val writeFinished = CountDownLatch(1)
            val writer = launch(Dispatchers.IO) {
                check(normalizeStarted.await(5, TimeUnit.SECONDS))
                writeStarted.countDown()
                dao.insert(entity("later", "later", "Concurrent write", 999))
                writeFinished.countDown()
            }
            var first = true
            val actual = readPinnedPureTicRoster(db, folder.root, emptyList(), pageSize = 3, normalize = {
                if (first) {
                    first = false
                    normalizeStarted.countDown()
                    check(writeStarted.await(5, TimeUnit.SECONDS))
                    assertFalse(writeFinished.await(150, TimeUnit.MILLISECONDS))
                }
                it
            }) { it.toList() }
            writer.join()
            assertEquals(baseline, actual)
            assertEquals(41, dao.getCount())
        } finally { db.close() }
    }
}
