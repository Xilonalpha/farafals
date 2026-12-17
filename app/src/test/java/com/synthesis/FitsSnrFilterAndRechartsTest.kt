package com.synthesis

import com.synthesis.domain.model.xilon.Tic141913165ReportData
import com.synthesis.domain.model.xilon.Tic167418703ReportData
import com.synthesis.service.FitsImageParser
import com.synthesis.ui.components.exoplanet.Tic141913165RechartsHtmlBuilder
import com.synthesis.ui.components.exoplanet.Tic167418703RechartsHtmlBuilder
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class FitsSnrFilterAndRechartsTest {

    private lateinit var fitsParser: FitsImageParser

    @Before
    fun setUp() {
        fitsParser = FitsImageParser()
    }

    @Test
    fun testAtmosphericSnrFilter_suppressesLowSnrNoise() {
        val width = 64
        val height = 64
        val pixels = FloatArray(width * height)

        val bgMedian = 500f
        val noiseAmp = 30f

        for (i in pixels.indices) {
            val pseudoNoise = ((i % 17) - 8).toFloat() / 8f * noiseAmp
            pixels[i] = bgMedian + pseudoNoise
        }

        for (dy in -3..3) {
            for (dx in -3..3) {
                val r2 = dx * dx + dy * dy
                if (r2 <= 9) {
                    val idx = (32 + dy) * width + (32 + dx)
                    pixels[idx] = bgMedian + (2000f / (1f + r2))
                }
            }
        }

        val filtered = fitsParser.applySnrFilterToBuffer(
            pixels = pixels,
            width = width,
            height = height,
            snrThreshold = 3.0f,
            gridSize = 32,
            clipCosmicRays = true
        )

        val starPeakRaw = pixels[32 * width + 32]
        val starPeakFiltered = filtered[32 * width + 32]
        assertEquals("Bright star peak must be preserved", starPeakRaw, starPeakFiltered, 1.0f)

        var rawVariance = 0.0
        var filteredVariance = 0.0
        val sampleCount = 100
        for (i in 0 until sampleCount) {
            rawVariance += (pixels[i] - bgMedian) * (pixels[i] - bgMedian)
            filteredVariance += (filtered[i] - bgMedian) * (filtered[i] - bgMedian)
        }

        assertTrue("Filtered background variance should be <= raw noise variance", filteredVariance <= rawVariance)
    }

    @Test
    fun testAtmosphericSnrFilter_clipsCosmicRays() {
        val width = 32
        val height = 32
        val pixels = FloatArray(width * height) { 200f }

        val spikeIdx = 16 * width + 16
        pixels[spikeIdx] = 50000f

        val filtered = fitsParser.applySnrFilterToBuffer(
            pixels = pixels,
            width = width,
            height = height,
            snrThreshold = 3.0f,
            clipCosmicRays = true
        )

        assertTrue("Cosmic ray spike must be significantly clipped", filtered[spikeIdx] < 2000f)
    }

    @Test
    fun testTicRechartsHtmlBuilders_renderHonestNoTransitStateWhenDepthZero() {
        val html167 = Tic167418703RechartsHtmlBuilder.buildHtml(Tic167418703ReportData.DEFAULT)
        assertFalse("SYN-543: HTML must not rely on external CDN <script> tags", html167.contains("<script src=\"http", ignoreCase = true))
        assertTrue("SYN-543: HTML should be self-contained offline HTML/SVG", html167.contains("<svg", ignoreCase = true) || html167.contains("document.createElementNS", ignoreCase = true))
        assertTrue("HTML should contain TIC 167418703", html167.contains("167418703"))
        assertTrue("HTML should report N/A for unmeasured transit depth", html167.contains("N/A"))

        val html141 = Tic141913165RechartsHtmlBuilder.buildHtml(Tic141913165ReportData.DEFAULT)
        assertFalse("SYN-543: HTML must not rely on external CDN <script> tags", html141.contains("<script src=\"http", ignoreCase = true))
        assertTrue("HTML should contain TIC 141913165", html141.contains("141913165"))
    }
}
