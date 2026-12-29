package com.synthesis.data.repository.exoplanet

import com.google.gson.Gson
import com.synthesis.domain.model.ExoplanetCandidate
import com.synthesis.domain.model.archiveChartRadius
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


    /** Row-major period by radius table; final index on either axis means unknown/ineligible. */
    data class PeriodRadiusDensity(val cells: List<List<Long>>) {
        val pairedRows get() = cells.take(5).sumOf { it.take(5).sum() }
        val periodOnlyRows get() = cells.take(5).sumOf { it[5] }
        val radiusOnlyRows get() = cells[5].take(5).sum()
        val neitherRows get() = cells[5][5]
    }

    data class BrowsePage(
        val retrievedMillis: Long,
        val rows: List<ExoplanetCandidate>,
        val matchingRows: Long,
        val totalRows: Long,
        val offset: Long,
        val periodBins: List<Long>,
        val missingPeriodRows: Long,
        val radiusBins: List<Long>,
        val missingRadiusRows: Long,
        val confirmedRows: Long,
        val unvettedRows: Long,
        val periodRadiusDensity: PeriodRadiusDensity,
    ) {
        val nextOffset: Long? get() = (offset + rows.size).takeIf { it < matchingRows }
    }

    /** Header inspection is only an availability hint. Browse validates complete framing each time. */
    fun latestGeneration(nowMillis: Long): Long? =
        listOf(file, diskOnly).mapNotNull { generation(it, nowMillis) }.maxOrNull()

    data class GenerationMetadata(val retrievedMillis: Long, val rows: Int, val rawTableCounts: Map<String, Int>)

    /**
     * File presence only: v1 used numeric TOI identity/older PS timing records, and v2 predates
     * the imaging-temperature and HZ corrections. Neither is evidence for a v3 population.
     * Raw JSON stays untouched, even when a fresh v3 generation is published.
     */
    fun hasLegacyArchiveOnDisk(): Boolean {
        if (file.name != "nasa_archive_v3.json") return false
        return sequenceOf("nasa_archive_v1.json", "nasa_archive_v2.json").any { name ->
            sequenceOf(name, "$name.diskverified").any { File(file.parentFile, it).isFile }
        }
    }

    /** The header alone is not evidence that a complete generation can be reopened. */
    fun latestVerifiedMetadata(nowMillis: Long, checkActive: () -> Unit = {}): GenerationMetadata? {
        val pinned = listOf(file, diskOnly).mapNotNull { path -> generation(path,nowMillis)?.let { it to path } }
            .sortedByDescending { it.first }
        for ((instant,path) in pinned) {
            checkActive()
            verifyPath(path, instant, checkActive)?.let { return it }
        }
        return null
    }

    private fun verifyPath(path: File, instant: Long, checkActive: () -> Unit): GenerationMetadata? =
        try {
            visitFrom(path, instant, checkActive, {}, {})
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (_: Exception) { null } // Incomplete/corrupt snapshot is not a cache generation.

    // Both mix operations use the same tie-breaker. Preflight competing files without callbacks:
    // replaying an alternate file after a corrupt file emitted rows would duplicate evidence.
    private fun resolveMixedPath(instant: Long, checkActive: () -> Unit): File {
        val now = System.currentTimeMillis()
        val paths = listOf(file, diskOnly).filter { generation(it, now) == instant }
        if (paths.size == 1) return paths.single()
        return paths.firstOrNull { verifyPath(it, instant, checkActive) != null }
            ?: error("NASA generation is no longer available")
    }

    private fun generation(path: File, nowMillis: Long): Long? {
        if (!path.isFile || path.length() !in 1..maxBytes) return null
        return runCatching {
            path.bufferedReader(Charsets.UTF_8).use {
                val r = com.google.gson.stream.JsonReader(it)
                r.beginObject()
                // Writer and legacy Gson snapshots both put the timestamp before rows.
                if (!r.hasNext() || r.nextName() != "retrievedMillis") return null
                r.nextLong().takeIf { instant -> instant in 1..nowMillis }
            }
        }.getOrNull()
    }

    /** Adds the exact pinned source bytes to the caller's chart scope without retaining rows. */
    fun addMixedSourceDigest(retrievedMillis: Long, digest: java.security.MessageDigest, checkActive: () -> Unit) {
        val path = resolveMixedPath(retrievedMillis, checkActive)
        digest.update(java.nio.ByteBuffer.allocate(8).putLong(path.length()).array())
        path.inputStream().use { input ->
            val bytes = ByteArray(64 * 1024)
            while (true) {
                checkActive()
                val count = input.read(bytes)
                if (count < 0) break
                digest.update(bytes, 0, count)
            }
        }
    }

    /** Stream one pinned generation into a transactional consumer, or fail before it is published. */
    fun visitForMix(
        retrievedMillis: Long, checkActive: () -> Unit,
        visitRow: (ExoplanetCandidate) -> Unit, visitSourceToi: (String) -> Unit,
    ) {
        val path = resolveMixedPath(retrievedMillis, checkActive)
        visitFrom(path,retrievedMillis,checkActive,visitRow,visitSourceToi)
    }

    private fun visitFrom(path: File, retrievedMillis: Long, checkActive: () -> Unit,
        visitRow: (ExoplanetCandidate) -> Unit, visitSourceToi: (String) -> Unit,
    ): GenerationMetadata {
        return path.bufferedReader(Charsets.UTF_8).use {
            val r = com.google.gson.stream.JsonReader(it)
            val rowAdapter = gson.getAdapter(ExoplanetCandidate::class.java)
            var seenRows = false
            var seenTois = false
            var counts: Map<String, Long>? = null
            var rowCount = 0L
            var toiCount = 0L
            r.beginObject()
            check(r.nextName() == "retrievedMillis" && r.nextLong() == retrievedMillis)
            while (r.hasNext()) when (r.nextName()) {
                "rawTableCounts" -> {
                    check(counts == null)
                    counts = buildMap {
                        r.beginObject()
                        while (r.hasNext()) { val key = r.nextName(); check(put(key, r.nextLong()) == null) }
                        r.endObject()
                    }
                }
                "rows" -> {
                    check(!seenRows); seenRows = true
                    r.beginArray()
                    while (r.hasNext()) {
                        checkActive()
                        val row = checkNotNull(rowAdapter.read(r))
                        check(row.archiveRetrievedAtMillis == retrievedMillis && row.archiveObjectKey != null &&
                            row.archiveTable != null && !row.isLocalSnapshot)
                        visitRow(row)
                        rowCount++
                    }
                    r.endArray()
                }
                "sourceToiIds" -> {
                    check(!seenTois); seenTois = true
                    r.beginArray()
                    while (r.hasNext()) { checkActive(); visitSourceToi(r.nextString()); toiCount++ }
                    r.endArray()
                }
                else -> r.skipValue()
            }
            r.endObject()
            val n = checkNotNull(counts)
            check(r.peek() == com.google.gson.stream.JsonToken.END_DOCUMENT && seenRows && seenTois &&
                n.keys == setOf("pscomppars", "toi", "cumulative") && n.values.all { it in 1..Int.MAX_VALUE.toLong() } &&
                rowCount in 1..n.values.sum() && toiCount <= n.getValue("toi"))
            check(rowCount <= Int.MAX_VALUE)
            GenerationMetadata(retrievedMillis,rowCount.toInt(),n.mapValues { it.value.toInt() })
        }
    }

    /**
     * Query over the complete pinned official generation, retaining only this page.
     * Offset/count are after the caller's filter; the original row order is unchanged.
     */
    fun browse(
        retrievedMillis: Long, offset: Long, size: Int,
        matches: (ExoplanetCandidate) -> Boolean, checkActive: () -> Unit = {}
    ): BrowsePage? = browseInternal(retrievedMillis,offset,size,matches,checkActive)

    /** Use the persistent seek path only when selection is provably the full generation. */
    fun browseUnfiltered(retrievedMillis: Long, offset: Long, size: Int,
        checkActive: () -> Unit = {}
    ): BrowsePage? = browseInternal(retrievedMillis,offset,size,null,checkActive)

    private fun browseInternal(retrievedMillis: Long, offset: Long, size: Int,
        matches: ((ExoplanetCandidate) -> Boolean)?, checkActive: () -> Unit
    ): BrowsePage? {
        require(offset >= 0 && size in 1..ARCHIVE_PAGE_SIZE)
        for (path in listOf(file,diskOnly)) {
            checkActive()
            if (generation(path,System.currentTimeMillis()) != retrievedMillis) continue
            if (matches == null) {
                val indexed = try {
                    NasaArchiveSeekIndex(path,gson).page(retrievedMillis,offset,size,checkActive) { save ->
                        scanBrowse(path,retrievedMillis,0,0,{ true },checkActive,save)
                    }
                } catch (e: kotlinx.coroutines.CancellationException) { throw e }
                catch (_: Exception) { null }
                if (indexed != null) return indexed
            }
            // Index unavailable (e.g. low storage): run the exact full scan instead
            // of returning an incomplete page or suppressing an arbitrary predicate.
            val result = try {
                NasaArchiveSeekIndex(path,gson).readPinned(checkActive) {
                    scanBrowse(path,retrievedMillis,offset,size,matches ?: { true },checkActive) {}
                }
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (_: Exception) { null }
            if (result != null) return result
        }
        return null
    }

    private fun scanBrowse(path:File,retrievedMillis:Long,offset:Long,size:Int,
        matches:(ExoplanetCandidate)->Boolean,checkActive:()->Unit,
        matchedRow:(ExoplanetCandidate)->Unit):BrowsePage {
        val page = ArrayList<ExoplanetCandidate>(size)
        var total = 0L
        var matching = 0L
        var unknownPeriod = 0L
        val periodBins = LongArray(5)
        val radiusBins = LongArray(5)
        val pairCounts = Array(6) { LongArray(6) }
        var unknownRadius = 0L
        var confirmed = 0L
        var unvetted = 0L
        visitFrom(path,retrievedMillis,checkActive,{ row ->
            total++
            if (matches(row)) {
                if (matching >= offset && page.size < size) page.add(row.copy(isLocalSnapshot = true))
                matching++
                val flags = com.synthesis.domain.model.archivePopulationFlags(row)
                if (flags.confirmed) confirmed++
                if (flags.unvetted) unvetted++
                val rawRadiusBin = radiusBin(row.planetRadiusEarth)
                if (rawRadiusBin == 5) unknownRadius++ else radiusBins[rawRadiusBin]++
                val periodBin = periodBin(row.orbitalPeriodDays)
                if (periodBin == 5) unknownPeriod++ else periodBins[periodBin]++
                pairCounts[periodBin][radiusBin(archiveChartRadius(row))]++
                matchedRow(row)
            }
        },{})
        check(offset <= matching)
        return BrowsePage(retrievedMillis,page,matching,total,offset,periodBins.toList(),unknownPeriod,
            radiusBins.toList(),unknownRadius,confirmed,unvetted,PeriodRadiusDensity(pairCounts.map { it.toList() }))
    }

    private fun periodBin(days: Double?): Int = when {
        days == null || !days.isFinite() || days <= 0.0 -> 5
        days < 1.0 -> 0
        days < 10.0 -> 1
        days < 100.0 -> 2
        days < 1000.0 -> 3
        else -> 4
    }

    private fun radiusBin(radius: Double?): Int = when {
        radius == null || !radius.isFinite() || radius <= 0.0 -> 5
        radius < 0.5 -> 0
        radius < 1.0 -> 1
        radius < 2.0 -> 2
        radius < 4.0 -> 3
        else -> 4
    }

    fun newRecoverableSpool(directory: File): NasaArchiveDiskSpool =
        NasaArchiveDiskSpool(directory, maxBytes, recoverable = true)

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
    fun writeMerged(now: Long, counts: Map<String, Int>, index: NasaSqliteMergeIndex, checkActive: () -> Unit = {}): NasaArchiveSnapshot =
        checkNotNull(writeMergedImpl(now, counts, index, loadCompatibilityList = true, checkActive).second)

    /** The production archive needs only the validated row count and pinned generation. */
    fun publishMergedOnDisk(now: Long, counts: Map<String, Int>, index: NasaSqliteMergeIndex, checkActive: () -> Unit = {}): Int =
        writeMergedImpl(now, counts, index, loadCompatibilityList = false, checkActive).first

    private fun writeMergedImpl(
        now: Long, counts: Map<String, Int>, index: NasaSqliteMergeIndex,
        loadCompatibilityList: Boolean, checkActive: () -> Unit,
    ): Pair<Int, NasaArchiveSnapshot?> {
        require(now in 1..System.currentTimeMillis())
        require(counts.keys == setOf("pscomppars","toi","cumulative") && counts.values.all { it > 0 })
        val rawTotal = counts.values.sumOf { it.toLong() }
        index.resetDerived()
        var published: NasaArchiveSnapshot? = null
        var diskOnlyBytes: Long? = null
        var emitted = 0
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
            mergeNasaArchiveIndexed(index, checkActive) {
                check(it.archiveRetrievedAtMillis == now && it.archiveObjectKey != null &&
                    it.archiveTable != null && !it.isLocalSnapshot && emitted < Int.MAX_VALUE && ++emitted <= rawTotal)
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
            if (!loadCompatibilityList) {
                // SQL source keys are UNIQUE, and merge emits each input row at most once.
                // Re-read bounded framing and count prior to atomic publication.
                var reread = 0
                visitFrom(staged, now, checkActive, { reread++ }, {})
                check(reread == emitted)
                file
            } else if (staged.length() > restoreByteAllowance()) {
                diskOnlyBytes = staged.length()
                diskOnly
            } else {
                published = staged.bufferedReader(Charsets.UTF_8).use { gson.fromJson(it, NasaArchiveSnapshot::class.java) }
                    .also { it.validate(now) }
                file
            }
        })
        diskOnlyBytes?.let { throw NasaArchiveDiskOnlyException(counts,it) }
        return emitted to published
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
