package com.synthesis

import com.synthesis.data.remote.api.MastPortalApi
import com.synthesis.engine.xilon.TessFitsLightCurveEngine
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.lang.reflect.Proxy
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class MastFitsTransportCancellationTest {
    @Test fun cancelRawRequestCancelsTheInFlightOkHttpCall() = runBlocking {
        val portal = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(MastPortalApi::class.java)) { _, _, _ ->
            throw IOException("Force archived fixture roster; no network")
        } as MastPortalApi
        val started = CompletableDeferred<okhttp3.Call>()
        val released = CountDownLatch(1)
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            started.complete(chain.call())
            check(released.await(8, TimeUnit.SECONDS))
            throw IOException("Cancelled fixture")
        }.build()
        val job = launch { TessFitsLightCurveEngine(portal, client).downloadAndRunBls("1025574") }
        try {
            val call = withTimeout(6_000) { started.await() }
            withTimeout(3_000) { job.cancelAndJoin() }
            assertTrue(call.isCanceled())
        } finally {
            released.countDown()
            job.cancel()
        }
    }
}
