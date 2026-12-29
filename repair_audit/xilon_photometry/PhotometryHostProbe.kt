package com.synthesis

import com.google.gson.JsonParser
import com.synthesis.data.repository.xilon.decodeXilonDvtPhotometry
import com.synthesis.domain.model.xilon.ArchivalCatalogStatus
import com.synthesis.domain.model.xilon.ArchivalCrossMatch
import com.synthesis.domain.model.xilon.MastStarProperties
import com.synthesis.engine.astrometry.AstrometryEngine
import com.synthesis.engine.exoplanet.TransitDipScannerUtility
import com.synthesis.engine.spark.SynthesisSparkEngine
import com.synthesis.engine.xilon.XilonTransitDetector
import kotlinx.coroutines.runBlocking
import java.io.File
import java.lang.management.ManagementFactory
import java.security.MessageDigest
import java.util.zip.GZIPInputStream

// Host JVM benchmark only. Call for one mode per process; includes no network or renderer work.
fun main(args: Array<String>) = runBlocking {
    val mode = args.single()
    require(mode == "dip" || mode == "spark")
    val tic = "110996418"
    val sector = "s0046-s0046"
    val p = 15.780519667008681
    val resources = File("app/src/test/resources/xilon/s0046")
    fun read(name: String, expect: String) = GZIPInputStream(File(resources, "$name.json.gz").inputStream())
        .use { it.readBytes() }.let { b ->
            require(MessageDigest.getInstance("SHA-256").digest(b).joinToString("") {
                "%02x".format(it.toInt() and 0xff)
            } == expect)
            JsonParser.parseString(b.decodeToString()).asJsonObject
        }
    val table = read("table", "6cc63d06f4722b7736e95a389f040bb5e24f3c92bae54944777828f5ac7528ae")
    val header = read("info", "e582953e5679c3c21db77a61bcf69387e92cb7922d47a580e3781dd668d5714f").getAsJsonObject("DV Data Header")
    val data = requireNotNull(decodeXilonDvtPhotometry(tic, sector, "1", header, table, p))
    val detection = XilonTransitDetector(AstrometryEngine()).analyzePhotometricTimeSeries(
        data.points, MastStarProperties(tic, null, null, null, null, null, null, null, null),
        p, sector, "TCE_1", ArchivalCrossMatch(ArchivalCatalogStatus.NASA_TOI_CANDIDATE, "TOI-5171.01",
            "PC", null, null, p, null, null, null, isBenchmarkTarget = false), 4.052642001723997,
        phaseUnit = data.phaseUnit, provenance = data.provenance
    )
    val dip = TransitDipScannerUtility()
    val spark = SynthesisSparkEngine()
    suspend fun fit(): Pair<Int, Double> = when (mode) {
        "dip" -> dip.scanDvResiduals(detection, 3.5).let { it.analyzedCadences to requireNotNull(it.primaryDip).snrSigma }
        else -> spark.fitFolded(tic, requireNotNull(detection.foldedPhotometry)).let { it.totalCadences to it.signalToNoise }
    }
    val reference = fit()
    check(reference.first == 15617)
    repeat(4) { check(fit() == reference) }
    val os = ManagementFactory.getPlatformMXBean(com.sun.management.OperatingSystemMXBean::class.java)
    val intervals = LongArray(12)
    val startCpu = os.processCpuTime
    repeat(intervals.size) { i ->
        val start = System.nanoTime()
        check(fit() == reference)
        intervals[i] = System.nanoTime() - start
    }
    val status = File("/proc/self/status").readLines().first { it.startsWith("VmHWM") }.substringAfter(':').trim()
    intervals.sort()
    println("mode=$mode cadences=${reference.first} iterations=${intervals.size} " +
        "score=${reference.second} median_ms=${(intervals[5] + intervals[6]) / 2e6} " +
        "max_ms=${intervals.last() / 1e6} cpu_total_ms=${(os.processCpuTime - startCpu) / 1e6} peak_process_RSS=$status")
}
