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
    val fit = checkNotNull(RomanPointLens.fit(rows, 1.0, 200.0))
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
              "algorithm": "point-lens-single-band-fitted-blend/1",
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
