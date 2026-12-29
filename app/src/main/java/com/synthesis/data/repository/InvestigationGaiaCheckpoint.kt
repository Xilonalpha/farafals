package com.synthesis.data.repository

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant

/**
 * Atomically persisted, bounded pages from one catalog release and one exact cone. Acquisition can
 * resume after process death. The caller must still check a fresh provider count before and after
 * replay: this detects changed counts, not arbitrary archive revisions that preserve cardinality.
 */
internal class InvestigationGaiaCheckpoint(private val directory: File) {
    companion object {
        private const val MAX_PAGE_BYTES = 2L * 1024 * 1024
        // Explicit snapshot freshness, not a row/analysis limit. Expiry transparently re-fetches.
        private const val MAX_AGE_SECONDS = 24 * 60 * 60L
    }

    private fun path(sql: String, expected: Long) =
        File(directory, "${archiveFileKey("gaia-cone-page.v1\n$expected\n$sql")}.json")

    data class AcceptedPage(val rows: JsonArray, val retrievedAt: Instant, val rowsSha256: String)

    fun read(sql: String, expected: Long): JsonArray? = readReceipt(sql, expected)?.rows

    fun readReceipt(sql: String, expected: Long): AcceptedPage? {
        val file = path(sql, expected)
        if (!file.isFile || file.length() !in 1..MAX_PAGE_BYTES) return null
        return try {
            val envelope = file.inputStream().use { input ->
                // Read one extra byte so concurrent modification cannot bypass the declared budget.
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    check(output.size() + read <= MAX_PAGE_BYTES)
                    output.write(buffer, 0, read)
                }
                JsonParser.parseString(output.toString(Charsets.UTF_8.name())).asJsonObject
            }
            val retrieved = Instant.parse(envelope.get("retrievedAtUtc").asString)
            val now = Instant.now()
            check(retrieved <= now && retrieved >= now.minusSeconds(MAX_AGE_SECONDS))
            check(envelope.get("sql").asString == sql && envelope.get("count").asLong == expected)
            val rows = envelope.getAsJsonArray("rows")
            val digest = envelope.get("digest").asString
            check(digest == archiveFileKey(rows.toString()))
            AcceptedPage(rows, retrieved, digest)
        } catch (_: Exception) {
            null
        }
    }

    fun write(sql: String, expected: Long, rows: JsonArray, retrievedAt: Instant = Instant.now()) {
        val file = path(sql, expected)
        val payload = JsonObject().apply {
            addProperty("sql", sql)
            addProperty("count", expected)
            addProperty("retrievedAtUtc", retrievedAt.toString())
            addProperty("digest", archiveFileKey(rows.toString()))
            add("rows", rows)
        }.toString().toByteArray(Charsets.UTF_8)
        if (payload.size > MAX_PAGE_BYTES) return
        check(directory.isDirectory || directory.mkdirs() || directory.isDirectory)
        val pending = File.createTempFile("gaia-page-", ".part", directory)
        try {
            FileOutputStream(pending).use {
                it.write(payload)
                it.fd.sync()
            }
            Files.move(pending.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            pending.delete()
        }
    }

    /** Best-effort eviction of entries already outside the replay TTL, never of sealed archives. */
    fun pruneExpired(now: Instant = Instant.now()) {
        if (!directory.isDirectory) return
        val cutoff = now.minusSeconds(MAX_AGE_SECONDS).toEpochMilli()
        val knownCheckpoint = Regex("(?:[0-9a-f]{64}\\.json|gaia-page-[0-9]+\\.part)")
        try {
            Files.newDirectoryStream(directory.toPath()).use { entries ->
                for (entry in entries) {
                    val name = entry.fileName.toString()
                    if (!knownCheckpoint.matches(name)) continue
                    try {
                        if (Files.isRegularFile(entry, java.nio.file.LinkOption.NOFOLLOW_LINKS) &&
                            Files.getLastModifiedTime(entry, java.nio.file.LinkOption.NOFOLLOW_LINKS).toMillis() < cutoff) {
                            Files.deleteIfExists(entry)
                        }
                    } catch (_: java.io.IOException) { /* A concurrent replay can replace or remove the cache entry. */ }
                }
            }
        } catch (_: java.io.IOException) { /* A cache-cleanup error is not loss of catalog coverage. */ }
    }

}
