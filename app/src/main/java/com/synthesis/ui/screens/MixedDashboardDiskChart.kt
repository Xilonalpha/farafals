package com.synthesis.ui.screens

import com.google.gson.Gson
import com.synthesis.domain.model.ExoplanetCandidate
import com.synthesis.domain.model.archiveChartRadius
import com.synthesis.domain.model.archivePopulationFlags
import java.io.File
import java.io.RandomAccessFile
import java.io.FileOutputStream
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.nio.file.Files

internal fun archiveChartMass(row: ExoplanetCandidate): Double? = row.planetMassEarth
    ?.takeIf { row.nasaMassProvenance.equals("Mass", ignoreCase = true) && it.isFinite() && it > 0.0 }

/** Exact aggregate plus seekable detail pages for a single immutable deduplicated input publication. */
internal class MixedDashboardDiskChart private constructor(
    private val dir: File, val rows: Long, val eligible: Long,
    private val disposable: Boolean, private val allRowsIndexed: Boolean,
    val radius: List<List<Long>>, val mass: List<List<Long>>, val bundled: Long,
    val confirmed: Long, val unvetted: Long, val screening: Long, val habitableZone: Long,
) : AutoCloseable {
    private val gson = Gson()
    private val storedRows get() = if (allRowsIndexed) rows else eligible

    data class ArchivePage(val rows: List<ExoplanetCandidate>, val matching: Long, val offset: Long) {
        val nextOffset get() = (offset + rows.size).takeIf { it < matching }
    }

    /** Full-catalogue filter with bounded memory; the sorted durable file is scanned once. */
    fun filterPage(
        offset: Long, size: Int, matches: ((ExoplanetCandidate) -> Boolean)?, checkActive: () -> Unit = {}
    ): ArchivePage {
        require(allRowsIndexed && offset in 0..rows && size in 1..PAGE_SIZE)
        if (matches == null) return ArchivePage(page(offset, size), rows, offset)
        var matching = 0L
        val selected = ArrayList<ExoplanetCandidate>(size)
        RandomAccessFile(dir.resolve("records"), "r").use { data ->
            var rowNumber = 0L
            while (rowNumber < rows) {
                checkActive()
                val row = readRow(data)
                if (matches(row)) {
                    if (matching >= offset && selected.size < size) selected += row
                    matching++
                }
                rowNumber++
            }
            check(data.filePointer == data.length())
        }
        return ArchivePage(selected, matching, offset)
    }

    private fun readRow(data: RandomAccessFile): ExoplanetCandidate {
        val sizeBytes = data.readInt()
        check(sizeBytes >= 0 && sizeBytes.toLong() <= data.length() - data.filePointer)
        val bytes = ByteArray(sizeBytes)
        data.readFully(bytes)
        return checkNotNull(gson.fromJson(bytes.toString(Charsets.UTF_8), ExoplanetCandidate::class.java))
    }

    fun page(offset: Long, size: Int = PAGE_SIZE): List<ExoplanetCandidate> {
        require(offset in 0..storedRows && size in 1..PAGE_SIZE)
        return RandomAccessFile(dir.resolve("offsets"), "r").use { index ->
            RandomAccessFile(dir.resolve("records"), "r").use { data ->
                check(index.length() == storedRows * 8L)
                index.seek(offset * 8L)
                List(minOf(size.toLong(), storedRows - offset).toInt()) {
                    val pos = index.readLong()
                    check(pos in 0..data.length() - 4)
                    data.seek(pos)
                    readRow(data)
                }
            }
        }
    }

    private var closed = false
    override fun close() {
        synchronized(publicationLock) {
            if (closed) return
            closed = true
            if (disposable) dir.deleteRecursively() else {
                val n = leases.getValue(dir)
                if (n <= 1) leases.remove(dir) else leases[dir] = n - 1
            }
        }
    }

    private data class Manifest(
        val schema: Int, val scope: String, val rows: Long, val eligible: Long,
        val radius: List<List<Long>>, val mass: List<List<Long>>, val bundled: Long,
        val confirmed: Long, val unvetted: Long, val screening: Long, val hz: Long,
        val offsets: String, val records: String, val allRowsIndexed: Boolean
    )

    companion object {
        const val PAGE_SIZE = 50
        private const val SCHEMA = 1
        private const val PREFIX = "verified-mixed-chart-"
        private val publicationLock = Any()
        private val leases = mutableMapOf<File, Int>()
        private fun validScope(scope: String) = scope.matches(Regex("[a-f0-9]{64}"))
        private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).hex()
        private fun ByteArray.hex() = joinToString("") { "%02x".format(java.util.Locale.ROOT, it) }
        private fun digest(file: File, checkActive: () -> Unit): String {
            val sha = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    checkActive()
                    val n = input.read(buffer)
                    if (n < 0) break
                    sha.update(buffer, 0, n)
                }
            }
            return sha.digest().hex()
        }

        /** Keeps a verified index without replaying the source join; validated in bounded RAM. */
        fun reopenArchive(root: File, scope: String, checkActive: () -> Unit = {}): MixedDashboardDiskChart? =
            reopenScoped(root, scope, checkActive, true)
        fun reopen(root: File, scope: String, checkActive: () -> Unit = {}): MixedDashboardDiskChart? =
            reopenScoped(root, scope, checkActive, false)

        private fun reopenScoped(root: File, scope: String, checkActive: () -> Unit, all: Boolean): MixedDashboardDiskChart? =
            synchronized(publicationLock) {
                require(validScope(scope))
                val dir = root.resolve("$PREFIX$SCHEMA-$scope").absoluteFile
                try {
                    val manifestPath = dir.resolve("manifest")
                    if (!manifestPath.isFile || manifestPath.length() !in 66..16_384) return@synchronized null
                    val text = manifestPath.readText(Charsets.UTF_8)
                    val split = text.indexOf('\n')
                    check(split == 64)
                    val json = text.substring(split + 1)
                    check(text.substring(0, split) == sha(json.toByteArray(Charsets.UTF_8)))
                    val m = checkNotNull(Gson().fromJson(json, Manifest::class.java))
                    check(m.schema == SCHEMA && m.scope == scope && m.rows >= 0L && m.eligible in 0..m.rows && m.allRowsIndexed == all)
                    fun validate(grid: List<List<Long>>) = grid.size == 6 &&
                        grid.all { it.size == 6 && it.all { cell -> cell in 0..m.rows } } &&
                        grid.flatten().fold(0L) { total, n -> Math.addExact(total, n) } == m.rows
                    check(validate(m.radius) && validate(m.mass))
                    check(listOf(m.bundled, m.confirmed, m.unvetted, m.screening, m.hz).all { it in 0..m.rows })
                    val offsets = dir.resolve("offsets")
                    val records = dir.resolve("records")
                    check(offsets.length() == Math.multiplyExact(if (all) m.rows else m.eligible, 8L))
                    check(m.offsets == digest(offsets, checkActive) && m.records == digest(records, checkActive))
                    leases[dir] = (leases[dir] ?: 0) + 1
                    MixedDashboardDiskChart(dir, m.rows, m.eligible, false, all, m.radius, m.mass,
                        m.bundled, m.confirmed, m.unvetted, m.screening, m.hz)
                } catch (e: java.util.concurrent.CancellationException) { throw e }
                catch (_: Exception) { null }
            }

        /** Stages charts on the same filesystem and exposes only complete, sealed generations. */
        fun publishArchive(root: File, scope: String, candidates: Iterable<ExoplanetCandidate>,
                           checkActive: () -> Unit = {}): MixedDashboardDiskChart =
            publishScoped(root, scope, candidates, checkActive, true)
        fun publish(root: File, scope: String, candidates: Iterable<ExoplanetCandidate>,
                    checkActive: () -> Unit = {}): MixedDashboardDiskChart =
            publishScoped(root, scope, candidates, checkActive, false)

        private fun publishScoped(root: File, scope: String, candidates: Iterable<ExoplanetCandidate>,
                         checkActive: () -> Unit, all: Boolean): MixedDashboardDiskChart = synchronized(publicationLock) {
            require(validScope(scope))
            check(root.isDirectory || root.mkdirs())
            reopenScoped(root, scope, checkActive, all)?.let { return@synchronized it }
            val dst = root.resolve("$PREFIX$SCHEMA-$scope").absoluteFile
            check(leases[dst] == null) { "Invalid mixed chart publication is in use" }
            // publish() is the only production writer under this app-private root.
            root.listFiles()?.filter { it.isDirectory && it.name.startsWith("mixed-chart-") }
                ?.forEach { checkActive(); it.deleteRecursively() }
            createScoped(root, candidates, checkActive, all).use { scratch ->
                val m = Manifest(SCHEMA, scope, scratch.rows, scratch.eligible, scratch.radius, scratch.mass,
                    scratch.bundled, scratch.confirmed, scratch.unvetted, scratch.screening, scratch.habitableZone,
                    digest(scratch.dir.resolve("offsets"), checkActive), digest(scratch.dir.resolve("records"), checkActive), all)
                val json = Gson().toJson(m).toByteArray(Charsets.UTF_8)
                FileOutputStream(scratch.dir.resolve("manifest")).use {
                    it.write((sha(json) + "\n").toByteArray(Charsets.UTF_8))
                    it.write(json)
                    it.fd.sync()
                }
                checkActive()
                if (dst.exists()) check(dst.deleteRecursively())
                Files.move(scratch.dir.toPath(), dst.toPath(), StandardCopyOption.ATOMIC_MOVE)
            }
            val chart = checkNotNull(reopenScoped(root, scope, checkActive, all))
            // Retain the current and one previous verified generation, plus any active readers.
            root.listFiles()?.filter { it.isDirectory && it.name.startsWith(PREFIX) && it.absoluteFile != dst }
                ?.sortedByDescending { it.lastModified() }?.drop(1)?.forEach {
                    if (leases[it.absoluteFile] == null) it.deleteRecursively()
                }
            chart
        }
        private val periodEdges = doubleArrayOf(1.0, 10.0, 100.0, 1000.0)
        private val radiusEdges = doubleArrayOf(0.5, 1.0, 2.0, 4.0)
        private val massEdges = doubleArrayOf(1.0, 10.0, 100.0, 1000.0)
        private fun bin(x: Double?, edges: DoubleArray): Int {
            if (x == null || !x.isFinite() || x <= 0.0) return 5
            return edges.indexOfFirst { x < it }.let { if (it < 0) 4 else it }
        }

        /** Builds a private workspace; no partially written publication is returned on errors/cancellation. */
        fun create(root: File, candidates: Iterable<ExoplanetCandidate>, checkActive: () -> Unit = {}): MixedDashboardDiskChart =
            createScoped(root, candidates, checkActive, false)

        private fun createScoped(root: File, candidates: Iterable<ExoplanetCandidate>, checkActive: () -> Unit,
                                 all: Boolean): MixedDashboardDiskChart {
            val dir = Files.createTempDirectory(root.toPath(), "mixed-chart-").toFile()
            try {
                val radius = Array(6) { LongArray(6) }
                val mass = Array(6) { LongArray(6) }
                var count = 0L
                var eligible = 0L
                var bundled = 0L
                var confirmed = 0L
                var unvetted = 0L
                var screening = 0L
                var habitableZone = 0L
                RandomAccessFile(dir.resolve("offsets"), "rw").use { index ->
                    RandomAccessFile(dir.resolve("records"), "rw").use { records ->
                        // Other catalogue fields can be unavailable or non-finite. JSON keeps them
                        // for fidelity; the WebView builder filters unsupported numeric chart values.
                        val writer = com.google.gson.GsonBuilder().serializeSpecialFloatingPointValues().create()
                        for (row in candidates) {
                            checkActive()
                            val p = bin(row.orbitalPeriodDays, periodEdges)
                            val r = bin(archiveChartRadius(row), radiusEdges)
                            val m = bin(archiveChartMass(row), massEdges)
                            radius[p][r]++
                            mass[p][m]++
                            count++
                            if (row.isLocalSnapshot) bundled++
                            val flags = archivePopulationFlags(row)
                            if (flags.confirmed) confirmed++
                            if (flags.unvetted) unvetted++
                            if (flags.hasScreeningFlag) screening++
                            if (flags.inHabitableZone) habitableZone++
                            val isEligible = p != 5 && (r != 5 || m != 5)
                            if (isEligible) eligible++
                            if (all || isEligible) {
                                val bytes = writer.toJson(row).toByteArray(Charsets.UTF_8)
                                index.writeLong(records.filePointer)
                                records.writeInt(bytes.size)
                                records.write(bytes)
                            }
                        }
                        checkActive()
                        records.fd.sync()
                        index.fd.sync()
                    }
                }
                checkActive()
                return MixedDashboardDiskChart(dir, count, eligible, true, all, radius.map { it.toList() }, mass.map { it.toList() },
                    bundled, confirmed, unvetted, screening, habitableZone)
            } catch (e: Exception) {
                dir.deleteRecursively()
                throw e
            }
        }
    }
}
