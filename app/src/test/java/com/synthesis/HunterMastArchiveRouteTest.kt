package com.synthesis

import com.synthesis.service.worker.HunterMastArchiveRoute
import com.synthesis.service.worker.HunterMastIndexCache
import com.synthesis.service.worker.HunterResumableTransport
import java.io.EOFException
import java.io.IOException
import java.net.ProtocolException
import java.net.SocketTimeoutException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HunterMastArchiveRouteTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun exactPrimaryThenOfficialAliasOnlyForTransientTransport() = runBlocking {
        val urls=HunterMastArchiveRoute.indexUrls(97)
        for (error in listOf(IOException(EOFException()), SocketTimeoutException(),
            HunterResumableTransport.Http(503,null))) {
            val attempts=mutableListOf<String>()
            val delivered=HunterMastArchiveRoute.fetchIndex(97) { url ->
                attempts += url
                if (url == urls.first()) throw error
                "complete"
            }
            assertEquals(urls,attempts)
            assertEquals(urls.last(),delivered.sourceUrl)
            assertEquals("complete",delivered.value)
        }
        val only=mutableListOf<String>()
        val delivered=HunterMastArchiveRoute.fetchIndex(97) { only+=it; "ok" }
        assertEquals(listOf(urls.first()),only)
        assertEquals(urls.first(),delivered.sourceUrl)
    }

    @Test fun noFallbackToEvadeTlsRateLimitOrIntegrityErrors() = runBlocking {
        val errors = listOf(
            SSLHandshakeException("fixture"), IOException(SSLPeerUnverifiedException("fixture")),
            HunterResumableTransport.Http(429,null), HunterResumableTransport.Http(503,"60"),
            HunterResumableTransport.Http(404,null), ProtocolException("invalid framing"),
            HunterResumableTransport.RangeMismatch(), HunterResumableTransport.TooLarge(),
            HunterResumableTransport.LocalStorage(EOFException()), CancellationException("stop")
        )
        for (error in errors) {
            var attempts=0
            val observed=runCatching {
                HunterMastArchiveRoute.fetchIndex(98) { attempts++;throw error }
            }.exceptionOrNull()
            assertSame(error,observed)
            assertEquals(1,attempts)
        }
    }

    @Test fun aliasFailurePropagatesInsteadOfClaimingEmptyCatalogue() = runBlocking {
        val attempts=mutableListOf<String>()
        val failure=EOFException()
        val observed=runCatching {
            HunterMastArchiveRoute.fetchIndex(98) { url->
                attempts+=url
                if (attempts.size == 1) throw IOException(EOFException())
                throw failure
            }
        }.exceptionOrNull()
        assertSame(failure,observed)
        assertEquals(HunterMastArchiveRoute.indexUrls(98),attempts)
    }

    @Test fun actualTransportDoesNotCarryPrimaryRangeOrTagToAlias() = runBlocking {
        // Protocol fixture only. Preserve primary prefix for same-origin retry;
        // the alias must supply its own complete independently verified body.
        val payload=ByteArray(20_000){(it%251).toByte()}
        val attempts=mutableListOf<String>()
        val client=okhttp3.OkHttpClient.Builder().retryOnConnectionFailure(false)
            .followRedirects(false).addInterceptor { chain ->
                val request=chain.request()
                val isPrimary=request.url.host=="archive.stsci.edu"
                val first=attempts.isEmpty()
                attempts+=request.url.host
                if(isPrimary && !first) {
                    assertEquals("bytes=5000-",request.header("Range"))
                    assertEquals("\"primary\"",request.header("If-Range"))
                    throw EOFException("fixture disconnection")
                }
                assertNull(request.header("Range"))
                assertNull(request.header("If-Range"))
                val body=object:okhttp3.ResponseBody() {
                    override fun contentType(): okhttp3.MediaType?=null
                    override fun contentLength()=payload.size.toLong()
                    override fun source():okio.BufferedSource=okio.Buffer().write(
                        if(isPrimary) payload.copyOf(5000) else payload)
                }
                okhttp3.Response.Builder().request(request).protocol(okhttp3.Protocol.HTTP_1_1)
                    .code(200).message("fixture").header("ETag",if(isPrimary) "\"primary\"" else "\"alias\"")
                    .body(body).build()
            }.build()
        val transport=HunterResumableTransport(client,folder.newFolder())
        val delivered=HunterMastArchiveRoute.fetchIndex(97) { url->
            transport.download(url,100_000,{_,_->},asFile=true)
        }
        assertEquals(listOf("archive.stsci.edu","archive.stsci.edu","archive.stsci.edu",
            "archive.stsci.edu","stdatu.stsci.edu"),attempts)
        assertEquals(HunterMastArchiveRoute.indexUrls(97).last(),delivered.sourceUrl)
        (delivered.value as HunterResumableTransport.Result.FileData).use { result ->
            assertArrayEquals(payload,result.file.readBytes())
            assertEquals(HunterResumableTransport.sha(payload),result.sha256)
        }
    }

    @Test fun exactSourceSurvivesCacheReopenAndHeaderTamperingIsRejected() {
        // Synthetic index-shaped fixture for transport tests, not astronomical observations.
        val source=folder.newFile().apply {
            bufferedWriter().use { out ->
                for(id in 1..1000) out.appendLine("tess2018206045859-s0097-" + id.toString().padStart(16,'0') + "-0100-s_lc.fits")
            }
        }
        val bytes=source.readBytes()
        val hash=HunterResumableTransport.sha(bytes)
        val dir=folder.newFolder()
        val store=HunterMastIndexCache(dir)
        val urls=HunterMastArchiveRoute.indexUrls(97)
        val parsed=store.downloaded(97,source,hash,urls.last()) {}
        assertEquals(1000,parsed.products.size)
        store.store(97,source,parsed) {}
        val reopened=HunterMastIndexCache(dir)
        assertEquals(parsed,reopened.cached(97) {})
        assertArrayEquals(bytes,reopened.read(97,bytes.size))
        val entry=dir.listFiles()!!.single()
        val original=entry.readText()
        entry.writeText(original.replace(urls.last(),urls.first()))
        assertNull(reopened.cached(97) {})
        entry.writeText(original)
        assertThrows(IllegalArgumentException::class.java) {
            reopened.downloaded(97,source,hash,HunterMastArchiveRoute.indexUrls(98).last()) {}
        }
        // Old format remains readable, but does not claim an exact source URL.
        store.writeValidated(97,bytes,hash)
        val legacy=checkNotNull(reopened.cached(97) {})
        assertNull(legacy.sourceUrl)
        assertEquals(parsed.products,legacy.products)
        assertEquals(parsed.sha,legacy.sha)
    }
}
