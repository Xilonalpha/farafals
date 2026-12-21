package com.synthesis.engine.xilon

import kotlin.math.abs

/** Shared by the Android instrumentation and standalone JVM FITS replay. */
internal object HunterResidualRegression {
    data class Fixture(val label: String, val tic: Long, val a: Int, val b: Int, val period: Double,
                       val epoch: Double, val duration: Double, val aName: String, val bName: String)

    val cases = listOf(
        Fixture("EXOMAST_231717326", 231717326, 97, 98, 2.3329365107184397, 3041.4553602443275, 2.635604607626572,
            "tess2025258001959-s0097-0000000231717326-0294-s_lc.fits", "tess2025312202959-s0098-0000000231717326-0298-s_lc.fits"),
        Fixture("TOI_270", 259377017, 97, 98, 5.660618532775812, 3936.7172736122047, 1.6681962617243054,
            "tess2025258001959-s0097-0000000259377017-0294-s_lc.fits", "tess2025312202959-s0098-0000000259377017-0298-s_lc.fits"),
        Fixture("L_98_59", 307210830, 9, 10, 3.6908914657490293, 1544.4243896132423, 1.2042610850321847,
            "tess2019058134432-s0009-0000000307210830-0139-s_lc.fits", "tess2019085135100-s0010-0000000307210830-0140-s_lc.fits"),
    )

    fun check(engine: TessFitsLightCurveEngine, f: Fixture, read: (String) -> ByteArray, log: (String) -> Unit) {
        fun readCurve(name: String, sector: Int): List<RawFitsCadence> {
            val lc = checkNotNull(engine.parseTessFitsLightCurve(read(name)))
            check(lc.headerTicId?.trim()?.toLongOrNull() == f.tic && lc.sector == sector &&
                lc.fluxColumnName == "PDCSAP_FLUX" && lc.qualityFlagStatus == "FILTERED_QUALITY_ZERO" &&
                matchesTessCadence(lc.nativeCadenceSeconds, 120))
            return engine.detrendLightCurve(lc.times, lc.fluxes, lc.fluxErrors)
        }
        val a = readCurve(f.aName, f.a)
        val b = readCurve(f.bName, f.b)
        check(a.last().btjd < b.first().btjd)
        fun fit(rows: List<RawFitsCadence>) =
            engine.runBoxLeastSquares(rows, .6, minOf(8.0, (rows.last().btjd - rows.first().btjd) * .9))
        val dominant = fit(a)
        check(dominant.isSignificant && dominant.weightingMode == "WEIGHTED_FLUX_ERR")
        val local = HunterEphemeris(f.tic, dominant.bestPeriodDays, dominant.bestEpochBtjd, dominant.transitDurationHours)
        val reference = HunterEphemeris(f.tic, f.period, f.epoch, f.duration)
        check(HunterTceMatcher.compare(local, reference, a.first().btjd, b.last().btjd)?.multiplier == 1)
        val primary = predictSector(b, local.epochBtjd, local.periodDays, local.durationHours, dominant.transitDepthPpm / 1e6)
        check(HunterResiduals.canMask(true, HunterResiduals.passesRepeat(1, primary)))
        val masks = listOf(local, reference)
        val ra = HunterResiduals.apply(a, masks)
        val rb = HunterResiduals.apply(b, masks)
        check(HunterResiduals.usable(ra, a.size) && HunterResiduals.usable(rb, b.size))
        val peak = fit(ra)
        val residual = predictSector(rb, peak.bestEpochBtjd, peak.bestPeriodDays, peak.transitDurationHours, peak.transitDepthPpm / 1e6)
        log("${f.label} S${f.a}->S${f.b} known=${local.periodDays} primary=${primary.status} " +
            "primarySupport=${primary.supported}/${primary.covered} retained=${ra.size}/${a.size},${rb.size}/${b.size} " +
            "residual=${peak.bestPeriodDays} SDE=${peak.sde} held=${residual.status} " +
            "support=${residual.supported}/${residual.covered} controls=${residual.control}")
        // A genuine candidate in A still cannot become a reviewed residual if the frozen B check fails.
        check(!HunterResiduals.passesRepeat(2, residual))
        check(!HunterResiduals.canMask(false, HunterResiduals.passesRepeat(2, residual)))
        when (f.label) {
            "EXOMAST_231717326" -> check(primary.supported == 17 && HunterResiduals.passesRepeat(1, primary))
            "TOI_270" -> check(primary.supported == 7 && primary.control == 1 && abs(peak.bestPeriodDays - 5.689) < .02)
            "L_98_59" -> check(HunterResiduals.passesRepeat(1, primary) && abs(peak.bestPeriodDays - 2.253) < .01)
        }
    }

    /** Positive and negative injection controls, intentionally not observations. */
    fun injectedControls(engine: TessFitsLightCurveEngine, log: (String) -> Unit) {
        val dominant = HunterEphemeris(1, 2.43, 0.6, 2.4)
        val weaker = HunterEphemeris(1, 4.12, 0.94, 2.0)
        fun segment(start: Double, includeWeak: Boolean, epochShift: Double = 0.0): List<RawFitsCadence> =
            (0 until 3100).map { i ->
                val t = start + i / 120.0
                fun inTransit(e: HunterEphemeris, shift: Double): Boolean =
                    abs(Math.IEEEremainder(t - e.epochBtjd - shift, e.periodDays)) < e.durationHours / 48
                val flux = .00008 * kotlin.math.sin(i * 2.72) -
                    (if (inTransit(dominant, 0.0)) .014 else 0.0) -
                    (if (includeWeak && inTransit(weaker, epochShift)) .006 else 0.0)
                RawFitsCadence(t, flux + 1, flux, .0003)
            }
        fun mask(rows: List<RawFitsCadence>) = HunterResiduals.apply(rows, listOf(dominant))
        val discovery = mask(segment(0.0, true))
        val fit = engine.runBoxLeastSquares(discovery, .6, 8.0)
        check(fit.isSignificant && fit.sde >= HunterResiduals.minimumSde(2) &&
            abs(fit.bestPeriodDays - weaker.periodDays) < .04)
        fun predict(rows: List<RawFitsCadence>) = predictSector(mask(rows), fit.bestEpochBtjd, fit.bestPeriodDays,
            fit.transitDurationHours, fit.transitDepthPpm / 1e6)
        val positive = predict(segment(29.0, true))
        val nullCase = predict(segment(29.0, false))
        val offPhase = predict(segment(29.0, true, weaker.periodDays / 4))
        log("SYNTHETIC positive=${positive.status} ${positive.supported}/${positive.covered} null=${nullCase.status} offPhase=${offPhase.status}")
        check(HunterResiduals.passesRepeat(2, positive))
        val e = HunterEphemeris(1, fit.bestPeriodDays, fit.bestEpochBtjd, fit.transitDurationHours)
        val split = HunterResiduals.splitHoldout(mask(segment(29.0, true)), e, fit.transitDepthPpm / 1e6)
        check(HunterResiduals.passesSplit(split)) { "Synthetic split: $split" }
        check(!HunterResiduals.passesRepeat(2, nullCase))
        check(!HunterResiduals.passesRepeat(2, offPhase))
    }
}
