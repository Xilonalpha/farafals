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
        val match = checkNotNull(HunterTceMatcher.compare(local, reference, a.first().btjd, b.last().btjd))
        check(match.multiplier == 1)
        val primary = predictSector(b, local.epochBtjd, local.periodDays, local.durationHours, dominant.transitDepthPpm / 1e6)
        check(HunterResiduals.canMask(true, HunterResiduals.passesRepeat(1, primary)))
        val masks = listOf(HunterResiduals.knownTransitMask(local, reference, match))
        val ra = HunterResiduals.apply(a, masks)
        val rb = HunterResiduals.apply(b, masks)
        check(HunterResiduals.usable(ra, a.size) && HunterResiduals.usable(rb, b.size))
        val peak = fit(ra)
        val residual = predictSector(rb, peak.bestEpochBtjd, peak.bestPeriodDays, peak.transitDurationHours, peak.transitDepthPpm / 1e6)
        log("${f.label} S${f.a}->S${f.b} known=${local.periodDays} primary=${primary.status} " +
            "primarySupport=${primary.supported}/${primary.covered} retained=${ra.size}/${a.size},${rb.size}/${b.size} " +
            "residual=${peak.bestPeriodDays} SDE=${peak.sde} held=${residual.status} " +
            "support=${residual.supported}/${residual.covered} controls=${residual.control}")
        knownEphemerisAudit(f, b, log)
        if (f.label == "TOI_270") positiveToi270(engine, a, log)
        // A candidate in A still cannot become a reviewed residual if the frozen B check fails.
        check(!HunterResiduals.passesRepeat(2, residual))
        check(!HunterResiduals.canMask(false, HunterResiduals.passesRepeat(2, residual)))
        when (f.label) {
            "EXOMAST_231717326" -> check(primary.supported == 17 && HunterResiduals.passesRepeat(1, primary))
            "TOI_270" -> check(primary.supported == 7 && primary.control == 1 && abs(peak.bestPeriodDays - 5.689) < .02)
            "L_98_59" -> check(HunterResiduals.passesRepeat(1, primary) && abs(peak.bestPeriodDays - 2.253) < .01)
        }
    }


    private data class Known(val name: String, val period: Double, val epoch: Double, val hours: Double, val ppm: Double)

    private fun knownEphemerisAudit(f: Fixture, heldOut: List<RawFitsCadence>, log: (String) -> Unit) {
        // Exo.MAST DV: TOI-270 S97 TCEs 1/2/3 (none fitted on S98).
        // L 98-59 S9 TCE1/2 and S1–9 TCE3 (none fitted on S10).
        val refs = when (f.label) {
            "TOI_270" -> listOf(
                Known("c", 5.660618532775812, 3936.7172736122047, 1.6681962617243054, 3768.0711208653906),
                Known("d", 11.379248316869083, 3938.732100033752, 2.1223425386151025, 3071.773620299112),
                Known("b", 3.359877006933005, 3934.098286760079, 1.3923059065704617, 1036.4966796383655))
            "L_98_59" -> listOf(
                Known("c", 3.6908914657490293, 1544.4243896132423, 1.2042610850321847, 1670.0979863637601),
                Known("b", 2.2535983007598626, 1544.1644182763312, .9094752736856802, 702.9631815542119),
                Known("d", 7.450841683697682, 1355.2870638659444, .7702653250792246, 1658.6592380183645))
            else -> return
        }
        fun Known.ephemeris() = HunterEphemeris(f.tic, period, epoch, hours)
        for (reference in refs) {
            val e = reference.ephemeris()
            val others = refs.filter { it != reference }.map { it.ephemeris() }
            val residual = HunterResiduals.apply(heldOut, others)
            val before = HunterResiduals.transitCoverage(heldOut, e)
            val after = HunterResiduals.transitCoverage(residual, e)
            val test = predictSector(residual, e.epochBtjd, e.periodDays, e.durationHours, reference.ppm / 1e6)
            check(after.keys.all { it in before } && after.values.sum() <= before.values.sum())
            log("FROZEN_ARCHIVE ${f.label} ${reference.name} B=S${f.b} period=${e.periodDays} " +
                "events=${before.size}->${after.size} cadences=${before.values.sum()}->${after.values.sum()} " +
                "support=${test.supported}/${test.covered} ${test.status} controls=${test.control}")
            if (f.label == "TOI_270" && reference.name == "d") {
                check(test.supported == 3 && test.covered == 3 && test.control == 0)
                check(!HunterResiduals.passesRepeat(2, test)) // measured recovery, too little coverage for an alert
            }
        }
        if (f.label == "TOI_270") {
            val d = refs.single { it.name == "d" }.ephemeris()
            val alias = d.copy(periodDays = d.periodDays / 2)
            val official = HunterResiduals.knownTransitMask(alias, d, checkNotNull(HunterTceMatcher.compare(
                alias, d, heldOut.first().btjd, heldOut.last().btjd)))
            check(official.periodDays == d.periodDays)
            check(HunterResiduals.apply(heldOut, listOf(official)).size >= HunterResiduals.apply(heldOut, listOf(alias)).size)
        }
    }

    /**
     * Positive known-planet recovery using S98-only Exo.MAST fits and real S97 FITS.
     * This reverse-sector test deliberately keeps the search sector out of the
     * independent photometry. It is not a blind search for the 11.38-day planet.
     */
    private fun positiveToi270(engine: TessFitsLightCurveEngine, s97: List<RawFitsCadence>, log: (String) -> Unit) =
        positive(engine, s97, "TOI_270", 259377017, "S98", "S97", listOf(
            Known("c", 5.660799694959194, 3993.3233611669516, 1.6671206684715185, 3652.8314942517068),
            Known("d", 11.379098341789538, 3995.6295057400957, 2.290897501399717, 3162.4322921327994),
            Known("b", 3.359183958988729, 3991.2237745380803, 1.4345839126749513, 1041.0869140617951),
        ), listOf(7, 4), log)

    fun positiveL9859(engine: TessFitsLightCurveEngine, read: (String) -> ByteArray, log: (String) -> Unit) {
        // S8-only fits; S2 is excluded from all three ephemerides used below.
        val lc = checkNotNull(engine.parseTessFitsLightCurve(
            read("tess2018234235059-s0002-0000000307210830-0121-s_lc.fits")))
        check(lc.headerTicId?.trim()?.toLongOrNull() == 307210830L && lc.sector == 2 &&
            lc.fluxColumnName == "PDCSAP_FLUX" && lc.qualityFlagStatus == "FILTERED_QUALITY_ZERO" &&
            matchesTessCadence(lc.nativeCadenceSeconds, 120))
        val s2 = engine.detrendLightCurve(lc.times, lc.fluxes, lc.fluxErrors)
        positive(engine, s2, "L_98_59", 307210830, "S8", "S2", listOf(
            Known("c", 3.690797437831844, 1518.5902191612045, 1.2232469905781174, 1824.082670052619),
            Known("d", 7.450496776092749, 1519.2067853351102, .7119130731695931, 1709.2509107647822),
            Known("b", 2.2530675816098458, 1519.3847793668713, 1.0470517210307004, 618.9781516799841),
        ), listOf(6, 4), log)
    }

    private fun positive(engine: TessFitsLightCurveEngine, rows: List<RawFitsCadence>, system: String, tic: Long,
                         reference: String, test: String, known: List<Known>, expectedCounts: List<Int>,
                         log: (String) -> Unit) {
        fun Known.ephemeris() = HunterEphemeris(tic, period, epoch, hours)
        for ((target, expected) in known.take(2).zip(expectedCounts)) {
            val e = target.ephemeris()
            val residual = HunterResiduals.apply(rows, known.filter { it != target }.map { it.ephemeris() })
            val depth = target.ppm / 1e6
            val held = predictSector(residual, e.epochBtjd, e.periodDays, e.durationHours, depth)
            val split = HunterResiduals.splitHoldout(residual, e, depth)
            val veto = engine.computeOddEvenAndSecondary(residual, e.periodDays, e.epochBtjd, e.durationHours)
            check(held.supported == expected && HunterResiduals.passesRepeat(2, held) && HunterResiduals.passesSplit(split))
            check(PlanetHunterPolicy.passesVeto(veto.oddEvenSigmaDiff, veto.secondarySnr))
            val offPhase = predictSector(residual, e.epochBtjd + e.periodDays / 4, e.periodDays, e.durationHours, depth)
            check(!HunterResiduals.passesRepeat(2, offPhase))
            val sensitivity = listOf(-.5, 0.0, .5).map { shift ->
                predictSector(residual, e.epochBtjd + shift * e.durationHours / 24, e.periodDays, e.durationHours, depth)
            }.joinToString(",") { "${it.supported}/${it.covered}/${it.control}" }
            log("REAL_POSITIVE $system ${target.name} reference=$reference holdout=$test " +
                "support=${held.supported}/${held.covered} split=${split.map { it.supported }} controls=${held.control} " +
                "half_duration_phase_sensitivity=$sensitivity")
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
