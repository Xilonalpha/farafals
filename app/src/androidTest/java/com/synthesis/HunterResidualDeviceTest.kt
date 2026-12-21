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
        val current = HunterResiduals.checkpointScope(pair)
        val ordinalFixture = (1L..3000L).toList()
        try {
            check(prefs.edit().putString(old+"digest", "fixture").putLong(old+"cursor", 2955).commit())
            val initial = HunterResiduals.resumeCursor(prefs.getString(current+"digest", null), "fixture",
                prefs.getLong(current+"cursor",0))
            check(initial == 0L)
            check(HunterResiduals.replayProgress(ordinalFixture, prefs.getLong(old+"cursor",0), initial).cohortSize == 2955)
            check(prefs.edit().putString(current+"digest", "fixture").putLong(current+"cursor", 1250).commit())
            val reopened = context.getSharedPreferences(fixture, android.content.Context.MODE_PRIVATE)
            val resumed = HunterResiduals.resumeCursor(reopened.getString(current+"digest", null), "fixture",
                reopened.getLong(current+"cursor",0))
            check(resumed == 1250L && reopened.getLong(old+"cursor",0) == 2955L)
            check(HunterResiduals.replayProgress(ordinalFixture, 2955, resumed).finished == 1250)
        } finally {
            context.deleteSharedPreferences(fixture)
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
            HunterResidualRegression.check(engine, f, { name ->
                assets.open("hunterResidual/$name").use { it.readBytes() }
            }, log)
        }
        HunterResidualRegression.positiveL9859(engine, { name ->
            assets.open("hunterResidual/$name").use { it.readBytes() }
        }, log)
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
