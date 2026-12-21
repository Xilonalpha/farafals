package com.synthesis

import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.synthesis.data.remote.api.MastPortalApi
import com.synthesis.engine.xilon.HunterResidualRegression
import com.synthesis.engine.xilon.TessFitsLightCurveEngine
import okhttp3.OkHttpClient
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import retrofit2.Retrofit

@RunWith(AndroidJUnit4::class)
class HunterResidualDeviceTest {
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
        HunterResidualRegression.injectedControls(engine, log)
        Log.i("HunterResidualCI", "HUNTER_RESIDUAL_DEVICE_TEST_EXECUTED")
    }
}
