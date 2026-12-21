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

internal class NasaArchiveDiskSpool(private val directory: File, private val maxBytes: Long) : AutoCloseable {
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
        return NasaSqliteMergeIndex(File(directory, "merge.sqlite")).use { index ->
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

    override fun close() { directory.deleteRecursively() }
}
