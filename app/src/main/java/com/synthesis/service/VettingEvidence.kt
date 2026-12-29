package com.synthesis.service

import com.synthesis.engine.xilon.GaiaNeighborStar
import com.synthesis.engine.xilon.PhaseControl
import com.synthesis.engine.xilon.RealFitsBlsResult

internal fun metricText(value: Any?): String = when (value) {
    null -> ""
    is Double -> if (value.isFinite()) value.toString() else ""
    is Float -> if (value.isFinite()) value.toString() else ""
    else -> value.toString()
}

internal fun controlSummary(controls: List<PhaseControl>): String =
    listOf(25,50,75).joinToString("    ") { phase ->
        val c = controls.singleOrNull { it.percent == phase }
        val value = if (c == null || c.covered <= 0 || c.hits !in 0..c.covered) "N/A"
                    else "${c.hits}/${c.covered}"
        "$phase%  $value"
    }

internal fun evidenceLines(f: RealFitsBlsResult): List<String> = buildList {
    add("A periodic signal alone cannot establish a planetary origin.")
    add("SDE is a peak score. Individual false-alarm probability is unavailable.")
    add("Quality: ${f.qualityFlagStatus}   TIC verified: ${f.headerTicIdVerified}")
    add("Product: ${f.dataUri}")
    f.mastPrimaryRosterComplete?.let { complete ->
        add(if (complete) "Primary MAST query fully paged; one product fit. This is not a census of all TESS data."
            else "Primary MAST roster incomplete; available FITS only.")
    }
    if (f.preserveNativeSampling) add("Native cadence, exact centered 24 h median; not a calibrated noise model.")
    add("Δt₅₀ BLS (s): ${f.analyzedMedianSpacingSeconds?.let { String.format(java.util.Locale.US, "%.1f", it) } ?: "N/A"}")
    add("TIMEDEL (s): ${f.nativeCadenceSeconds ?: "N/A"}   Rows raw / accepted / BLS: " +
        "${f.totalRawRows} / ${f.acceptedBeforeBinning ?: "N/A"} / ${f.validCadences}")
    f.pixelAudit.uri?.let { add("Pixel product: $it") }
    f.rejectedProducts.forEach { add("Skipped: $it") }
    if (!f.hasUsableTransit) {
        add("No usable periodic transit. Phase diagnostics withheld.")
        return@buildList
    }
    add("Period (days): ${f.bestPeriodDays}   Epoch (BTJD): ${f.bestEpochBtjd}")
    add("SDE: ${f.blsSde}   Below exploratory reference: ${f.belowReferenceSde}")
    add("Residual search requested: ${f.residualSearchRequested}. Retained peaks: ${f.residualPeaks.size}")
    if (f.residualPeaks.isNotEmpty()) {
        add("Residuals after masking. Aliases and false positives remain possible.")
        add("Phase = residual epoch relative to the earlier ephemeris, in cycles.")
        add("Equal periods at distinct phases may be secondary eclipses. Check each event.")
        add("n = nearest integer period ratio. Drift = frequency mismatch times observing span.")
        for (p in f.residualPeaks) {
            add("BLS #${p.pass}   P=${p.periodDays} d   Epoch=${p.epochBtjd} BTJD")
            add("Duration=${p.durationHours} h   SDE=${p.sde}   N=${p.samples}   Events=${p.epochs}")
            add(f.aliasReview(p))
        }
    }
    add("Control phases: events / observed windows. N/A means insufficient coverage.")
    add("Primary sector: ${f.sectorLabel}")
    add(controlSummary(f.shape?.controls.orEmpty()))
    if (f.shape?.waveAlert == true) add("Review stellar variability and possible harmonics.")
    val check = f.sectorCheck
    add("Additional observations: ${check.status}")
    for (entry in check.details.ifEmpty { listOf(check) }) {
        add("Sector ${entry.sector ?: "-"}   ${entry.status}   Predicted: " +
            if (entry.covered > 0) "${entry.supported}/${entry.covered}" else "N/A")
        add(controlSummary(entry.controls))
    }
    add("A period error can shift predictions across sectors.")
}

internal fun gaiaNeighborContinuation(neighbors: List<GaiaNeighborStar>, previewCount: Int): Sequence<String> = sequence {
    require(previewCount in 0..neighbors.size)
    if (previewCount < neighbors.size) {
        yield("GAIA NEIGHBORS CONTINUED (within 60 arcsec; " +
            "records ${previewCount + 1}–${neighbors.size} of ${neighbors.size} available)")
        for (i in previewCount until neighbors.size) {
            val n = neighbors[i]
            yield("${i + 1} | ${n.gaiaRelease}:${n.sourceId} | target=${n.isTargetStar}")
            yield("Separation=${metricText(n.separationArcsec)} arcsec | G=${metricText(n.gMag)} mag | " +
                "delta G=${metricText(n.deltaGMag)} mag | RUWE=${metricText(n.ruwe).ifBlank { "N/A" }} | " +
                "neighbor/target flux=${metricText(n.fluxRatio)}")
        }
    }
}
