package com.synthesis.data.remote.api

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.security.MessageDigest
import java.time.Instant
import java.util.concurrent.TimeUnit

/** STScI archive metadata only. No observation product bytes or scientific inference. */
class RomanWfiArchive(client: OkHttpClient, cacheFile: File? = null) {
    private val cache = cacheFile?.let(::RomanWfiMetadataCache)
    private val http = client.newBuilder().cache(null)
        .followRedirects(false).followSslRedirects(false)
        .callTimeout(35, TimeUnit.SECONDS).build()

    data class Row(
        val archiveFileId: String,
        val fileSetName: String,
        val productLevel: String,
        val instrument: String,
        val productType: String?,
        val opticalElement: String?,
        val exposureSeconds: Double?,
        val datasetCategory: String?,
        val access: String?,
        val fileType: String? = null,
    )

    data class Page(
        val program: Int,
        val offset: Int,
        val limit: Int,
        val totalResults: Int?,
        val rows: List<Row>,
        val sourceUrl: String,
        val responseSha256: String,
        val retrievedAtUtc: String,
        val locality: String = "LIVE",
    ) {
        /** Use returned rows, not the requested page size: a short page need not be the last. */
        fun nextOffset(): Int? {
            val next = offset.toLong() + rows.size
            if (rows.isEmpty() || next > Int.MAX_VALUE) return null
            return next.toInt().takeIf { totalResults == null || it < totalResults }
        }
    }

    suspend fun search(program: Int = 1008, offset: Int = 0, limit: Int = 10): Page =
        withContext(Dispatchers.IO) {
            require(program > 0 && offset >= 0 && limit in 1..MAX_ROWS)
            val payload = """{"conditions":[{"program":"$program"}],"offset":$offset,"limit":$limit,"select_cols":["fileSetName","productLevel","product_type","instrument_name","optical_element","exposure_time","program","ArchiveFileID","dataset_category","access","fileType"]}"""
            val request = Request.Builder().url(ENDPOINT)
                .post(payload.toRequestBody("application/json".toMediaType())).build()
            val context = currentCoroutineContext()
            try {
                http.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("MAST HTTP ${response.code}")
                    val body = response.body ?: throw IOException("No MAST response")
                    if (body.contentLength() > MAX_BYTES) throw IOException("MAST metadata too large")
                    val bytes = ByteArrayOutputStream()
                    body.byteStream().use { input ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            context.ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            if (bytes.size() + n > MAX_BYTES) throw IOException("MAST metadata too large")
                            bytes.write(buffer, 0, n)
                        }
                    }
                    val raw = bytes.toByteArray()
                    val live = try {
                        parse(raw, program, offset, limit, Instant.now().toString())
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (invalid: RuntimeException) {
                        throw IOException("MAST metadata response failed schema/identity validation",invalid)
                    } catch (invalid: java.nio.charset.CharacterCodingException) {
                        throw IOException("MAST metadata response is not valid UTF-8",invalid)
                    }
                    try { cache?.save(live, raw) } catch (_: IOException) { /* Valid live page remains usable. */ }
                    live
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (network: IOException) {
                context.ensureActive()
                cache?.read(program, offset, limit) ?: throw network
            }
        }

    companion object {
        const val ENDPOINT = "https://mast.stsci.edu/search/roman/api/v0.1/search"
        private const val MAX_BYTES = 512 * 1024
        private const val MAX_ROWS = 50
        private val id = Regex("[0-9]{1,24}")
        private val fileSet = Regex("[a-zA-Z0-9_.-]{1,200}")

        internal fun parse(body: ByteArray, program: Int, offset: Int, limit: Int, retrieved: String): Page {
            require(body.size in 1..MAX_BYTES && program > 0 &&
                offset >= 0 && limit in 1..MAX_ROWS)
            require(retrieved.endsWith("Z"))
            Instant.parse(retrieved)
            val root = JsonParser.parseString(body.decodeToString(throwOnInvalidSequence = true)).asJsonObject
            val echo = root.getAsJsonObject("search_params")
            require(echo.text("offset")?.toIntOrNull() == offset && echo.text("limit")?.toIntOrNull() == limit)
            require(echo.getAsJsonArray("conditions").any { it.asJsonObject.text("program")?.toIntOrNull() == program })
            val rows = root.getAsJsonArray("results")
            require(rows.size() <= limit)
            val total = root.text("totalResults")?.toIntOrNull() ?: error("Missing MAST result count")
            require(total >= -1 && (total == -1 || rows.size() <= (total - offset).coerceAtLeast(0)))
            require(total < 0 || offset >= total || rows.size() > 0) { "MAST returned no rows before the declared end" }
            val parsed = rows.map {
                val row = it.asJsonObject
                require(row.text("program")?.toIntOrNull() == program)
                val archiveId = checkNotNull(row.text("ArchiveFileID")).also { require(id.matches(it)) }
                val name = checkNotNull(row.text("fileSetName")).also { require(fileSet.matches(it)) }
                val level = checkNotNull(row.text("productLevel"))
                require(level.split(',').all { (it.trim().toIntOrNull() ?: -1) in 1..5 })
                val instrument = row.text("instrument_name")
                require(instrument == "WFI")
                val exposure = row.text("exposure_time")?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
                Row(archiveId, name, level, instrument, row.text("product_type"),
                    row.text("optical_element"), exposure, row.text("dataset_category"), row.text("access"),
                    row.text("fileType"))
            }
            require(parsed.distinctBy { it.archiveFileId }.size == parsed.size)
            val sha = MessageDigest.getInstance("SHA-256").digest(body).joinToString("") { "%02x".format(it.toInt() and 255) }
            return Page(program, offset, limit, total.takeIf { it >= 0 }, parsed, ENDPOINT, sha, retrieved)
        }

        private fun JsonObject.text(name: String): String? =
            get(name)?.takeIf { it.isJsonPrimitive && (it.asJsonPrimitive.isString || it.asJsonPrimitive.isNumber) }
                ?.asString?.takeIf { it.length in 1..400 && it.none(Char::isISOControl) }
    }
}
