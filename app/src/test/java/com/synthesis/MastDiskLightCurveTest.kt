package com.synthesis

import com.synthesis.data.remote.api.MastPortalApi
import com.synthesis.engine.xilon.TessFitsLightCurveEngine
import java.io.File
import java.io.IOException
import java.lang.reflect.Proxy
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody
import okio.BufferedSource
import okio.buffer
import okio.source
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MastDiskLightCurveTest {
    @get:Rule val folder = TemporaryFolder()
    private val portal = Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
        arrayOf(MastPortalApi::class.java)) { _, _, _ -> throw IOException("Force archived fixture roster") } as MastPortalApi

    // Mixed test fixture: an artificial IMAGE extension exercises large-file I/O.
    // The photometric LIGHTCURVE HDU and primary metadata are unchanged real TESS bytes.
    private fun instrumentedFixture(): File {
        val source = listOf(".", "..").map { File(it, "repair_audit/lot121/121090407.fits") }.first { it.isFile }
        val blocks = 6600
        val height = 2880 * blocks
        return folder.newFile().also { f ->
            source.inputStream().use { input ->
                f.outputStream().use { output ->
                    output.write(input.readNBytes(5760))
                    val header = listOf(
                        "XTENSION= 'IMAGE   '", "BITPIX  =                    8",
                        "NAXIS   =                    1", "NAXIS1  = ${height.toString().padStart(20)}",
                        "PCOUNT  =                    0", "GCOUNT  =                    1", "END",
                    ).joinToString("") { it.padEnd(80) }.padEnd(2880)
                    output.write(header.toByteArray(Charsets.US_ASCII))
                    val zeros = ByteArray(2880)
                    repeat(blocks) { output.write(zeros) }
                    input.copyTo(output)
                }
            }
        }
    }

    private fun client(file: File, declared: Long, encoding: String? = null, status: Int = 200): OkHttpClient =
        OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            if (!request.url.queryParameter("uri").orEmpty().contains("-s0004-")) throw IOException("Other sector")
            assertEquals("identity", request.header("Accept-Encoding"))
            val body = object : ResponseBody() {
                private val payload = file.source().buffer()
                override fun contentType(): okhttp3.MediaType? = null
                override fun contentLength(): Long = declared
                override fun source(): BufferedSource = payload
            }
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(status).message("fixture")
                .body(body).apply { if (encoding != null) header("Content-Encoding", encoding) }.build()
        }.build()

    @Test fun largeTransferUsesCorrectOnDiskFITSAndContentDigest() = runBlocking {
        val fits = instrumentedFixture()
        assertTrue(fits.length() > 18L * 1024 * 1024)
        val digest = MessageDigest.getInstance("SHA-256")
        fits.inputStream().use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        val expected = digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
        val engine = TessFitsLightCurveEngine(portal, client(fits, fits.length()))
        val table = requireNotNull(engine.parseTessFitsLightCurve(fits))
        val r = engine.downloadAndRunBls("121090407", requestedSector = 4).getOrThrow()
        assertEquals(4, r.headerSector)
        assertTrue(r.headerTicIdVerified)
        assertEquals(table.totalRows, r.totalRawRows)
        assertEquals(expected, r.fitsSha256)
        assertEquals(fits.length().toInt() / 1024, r.fileSizeKb)
    }

    @Test fun cannotCertifyTruncatedOrEncodedTransfer() = runBlocking {
        val fits = instrumentedFixture()
        for (c in listOf(client(fits, fits.length() + 2880), client(fits, fits.length(), "gzip"),
                         client(fits, fits.length(), status = 206))) {
            assertTrue(TessFitsLightCurveEngine(portal, c)
                .downloadAndRunBls("121090407", requestedSector = 4).isFailure)
        }
    }
}
