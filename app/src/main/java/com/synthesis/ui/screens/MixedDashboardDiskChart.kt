package com.synthesis.ui.screens

import com.google.gson.Gson
import com.synthesis.domain.model.ExoplanetCandidate
import com.synthesis.domain.model.archiveChartRadius
import com.synthesis.domain.model.archivePopulationFlags
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files

internal fun archiveChartMass(row: ExoplanetCandidate): Double? = row.planetMassEarth
    ?.takeIf { row.nasaMassProvenance.equals("Mass", ignoreCase = true) && it.isFinite() && it > 0.0 }

/** Exact aggregate plus seekable detail pages for a single immutable deduplicated input publication. */
internal class MixedDashboardDiskChart private constructor(
    private val dir: File, val rows: Long, val eligible: Long,
    val radius: List<List<Long>>, val mass: List<List<Long>>, val bundled: Long,
    val confirmed: Long, val unvetted: Long, val screening: Long, val habitableZone: Long,
) : AutoCloseable {
    private val gson = Gson()

    fun page(offset: Long, size: Int = PAGE_SIZE): List<ExoplanetCandidate> {
        require(offset in 0..eligible && size in 1..PAGE_SIZE)
        return RandomAccessFile(dir.resolve("offsets"), "r").use { index ->
            RandomAccessFile(dir.resolve("records"), "r").use { data ->
                check(index.length() == eligible * 8L)
                index.seek(offset * 8L)
                List(minOf(size.toLong(), eligible - offset).toInt()) {
                    val pos = index.readLong()
                    check(pos in 0..data.length() - 4)
                    data.seek(pos)
                    val sizeBytes = data.readInt()
                    check(sizeBytes >= 0 && sizeBytes.toLong() <= data.length() - data.filePointer)
                    val bytes = ByteArray(sizeBytes)
                    data.readFully(bytes)
                    checkNotNull(gson.fromJson(bytes.toString(Charsets.UTF_8), ExoplanetCandidate::class.java))
                }
            }
        }
    }

    override fun close() { dir.deleteRecursively() }

    companion object {
        const val PAGE_SIZE = 50
        private val periodEdges = doubleArrayOf(1.0, 10.0, 100.0, 1000.0)
        private val radiusEdges = doubleArrayOf(0.5, 1.0, 2.0, 4.0)
        private val massEdges = doubleArrayOf(1.0, 10.0, 100.0, 1000.0)
        private fun bin(x: Double?, edges: DoubleArray): Int {
            if (x == null || !x.isFinite() || x <= 0.0) return 5
            return edges.indexOfFirst { x < it }.let { if (it < 0) 4 else it }
        }

        /** Builds a private workspace; no partially written publication is returned on errors/cancellation. */
        fun create(root: File, candidates: Iterable<ExoplanetCandidate>, checkActive: () -> Unit = {}): MixedDashboardDiskChart {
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
                            if (p != 5 && (r != 5 || m != 5)) {
                                val bytes = writer.toJson(row).toByteArray(Charsets.UTF_8)
                                index.writeLong(records.filePointer)
                                records.writeInt(bytes.size)
                                records.write(bytes)
                                eligible++
                            }
                        }
                        checkActive()
                        records.fd.sync()
                        index.fd.sync()
                    }
                }
                checkActive()
                return MixedDashboardDiskChart(dir, count, eligible, radius.map { it.toList() }, mass.map { it.toList() },
                    bundled, confirmed, unvetted, screening, habitableZone)
            } catch (e: Exception) {
                dir.deleteRecursively()
                throw e
            }
        }
    }
}
