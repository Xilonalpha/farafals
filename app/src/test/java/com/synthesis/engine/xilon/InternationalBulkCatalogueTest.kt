package com.synthesis.engine.xilon

import java.io.File
import java.nio.file.Files
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.BufferedSource
import okio.source
import okio.buffer
import org.junit.Assert.*
import org.junit.Test
import kotlinx.coroutines.CancellationException

class InternationalBulkCatalogueTest {
    private val source = InternationalCatalogAudit.sources(10.0, 0.0).single { it.bulk }
    private val url = source.urls.single()
    private val header = "name,planet_status,ra,dec,notes\n"

    private fun response(body: ResponseBody, code: Int = 200, range: String? = null): Response =
        Response.Builder().request(Request.Builder().url(url).build()).code(code)
            .protocol(Protocol.HTTP_1_1).message("transport control").body(body)
            .apply { if (range != null) header("Content-Range", range) }.build()

    @Test fun overTwelveMillionBytesKeepsLateMatchesAndAllRowCounts() {
        val temp = Files.createTempDirectory("catalog-bulk-test").toFile()
        try {
            val input = temp.resolve("source.csv")
            input.bufferedWriter().use { writer ->
                writer.write("\uFEFF" + header)
                val notes = "x".repeat(1024)
                repeat(12_000) { writer.write("other,Confirmed,40,0,$notes\n") }
                writer.write("\"A, B\",Candidate,10,0,\"newline in\n notes\"\n")
            }
            assertTrue(input.length() > 12_000_000L)
            val stage = temp.resolve("stage")
            val body = object : ResponseBody() {
                private val stream = input.source().buffer()
                override fun contentType() = null
                override fun contentLength() = input.length()
                override fun source(): BufferedSource = stream
            }
            val result = response(body).use { InternationalCatalogAudit.readBulkCsv(it, stage, source, 10.0, 0.0) }
            assertEquals(12_001, result.responseRows)
            assertEquals(0, result.unusableRows)
            assertEquals("POSITIONAL_RESULTS_UNVERIFIED", result.status)
            assertEquals(true,result.scopeReachedEnd)
            assertTrue(result.coverageNote.orEmpty().contains("CSV parser reached EOF"))
            assertEquals(listOf("[\"A, B\",\"Candidate\",\"10\",\"0\"]"), result.rows)
            assertTrue(stage.listFiles().orEmpty().isEmpty())
        } finally { temp.deleteRecursively() }
    }

    @Test fun rejectsIncompleteMalformedAndCancelledBodiesWithoutStagingLeaks() {
        val stage = Files.createTempDirectory("catalog-bulk-bad").toFile()
        fun read(response: Response, probe: () -> Unit = {}) = response.use {
            InternationalCatalogAudit.readBulkCsv(it, stage, source, 10.0, 0.0, probe)
        }
        try {
            val valid = header + "near,Candidate,10,0,ok\n"
            assertThrows(IllegalArgumentException::class.java) {
                read(response(valid.toResponseBody(), 206, "bytes 0-19/100"))
            }
            val invalidUtf8 = valid.toByteArray() + byteArrayOf(0xC0.toByte(), 0xAF.toByte())
            assertThrows(java.nio.charset.CharacterCodingException::class.java) {
                read(response(invalidUtf8.toResponseBody()))
            }
            assertThrows(IllegalArgumentException::class.java) {
                read(response((valid + "#ERROR\n").toResponseBody()))
            }
            assertThrows(CancellationException::class.java) {
                read(response(valid.toResponseBody())) { throw CancellationException("control") }
            }
            assertTrue(stage.listFiles().orEmpty().isEmpty())
        } finally { stage.deleteRecursively() }
    }
}
