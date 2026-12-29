package com.synthesis.engine.xilon

import java.io.File
import kotlin.math.abs

/** Preregistered known-planet recovery control; not used by release alert code. */
fun main(files: Array<String>) {
    check(files.size == 5)
    val shortBand = when (files[0]) { "pi-mensae" -> false; "lhs3844" -> true; else -> error("Unknown replay profile") }
    val tic = if (shortBand) 410153553L else 261136679L
    val sectorA = if (shortBand) 101 else 27
    val knownPeriod = if (shortBand) 0.462929709 else 6.26785
    val engine = Engine()
    val processed = files.drop(1).mapIndexed { i,name ->
        val sector = sectorA + i % 2
        val seconds = if (i < 2) 20 else 120
        val parsed = checkNotNull(engine.parseTessFitsLightCurve(File(name).readBytes()))
        check(parsed.headerTicId?.trim()?.toLongOrNull() == tic && parsed.sector == sector)
        check(matchesTessCadence(parsed.nativeCadenceSeconds, seconds))
        check(parsed.fluxColumnName == "PDCSAP_FLUX" && parsed.qualityFlagStatus == "FILTERED_QUALITY_ZERO")
        val natively = engine.detrendLightCurve(parsed.times, parsed.fluxes, parsed.fluxErrors,
            preserveNativeSampling = true)
        val spacing = checkNotNull(tessAnalyzedMedianSpacingSeconds(natively))
        check(abs(spacing - seconds) < 1.0 && natively.size >= 1200)
        println("NATIVE_FITS TIC=$tic S$sector ${seconds}s n=${natively.size} median_BLS_spacing=$spacing")
        natively
    }
    for ((name, pair) in listOf("NATIVE_20" to processed.take(2), "NATIVE_120" to processed.takeLast(2))) {
        val (a,b) = pair
        check(a.last().btjd < b.first().btjd)
        val w = checkNotNull(HunterResiduals.periodWindow(a.last().btjd-a.first().btjd,b.last().btjd-b.first().btjd,1,shortBand=shortBand))
        val peak = engine.runBoxLeastSquares(a, w.minimum, w.maximum, w.gridPoints)
        // The published period is used only after the fit. Do not select or refit holdout events.
        val knownMatch = peak.isSignificant && abs(peak.bestPeriodDays - knownPeriod) <= if (shortBand) .0008 else .075
        val review = if (peak.isSignificant) HunterMaskedHoldout.evaluate(
            b,peak.bestEpochBtjd,peak.bestPeriodDays,peak.transitDurationHours,peak.transitDepthPpm/1e6,
            eligibleNativeFirstPass120 = name == "NATIVE_120",
            morphologyPass = { rows ->
                val m = engine.computeOddEvenAndSecondary(rows,peak.bestPeriodDays,peak.bestEpochBtjd,peak.transitDurationHours)
                PlanetHunterPolicy.passesVeto(m.oddEvenSigmaDiff,m.secondarySnr)
            }
        ) else null
        val holdout = review?.effective ?: SectorCheck("NO_SIGNIFICANT_DISCOVERY")
        if (review != null) println("MASKED_HOLDOUT_DIAGNOSTIC TIC=$tic mode=$name scope=${review.status} " +
            "old=${review.baseline.supported}/${review.baseline.covered} new=${holdout.supported}/${holdout.covered} " +
            "controls=${review.separateControls.joinToString("/") { it.hits.toString() }}")
        val off = if (peak.isSignificant) predictSector(
            b,peak.bestEpochBtjd + peak.bestPeriodDays/8,peak.bestPeriodDays,peak.transitDurationHours,peak.transitDepthPpm/1e6,
        ) else SectorCheck("NO_SIGNIFICANT_DISCOVERY")
        if (shortBand) {
            check(knownMatch && off.covered > 0 && off.supported == 0)
            if (name == "NATIVE_120") check(holdout.status == "REPEATED" && holdout.supported == 46)
            else check(holdout.covered == 46 && holdout.supported in 40..46)
        } else {
            check(!knownMatch) { "A changed Pi Men result needs a scientific regression review" }
        }
        println("NATIVE_TRANSIT_DIAGNOSTIC TIC=$tic mode=$name period=${peak.bestPeriodDays} depth=${peak.transitDepthPpm} " +
            "SDE=${peak.sde} knownMatch=$knownMatch holdout=${holdout.supported}/${holdout.covered} ${holdout.status} " +
            "off=${off.supported}/${off.covered} ${off.status} discoveryPoints=${w.gridPoints}")
    }
    println("MODES_SHARE_EXPOSURES_NOT_INDEPENDENT_HOSTS; NO_ALERT_OR_FAP")
}
