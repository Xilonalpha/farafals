package com.synthesis.engine.xilon

import java.io.File
import kotlin.math.*

// Replay real OGLE-IV survey photometry. No published peak, period or impact parameter enters the fit.
fun main(args: Array<String>) {
    require(args.size in 1..2)
    val source = File(args.first())
    val rows = source.readLines().filter { it.isNotBlank() }.map {
        val x = it.trim().split(Regex("\\s+")).map(String::toDouble)
        check(x.size == 5)
        val f = 10.0.pow(-0.4 * (x[1] - 18.0))
        RomanPointLens.Sample(x[0], f, f * x[2] * ln(10.0) * 0.4)
    }
    check(rows.size == 5025)
    val durable = System.getenv("ROMAN_PSPL_CHECKPOINT")?.takeIf { it.isNotBlank() }?.let(::File)
    if (durable != null) {
        val path = durable.canonicalFile
        require(path != source.canonicalFile) { "Checkpoint must not overwrite the source photometry" }
        if (args.size == 2) {
            val output = File(args[1]).canonicalFile
            require(path != File(output, "ogle-fit.json") && path != File(output, "ogle-residuals.csv")) {
                "Checkpoint must not overwrite an evidence report"
            }
        }
    }
    val fit = checkNotNull(RomanPointLens.fit(rows, 1.0, 200.0, durable))
    check(resumeByInterrupting(rows, 1.0, 200.0, verifyMutation = false) == fit)
    println("OBSERVED_OGLE_PSPL_RESUMED_EXACT n=${rows.size}")
    println("OBSERVED_OGLE_2015_BLG_0001 n=${rows.size} $fit")
    check(abs(fit.peakDay - 2457082.428) < 3)
    check(abs(fit.einsteinDays - 71.084) < 20)
    check(fit.flatChi2 - fit.chi2 > 10000)
    val preEvent = rows.filter { it.day < 2456750.0 }
    val negative = RomanPointLens.fit(preEvent, 1.0, 200.0)
    println("OBSERVED_PRE_EVENT_CONTROL n=${preEvent.size} $negative")
    // This is a fixed fixture assertion, not an operational detection threshold or FAP.
    check(negative == null || negative.flatChi2 - negative.chi2 < 1000)
    check(RomanPointLens.fit(rows.map { it.copy(flux = 1.0) }, 1.0, 200.0) == null)
    check(abs(RomanPointLens.magnification(1.0) - 3.0 / sqrt(5.0)) < 1e-14)
    println("SYNTHETIC_CONSTANT_FLUX_REJECTED")
    // Synthetic numerical acceptance only: not a Roman observation or detection.
    val largeSynthetic = List(12_001) { i ->
        val day = 100.0 + i / 600.0
        val u = hypot(0.3, (day - 110.0) / 2.0)
        RomanPointLens.Sample(day, 0.8 * RomanPointLens.magnification(u) + 0.2, 0.02)
    }
    val complete = checkNotNull(RomanPointLens.fit(largeSynthetic, 1.0, 4.0))
    check(abs(complete.peakDay - 110.0) < 0.002 && abs(complete.einsteinDays - 2.0) < 0.002)
    val weight = 1.0 / 0.02.pow(2)
    val mean = largeSynthetic.sumOf { weight * it.flux } / largeSynthetic.sumOf { weight }
    val referenceFlat = largeSynthetic.sumOf { weight * (it.flux - mean).pow(2) }
    check(abs(complete.flatChi2 - referenceFlat) <= 1e-12 * referenceFlat)
    val invalidTail = largeSynthetic.dropLast(1) + largeSynthetic.last().copy(error = Double.NaN)
    check(runCatching { RomanPointLens.fit(invalidTail, 1.0, 4.0) }.exceptionOrNull() is IllegalArgumentException)
    var checks = 0
    val cancelled = java.util.concurrent.CancellationException("synthetic negative control")
    check(runCatching {
        RomanPointLens.fit(largeSynthetic, 1.0, 4.0) { if (++checks == 60) throw cancelled }
    }.exceptionOrNull() === cancelled)
    println("SYNTHETIC_LARGE_POINT_LENS n=${largeSynthetic.size} all_rows=true invalid_tail_rejected=true cancelled=true")
    val subset = largeSynthetic.filterIndexed { i, _ -> i % 50 == 0 }
    check(resumeByInterrupting(subset, 1.0, 4.0) == RomanPointLens.fit(subset, 1.0, 4.0))
    println("SYNTHETIC_POINT_LENS_CHECKPOINT_EXACT")
    if (args.size == 2) {
        val dest = File(args[1]).also { require(it.isDirectory || it.mkdirs()) }
        val dig = java.security.MessageDigest.getInstance("SHA-256").digest(source.readBytes())
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        File(dest, "ogle-fit.json").writeText("""
            {
              "scope": "OBSERVED_GROUND_OGLE_NOT_ROMAN",
              "observation_id": "OGLE-2015-BLG-0001",
              "product_url": "https://www.astrouw.edu.pl/ogle/ogle4/ews/2015/blg-0001/phot.dat",
              "product_sha256": "$dig",
              "analysis_utc": "${java.time.Instant.now()}",
              "time_coordinate": "Hel.JD as published; not UTC",
              "algorithm": "point-lens-single-band-fitted-blend/4",
              "peak_hjd": ${fit.peakDay},
              "einstein_days": ${fit.einsteinDays},
              "impact": ${fit.impact},
              "chi2": ${fit.chi2},
              "flat_chi2": ${fit.flatChi2},
              "parameter_uncertainties": null,
              "false_alarm_probability": null,
              "review": "${RomanPointLens.review(fit)}",
              "decision": "KNOWN_EVENT_MODEL_BENCHMARK_NOT_A_DISCOVERY",
              "catalog_check": "OGLE Early Warning System 2015-BLG-0001, post-fit only"
            }
        """.trimIndent() + "\n")
        File(dest, "ogle-residuals.csv").bufferedWriter().use { out ->
            out.appendLine("hjd,observed_relative_flux,measurement_error_relative_flux,predicted_relative_flux,normalized_residual")
            for (p in RomanPointLens.residuals(rows, fit)) {
                out.appendLine("${p.day},${p.observedFlux},${p.sigma},${p.fittedFlux},${p.normalizedResidual}")
            }
        }
    }
}


private fun resumeByInterrupting(rows: List<RomanPointLens.Sample>, min: Double, max: Double, verifyMutation: Boolean = true): RomanPointLens.Fit? {
    val directory = java.nio.file.Files.createTempDirectory("pspl-replay").toFile()
    val state = File(directory, "fit.state")
    try {
        val cancelled = java.util.concurrent.CancellationException("planned interruption")
        var count = 0
        check(runCatching {
            RomanPointLens.fit(rows, min, max, state) {
                if (++count % 64 == 0 && state.isFile) throw cancelled
            }
        }.exceptionOrNull() === cancelled)
        val partial = state.readBytes()
        // The serialized coarse cursor must record actual completed work.
        check(java.nio.ByteBuffer.wrap(partial).getInt(32) > 0)
        val resumed = RomanPointLens.fit(rows, min, max, File(directory, "fit.state"))
        val complete = state.readBytes()
        check(partial.size <= 129 && !partial.contentEquals(complete))
        check(RomanPointLens.fit(rows, min, max, state) == resumed)
        if (!verifyMutation) return resumed
        // Reopened completed state is never allowed to mask mutated input.
        val changed = rows.toMutableList()
        changed[changed.lastIndex] = changed.last().copy(flux = changed.last().flux + 0.125)
        check(RomanPointLens.fit(changed, min, max, state) == RomanPointLens.fit(changed, min, max))
        val bad = state.readBytes()
        bad[bad.lastIndex] = (bad.last().toInt() xor 1).toByte()
        state.writeBytes(bad)
        check(RomanPointLens.fit(rows, min, max, state) == resumed)
        return resumed
    } finally { directory.deleteRecursively() }
}
