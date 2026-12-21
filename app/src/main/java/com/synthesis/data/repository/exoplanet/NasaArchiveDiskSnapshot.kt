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

internal class NasaArchiveDiskOnlyException(val rawCounts: Map<String, Int>, val stagedBytes: Long) :
    IllegalStateException("NASA catalog verified on disk ($stagedBytes bytes), but too large for list display. Previous displayed snapshot retained.")

internal class NasaArchiveDiskSnapshot(private val file: File, private val maxBytes: Long = MAX_BYTES,
    private val restoreByteAllowance: () -> Long = ::nasaMaterializationByteAllowance,
) {
    private val gson = Gson()
    private val diskOnly get() = File(file.parentFile, "${file.name}.diskverified")
    fun read(nowMillis: Long): NasaArchiveSnapshot? {
        if (!file.isFile || file.length() !in 1..minOf(maxBytes, restoreByteAllowance())) return null
        return runCatching {
            file.bufferedReader(Charsets.UTF_8).use { gson.fromJson(it, NasaArchiveSnapshot::class.java) }
                .also { it.validate(nowMillis) }
        }.getOrNull()
    }

    data class CachePage(val rows: List<ExoplanetCandidate>, val nextOffset: Long?)

    /**
     * Bounded consumer API for an already-published catalogue. It never silently
     * crosses into a different generation. Offset is the stored—not filtered—row index.
     * Seeking currently scans keys linearly; keep one open reader for large batch jobs.
     */
    fun readPage(retrievedMillis: Long, offset: Long, size: Int): CachePage? {
        require(offset >= 0 && size in 1..ARCHIVE_PAGE_SIZE)
        return readPageFrom(file, retrievedMillis, offset, size) ?: readPageFrom(diskOnly,retrievedMillis,offset,size)
    }

    private fun readPageFrom(file: File, retrievedMillis: Long, offset: Long, size: Int): CachePage? {
        if (!file.isFile || file.length() !in 1..maxBytes) return null
        return runCatching {
            file.bufferedReader(Charsets.UTF_8).use { input ->
                val reader = com.google.gson.stream.JsonReader(input)
                var generation: Long? = null
                var rows: List<ExoplanetCandidate>? = null
                var next: Long? = null
                reader.beginObject()
                while (reader.hasNext()) when (reader.nextName()) {
                    "retrievedMillis" -> {
                        generation = reader.nextLong()
                        if (generation != retrievedMillis) return null
                    }
                    "rows" -> {
                        reader.beginArray()
                        var i = 0L
                        while (i < offset && reader.hasNext()) { reader.skipValue(); i++ }
                        check(i == offset) { "NASA cache cursor is outside this generation" }
                        val page = ArrayList<ExoplanetCandidate>(size)
                        val adapter = gson.getAdapter(ExoplanetCandidate::class.java)
                        while (page.size < size && reader.hasNext()) {
                            val row = checkNotNull(adapter.read(reader))
                            check(row.archiveRetrievedAtMillis == retrievedMillis && row.archiveObjectKey != null &&
                                row.archiveTable != null && !row.isLocalSnapshot)
                            page.add(row.copy(isLocalSnapshot = true))
                        }
                        next = if (reader.hasNext()) i + page.size else null
                        rows = page
                        // Observe complete JSON framing even when only a page is decoded.
                        // A truncated tail must not masquerade as an intact snapshot.
                        while (reader.hasNext()) reader.skipValue()
                        reader.endArray()
                    }
                    else -> reader.skipValue()
                }
                reader.endObject()
                check(reader.peek() == com.google.gson.stream.JsonToken.END_DOCUMENT && generation == retrievedMillis)
                CachePage(checkNotNull(rows), next)
            }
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
        writeAtomically({ writer -> gson.toJson(snapshot, writer) })
    }

    /** Streaming cross-table merge; only a successfully validated complete snapshot may replace the old one. */
    fun writeMerged(now: Long, counts: Map<String, Int>, index: NasaSqliteMergeIndex, checkActive: () -> Unit = {}): NasaArchiveSnapshot {
        require(now in 1..System.currentTimeMillis())
        require(counts.keys == setOf("pscomppars","toi","cumulative") && counts.values.all { it > 0 })
        val rawTotal = counts.values.sumOf { it.toLong() }
        index.resetDerived()
        var published: NasaArchiveSnapshot? = null
        var diskOnlyBytes: Long? = null
        writeAtomically({ writer ->
            val w = com.google.gson.stream.JsonWriter(writer)
            w.serializeNulls = false
            val rowAdapter = gson.getAdapter(ExoplanetCandidate::class.java)
            w.beginObject()
            w.name("retrievedMillis").value(now)
            w.name("rawTableCounts").beginObject()
            counts.forEach { (table, count) -> w.name(table).value(count.toLong()) }
            w.endObject()
            w.name("rows").beginArray()
            var emitted = 0L
            mergeNasaArchiveIndexed(index, checkActive) {
                check(it.archiveRetrievedAtMillis == now && it.archiveObjectKey != null &&
                    it.archiveTable != null && !it.isLocalSnapshot && ++emitted <= rawTotal)
                check(it.officialToiId?.let(index::hasSourceToi) != false)
                rowAdapter.write(w, it)
            }
            check(emitted > 0)
            w.endArray()
            w.name("sourceToiIds").beginArray()
            var sourceTois = 0
            index.forEachSourceToi {
                checkActive()
                check(++sourceTois <= counts.getValue("toi"))
                w.value(it)
            }
            w.endArray()
            w.endObject()
            w.flush()
        }, destinationFor = { staged ->
            checkActive()
            if (staged.length() > restoreByteAllowance()) {
                diskOnlyBytes = staged.length()
                diskOnly
            } else {
                published = staged.bufferedReader(Charsets.UTF_8).use { gson.fromJson(it, NasaArchiveSnapshot::class.java) }
                    .also { it.validate(now) }
                file
            }
        })
        diskOnlyBytes?.let { throw NasaArchiveDiskOnlyException(counts,it) }
        return checkNotNull(published)
    }

    private fun writeAtomically(writeJson: (java.io.Writer) -> Unit, destinationFor: (File) -> File = { file }) {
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
                    writeJson(writer)
                    writer.flush()
                }
                output.fd.sync()
            }
            check(tmp.length() <= maxBytes) { "NASA archive cache exceeded safe file size" }
            val target = destinationFor(tmp)
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            tmp.delete()
        }
    }

    companion object {
        private const val MAX_BYTES = 100L * 1024 * 1024
    }
}
