package com.synthesis.data.repository

import com.google.gson.JsonObject
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.DigestOutputStream
import java.security.MessageDigest

/** Existing engines require a whole in-memory cohort. Never infer from an arbitrary truncated prefix. */
internal class InvestigationAnalysisWindow<T>(
    private val maximumRows: Int = 20_000,
    private val byteBudget: Long = 32L * 1024 * 1024,
) {
    private val rows = ArrayList<T>()
    private var bytes = 0L
    var deferred = false
        private set
    fun add(value: T, estimate: Long) {
        require(estimate >= 0)
        if (deferred) return
        if (rows.size >= maximumRows || estimate > byteBudget - bytes) {
            rows.clear()
            deferred = true
            return
        }
        rows.add(value)
        bytes += estimate
    }
    fun completeRows(): List<T> = rows
}

internal data class InvestigationArchiveListing(val name: String, val provider: String, val retrievedAtUtc: String)

internal fun archiveFileKey(scope: String): String = MessageDigest.getInstance("SHA-256")
    .digest(scope.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

private const val MAX_ARCHIVE_LINE_BYTES = 1_048_576 // Including the LF terminator.

/** Validate the completed snapshot on the same descriptor later used for export. */
internal fun verifyInvestigationArchive(input: java.io.InputStream, checkActive: () -> Unit = {}) {
    val digest = MessageDigest.getInstance("SHA-256")
    val source = input.buffered()
    fun readLine(): ByteArray? {
        val line = java.io.ByteArrayOutputStream()
        while (true) {
            val b = source.read()
            if (b == -1) {
                check(line.size() == 0) { "Unterminated archive line" }
                return null
            }
            check(line.size() < MAX_ARCHIVE_LINE_BYTES) { "Oversized archive line" }
            line.write(b)
            if (b == '\n'.code) return line.toByteArray()
        }
    }
    var n = 0L
    var started = false
    while (true) {
        checkActive()
        val line = checkNotNull(readLine()) { "Archive seal missing" }
        val value = com.google.gson.JsonParser.parseString(line.toString(Charsets.UTF_8)).asJsonObject
        if (!started) {
            check(value.get("schema").asString == "sintesys.catalog-jsonl.v1")
            started = true
        } else if (value.has("payloadSha256")) {
            check(value.get("rowCount").asLong == n &&
                value.get("payloadSha256").asString == digest.digest().joinToString("") { "%02x".format(it) } &&
                readLine() == null) { "Archive integrity check failed" }
            return
        } else if (!value.has("sourceHeaderLine") && !value.has("sourceTrailerLine")) {
            n++
        }
        digest.update(line)
    }
}

/** Holds just the active row and an I/O buffer. A failed transfer cannot replace a complete archive. */
internal class InvestigationArchiveWriter(directory: File, scopeKey: String, metadata: JsonObject) : Closeable {
    init { check(directory.isDirectory || directory.mkdirs()) { "Cannot create investigation archive directory" } }
    private val digest = MessageDigest.getInstance("SHA-256")
    private val id = archiveFileKey(scopeKey)
    private val pending = File.createTempFile("catalog-stage-", ".jsonl.part", directory)
    private val destination = File(directory, "$id.jsonl")
    private val stream = FileOutputStream(pending)
    private val hashed = DigestOutputStream(stream, digest)
    private val writer = hashed.buffered()
    private var complete = false
    private var failed = false

    private fun appendLine(value: JsonObject) {
        check(!complete && !failed) { "Archive is closed or failed" }
        try {
            val encoded = value.toString().toByteArray(Charsets.UTF_8)
            check(encoded.size < MAX_ARCHIVE_LINE_BYTES) { "Oversized archive line" }
            writer.write(encoded)
            writer.write('\n'.code)
        } catch (e: Exception) {
            failed = true
            throw e
        }
    }
    var rows: Long = 0L
        private set

    init {
        try {
            appendLine(JsonObject().apply {
                addProperty("schema", "sintesys.catalog-jsonl.v1")
                add("scope", metadata)
            })
        } catch (e: Exception) {
            close()
            throw e
        }
    }

    fun sourceHeader(text: String) {
        check(!complete && rows == 0L)
        appendLine(JsonObject().apply { addProperty("sourceHeaderLine", text) })
    }

    fun sourceTrailer(text: String) {
        check(!complete)
        appendLine(JsonObject().apply { addProperty("sourceTrailerLine", text) })
    }

    fun row(payload: JsonObject) {
        check(!complete)
        check(listOf("payloadSha256", "sourceHeaderLine", "sourceTrailerLine").none(payload::has)) {
            "Archive row conflicts with envelope framing"
        }
        appendLine(payload)
        rows++
    }

    data class Seal(val name: String, val rows: Long, val payloadSha256: String)

    fun seal(expected: Long): Seal {
        check(!complete && !failed && expected == rows) { "Archive row count did not match verified source count" }
        writer.flush()
        val sha = digest.digest().joinToString("") { "%02x".format(it) }
        hashed.on(false)
        appendLine(JsonObject().apply {
            addProperty("rowCount", rows)
            addProperty("payloadSha256", sha)
        })
        writer.flush()
        stream.fd.sync()
        writer.close()
        Files.move(pending.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        complete = true
        return Seal(destination.name, rows, sha)
    }

    override fun close() {
        try { writer.close() } finally { if (!complete) pending.delete() }
    }
}
