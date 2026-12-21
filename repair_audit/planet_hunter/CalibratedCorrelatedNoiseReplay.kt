package com.synthesis.engine.xilon

import java.io.File
import kotlin.math.abs
import kotlin.math.sin

private fun verifyDenseReference() {
    // Independent NumPy Cholesky + lstsq on explicitly formed covariance, no OU recursion.
    val x = listOf(0.0,.0013,.005,.0064,.021,.0226,.1,.102,.107,.301,.305,.311)
    val rows = x.mapIndexed { i, t ->
        HunterJointTransitDiagnostic.Sample(t, .0007*sin(i*1.13), 1e6/(i+5))
    }
    val fixtures = listOf(
        Triple(0.0,.02,-138.04295892954656),
        Triple(.003,.006,-131.19588124645574),
        Triple(.001,.08,-137.00757236263620),
    )
    for ((a,t,target) in fixtures) {
        val measured = checkNotNull(DiscoveryOuCalibration.profile(rows,
            HunterCorrelatedTransitDiagnostic.Noise(a,t))).deviance
        check(abs(measured-target) < 1e-10)
    }
    println("OU_PROFILE_DENSE_REFERENCE_PASS controls=${fixtures.size}")
}

fun main(files: Array<String>) {
    verifyDenseReference()
    check(files.size == 4)
    val engine = Engine()
    val exposure = 120.0/86400
    val hosts = listOf(Triple(335590096L,90,1.522759), Triple(46432937L,107,1.44044527))
    for ((i, host) in hosts.withIndex()) {
        val (tic, sector, known) = host
        val tables = (0..1).map { side ->
            val t = checkNotNull(engine.parseTessFitsLightCurve(File(files[2*i+side]).readBytes()))
            check(t.headerTicId?.trim()?.toLongOrNull() == tic && t.sector == sector + side)
            check(t.fluxColumnName == "PDCSAP_FLUX" && t.qualityFlagStatus == "FILTERED_QUALITY_ZERO" &&
                matchesTessCadence(t.nativeCadenceSeconds,120))
            t
        }
        val (ta,tb) = tables
        val a = engine.detrendLightCurve(ta.times,ta.fluxes,ta.fluxErrors,preserveNativeSampling = true)
        val center = (a.first().btjd + a.last().btjd)/2
        check(a.last().btjd < tb.times.first())
        // Only A flux is read by the BLS fit. The chosen search bound depends
        // on actual time coverage and the published period is a post-fit assertion.
        val w = checkNotNull(HunterResiduals.periodWindow(
            a.last().btjd-a.first().btjd,tb.times.last()-tb.times.first(),1))
        val peak = engine.runBoxLeastSquares(a,w.minimum,w.maximum,w.gridPoints)
        check(peak.isSignificant && abs(peak.bestPeriodDays - known) < .003)
        val primary = HunterJointTransitDiagnostic.FixedTransit(peak.bestPeriodDays,peak.bestEpochBtjd,
            peak.transitDurationHours/24)
        // Freeze secondary hypotheses and their shifted controls before using B flux.
        val templates = listOf(
            "embedded" to HunterJointTransitDiagnostic.FixedTransit(2*primary.period,primary.epoch,primary.durationDays*.65),
            "drift" to HunterJointTransitDiagnostic.FixedTransit(.83*primary.period,center+.2*primary.durationDays,
                primary.durationDays*.65),
        )
        fun detrend(flux: DoubleArray) = engine.detrendLightCurve(tb.times,flux,tb.fluxErrors,preserveNativeSampling=true)
        fun samples(rows: List<RawFitsCadence>) = rows.asSequence().mapNotNull { r ->
            val s = r.fluxError?.takeIf { it.isFinite() && it > 0.0 } ?: return@mapNotNull null
            HunterJointTransitDiagnostic.Sample(r.btjd,r.detrendedFlux,1.0/s/s)
        }
        // A-only selection, excluding the dominant transit and its shoulders; all fits use the same gap handling.
        val train = samples(a).filter {
            !primary.intersects(it.time, exposure + 2.0 * primary.durationDays)
        }.map { it.copy(relativeFlux=it.relativeFlux-1.0) }.toList()
        val selected = checkNotNull(DiscoveryOuCalibration.select(train))
        val white = DiscoveryOuCalibration.noiseGrid.first()
        val trainWhite = checkNotNull(DiscoveryOuCalibration.profile(train,white))
        val blank = engine.detrendLightCurve(tb.times,tb.fluxes,tb.fluxErrors,preserveNativeSampling=true)
        val frozenWindows = listOf(primary) + templates.map { it.second } +
            templates.map { it.second.copy(epoch=it.second.epoch+it.second.period/8) }
        val checkRows = samples(blank).filter { row ->
            frozenWindows.all { tr -> !tr.intersects(row.time, exposure + 2.0 * tr.durationDays) }
        }.map { it.copy(relativeFlux=it.relativeFlux-1.0) }.toList()
        val scoreB = checkNotNull(DiscoveryOuCalibration.profile(checkRows, selected.noise))
        val whiteB = checkNotNull(DiscoveryOuCalibration.profile(checkRows, white))
        println("OU_TRANSFER tic=$tic train_n=${train.size} validate_n=${checkRows.size} " +
            "amp_ppm=${selected.noise.amplitude*1e6} tau_d=${selected.noise.correlationDays} " +
            "train_improvement=${trainWhite.deviance-selected.deviance} " +
            "validate_improvement=${whiteB.deviance-scoreB.deviance}")
        val kernels = listOf(white, selected.noise).distinct()
        val unmodified = blank
        for ((label,template) in templates) {
            val shifted = template.copy(epoch=template.epoch+template.period/8)
            val ppm = 75.0
            // Intervention on verified observed PDCSAP before our detrending.
            // Not injected into TESS pixels or before the upstream SPOC pipeline.
            val modified = DoubleArray(tb.fluxes.size) { j ->
                tb.fluxes[j]*(1.0-ppm/1e6*template.exposureProfile(tb.times[j],exposure))
            }
            val injected = detrend(modified)
            val support = samples(unmodified).count { template.exposureProfile(it.time, exposure) > 0 }
            val unmaskedSupport = samples(unmodified).count {
                template.exposureProfile(it.time, exposure) > 0 && !primary.intersects(it.time, exposure)
            }
            if (label == "embedded") check(support > 0 && unmaskedSupport == 0)
            for (kernel in kernels) {
                check(HunterCorrelatedTransitDiagnostic.fit(samples(unmodified),primary,primary,exposure,kernel) == null)
            }
            for (kernel in kernels) {
                val base = checkNotNull(HunterCorrelatedTransitDiagnostic.fit(samples(unmodified),primary,template,exposure,kernel))
                val weak = checkNotNull(HunterCorrelatedTransitDiagnostic.fit(samples(injected),primary,template,exposure,kernel))
                val wrong = checkNotNull(HunterCorrelatedTransitDiagnostic.fit(samples(injected),primary,shifted,exposure,kernel))
                val wrongNoInjection = checkNotNull(HunterCorrelatedTransitDiagnostic.fit(samples(unmodified),primary,shifted,exposure,kernel))
                val changePpm = (weak.secondaryDepth-base.secondaryDepth)*1e6
                println("GLS_REAL_NOISE TIC=$tic case=$label sector=${sector+1} amp_ppm=${kernel.amplitude*1e6} " +
                    "tau_d=${kernel.correlationDays} points=${weak.rows} support=$support unmasked_support=$unmaskedSupport " +
                    "baseline_ppm=${base.secondaryDepth*1e6} injected_ppm=$ppm " +
                    "fitted_change_ppm=$changePpm shifted_fit_ppm=${wrong.secondaryDepth*1e6} " +
                    "shifted_change_ppm=${(wrong.secondaryDepth-wrongNoInjection.secondaryDepth)*1e6} conditional_error_ppm=${weak.secondaryConditionalError*1e6}")
            }
        }
    }
    println("FIXED_TEMPLATE_SYNTHETIC_INTERVENTION_NOT_BLIND_SENSITIVITY_OR_FAP")
}
