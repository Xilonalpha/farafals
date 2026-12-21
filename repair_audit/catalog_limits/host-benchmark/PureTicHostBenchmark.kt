package com.synthesis

import androidx.room.Room
import com.synthesis.data.local.SynthesisDatabase
import com.synthesis.data.local.entity.PureTicEntity
import com.synthesis.data.remote.api.ExoplanetArchiveApi
import com.synthesis.data.remote.api.SimbadTapApi
import com.synthesis.data.remote.api.VizieRTapApi
import com.synthesis.data.repository.xilon.PureTicCatalogRepository
import com.synthesis.data.repository.xilon.TicFilter
import com.synthesis.domain.model.xilon.TicSortOption
import com.synthesis.engine.astrometry.AstrometryEngine
import com.synthesis.engine.validation.TessHeasarcValidationEngine
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import java.io.File
import java.lang.management.ManagementFactory
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread

/** Host/JVM/native SQLite stress benchmark. Fixtures are synthetic, never astronomical observations. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [36], manifest = Config.NONE)
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class PureTicHostBenchmark {
    private val status = File("/proc/self/status")
    private fun procBytes(key: String) = status.useLines { it.first { line -> line.startsWith(key + ":") }.split(Regex("\\s+"))[1].toLong() * 1024L }
    private fun cpuNanos() = (ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean).processCpuTime
    private fun disk(folder: File) = folder.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    private fun <T : Any> offline(type: Class<T>): T = requireNotNull(type.cast(Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { _, _, _ ->
        error("Unexpected network access in host benchmark")
    }))
    private fun row(i: Int) = PureTicEntity(
        ticId = (900_000_000 + i).toString(), name = if (i % 10 == 0) "PerfFixture GroupA $i" else "PerfFixture GroupB $i",
        sector = "1", apparentMag = (i % 17).toDouble() / 2.0, estimatedPeriodDays = if (i % 6 == 0) null else 1.0 + (i % 199) * 0.1,
        transitDurationHours = 2.0, transitDepthPpm = 1200.0 + i % 111, stellarTeffK = 5000.0,
        stellarRadiusSun = 1.0, stellarMassSun = 1.0, distancePc = 30.0, discoveryOrigin = "SYNTHETIC_HOST_BENCHMARK",
        whyNoToi = "", potentialPlanetaryType = "Benchmark fixture", isInHabitableZone = i % 20 == 0,
        scientificPriority = "", scientificNotes = "", isLiveIngested = true, ingestionTimestamp = i.toLong(),
        sourceKey = "${900_000_000 + i}_PERF_$i"
    )
    private fun stamp(label: String, start: Long, cpu: Long, often: Int = 1) {
        println("PERF phase=$label repeats=$often wall_ns=${System.nanoTime() - start} cpu_ns=${cpuNanos() - cpu}")
    }

    @Test fun stageAndPageRealRoomRoster() = runBlocking {
        val n = checkNotNull(System.getProperty("sintesys.bench.rows")).toInt()
        require(n in 1_000..300_000)
        val root = Files.createTempDirectory("sintesys-pure-tic-perf").toFile()
        val src = root.resolve("source").apply { mkdir() }
        val scratch = root.resolve("scratch").apply { mkdir() }
        val app = RuntimeEnvironment.getApplication()
        val db = Room.databaseBuilder(app, SynthesisDatabase::class.java, src.resolve("fixture.db").absolutePath).build()
        try {
            val dao = db.pureTicDao()
            val guarded = object : com.synthesis.data.local.dao.PureTicDao by dao {
                override fun observeAll(): kotlinx.coroutines.flow.Flow<List<PureTicEntity>> = error("Unexpected full-list observer")
            }
            val astro = AstrometryEngine()
            val repo = PureTicCatalogRepository(guarded, db.cachedExoplanetDao(), astro, TessHeasarcValidationEngine(astro),
                offline(ExoplanetArchiveApi::class.java), offline(SimbadTapApi::class.java), offline(VizieRTapApi::class.java), OkHttpClient())
            val s0 = System.nanoTime()
            val c0 = cpuNanos()
            for (begin in 0 until n step 500) dao.insertAll((begin until minOf(n, begin + 500)).map(::row))
            stamp("populate_batch_500", s0, c0)
            check(dao.getCount() == n)
            val baseline = procBytes("VmRSS")
            val rss = AtomicLong(baseline)
            val peakScratch = AtomicLong(0)
            val running = AtomicBoolean(true)
            val sampler = thread(isDaemon = true) {
                while (running.get()) {
                    rss.accumulateAndGet(procBytes("VmRSS"), ::maxOf)
                    peakScratch.accumulateAndGet(disk(scratch), ::maxOf)
                    Thread.sleep(25)
                }
            }
            val started = System.nanoTime()
            val cpu = cpuNanos()
            try {
                repo.readBoundedRosterReplay(db, scratch) { snapshot ->
                    stamp("stage_normalized_roster", started, cpu)
                    println("PERF storage stage_bytes=${disk(scratch)} source_total_bytes=${disk(src)}")
                    val reader = snapshot.reader()
                    val i0 = System.nanoTime()
                    val iCpu = cpuNanos()
                    reader.index(snapshot, TicFilter(query = "PerfFixture"))
                    stamp("index_all_fixtures", i0, iCpu)
                    println("PERF storage indexed_bytes=${disk(scratch)}")
                    val p0 = System.nanoTime()
                    val pCpu = cpuNanos()
                    repeat(10) {
                        val page = reader.page(0)
                        check(page.total == n.toLong() && page.rows.size == 15)
                        check(page.rows.first().ingestionTimestamp == (n - 1).toLong())
                        check(page.rows.last().ingestionTimestamp == (n - 15).toLong())
                    }
                    stamp("page_first_15", p0, pCpu, 10)
                    val l0 = System.nanoTime()
                    val lCpu = cpuNanos()
                    repeat(10) {
                        val page = reader.page(Long.MAX_VALUE)
                        check(page.total == n.toLong() && page.rows.last().ingestionTimestamp == 0L)
                    }
                    stamp("page_deep_15", l0, lCpu, 10)
                    val f0 = System.nanoTime()
                    val fCpu = cpuNanos()
                    reader.index(snapshot, TicFilter(query = "PerfFixture GroupA", sort = TicSortOption.TMAG_BRIGHTEST))
                    stamp("reindex_10pct", f0, fCpu)
                    val filtered = reader.page(0)
                    check(filtered.total == ((n + 9) / 10).toLong())
                    check(filtered.rows.all { "GroupA" in it.name })
                }
                check(scratch.listFiles()?.isEmpty() == true)
                stamp("roster_total_including_close_cleanup", started, cpu)
            } finally {
                running.set(false)
                sampler.join()
            }
            println("PERF result rows=$n native_sqlite=true cold_host_jvm=true rss_baseline_bytes=$baseline rss_peak_sampled_bytes=${rss.get()} rss_hwm_entire_process_bytes=${procBytes("VmHWM")} scratch_peak_sampled_bytes=${peakScratch.get()} scratch_remaining_bytes=${disk(scratch)}")
        } finally {
            db.close()
            check(root.deleteRecursively())
        }
    }
}
