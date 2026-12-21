package com.synthesis.data.remote.api

import com.google.gson.JsonParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.time.Instant
import java.util.concurrent.TimeUnit

/** The single verified public program-1008 WFI commissioning segmentation product, not science analysis. */
class RomanWfiProductDownload(private val directory: File) {
    // Use a clean client without upstream debug/network interceptors that could log the presigned URL.
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS).readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(50, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()

    data class Receipt(val filename: String, val size: Long, val sha256: String, val sourceUrl: String,
        val downloadedAtUtc: String, val file: File, val instrument: String = "WFI",
        val productLevel: Int = 4, val purpose: String = "COMMISSIONING_ASDF_NOT_ANALYZED",
        val locality: String = "LIVE", val resumedBytes: Long = 0L)

    suspend fun downloadCommissioningSegmentation(): Receipt = withContext(Dispatchers.IO) {
        lock.withLock {
            try {
                val origin = "$BASE/retrieve_product".toHttpUrl().newBuilder()
                    .addQueryParameter("product_name", FILENAME).build()
                require(directory.isDirectory || directory.mkdirs())
                require(!Files.isSymbolicLink(directory.toPath()) &&
                    directory.canonicalFile == File(directory.absoluteFile.parentFile.canonicalFile, directory.name))
                val completed = File(directory, "$PINNED_SHA256-$FILENAME")
                require(!Files.isSymbolicLink(completed.toPath()))
                if (completed.isFile && complete(completed)) {
                    return@withLock Receipt(FILENAME, PINNED_BYTES, PINNED_SHA256, origin.toString(),
                        Instant.ofEpochMilli(completed.lastModified()).toString(), completed, locality = "CACHE")
                }
                val listing = "$BASE/list_products".toHttpUrl().newBuilder()
                    .addQueryParameter("dataset_ids", DATASET).build()
                val listBody = http.newCall(Request.Builder().url(listing).build()).execute().use { response ->
                    if (!response.isSuccessful) throw IOException("Roman product listing failed")
                    val body = response.body ?: throw IOException("Roman product listing empty")
                    val out = ByteArrayOutputStream()
                    body.byteStream().use { input ->
                        val buf = ByteArray(4096)
                        while (true) {
                            ensureActive()
                            val n = input.read(buf)
                            if (n < 0) break
                            if (out.size() + n > 128 * 1024) throw IOException("Roman listing exceeds cap")
                            out.write(buf, 0, n)
                        }
                    }
                    out.toString(Charsets.UTF_8.name())
                }
                val candidates = JsonParser.parseString(listBody).asJsonObject.getAsJsonArray("products")
                    .map { it.asJsonObject }.filter { it.get("filename")?.asString == FILENAME }
                val row = candidates.single()
                require(row.get("dataset").asString == DATASET && row.get("instrument_name").asString == "WFI" &&
                    row.get("access").asString == "PUBLIC" && row.get("category").asString == "4" &&
                    row.get("type").asString == "level_four_product")
                val expected = row.get("size").asLong.also { require(it == PINNED_BYTES && it <= MAX_BYTES) }
                val next = http.newCall(Request.Builder().url(origin).build()).execute().use { response ->
                    require(response.code == 307)
                    requireNotNull(response.header("Location")?.toHttpUrlOrNull()).also {
                        require(it.isHttps && it.host == HOST && it.port == 443 && it.username.isEmpty() &&
                            it.password.isEmpty() && it.fragment == null && it.encodedPath == PATH &&
                            it.queryParameter("X-Amz-Signature")?.matches(Regex("[a-f0-9]{64}")) == true)
                    }
                }

                val stage = File(directory, ".$PINNED_SHA256.part")
                require(!Files.isSymbolicLink(stage.toPath()) && (!stage.exists() || stage.isFile))
                val saved = stage.length()
                if (saved >= expected) {
                    if (complete(stage)) {
                        Files.move(stage.toPath(), completed.toPath(), StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING)
                        return@withLock Receipt(FILENAME, expected, PINNED_SHA256, origin.toString(),
                             Instant.ofEpochMilli(completed.lastModified()).toString(), completed, locality = "CACHE")
                    }
                    check(stage.delete())
                }
                val offset = stage.length()
                require(directory.usableSpace >= expected - offset + 8L * 1024 * 1024)
                val request = Request.Builder().url(next).header("Accept-Encoding", "identity")
                if (offset > 0) request.header("Range", "bytes=$offset-").header("If-Range", PINNED_ETAG)
                var retained = 0L
                http.newCall(request.build()).execute().use { response ->
                    val body = requireNotNull(response.body)
                    if (response.code == 206 && offset > 0) {
                        require(response.header("Content-Range") == "bytes $offset-${expected - 1}/$expected")
                        retained = offset
                    } else require(response.code == 200)
                    require(response.header("ETag") == PINNED_ETAG && body.contentLength() == expected - retained)
                    var bytes = retained
                    body.byteStream().use { input ->
                        FileOutputStream(stage, retained > 0).use { out ->
                            val buf = ByteArray(8192)
                            while (true) {
                                ensureActive()
                                val n = input.read(buf)
                                if (n < 0) break
                                require(bytes + n <= expected)
                                out.write(buf, 0, n)
                                bytes += n
                            }
                            out.fd.sync()
                        }
                    }
                    require(bytes == expected)
                }
                if (!complete(stage)) {
                    stage.delete()
                    throw IOException("Commissioning product failed whole-file integrity")
                }
                ensureActive()
                Files.move(stage.toPath(), completed.toPath(), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING)
                Receipt(FILENAME, expected, PINNED_SHA256, origin.toString(),
                    Instant.ofEpochMilli(completed.lastModified()).toString(), completed, resumedBytes = retained)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                // Do not leak signed S3 query parameters through exception messages or chained causes.
                throw IOException("Roman WFI commissioning product could not be verified")
            }
        }
    }

    private fun complete(file: File): Boolean {
        if (file.length() != PINNED_BYTES) return false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { stream ->
            val magic = ByteArray(6).also { java.io.DataInputStream(stream).readFully(it) }
            if (!magic.contentEquals("#ASDF ".encodeToByteArray())) return false
            digest.update(magic)
            val buffer = ByteArray(8192)
            while (true) {
                val n = stream.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) } == PINNED_SHA256
    }

    companion object {
        private val lock = Mutex()
        private const val PINNED_ETAG = "\"421a40b5bc712b796451f328562510fd\""

        const val DATASET = "r01008_p_v01001001001001_082m68x58y32_f213"
        const val FILENAME = "${DATASET}_segm.asdf"
        private const val BASE = "https://mast.stsci.edu/search/roman/api/v0.1"
        private const val HOST = "roman-hlpp-arch-stor-l4-ops.s3.us-east-1.amazonaws.com"
        private const val PATH = "/science_wfi_level_4_segmentation_map_l3_product/$FILENAME"
        private const val PINNED_BYTES = 3_194_729L
        private const val PINNED_SHA256 = "95d61fef211cb4b2939f4607197fe1c512550100f43bf26edc20b99fb20bcb2e"
        private const val MAX_BYTES = 4_000_000L
    }
}
