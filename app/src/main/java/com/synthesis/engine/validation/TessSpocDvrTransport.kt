package com.synthesis.engine.validation

import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** Transfer and parse in callback custody; no staged file is handed across cancellable delivery. */
internal object TessSpocDvrTransport {
    private val http = OkHttpClient.Builder().followRedirects(false).followSslRedirects(false)
        .connectTimeout(12, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(50, TimeUnit.SECONDS).build()

    suspend fun fetchVerified(key: TessSpocDvBootstrapImporter.ArchiveKey, cacheDir: File,
                       client: OkHttpClient = http): TessSpocDvBootstrapImporter.Evidence {
        val origin = TessSpocDvBootstrapImporter.verifiedSourceUrl(key)
            ?: return TessSpocDvBootstrapImporter.Evidence.Unavailable(TessSpocDvBootstrapImporter.Reason.INVALID_KEY)
        require(!client.followRedirects && !client.followSslRedirects)
        val context = currentCoroutineContext()
        fun checkReading() = context.ensureActive()
        suspend fun fetch(url: String, mayRedirect: Boolean): Transfer =
            suspendCancellableCoroutine { continuation ->
                val call = client.newCall(Request.Builder().url(url).header("Accept", "application/xml, text/xml").build())
                continuation.invokeOnCancellation { call.cancel() }
                call.enqueue(object : Callback {
                    override fun onFailure(call: Call, e: IOException) = continuation.resumeWith(Result.failure(e))
                    override fun onResponse(call: Call, response: Response) {
                        val result = runCatching { response.use {
                            checkReading()
                            val redirect = if (mayRedirect) TessSpocDvBootstrapImporter.officialRedirect(
                                it.code, it.header("Location"), key.productFilename) else null
                            if (redirect != null) return@use Transfer.Redirect(redirect)
                            Transfer.Parsed(stageAndParse(it, cacheDir, key, ::checkReading))
                        } }
                        continuation.resumeWith(result)
                    }
                })
            }
        return when (val first = fetch(origin, true)) {
            is Transfer.Parsed -> first.evidence
            is Transfer.Redirect -> (fetch(first.url, false) as Transfer.Parsed).evidence
        }
    }

    private sealed interface Transfer {
        data class Parsed(val evidence: TessSpocDvBootstrapImporter.Evidence) : Transfer
        data class Redirect(val url: String) : Transfer
    }

    internal fun stageAndParse(response: Response, cacheDir: File, key: TessSpocDvBootstrapImporter.ArchiveKey,
                               checkReading: () -> Unit): TessSpocDvBootstrapImporter.Evidence {
        if (response.code != 200 || response.header("Content-Range") != null) throw IOException("Incomplete MAST DVR response")
        val body = response.body ?: throw IOException("Missing MAST DVR response")
        val announced = body.contentLength()
        val limit = TessSpocDvBootstrapImporter.MAX_XML_BYTES.toLong()
        if (announced > limit) throw IOException("MAST DVR is too large")
        val staged = File.createTempFile("spoc-dvr-", ".xml", cacheDir)
        try {
            var received = 0L
            body.byteStream().use { input ->
                staged.outputStream().buffered().use { output ->
                    val buffer = ByteArray(8192)
                    while (true) {
                        checkReading()
                        val n = input.read(buffer)
                        if (n < 0) break
                        received += n
                        if (received > limit || announced >= 0 && received > announced)
                            throw IOException("MAST DVR length exceeds verified bounds")
                        output.write(buffer, 0, n)
                    }
                }
            }
            if (announced >= 0 && received != announced) throw IOException("MAST DVR length mismatch")
            checkReading()
            return TessSpocDvBootstrapImporter.readVerifiedDvr(staged, key, checkReading)
        } finally {
            staged.delete()
        }
    }
}
