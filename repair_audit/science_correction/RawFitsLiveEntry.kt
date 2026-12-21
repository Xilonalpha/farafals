package com.synthesis.engine.xilon

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.synthesis.data.remote.api.MastPortalApi
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.util.concurrent.TimeUnit

/** Live production RAW engine, exact index-selected TIC; no Android runtime or planet claim. */
object RawFitsLiveEntry {
    @JvmStatic fun main(args: Array<String>) = runBlocking {
        val tic = args.singleOrNull() ?: "95846542"
        val api = object : MastPortalApi {
            override suspend fun invokePortalQuery(requestJson: String): JsonObject = invokeService(requestJson)
            override suspend fun invokeService(payload: String): JsonObject {
                val p = ProcessBuilder("curl", "--proto", "=https", "-fsS", "--max-time", "50",
                    "https://mast.stsci.edu/api/v0/invoke", "--data-urlencode", "request=$payload")
                    .redirectError(ProcessBuilder.Redirect.INHERIT).start()
                val output = p.inputStream.bufferedReader().use { it.readText() }
                check(p.waitFor() == 0)
                return JsonParser.parseString(output).asJsonObject
            }
        }
        val builder = OkHttpClient.Builder().callTimeout(90,TimeUnit.SECONDS).readTimeout(45,TimeUnit.SECONDS)
        System.getenv("HTTPS_PROXY")?.let { proxy ->
            val uri = URI(proxy)
            if (uri.scheme == "http" && uri.host != null && uri.port > 0) {
                builder.proxy(Proxy(Proxy.Type.HTTP, InetSocketAddress(uri.host,uri.port)))
            }
        }
        val engine = TessFitsLightCurveEngine(api,builder.build())
        val result = engine.downloadAndRunBls(tic, requestedSector = 46, requestedCadenceSeconds = 120,
            preserveNativeSampling = true, searchResiduals = true).getOrThrow()
        check(result.ticId == tic && result.headerTicIdVerified && result.headerSector == 46)
        println("TIC=${result.ticId} sector=${result.headerSector} raw=${result.totalRawRows} valid=${result.validCadences} FITS=${result.fitsSha256} " +
            "primaryPaging=${result.mastPrimaryRosterComplete} status=${result.detectionStatus} " +
            "period=${result.bestPeriodDays.takeIf { result.hasUsableTransit }} residual=${result.residualPeaks.size} " +
            "holdout=${result.sectorCheck.status}")
    }
}
