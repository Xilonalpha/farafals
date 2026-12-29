package com.synthesis.engine.validation

import java.io.IOException
import java.net.ServerSocket
import java.nio.file.Files
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.Call
import okhttp3.EventListener
import okhttp3.OkHttpClient
import org.junit.Assert.*
import org.junit.Test

class TessSpocDvrTransportTest {
    @Test fun cancellingWhileWaitingForRemainderCancelsCallAndRemovesStage() {
        val key = TessSpocDvBootstrapImporter.ArchiveKey(
            "tess2019141104532-s0012-s0012-0000000307210830-00219_dvr.xml",
            307210830L, 12, 12, 1, "3.690641", "1625.6199219440216")
        val dir = Files.createTempDirectory("dvr-test").toFile()
        val cancelled = CompletableDeferred<Unit>()
        val failed = CompletableDeferred<Unit>()
        val closed = CompletableDeferred<Unit>()
        try {
            ServerSocket(0).use { server ->
                val feeder = thread(isDaemon = true) {
                    server.accept().use socketScope@ { socket ->
                        socket.soTimeout = 6000
                        val input = socket.getInputStream()
                        var tail = ""
                        while (!tail.endsWith("\r\n\r\n")) {
                            val byte = input.read()
                            if (byte < 0) return@socketScope
                            tail = (tail + byte.toChar()).takeLast(4)
                        }
                        socket.getOutputStream().apply {
                            write("HTTP/1.1 200 OK\r\nContent-Length: 100000\r\nConnection: close\r\n\r\n".toByteArray())
                            write(ByteArray(20_000) { 0x20 })
                            flush()
                        }
                        if (input.read() == -1) closed.complete(Unit)
                    }
                }
                val client = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
                    .readTimeout(20, TimeUnit.SECONDS).addInterceptor { chain ->
                        chain.proceed(chain.request().newBuilder().url("http://127.0.0.1:${server.localPort}/").build())
                    }.eventListener(object : EventListener() {
                        override fun canceled(call: Call) { cancelled.complete(Unit) }
                        override fun callFailed(call: Call, ioe: IOException) { failed.complete(Unit) }
                    }).build()
                runBlocking {
                    withTimeout(5000) {
                        val job = launch {
                            TessSpocDvrTransport.fetchVerified(key, dir, client)
                            fail("Partial response must not be delivered")
                        }
                        while (dir.listFiles().orEmpty().none { it.length() > 0 }) delay(10)
                        job.cancelAndJoin()
                        cancelled.await()
                        failed.await()
                        closed.await()
                        while (dir.listFiles().orEmpty().isNotEmpty()) delay(10)
                    }
                }
                feeder.join(1000)
                client.dispatcher.executorService.shutdown()
                client.connectionPool.evictAll()
            }
        } finally { dir.deleteRecursively() }
    }
}
