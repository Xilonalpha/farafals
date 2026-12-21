package com.synthesis.engine.xilon

import java.io.File
import kotlin.math.abs

fun main(files: Array<String>) {
    check(files.size == 4)
    val engine = Engine()
    val exposure = 120.0/86400
    val hosts = listOf(Triple(335590096L,90,1.522759), Triple(46432937L,107,1.44044527))
    // Declared sensitivity scenarios, not estimated noise models.
    val kernels = listOf(
        HunterCorrelatedTransitDiagnostic.Noise(0.0,.02),
        HunterCorrelatedTransitDiagnostic.Noise(.0004,.02),
        HunterCorrelatedTransitDiagnostic.Noise(.001,.08),
    )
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
        val unmodified = detrend(tb.fluxes)
        for ((label,template) in templates) {
            val shifted = template.copy(epoch=template.epoch+template.period/8)
            val ppm = 75.0
            // Intervention on verified observed PDCSAP before our detrending.
            // Not injected into TESS pixels or before the upstream SPOC pipeline.
            val modified = DoubleArray(tb.fluxes.size) { j ->
                tb.fluxes[j]*(1.0-ppm/1e6*template.exposureProfile(tb.times[j],exposure))
            }
            val injected = detrend(modified)
            for (kernel in kernels) {
                val base = checkNotNull(HunterCorrelatedTransitDiagnostic.fit(samples(unmodified),primary,template,exposure,kernel))
                val weak = checkNotNull(HunterCorrelatedTransitDiagnostic.fit(samples(injected),primary,template,exposure,kernel))
                val wrong = checkNotNull(HunterCorrelatedTransitDiagnostic.fit(samples(injected),primary,shifted,exposure,kernel))
                val changePpm = (weak.secondaryDepth-base.secondaryDepth)*1e6
                println("GLS_REAL_NOISE TIC=$tic case=$label sector=${sector+1} amp_ppm=${kernel.amplitude*1e6} " +
                    "tau_d=${kernel.correlationDays} points=${weak.rows} " +
                    "baseline_ppm=${base.secondaryDepth*1e6} injected_ppm=$ppm " +
                    "fitted_change_ppm=$changePpm shifted_fit_ppm=${wrong.secondaryDepth*1e6} " +
                    "conditional_error_ppm=${weak.secondaryConditionalError*1e6}")
            }
        }
    }
    println("FIXED_TEMPLATE_SYNTHETIC_INTERVENTION_NOT_BLIND_SENSITIVITY_OR_FAP")
}
