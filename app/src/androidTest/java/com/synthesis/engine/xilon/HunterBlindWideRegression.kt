package com.synthesis.engine.xilon

import kotlin.math.abs

/** Local FITS/BLS benchmark. No archive ephemeris participates in fitting or in the mask. */
internal object HunterBlindWideRegression {
    private val l9859 = listOf(
        "tess2019058134432-s0009-0000000307210830-0139-s_lc.fits",
        "tess2019085135100-s0010-0000000307210830-0140-s_lc.fits",
        "tess2019112060037-s0011-0000000307210830-0143-s_lc.fits",
        "tess2019140104343-s0012-0000000307210830-0144-s_lc.fits",
    )
    private val toi270 = listOf(
        "tess2018263035959-s0003-0000000259377017-0123-s_lc.fits",
        "tess2018292075959-s0004-0000000259377017-0124-s_lc.fits",
        "tess2018319095959-s0005-0000000259377017-0125-s_lc.fits",
        "tess2020266004630-s0030-0000000259377017-0195-s_lc.fits",
    )

    private data class Trial(val ephemeris: HunterEphemeris, val window: HunterResiduals.Window,
        val result: SectorCheck, val sde: Double, val discoveryEpochs: Int, val budget: Long,
        val split: List<SectorCheck>, val vetA: Boolean, val vetB: Boolean) {
        fun accepted(pass: Int) = sde >= HunterResiduals.minimumSde(pass) &&
            HunterResiduals.coveragePass(pass, discoveryEpochs) && HunterResiduals.passesRepeat(pass, result) &&
            (pass == 1 || HunterResiduals.passesSplit(split)) && vetA && vetB
    }

    private fun load(engine: TessFitsLightCurveEngine, files: List<String>, tic: Long, sectors: List<Int>,
                     read: (String) -> ByteArray): List<List<RawFitsCadence>> {
        val groups = files.zip(sectors).map { (file, sector) ->
            val fits = checkNotNull(engine.parseTessFitsLightCurve(read(file)))
            check(fits.headerTicId?.trim()?.toLongOrNull() == tic && fits.sector == sector &&
                fits.fluxColumnName == "PDCSAP_FLUX" && fits.qualityFlagStatus == "FILTERED_QUALITY_ZERO" &&
                matchesTessCadence(fits.nativeCadenceSeconds, 120))
            engine.detrendLightCurve(fits.times, fits.fluxes, fits.fluxErrors)
        }
        check(groups.zipWithNext().all { (left, right) -> left.last().btjd < right.first().btjd })
        return groups
    }

    private fun firstPair(engine: TessFitsLightCurveEngine, tic: Long, groups: List<List<RawFitsCadence>>,
                          log: (String) -> Unit): Pair<Trial, Trial> {
        val a = groups.take(2).flatten()
        val b = groups.drop(2).flatten()
        val budget = HunterResiduals.SearchBudget(HunterResiduals.MULTI_GRID_WORK)
        fun trial(pass: Int, inputA: List<RawFitsCadence>, inputB: List<RawFitsCadence>): Trial {
            val aSpan = inputA.last().btjd - inputA.first().btjd
            val bSpan = inputB.last().btjd - inputB.first().btjd
            val window = checkNotNull(HunterResiduals.periodWindow(aSpan, bSpan, pass))
            check(window.maximum > 8 && budget.reserve(inputA.size, window))
            val fit = engine.runBoxLeastSquares(inputA, window.minimum, window.maximum, window.gridPoints)
            check(fit.isSignificant && fit.weightingMode == "WEIGHTED_FLUX_ERR")
            val local = HunterEphemeris(tic, fit.bestPeriodDays, fit.bestEpochBtjd, fit.transitDurationHours)
            val depth = fit.transitDepthPpm / 1e6
            check(local.periodDays <= bSpan / (window.events - 1))
            val holdout = predictSector(inputB, local.epochBtjd, local.periodDays, local.durationHours, depth)
            val split = HunterResiduals.splitHoldout(inputB, local, depth)
            fun veto(rows: List<RawFitsCadence>): Boolean {
                val v = engine.computeOddEvenAndSecondary(rows, local.periodDays, local.epochBtjd, local.durationHours)
                return PlanetHunterPolicy.passesVeto(v.oddEvenSigmaDiff, v.secondarySnr)
            }
            return Trial(local, window, holdout, fit.sde, fit.distinctTransitEpochsCount, budget.spent,
                split, veto(inputA), veto(inputB)).also {
                log("BLIND_WIDE TIC=$tic pass=$pass period=${local.periodDays} epoch=${local.epochBtjd} " +
                    "limit=${window.maximum} SDE=${fit.sde} A_epochs=${fit.distinctTransitEpochsCount} " +
                    "B=${holdout.supported}/${holdout.covered} ${holdout.status} controls=${holdout.control} " +
                    "split=${split.map { it.status to it.covered }} veto=${it.vetA}:${it.vetB} units=${budget.spent}")
            }
        }
        val first = trial(1, a, b)
        // The only supplied mask is the local first BLS model.
        val nextA = HunterResiduals.apply(a, listOf(first.ephemeris))
        val nextB = HunterResiduals.apply(b, listOf(first.ephemeris))
        check(HunterResiduals.progresses(nextA, a, a.size) && HunterResiduals.progresses(nextB, b, b.size))
        return first to trial(2, nextA, nextB)
    }

    fun positive(engine: TessFitsLightCurveEngine, read: (String) -> ByteArray, log: (String) -> Unit) {
        val tic = 307210830L
        val (first, second) = firstPair(engine, tic, load(engine, l9859, tic, listOf(9, 10, 11, 12), read), log)
        check(first.accepted(1) && second.accepted(2))
        check(first.result.supported == 10 && second.result.supported == 6)
        // Post-hoc identity assertions only; no external epoch or period was an input.
        check(abs(first.ephemeris.periodDays - 3.6907) < .02 && abs(second.ephemeris.periodDays - 7.4507) < .03)
        check(HunterTceMatcher.compare(second.ephemeris, first.ephemeris, 1540.0, 1640.0) == null)
    }

    fun overEightChallenge(engine: TessFitsLightCurveEngine, read: (String) -> ByteArray, log: (String) -> Unit) {
        val tic = 259377017L
        val (_, second) = firstPair(engine, tic, load(engine, toi270, tic, listOf(3, 4, 5, 30), read), log)
        // Off-device engineering challenge: demonstrate search beyond 8 days without
        // relaxing independent validation on a pair with a long inter-sector gap.
        check(second.ephemeris.periodDays > 8 && abs(second.ephemeris.periodDays - 11.379) < .12)
        check(!second.accepted(2))
    }
    /** Diagnostic only: a match to a known period is not enough to pass held-out checks. */
    fun shortBandChallenge(engine: TessFitsLightCurveEngine, read: (String) -> ByteArray, log: (String) -> Unit) {
        val tic = 410153553L
        val files = listOf("tess2020186164531-s0027-0000000410153553-0189-s_lc.fits",
            "tess2020212050318-s0028-0000000410153553-0190-s_lc.fits")
        val (a, b) = load(engine, files, tic, listOf(27, 28), read)
        val window = checkNotNull(HunterResiduals.periodWindow(a.last().btjd-a.first().btjd,
            b.last().btjd-b.first().btjd, 1, shortBand = true))
        val budget = HunterResiduals.SearchBudget()
        check(budget.reserve(a.size, window))
        val fit = engine.runBoxLeastSquares(a, window.minimum, window.maximum, window.gridPoints)
        check(fit.weightingMode == "WEIGHTED_FLUX_ERR" && fit.isSignificant)
        val prediction = predictSector(b, fit.bestEpochBtjd, fit.bestPeriodDays,
            fit.transitDurationHours, fit.transitDepthPpm / 1e6)
        check(abs(fit.bestPeriodDays - .4629296) < .001) // NASA reference, post-hoc only.
        check(prediction.supported > 0 && !HunterResiduals.passesRepeat(1, prediction))
        log("HUNTER_SHORT_DIAGNOSTIC TIC=$tic period=${fit.bestPeriodDays} " +
            "SDE=${fit.sde} A_epochs=${fit.distinctTransitEpochsCount} B=${prediction.supported}/${prediction.covered} " +
            "${prediction.status} controls=${prediction.control} points=${window.gridPoints} work=${budget.spent}")
    }

}
