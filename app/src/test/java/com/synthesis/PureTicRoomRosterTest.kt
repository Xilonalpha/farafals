package com.synthesis

import androidx.room.Room
import com.synthesis.data.local.SynthesisDatabase
import com.synthesis.data.local.entity.PureTicEntity
import com.synthesis.data.repository.xilon.*
import com.synthesis.domain.model.xilon.TicSortOption
import com.synthesis.domain.model.xilon.PureTicCandidate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.MutableStateFlow
import com.synthesis.data.remote.api.*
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

    @Test fun browserRefreshesOnRoomWriteAndReusesPinnedRosterBetweenPages() = runBlocking {
        val db = database()
        try {
            val dao = db.pureTicDao()
            val guarded = object : com.synthesis.data.local.dao.PureTicDao by dao {
                override fun observeAll(): kotlinx.coroutines.flow.Flow<List<PureTicEntity>> =
                    error("XILON must not start a full-list observer")
            }
            fun <T : Any> offline(type: Class<T>): T = requireNotNull(type.cast(java.lang.reflect.Proxy.newProxyInstance(
                type.classLoader, arrayOf(type)
            ) { _, _, _ -> error("Local search contacted a remote API") }))
            val astro = com.synthesis.engine.astrometry.AstrometryEngine()
            val geometry = com.synthesis.engine.validation.TessHeasarcValidationEngine(astro)
            val pure = PureTicCatalogRepository(guarded, db.cachedExoplanetDao(), astro, geometry,
                offline(ExoplanetArchiveApi::class.java), offline(SimbadTapApi::class.java),
                offline(VizieRTapApi::class.java), okhttp3.OkHttpClient())
            val repo = XilonRepository(db, RuntimeEnvironment.getApplication(), offline(MastExoApi::class.java),
                offline(MastPortalApi::class.java), offline(ExoplanetArchiveApi::class.java), offline(GaiaApi::class.java),
                offline(SimbadTapApi::class.java), offline(VizieRTapApi::class.java),
                com.synthesis.engine.xilon.XilonTransitDetector(astro), db.xilonDiscoveryDao(), pure, astro, geometry)
            dao.insertAll(List(18) { i -> entity("99998765", "key$i", "Fixture $i", i.toLong()) })
            assertEquals("key17", pure.getCandidateByTic("99998765")?.candidateKey)
            assertEquals(18, pure.candidatesForTic("99998765").size)
            val known = pure.knownProviderKeys(List(1025) { "unused$it" } + "key17")
            assertTrue("key17" in known)
            assertFalse("unused0" in known)
            assertTrue("142087638_TOI_2404.01" in known)
            val filters = MutableStateFlow(TicFilter(query = "Fixture"))
            val offset = MutableStateFlow(0L)
            val pages = kotlinx.coroutines.channels.Channel<TicPage>(kotlinx.coroutines.channels.Channel.UNLIMITED)
            val loading = kotlinx.coroutines.channels.Channel<TicPage>(kotlinx.coroutines.channels.Channel.UNLIMITED)
            val job = launch {
                repo.browse(filters, offset, MutableStateFlow(0L)).collect {
                    if (it.loading) loading.send(it) else pages.send(it)
                }
            }
            try {
                kotlinx.coroutines.withTimeout(15000) {
                    val first = pages.receive()
                    assertEquals(18L, first.total)
                    assertEquals(15, first.rows.size)
                    assertEquals(filters.value, first.filter)
                    assertEquals(null, loading.receive().filter)
                    assertEquals(filters.value, loading.receive().filter)
                    offset.value = 15
                    assertEquals(listOf("key2","key1","key0"), pages.receive().rows.map { it.candidateKey })
                    val nextFilter = TicFilter(query = "New item")
                    filters.value = nextFilter
                    assertEquals(TicPage(loading = true, filter = nextFilter), loading.receive())
                    assertEquals(TicPage(filter = nextFilter), pages.receive())
                    dao.insert(entity("99998766", "new", "New item", 20))
                    assertEquals("new", pages.receive().rows.single().candidateKey)
                    // Drain loading transitions for that Room revision.
                    assertEquals(nextFilter, loading.receive().let {
                        if (it.filter == null) loading.receive().filter else it.filter
                    })

                    val stalePage = first
                    val finalFilter = TicFilter(query = "Latest page")
                    assertFalse(stalePage.isNavigableFor(finalFilter))
                    assertFalse(TicPage(loading = true, filter = finalFilter).isNavigableFor(finalFilter))
                    assertFalse(TicPage(failed = true, filter = finalFilter).isNavigableFor(finalFilter))

                    val release = CompletableDeferred<Unit>()
                    val switching = launch {
                        release.await()
                        for (i in 0..12) {
                            filters.value = TicFilter(query = "Intermediate $i")
                            offset.value = if (i % 2 == 0) 15L else 0L
                        }
                        filters.value = finalFilter
                        offset.value = 15L
                    }
                    val writing = launch(Dispatchers.IO) {
                        release.await()
                        dao.insertAll(List(18) { i ->
                            entity("99998767", "latest$i", "Latest page $i", i.toLong())
                        })
                    }
                    release.complete(Unit)
                    switching.join()
                    writing.join()
                    // Intermediate pages are allowed before the final invalidation; only the
                    // final snapshot may expose the final filter, 18 matches, and requested page.
                    var finalPage: TicPage
                    do { finalPage = pages.receive() } while (
                        finalPage.filter != finalFilter || finalPage.total != 18L || finalPage.offset != 15L
                    )
                    assertTrue(finalPage.isNavigableFor(finalFilter))
                    assertEquals(listOf("latest2", "latest1", "latest0"),
                        finalPage.rows.map { it.candidateKey })
                }
            } finally { job.cancel(); job.join() }
        } finally { db.close() }
    }

    @Test fun diskBrowserSortsAllWinnersBeforePagingAndClampsAfterDeletion() = runBlocking {
        val db = database()
        try {
            val dao = db.pureTicDao()
            val live = List(46) { n ->
                entity("$n", "k$n", "Țintă $n", n.toLong()).copy(
                    apparentMag = if (n == 0) -999.0 else 10.0 - n,
                    estimatedPeriodDays = if (n % 2 == 0) null else n.toDouble(),
                    transitDepthPpm = (n % 3 + 1).toDouble()
                )
            }
            dao.insertAll(live + entity("0", "k0", "loser", -1))
            val seed = entity("46", "k46", "New", 101, false).toDomainModel()
            val expected = legacy(dao.getAll(), listOf(seed))
            readReplayablePureTicRoster(db, folder.root, listOf(seed), 3, { it }) { snapshot ->
                val reader = snapshot.reader()
                reader.index(snapshot, TicFilter())
                assertEquals(expected, listOf(0L, 15L, 30L, 45L).flatMap { reader.page(it).rows })
                assertEquals(47L, reader.page(0).total)
                assertEquals(45L, reader.page(Long.MAX_VALUE).offset)
                reader.index(snapshot, TicFilter(query = " ȚINTĂ ", sort = TicSortOption.TMAG_BRIGHTEST))
                assertEquals("45", reader.page(0).rows.first().ticId)
                assertEquals("0", reader.page(45).rows.single().ticId)
                reader.index(snapshot, TicFilter(type = "LIVE", sort = TicSortOption.DEPTH_DESC))
                assertEquals(expected.filter { it.isLiveIngested }.sortedByDescending { it.transitDepthPpm },
                    listOf(0L, 15L, 30L, 45L).flatMap { reader.page(it).rows })
                reader.index(snapshot, TicFilter(type = "UNKNOWN_PERIOD"))
                assertEquals(24L, reader.page(0).total)
                reader.index(snapshot, TicFilter(query = "New"))
                assertEquals(listOf(seed), reader.page(45).rows)
                reader.index(snapshot, TicFilter(habitable = true))
                assertEquals(TicPage(), reader.page(45))
            }
            assertTrue(folder.root.listFiles()!!.isEmpty())
        } finally { db.close() }
    }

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
    @Test fun nasaRefreshReportsBoundedPageProgressAndRetainsVerifiedGenerationOnFailure() = runBlocking {
        val db = database()
        try {
            fun <T : Any> offline(type: Class<T>): T = requireNotNull(type.cast(java.lang.reflect.Proxy.newProxyInstance(
                type.classLoader, arrayOf(type)
            ) { _, _, _ -> error("Unrelated offline dependency was contacted") }))
            val astro = com.synthesis.engine.astrometry.AstrometryEngine()
            val pure = PureTicCatalogRepository(db.pureTicDao(), db.cachedExoplanetDao(), astro,
                com.synthesis.engine.validation.TessHeasarcValidationEngine(astro),
                offline(ExoplanetArchiveApi::class.java), offline(SimbadTapApi::class.java),
                offline(VizieRTapApi::class.java), okhttp3.OkHttpClient())
            val enterPage = CompletableDeferred<Unit>()
            val failPage = CompletableDeferred<Unit>()
            val api = object : NasaArchivePopulationApi {
                override suspend fun count(query: String) = listOf(com.synthesis.data.remote.dto.NasaArchiveCountDto(1))
                override suspend fun confirmed(query: String, limit: Int): List<com.synthesis.data.remote.dto.ConfirmedExoplanetDto> {
                    enterPage.complete(Unit)
                    failPage.await()
                    throw retrofit2.HttpException(retrofit2.Response.error<Any>(400, okhttp3.ResponseBody.create(null, "")))
                }
                override suspend fun toi(query: String, limit: Int): List<com.synthesis.data.remote.dto.TessObjectOfInterestDto> =
                    error("TOI attempted before confirmed table completed")
                override suspend fun kepler(query: String, limit: Int): List<com.synthesis.data.remote.dto.KeplerKoiDto> =
                    error("KOI attempted before confirmed table completed")
            }
            val old = 1_700_000_000_000L
            val row = requireNotNull(com.synthesis.data.repository.exoplanet.mapNasaConfirmed(
                com.synthesis.data.remote.dto.ConfirmedExoplanetDto(plName="Pinned b",plOrbPer=4.0),old))
            val path = folder.root.resolve("pinned-nasa.json")
            val disk = com.synthesis.data.repository.exoplanet.NasaArchiveDiskSnapshot(path)
            disk.write(com.synthesis.data.repository.exoplanet.NasaArchiveSnapshot(
                old,mapOf("pscomppars" to 1, "toi" to 1, "cumulative" to 1),listOf(row)))
            val bytes = path.readBytes()
            val repo = com.synthesis.data.repository.exoplanet.ExoplanetCatalogRepository(api,pure,disk,
                mixedSourceDatabase=db)
            val requested = launch { assertFalse(repo.refreshAllData(diskPresentation = true)) }
            try {
                kotlinx.coroutines.withTimeout(5_000) { enterPage.await() }
                val progress = requireNotNull(repo.refreshState.value.progress)
                assertEquals(com.synthesis.data.repository.exoplanet.ExoplanetCatalogRepository.CatalogRefreshPhase.FETCHING,
                    progress.phase)
                assertEquals("pscomppars",progress.table)
                assertEquals(0,progress.fetchedRows ?: -1)
                assertEquals(1,progress.expectedRows ?: -1)
                assertEquals(0,progress.completedTables)
                assertEquals(old,repo.latestVerifiedArchiveDiskMetadata()?.retrievedMillis ?: -1L)
            } finally { failPage.complete(Unit) }
            requested.join()
            val failed = repo.refreshState.value
            assertNull(failed.progress)
            assertEquals("pscomppars",failed.lastFailureProgress?.table)
            assertEquals(400,failed.lastHttpStatus ?: 0)
            assertEquals(0,failed.liveCount)
            assertArrayEquals(bytes,path.readBytes())
            assertEquals(1,repo.latestVerifiedArchiveDiskMetadata()?.rows ?: -1)
        } finally { db.close() }
    }

    @Test fun archiveAndDashboardUseTheSamePinnedRowsWithoutStartingLegacyObserver() = runBlocking {
        val db = database()
        try {
            val dao = db.pureTicDao()
            val observed = java.util.concurrent.atomic.AtomicInteger()
            val proxyDao = object : com.synthesis.data.local.dao.PureTicDao by dao {
                override fun observeAll(): kotlinx.coroutines.flow.Flow<List<PureTicEntity>> {
                    observed.incrementAndGet()
                    return dao.observeAll()
                }
            }
            fun <T> unusedApi(api: Class<T>): T = api.cast(java.lang.reflect.Proxy.newProxyInstance(
                api.classLoader, arrayOf(api)
            ) { _, _, _ -> error("The offline mixed catalogue must not access the network") })
            val astrometry = com.synthesis.engine.astrometry.AstrometryEngine()
            val pure = com.synthesis.data.repository.xilon.PureTicCatalogRepository(proxyDao, db.cachedExoplanetDao(),
                astrometry, com.synthesis.engine.validation.TessHeasarcValidationEngine(astrometry),
                unusedApi(com.synthesis.data.remote.api.ExoplanetArchiveApi::class.java),
                unusedApi(com.synthesis.data.remote.api.SimbadTapApi::class.java),
                unusedApi(com.synthesis.data.remote.api.VizieRTapApi::class.java), okhttp3.OkHttpClient())
            val repo = com.synthesis.data.repository.exoplanet.ExoplanetCatalogRepository(null, pure, null,
                mixedSourceDatabase = db)
            val row = entity("987654321", "987654321_TOI_9123.01", "Fixture TOI 9123.01", 38)
                .copy(discoveryOrigin = "NASA Exoplanet Archive TAP Live Polling")
            val sibling = row.copy(name = "Fixture TOI 9123.02", sourceKey = "987654321_TOI_9123.02")
            dao.insertAll(listOf(row, sibling))
            assertTrue(pure.containsPolledToiKey(row.sourceKey))
            assertFalse(pure.containsPolledToiKey("987654321_TOI_9123.03"))
            var scope0 = ""
            val archiveRoot = folder.root.resolve("archive-index")
            val index = repo.readMixedDashboard(folder.root, null, { _, _ -> null }) { scope, rows, checkActive ->
                scope0 = scope
                com.synthesis.ui.screens.MixedDashboardDiskChart.publishArchive(archiveRoot, scope, rows, checkActive)
            }
            index.use {
                val rows = it.filterPage(0, 30, { c -> c.ticId.endsWith("987654321") }).rows
                assertEquals(2, rows.size)
                assertEquals(setOf(38L), rows.map { candidate -> candidate.timestamp }.toSet())
                assertEquals(setOf("TOI-9123.01", "TOI-9123.02"), rows.map { candidate -> candidate.officialToiId }.toSet())
            }
            val dashboard = repo.readMixedDashboard(folder.root, null, { scope, checkActive ->
                assertEquals(scope0, scope)
                com.synthesis.ui.screens.MixedDashboardDiskChart.reopenArchive(archiveRoot, scope, checkActive)
            }) { _, _, _ -> error("Unchanged scope must not perform the mixed join") }
            dashboard.close()
            val reopenedRepository = com.synthesis.data.repository.exoplanet.ExoplanetCatalogRepository(
                null, pure, null, mixedSourceDatabase = db)
            reopenedRepository.readMixedDashboard(folder.root, null, { scope, checkActive ->
                assertEquals(scope0, scope)
                com.synthesis.ui.screens.MixedDashboardDiskChart.reopenArchive(archiveRoot, scope, checkActive)
            }) { _, _, _ -> error("Recreating the repository must keep the same scope") }.close()
            assertEquals(0, observed.get())

            val listening = kotlinx.coroutines.CompletableDeferred<Unit>()
            val changed = kotlinx.coroutines.CompletableDeferred<Unit>()
            val observer = launch(Dispatchers.IO) {
                var notifications = 0
                repo.mixedSourcesChanged.collect {
                    if (++notifications == 1) listening.complete(Unit)
                    else if (dao.containsLiveProviderKey("new")) changed.complete(Unit)
                }
            }
            try {
                kotlinx.coroutines.withTimeout(5_000) { listening.await() }
                dao.insert(entity("987654322", "new", "New receipt", 39))
                kotlinx.coroutines.withTimeout(5_000) { changed.await() }
            } finally {
                observer.cancel()
                observer.join()
            }
            val scopes = repo.readMixedDashboard(folder.root, null, { _, _ -> null }) { scope, rows, _ ->
                scope to rows.map { it }
            }
            assertNotEquals(scope0, scopes.first)
            assertTrue(scopes.second.any { it.ticId.endsWith("987654322") })
            assertEquals(0, observed.get())
        } finally { db.close() }
    }


    @Test fun failedReindexKeepsPreviousCountAndOrdering() = runBlocking {
        val db = database()
        try {
            db.pureTicDao().insertAll(List(19) { entity("$it","key$it","Star $it",it.toLong()) })
            readReplayablePureTicRoster(db,folder.root,emptyList(),4,{ it }) { snapshot ->
                val reader = snapshot.reader()
                reader.index(snapshot,TicFilter())
                val first = reader.page(15)
                assertEquals(19L,first.total)
                val broken = object : PureTicRosterReplay {
                    override fun <T> read(consume: (Iterable<PureTicCandidate>) -> T): T {
                        snapshot.read { rows -> consume(rows.take(1)) }
                        throw java.io.IOException("interrupted fixture")
                    }
                }
                try {
                    reader.index(broken,TicFilter())
                    fail("Missing failure")
                } catch (_: java.io.IOException) { }
                assertEquals(first,reader.page(15))
            }
        } finally { db.close() }
    }

    @Test fun storedMeasurementsAndAnonymousIdentitySurvivePaging() = runBlocking {
        val db = database()
        try {
            val a = entity("42","","Aa",10).copy(estimatedPeriodDays=2.0)
            val b = a.copy(name="BB")
            assertEquals(a.name.hashCode(),b.name.hashCode())
            val toi = a.toDomainModel().copy(name="TOI-123.01",candidateKey="42_TOI_123.01",
                officialToiId="123.01",toiCatalogRadiusEarth=2.0,toiCatalogTeqK=701.5,
                toiCatalogInsolation=12.3,toiCatalogRowUpdated="2026-01-03")
            db.pureTicDao().insertAll(listOf(a,b,PureTicEntity.fromDomainModel(toi)))
            val rows = readPinnedPureTicRoster(db,folder.root,emptyList(),1,{it}) { it.toList() }
            assertEquals(3,rows.map { it.candidateKey }.distinct().size)
            val stored = rows.single { it.officialToiId != null }
            assertEquals(toi,stored)
            assertNotEquals(PureTicCandidate("42","Aa","1",periodDays=1.0).candidateKey,
                PureTicCandidate("42","Aa","1",periodDays=2.0).candidateKey)
            for (label in listOf("Terestră","Earth","Terra","Erde")) {
                val row = stored.copy(potentialPlanetaryType=label)
                assertFalse(TicFilter(type="SUPER_EARTH").accepts(row))
                assertTrue(TicFilter(type="NEPTUNE").accepts(row))
                assertTrue(TicFilter(type="JOVIAN").accepts(row.copy(toiCatalogRadiusEarth=4.0)))
                assertTrue(TicFilter(type="SUPER_EARTH").accepts(row.copy(toiCatalogRadiusEarth=1.99)))
                assertFalse(TicFilter(type="SUPER_EARTH").accepts(row.copy(toiCatalogRadiusEarth=null,transitDepthPpm=0.0)))
            }
            val invalid = PureTicEntity.fromDomainModel(toi.copy(toiCatalogRadiusEarth=Double.NaN,
                toiCatalogTeqK=Double.POSITIVE_INFINITY,toiCatalogInsolation=-1.0,estimatedPeriodDays=0.0))
            assertNull(invalid.toiCatalogRadiusEarth)
            assertNull(invalid.toiCatalogTeqK)
            assertNull(invalid.toiCatalogInsolation)
            assertNull(invalid.estimatedPeriodDays)
        } finally { db.close() }
    }

    @Test fun streamedSnapshotCrossesPagesAndFailedWriteCannotReplaceGoodExport() = runBlocking {
        val db = database()
        try {
            val gson = com.google.gson.Gson()
            val manager = com.synthesis.data.cloud.CloudSyncManager(db,gson)
            val target = folder.root.resolve("snapshot.json")
            val dao = db.investigationDao()
            val rows = List(261) { id ->
                com.synthesis.data.local.entity.InvestigationEntity(id.toString(),"Știință \"$id\"\n<>&","query","READY",1,2,0,0,.5f)
            }
            for (row in rows) dao.insert(row)
            manager.writeExportBackupToFile(target,null).getOrThrow()
            val original = target.readText()
            val bundle = gson.fromJson(original,com.synthesis.data.cloud.CloudBackupBundle::class.java)
            val output = gson.fromJson(bundle.investigationsJson,Array<com.synthesis.data.local.entity.InvestigationEntity>::class.java)
            assertEquals(rows.sortedBy { it.id },output.toList())
            assertEquals("[]",bundle.discoveriesJson)
            assertEquals(261,manager.telemetry.value.pendingRecordsCount)
            db.openHelper.writableDatabase.execSQL("DROP TABLE investigations")
            assertTrue(manager.writeExportBackupToFile(target,null).isFailure)
            assertEquals(original,target.readText())
            assertEquals(listOf("snapshot.json"),folder.root.list()!!.toList())
        } finally { if (db.isOpen) db.close() }
    }
}
