package com.synthesis.engine.xilon

import kotlin.math.*

/**
 * Conditional aperture-flux model following the Gaussian aperture integral in
 * TRICERATOPS (Giacalone et al. 2021, arXiv:2002.00691). This is not a calibrated
 * TESS PRF, an FPP, or a centroid localization. All coordinates must describe
 * the same pixel frame (one-based centers for the SPOC masks supplied here).
 * This independent numerical implementation evaluates the exact Gaussian
 * integral by fixed 16-point Gauss-Legendre quadrature on a pixel interval.
 */
internal object TessApertureContamination {
    data class Pixel(val x: Int, val y: Int)
    data class Source(val id: String, val x: Double, val y: Double, val tMag: Double?)
    data class SourceEvidence(val id: String, val fluxFraction: Double, val requiredDepthFraction: Double) {
        // A value over one indicates incompatibility WITH THIS MODEL only.
        val compatibleWithModel: Boolean get() = requiredDepthFraction <= 1.0
    }
    data class Estimate(val targetFluxFraction: Double, val rawApertureDepthFraction: Double,
                        val sources: List<SourceEvidence>)

    private val nodes = doubleArrayOf(.09501250983763744,.2816035507792589,.4580167776572274,
        .6178762444026438,.755404408355003,.8656312023878318,.9445750230732326,.9894009349916499)
    private val weights = doubleArrayOf(.1894506104550685,.1826034150449236,.16915651939500254,
        .14959598881657673,.12462897125553387,.09515851168249278,.06225352393864789,.027152459411754095)
    internal const val GAUSSIAN_SIGMA_PIXELS = .75

    private fun interval(centerMinusSource: Double): Double {
        val a = centerMinusSource / GAUSSIAN_SIGMA_PIXELS
        val h = .5 / GAUSSIAN_SIGMA_PIXELS
        var sum = 0.0
        for (i in nodes.indices) {
            val l = a-h*nodes[i]
            val r = a+h*nodes[i]
            sum += weights[i]*(exp(-.5*l*l)+exp(-.5*r*r))
        }
        return sum*h/sqrt(2*PI)
    }

    /** Fraction of a single normalized source's Gaussian entering this verified mask. */
    fun capture(pixels: List<Pixel>, sourceX: Double, sourceY: Double): Double? {
        if (pixels.isEmpty() || pixels.distinct().size != pixels.size ||
            !sourceX.isFinite() || !sourceY.isFinite()) return null
        return pixels.sumOf { interval(it.x-sourceX)*interval(it.y-sourceY) }
            .takeIf { it.isFinite() && it >= 0.0 && it <= 1.0 + 1e-12 }?.coerceAtMost(1.0)
    }

    /**
     * Requires an explicitly complete, comparable TESS-band roster with unique
     * source IDs and positions in the aperture coordinate frame. Do NOT pass
     * Gaia G magnitudes, unpropagated positions or assumed/default apertures.
     * A missing or unresolved source is not interpreted as zero contamination.
     * Flux conversion distinguishes PDCSAP (already dilution-corrected) from SAP.
     * No inference of FPP or planetary status follows from these conditional values.
     */
    fun evaluate(pixels: List<Pixel>, stars: List<Source>, targetId: String,
                 measuredDepthFraction: Double, fluxColumn: String,
                 comparableRosterVerified: Boolean): Estimate? {
        if (!comparableRosterVerified || stars.isEmpty() || stars.map { it.id }.distinct().size != stars.size ||
            stars.any { it.id.isEmpty() || it.tMag?.isFinite() != true ||
                !it.x.isFinite() || !it.y.isFinite() } ||
            !measuredDepthFraction.isFinite() || measuredDepthFraction !in 0.0..1.0 ||
            measuredDepthFraction == 0.0 || fluxColumn !in setOf("SAP_FLUX","PDCSAP_FLUX")) return null
        val target = stars.indexOfFirst { it.id == targetId }
        if (target < 0) return null
        val captures = stars.map { capture(pixels,it.x,it.y) ?: return null }
        val brightest = stars.minOf { it.tMag!! }
        val flux = stars.indices.map { captures[it]*10.0.pow(-.4*(stars[it].tMag!!-brightest)) }
        val total = flux.sum()
        if (!total.isFinite() || total <= 0.0 || flux.any { !it.isFinite() || it <= 0.0 }) return null
        val ratios = flux.map { it/total }
        val rawDepth = if (fluxColumn == "PDCSAP_FLUX") measuredDepthFraction*ratios[target] else measuredDepthFraction
        val estimates = stars.indices.map { i ->
            val needed = rawDepth/ratios[i]
            if (!needed.isFinite()) return null
            SourceEvidence(stars[i].id,ratios[i],needed)
        }
        return Estimate(ratios[target],rawDepth,estimates)
    }
}
