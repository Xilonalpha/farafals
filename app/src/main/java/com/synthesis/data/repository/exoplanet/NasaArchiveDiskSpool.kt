package com.synthesis.data.repository.exoplanet

import com.google.gson.Gson
import com.synthesis.domain.model.ExoplanetCandidate
import java.io.File
import java.io.FileOutputStream

/** Conservative heap admission for the existing full-list display, not an astronomy criterion. */
internal fun nasaMaterializationByteAllowance(): Long {
    val runtime = Runtime.getRuntime()
    val heapHeadroom = (runtime.maxMemory() - (runtime.totalMemory() - runtime.freeMemory())).coerceAtLeast(0)
    // Keep at least one quarter of current headroom in reserve and allow for decoded
    // strings, row objects, merge and cache fallback copies. This is a conservative
    // engineering estimate, not a proof of maximum heap use.
    return heapHeadroom / 8
}

internal class NasaArchiveDiskSpool(
    private val directory: File, private val maxBytes: Long, private val recoverable: Boolean = false,
) : AutoCloseable {
    init { check(directory.isDirectory || directory.mkdirs() || directory.isDirectory) }
    internal data class Receipt(val retrievedMillis: Long, val counts: Map<String, Int>)
    private data class TableSeal(val count: Int, val bytes: Long, val sha: String)
    private data class Manifest(val version: Int, val retrievedMillis: Long, val tables: Map<String, TableSeal>)
    private val manifestFile get() = File(directory, "verified-cohort.json")
    private var retained = false
    private val tableNames = setOf("pscomppars", "toi", "cumulative")
    private val received = linkedMapOf<String, Int>()

    private fun digest(file: File, checkActive: () -> Unit): String {
        val hash = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { source ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                checkActive()
                val count = source.read(buffer)
                if (count < 0) break
                hash.update(buffer, 0, count)
            }
        }
        return hash.digest().joinToString("") { "%02x".format(it) }
    }

    /** Archive-stage receipt is internal; it only exists after three successful provider scans. */
    fun retainVerifiedCohort(retrievedMillis: Long, checkActive: () -> Unit = {}) {
        check(recoverable && !retained && tables.keys == tableNames && received.keys == tableNames)
        check(retrievedMillis in 1..System.currentTimeMillis() && received.values.all { it > 0 })
        val manifest = Manifest(1, retrievedMillis, tables.mapValues { (table, file) ->
            TableSeal(received.getValue(table), file.length(), digest(file, checkActive))
        })
        val tmp = File.createTempFile("verified-", ".part", directory)
        try {
            FileOutputStream(tmp).use { output ->
                output.write(json.toJson(manifest).toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            checkActive()
            java.nio.file.Files.move(tmp.toPath(), manifestFile.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                java.nio.file.StandardCopyOption.REPLACE_EXISTING)
            retained = true
        } finally { tmp.delete() }
    }

    /** Ignore incomplete or damaged staged data without replacing the existing published cache. */
    fun restoreVerifiedCohort(now: Long, publishedMillis: Long?, checkActive: () -> Unit = {}): Receipt? {
        check(recoverable && tables.isEmpty())
        fun restore(): Receipt? {
            if (!manifestFile.isFile || manifestFile.length() !in 1..16_384L) return null
            val manifest = manifestFile.bufferedReader(Charsets.UTF_8).use { json.fromJson(it, Manifest::class.java) }
            check(manifest.version == 1 && manifest.tables.keys == tableNames)
            check(manifest.retrievedMillis in (now - 24 * 60 * 60_000L).coerceAtLeast(1)..now &&
                manifest.retrievedMillis > (publishedMillis ?: 0L))
            var total = 0L
            val files = manifest.tables.mapValues { (table, expected) ->
                checkActive()
                val file = File(directory, "$table.jsonl")
                check(file.isFile && expected.count > 0 && expected.bytes >= 0 &&
                    expected.bytes <= maxBytes - total && file.length() == expected.bytes &&
                    digest(file, checkActive) == expected.sha)
                total += expected.bytes
                file
            }
            tables.putAll(files)
            val counts = manifest.tables.mapValues { it.value.count }
            received.putAll(counts)
            bytes = total
            retained = true
            return Receipt(manifest.retrievedMillis, counts)
        }
        val restored = try { restore() } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { null }
        if (restored == null) {
            directory.listFiles().orEmpty().forEach { check(it.deleteRecursively()) { "Cannot clean obsolete NASA recovery files" } }
        }
        return restored
    }

    /** Called only after regular or disk-only publication succeeds. */
    fun published() {
        retained = false
        // Disarming the receipt makes a crash after publication safe; close removes the spool.
        manifestFile.delete()
    }

    private data class Row(val candidate: ExoplanetCandidate?, val toiId: String?)
    private val json = Gson()
    private var bytes = 0L
    private val tables = linkedMapOf<String, File>()

    suspend fun stage(table: String, load: suspend ((ExoplanetCandidate?, String?) -> Unit) -> Int): Int {
        require(table in setOf("pscomppars", "toi", "cumulative") && table !in tables)
        val file = File(directory, "$table.jsonl")
        val count = FileOutputStream(file).use { output ->
            val buffered = output.buffered()
            val delivered = load { candidate, toiId ->
                if (candidate != null || toiId != null) {
                    val encoded = json.toJson(Row(candidate, toiId)).toByteArray(Charsets.UTF_8)
                    val size = encoded.size.toLong() + 1
                    check(size <= maxBytes - bytes) { "NASA staging exceeded local storage budget; previous snapshot retained" }
                    buffered.write(encoded)
                    buffered.write('\n'.code)
                    bytes += size
                }
            }
            buffered.flush()
            output.fd.sync()
            delivered
        }
        tables[table] = file
        received[table] = count
        return count
    }

    fun <T> withMergeIndex(raw: Map<String, Int>, checkActive: () -> Unit = {}, run: (NasaSqliteMergeIndex) -> T): T {
        check(tables.keys == setOf("pscomppars", "toi", "cumulative") && raw.keys == tables.keys) {
            "Incomplete NASA stages; previous snapshot retained"
        }
        // SQLite adds index and journal overhead: the durable JSON byte cap alone
        // does not guarantee sufficient space for this private transient index.
        check(directory.usableSpace >= bytes * 4 + 16 * 1024 * 1024) {
            "Insufficient local storage to merge NASA snapshot; previous snapshot retained"
        }
        // An interrupted merge may leave scratch SQLite and journal files. Only the sealed
        // source tables are resumed, never a derived SQLite database.
        directory.listFiles { file -> file.name.startsWith("merge-") }?.forEach { it.delete() }
        val scratch = File.createTempFile("merge-", ".sqlite", directory)
        try {
            return NasaSqliteMergeIndex(scratch).use { index ->
                index.build {
                    for ((table, file) in tables) file.useLines { lines ->
                        for (line in lines) {
                            checkActive()
                            val row = checkNotNull(json.fromJson(line, Row::class.java))
                            row.toiId?.let(index::addSourceToi)
                            row.candidate?.let { index.insert(table, it) }
                        }
                    }
                }
                run(index)
            }
        } finally {
            listOf(scratch, File("${scratch.path}-journal"), File("${scratch.path}-wal"), File("${scratch.path}-shm"))
                .forEach { it.delete() }
        }
    }

    fun materialize(
        retrievedMillis: Long,
        raw: Map<String, Int>,
        materializationByteAllowance: Long = nasaMaterializationByteAllowance(),
    ): NasaArchiveSnapshot {
        check(tables.keys == setOf("pscomppars", "toi", "cumulative") && raw.keys == tables.keys) {
            "Incomplete NASA stages; previous snapshot retained"
        }
        check(bytes <= materializationByteAllowance) {
            "Verified NASA catalog requires $bytes staged bytes; not enough display memory. Previous snapshot retained."
        }
        val tois = mutableSetOf<String>()
        fun candidates(table: String) = buildList {
            tables.getValue(table).useLines { lines ->
                for (line in lines) {
                    val row = checkNotNull(json.fromJson(line, Row::class.java))
                    row.toiId?.let(tois::add)
                    row.candidate?.let(::add)
                }
            }
        }
        return NasaArchiveSnapshot(retrievedMillis, raw,
            mergeNasaArchive(candidates("pscomppars"), candidates("toi"), candidates("cumulative")), tois)
    }

    override fun close() { if (!retained) directory.deleteRecursively() }
}
