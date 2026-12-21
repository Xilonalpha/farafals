package com.synthesis.engine.exoplanet

import com.synthesis.domain.model.exoplanet.TtvObservedTransit
import java.io.File
import java.security.MessageDigest

/** Compares diagnostics on published timing measurements; never a planet discovery or FAP. */
fun main(args: Array<String>) {
    val file = File(args.single())
    val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
        .joinToString("") { "%02x".format(it.toInt() and 255) }
    require(digest == "05bc4957df2e1cc5b6cf77a000c4bd2068ba784cc7f71d2b85c6b07b3c2fa411")
    val rows = file.useLines { lines -> lines.mapNotNull { line ->
        val c = line.split('\t').map(String::trim)
        if (c.size != 15 || c[1] != "377.01" || c[6].isNotEmpty() || c[13].toInt() != 0 ||
            c[14].toInt() != 0 || (c[5].toDoubleOrNull() ?: 0.0) <= 0.0) null
        else TtvObservedTransit(c[2].toInt(), 2454900.0 + c[3].toDouble() + c[4].toDouble()/1440.0,
            c[4].toDouble(), c[5].toDouble())
    }.toList().sortedBy { it.epochIndex } }
    require(rows.size == 64)
    // Only the first supplied value affects the trial grid. The other model
    // inputs are neutral placeholders for unused companion outputs in this replay.
    val r = TtvInversionEngine().analyzeTtvResiduals("Kepler-9 b published timings",
        19.246092388900173, 1.0, 1.0, 1.0, 5500.0, rows)
    println("period=${r.superPeriodDays} amplitude=${r.ttvAmplitudeMinutes} delta=${r.scannedPeriodDeltaChiSquared} nullchi=${r.linearEphemerisChiSquared}")
}
