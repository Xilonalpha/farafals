package com.synthesis

import com.synthesis.engine.xilon.TessPixelAudit
import org.junit.Assert.*
import org.junit.Test

class TessPixelControlTest {
    @Test
    fun unequalSamplesCancelLinearDriftWithoutHidingADip() {
        val pre = -2.7
        val inside = 0.7
        val post = 1.8
        fun linear(t: Double) = 17 + 3 * t
        val w = requireNotNull(TessPixelAudit.postReferenceWeight(pre, inside, post))
        val bracket = (1 - w) * linear(pre) + w * linear(post)
        assertEquals(0.0, bracket - linear(inside), 1e-12)
        assertEquals(2.0, bracket - (linear(inside) - 2), 1e-12)
        assertTrue(kotlin.math.abs((linear(pre) + linear(post)) / 2 - linear(inside)) > 1)
        assertNull(TessPixelAudit.postReferenceWeight(pre, post, post))
        assertNull(TessPixelAudit.postReferenceWeight(Double.NaN, inside, post))
        assertNull(TessPixelAudit.postReferenceWeight(2.0, 0.0, -2.0))
    }

    @Test
    fun fullControlFootprintMustNotOverlapAnyTransitFootprint() {
        assertEquals(0.25, requireNotNull(TessPixelAudit.separateControlPhase(0.04)), 0.0)
        assertEquals(0.5, requireNotNull(TessPixelAudit.separateControlPhase(0.06)), 0.0)
        assertNull(TessPixelAudit.separateControlPhase(1.0 / 12))
        assertNull(TessPixelAudit.separateControlPhase(0.09))
        assertNull(TessPixelAudit.separateControlPhase(Double.NaN))
        val h = 0.06
        val control = requireNotNull(TessPixelAudit.separateControlPhase(h))
        assertTrue(control - 3 * h > 3 * h)
        assertTrue(control + 3 * h < 1 - 3 * h)
    }

    @Test
    fun fitsPaddingDoesNotOverflowAtLargeStreamingRowCounts() {
        for (n in listOf(1, 60_001, 150_000, Int.MAX_VALUE)) {
            val padding = TessPixelAudit.pixelTablePadding(n)
            assertTrue(padding in 0 until 2880)
            assertEquals(0L, (n.toLong() * 2448 + padding) % 2880)
        }
    }

    @Test
    fun localizationNeverUsesPixelsWithIncompleteFiniteSupport() {
        val images = (9..12).map { v ->
            DoubleArray(121) { i -> when {
                i in 59..61 -> v.toDouble()
                i == 0 && v == 9 -> Double.NaN
                i == 0 -> 1000.0 + v
                else -> Double.NaN
            } }
        }
        assertEquals(0.0, requireNotNull(TessPixelAudit.offset(images, 6.0, 6.0)), 1e-10)
    }
}
