package com.synthesis

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.synthesis.data.remote.api.MastPortalApi
import com.synthesis.engine.xilon.HunterResidualRegression
import com.synthesis.engine.xilon.HunterBlindWideRegression
import com.synthesis.engine.xilon.HunterResiduals
import com.synthesis.engine.xilon.HunterSectorPair
import com.synthesis.engine.xilon.TessFitsLightCurveEngine
import com.synthesis.engine.xilon.measuredRows
import okhttp3.OkHttpClient
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit

@RunWith(AndroidJUnit4::class)
class HunterResidualDeviceTest {
    @Test fun adaptiveArchiveIndexIsPackagedAndReproducesKnownSplit() {
        val tic = 307210830L
        val profile = HunterSectorPair.SOUTH_ADAPTIVE_10_11
        val index = com.synthesis.engine.xilon.HunterSectorPlanner.snapshotProducts(setOf(tic)).getValue(tic)
        val seed = com.synthesis.engine.xilon.HunterPair(
            index.single { it.sector == profile.a }, index.single { it.sector == profile.b })
        val plan = com.synthesis.engine.xilon.HunterSectorPlanner.choose(seed, index)
        check(plan.pair.discovery.map { it.sector } == listOf(9, 10))
        check(plan.pair.validation.map { it.sector } == listOf(11, 12))
        check(plan.indexedSectors.size > 20)
        Log.i("HunterResidualCI", "HUNTER_ADAPTIVE_INDEX_PACKAGED")
    }

    @Test fun exhaustedCursorMigrationUsesAnIndependentPersistentScope() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fixture = "hunter-regression-cursor-fixture-${java.util.UUID.randomUUID()}"
        val prefs = context.getSharedPreferences(fixture, android.content.Context.MODE_PRIVATE)
        val pair = HunterSectorPair.SOUTH_97_98
        val old = "scope_${pair.name}_"
        val v2 = "scope_multiplanet_wide_v2_${pair.name}_"
        val base = HunterResiduals.checkpointScope(pair)
        val campaign = com.synthesis.service.worker.HunterDiscoveryCampaign.INDEX_ROSTER
        val prior = campaign.previousCheckpoint(base)
        val current = campaign.checkpoint(base)
        check(current !in listOf(old, v2, base, prior) && v2 in HunterResiduals.previousCheckpointScopes(pair))
        val ordinalFixture = (1L..3000L).toList()
        try {
            check(prefs.edit().putString(old+"digest", "fixture").putLong(old+"cursor", 2955)
                .putString(v2+"digest", "fixture").putLong(v2+"cursor", 3000)
                .putString(prior+"digest","fixture").putLong(prior+"cursor", 2955).commit())
            val initial = HunterResiduals.resumeCursor(prefs.getString(current+"digest", null), "fixture",
                prefs.getLong(current+"cursor",0))
            check(initial == 0L)
            check(HunterResiduals.replayProgress(ordinalFixture, prefs.getLong(old+"cursor",0), initial).cohortSize == 2955)
            check(prefs.edit().putString(current+"digest", "fixture").putLong(current+"cursor", 1250).commit())
            val reopened = context.getSharedPreferences(fixture, android.content.Context.MODE_PRIVATE)
            val resumed = HunterResiduals.resumeCursor(reopened.getString(current+"digest", null), "fixture",
                reopened.getLong(current+"cursor",0))
            check(resumed == 1250L && reopened.getLong(old+"cursor",0) == 2955L &&
                reopened.getLong(v2+"cursor",0) == 3000L && reopened.getLong(prior+"cursor",0) == 2955L)
            check(HunterResiduals.replayProgress(ordinalFixture, 2955, resumed).finished == 1250)
        } finally {
            context.deleteSharedPreferences(fixture)
        }
    }

    @Test fun durableGridReopensFromTargetStorageWithRealFits() {
        assumeTrue("Run with hash-checked FITS assets staged by the dedicated CI job",
            InstrumentationRegistry.getArguments().getString("hunterResidual") == "true")
        val context = InstrumentationRegistry.getInstrumentation()
        val file = java.io.File(context.targetContext.cacheDir, "bls-${java.util.UUID.randomUUID()}.bin")
        val api = Retrofit.Builder().baseUrl("https://mast.stsci.edu/").build().create(MastPortalApi::class.java)
        val engine = TessFitsLightCurveEngine(api, OkHttpClient())
        val fixture = HunterResidualRegression.cases.first()
        val bytes = context.context.assets.open("hunterResidual/${fixture.aName}").use { it.readBytes() }
        val table = checkNotNull(engine.parseTessFitsLightCurve(bytes))
        check(table.headerTicId?.trim()?.toLongOrNull() == fixture.tic && table.sector == fixture.a)
        val rows = engine.detrendLightCurve(table.times, table.fluxes, table.fluxErrors)
        val points = 211
        val checkpoint = com.synthesis.engine.xilon.HunterBlsCheckpoint(file)
        val key = com.synthesis.engine.xilon.HunterBlsCheckpoint.identity(fixture.aName, 1, .6, 8.0, points, rows)
        try {
            check(engine.scanBoxLeastSquares(rows, .6, 8.0, points, null, 64,
                { checkpoint.save(key, points, it) }) == null)
            val prefix = checkNotNull(com.synthesis.engine.xilon.HunterBlsCheckpoint(file).load(key, points))
            check(prefix.count == 64)
            val full = engine.runBoxLeastSquares(rows, .6, 8.0, points)
            check(full.periodogram.isNotEmpty() &&
                engine.scanBoxLeastSquares(rows, .6, 8.0, points, prefix, points) == full)
            Log.i("HunterResidualCI", "HUNTER_DURABLE_BLS_REAL_FITS_EXECUTED")
            // Same admitted native A series, identical physical search interval.
            // Compare non-promoting nested grid work and process resources, not FAP.
            // B is not used for selection. This engineering benchmark does not
            // claim an independent validation, or handset energy measurements.
            val nativeTable = checkNotNull(table.measuredRows())
            val native = engine.detrendLightCurve(nativeTable.times, nativeTable.fluxes,
                nativeTable.fluxErrors, preserveNativeSampling = true, hunterGroupedTrend = true)
            check(native.size >= 200)
            val span = native.last().btjd - native.first().btjd
            val standard = checkNotNull(HunterResiduals.periodWindow(span, span, 1))
            val dense = checkNotNull(HunterResiduals.halfCellReviewWindow(standard, span))
            val standardResolution = com.synthesis.engine.xilon.HunterBlsResolution.STANDARD
            val denseResolution = com.synthesis.engine.xilon.HunterBlsResolution.HALF_CELL_REVIEW
            // Alternate ordering across API levels; no timing threshold or cross-device
            // speedup claim. The sample includes process/test-harness overhead.
            val plans = listOf(standard to standardResolution, dense to denseResolution)
            val ordered = if (android.os.Build.VERSION.SDK_INT % 2 == 0) plans else plans.reversed()
            for ((plan, resolution) in ordered) {
                val fit = measureRealFits("GRID_${resolution.name}_N${native.size}_P${plan.gridPoints}") {
                    checkNotNull(engine.scanBoxLeastSquares(native, plan.minimum, plan.maximum,
                        plan.gridPoints, resolution = resolution))
                }
                check(fit.diagnosticBox != null && fit.uncensoredSde?.isFinite() == true)
                Log.i("HunterResidualCI", "HUNTER_GRID_DEVICE_COMPARISON resolution=${resolution.name} " +
                    "rows=${native.size} periods=${plan.gridPoints} nominalWork=${plan.gridWork(native.size,resolution)} " +
                    "periodDays=${fit.diagnosticBox?.periodDays} uncalibratedSde=${fit.uncensoredSde}")
            }
        } finally {
            file.delete()
        }
    }

    /** Actual emulator process samples, not physical handset RAM nor global peak RSS. */
    private fun <T> measureRealFits(label: String, run: () -> T): T {
        val active = java.util.concurrent.atomic.AtomicBoolean(true)
        val maxPss = java.util.concurrent.atomic.AtomicLong(android.os.Debug.getPss())
        val begin = android.os.SystemClock.elapsedRealtime()
        val cpu = android.os.Process.getElapsedCpuTime()
        val sampler = Thread {
            while (active.get()) {
                maxPss.accumulateAndGet(android.os.Debug.getPss(), { a,b -> maxOf(a,b) })
                try { Thread.sleep(250) } catch (_: InterruptedException) { break }
            }
        }
        sampler.start()
        try {
            return run()
        } finally {
            active.set(false)
            sampler.interrupt()
            sampler.join()
            maxPss.accumulateAndGet(android.os.Debug.getPss(), { a,b -> maxOf(a,b) })
            Log.i("HunterResidualCI", "HUNTER_REAL_FITS_RESOURCE case=$label wallMs=${android.os.SystemClock.elapsedRealtime()-begin} cpuMs=${android.os.Process.getElapsedCpuTime()-cpu} maxSampledProcessPssKiB=${maxPss.get()} intervalMs=250")
        }
    }

    @Test fun archivedFITSAndIndependentResidualControls() {
        assumeTrue("Run with hash-checked FITS assets staged by the dedicated CI job",
            InstrumentationRegistry.getArguments().getString("hunterResidual") == "true")
        val assets = InstrumentationRegistry.getInstrumentation().context.assets
        val api = Retrofit.Builder().baseUrl("https://mast.stsci.edu/").build().create(MastPortalApi::class.java)
        val engine = TessFitsLightCurveEngine(api, OkHttpClient())
        val log: (String) -> Unit = { Log.i("HunterResidualCI", it) }
        HunterResidualRegression.cases.forEach { f ->
            measureRealFits("TIC_${f.tic}") {
                HunterResidualRegression.check(engine, f, { name ->
                    assets.open("hunterResidual/$name").use { it.readBytes() }
                }, log)
            }
        }
        measureRealFits("L98_59") {
            HunterResidualRegression.positiveL9859(engine, { name ->
                assets.open("hunterResidual/$name").use { it.readBytes() }
            }, log)
        }
        HunterResidualRegression.injectedControls(engine, log)
        HunterBlindWideRegression.positive(engine, { name ->
            assets.open("hunterResidual/$name").use { it.readBytes() }
        }, log)
        HunterBlindWideRegression.shortBandChallenge(engine, { name ->
            assets.open("hunterResidual/$name").use { it.readBytes() }
        }, log)
        Log.i("HunterResidualCI", "HUNTER_RESIDUAL_DEVICE_TEST_EXECUTED")
    }
}
