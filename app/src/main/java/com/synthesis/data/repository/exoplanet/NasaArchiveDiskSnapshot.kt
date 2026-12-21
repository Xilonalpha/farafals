package com.synthesis.data.repository.exoplanet

import com.google.gson.Gson
import com.synthesis.domain.model.ExoplanetCandidate
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal data class NasaArchiveSnapshot(
    val retrievedMillis: Long,
    val rawTableCounts: Map<String, Int>,
    val rows: List<ExoplanetCandidate>,
    val sourceToiIds: Set<String> = rows.mapNotNull { it.officialToiId }.toSet()
) {
    fun validate(nowMillis: Long) {
        require(retrievedMillis in 1..nowMillis)
        require(rawTableCounts.keys == setOf("pscomppars", "toi", "cumulative"))
        require(rawTableCounts.values.all { it > 0 })
        require(sourceToiIds.size <= rawTableCounts.getValue("toi"))
        require(rows.isNotEmpty() && rows.size.toLong() <= rawTableCounts.values.sumOf { it.toLong() })
        require(rows.all { it.archiveObjectKey != null && it.archiveTable != null &&
            it.archiveRetrievedAtMillis == retrievedMillis && !it.isLocalSnapshot })
        require(rows.mapNotNull { it.officialToiId }.all { it in sourceToiIds })
        require(rows.map { it.archiveObjectKey }.toSet().size == rows.size)
    }
    fun offlineRows() = rows.map { it.copy(isLocalSnapshot = true) }
}

internal class NasaArchiveDiskSnapshot(private val file: File, private val maxBytes: Long = MAX_BYTES,
    private val restoreByteAllowance: () -> Long = ::nasaMaterializationByteAllowance,
) {
    private val gson = Gson()
    fun read(nowMillis: Long): NasaArchiveSnapshot? {
        if (!file.isFile || file.length() !in 1..minOf(maxBytes, restoreByteAllowance())) return null
        return runCatching {
            file.bufferedReader(Charsets.UTF_8).use { gson.fromJson(it, NasaArchiveSnapshot::class.java) }
                .also { it.validate(nowMillis) }
        }.getOrNull()
    }

    fun newSpool(): NasaArchiveDiskSpool {
        val dir = checkNotNull(file.parentFile)
        check(dir.isDirectory || dir.mkdirs())
        // Partial remote sessions lack an upstream transaction token; never reuse them as a snapshot.
        dir.listFiles()?.filter { it.isDirectory && it.name.startsWith("nasa-spool-") }?.forEach { it.deleteRecursively() }
        return NasaArchiveDiskSpool(Files.createTempDirectory(dir.toPath(), "nasa-spool-").toFile(), maxBytes)
    }

    /** Do not replace a good cache unless the full new snapshot is durable. */
    fun write(snapshot: NasaArchiveSnapshot) {
        snapshot.validate(System.currentTimeMillis())
        val dir = checkNotNull(file.parentFile)
        check(dir.isDirectory || dir.mkdirs())
        val tmp = File.createTempFile("nasa-archive-", ".pending", dir)
        try {
            FileOutputStream(tmp).use { output ->
                val bounded = object : OutputStream() {
                    private var count = 0L
                    private fun reserve(size: Int) {
                        check(size <= maxBytes - count) { "NASA archive cache exceeded safe file size; prior snapshot retained" }
                        count += size
                    }
                    override fun write(b: Int) { reserve(1); output.write(b) }
                    override fun write(b: ByteArray, off: Int, len: Int) { reserve(len); output.write(b, off, len) }
                }
                bounded.writer(Charsets.UTF_8).buffered().let { writer ->
                    gson.toJson(snapshot, writer)
                    writer.flush()
                }
                output.fd.sync()
            }
            check(tmp.length() <= maxBytes) { "NASA archive cache exceeded safe file size" }
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            tmp.delete()
        }
    }

    companion object {
        private const val MAX_BYTES = 100L * 1024 * 1024
    }
}
