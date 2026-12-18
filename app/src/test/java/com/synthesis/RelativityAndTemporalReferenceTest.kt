package com.synthesis

import com.synthesis.domain.model.cosmology.BlackHoleTarget
import com.synthesis.domain.model.CorrelationType
import com.synthesis.domain.model.Measurement
import com.synthesis.domain.model.Observation
import com.synthesis.domain.model.ObservationType
import com.synthesis.engine.correlation.CorrelationEngine
import com.synthesis.engine.normalizer.DataNormalizer
import com.synthesis.domain.model.cosmology.ShadowDistanceKind
import com.synthesis.engine.cosmology.BlackHoleRelativityEngine
import com.synthesis.engine.discovery.uniformWindowPairFraction
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sqrt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RelativityAndTemporalReferenceTest {
    private val engine = BlackHoleRelativityEngine()

    @Test fun angularSizeRequiresAngularDiameterDistance() {
        val ordinary = BlackHoleTarget(massSolar = 1.0, distanceMpc = 1.0, spinParameterAStar = 0.0)
        val local = engine.computeRelativisticProfile(ordinary)
        val far = engine.computeRelativisticProfile(ordinary.copy(distanceMpc = 2.0))
        val luminosityOnly = engine.computeRelativisticProfile(ordinary.copy(distanceKind = ShadowDistanceKind.LUMINOSITY))
        assertEquals(local.shadowDiameterMicroArcsec!! / 2.0, far.shadowDiameterMicroArcsec!!, 1e-14)
        val nominalSolarGm = 1.3271244e20
        val speedOfLight = 299792458.0
        val megaParsecMeters = 1e6 * 648000.0 / Math.PI * 149597870700.0
        val expected = 2.0 * sqrt(27.0) * nominalSolarGm / speedOfLight.pow(2) / megaParsecMeters *
            648000.0 / Math.PI * 1e6
        assertEquals(expected, local.shadowDiameterMicroArcsec!!, 1e-13)
        assertNull(luminosityOnly.shadowDiameterMicroArcsec)
        assertEquals(local.iscoRadiusKm, luminosityOnly.iscoRadiusKm, 0.0)
        val gw = engine.computeRelativisticProfile(engine.getBenchmarkBlackHoles().single { it.id == "gw150914" })
        assertNull(gw.shadowDiameterMicroArcsec)
        assertTrue(gw.gwMergerScenarioNote.contains("cadrul sursei"))
    }

    @Test fun kerrRadiiAgreeWithIndependentOrbitPolynomialRoots() {
        for (a in listOf(-0.999, -0.75, -0.2, 0.0, 0.2, 0.75, 0.999)) {
            val p = engine.computeRelativisticProfile(BlackHoleTarget(massSolar = 2.2, spinParameterAStar = a))
            val rg = p.schwarzschildRadiusKm / 2.0
            val iscoR = root(1.0, 3.0) { x -> x.pow(4) - 6.0*x*x + 8.0*a*x - 3.0*a*a }.pow(2)
            val photonR = root(1.0, 2.0) { x -> x.pow(3) - 3.0*x + 2.0*a }.pow(2)
            assertEquals(iscoR, p.iscoRadiusKm / rg, 1e-10)
            assertEquals(photonR, p.photonSphereRadiusKm / rg, 1e-10)
            assertTrue(p.eventHorizonRadiusKm < p.photonSphereRadiusKm && p.photonSphereRadiusKm < p.iscoRadiusKm)
            assertTrue(p.iscoVelocityFractionC in 0.0..1.0)
        }
    }

    @Test fun uniformTimeWindowAgreesWithIndependentAreaBounds() {
        val n = 400
        for (halfWidth in listOf(1, 25, 100, 200, 300, 399)) {
            var inside = 0
            var touchingInterior = 0
            for (i in 0 until n) for (j in 0 until n) {
                val separation = abs(i - j)
                // Each square has area 1/n^2. Its diagonal extremes bound minimum/maximum separation.
                if (separation + 1 <= halfWidth) inside++
                if (separation - 1 < halfWidth) touchingInterior++
            }
            val exact = uniformWindowPairFraction(n.toLong(), halfWidth.toLong())
            assertTrue(exact >= inside.toDouble() / (n*n))
            assertTrue(exact <= touchingInterior.toDouble() / (n*n))
        }
        assertEquals(0.75, uniformWindowPairFraction(14, 7), 1e-14)
        assertEquals(0.0, uniformWindowPairFraction(14, 0), 0.0)
        assertEquals(1.0, uniformWindowPairFraction(14, 20), 0.0)
    }

    @Test fun temporalCorrelationUsesTheSameExactDescriptiveReference() {
        val day = 86_400_000L
        fun event(source: String, id: Int, elapsedDays: Long) = Observation(
            id = "$source$id", investigationId = "controlled", sourceId = source, sourceName = source,
            entity = "target-$source", timestamp = (10L + elapsedDays) * day, location = null,
            measurement = Measurement(1.0, "test unit"), rawData = "", normalizedData = "",
            uncertainty = 1.0f, observationType = ObservationType.ASTRONOMICAL
        )
        val eventsA = listOf(event("A", 0, 0), event("A", 1, 6)) + (2..21).map { event("A", it, 3) }
        val eventsB = (0..2).map { event("B", it, 3) }
        val row = CorrelationEngine(DataNormalizer()).correlate(eventsA + eventsB, "controlled")
            .single { it.correlationType == CorrelationType.TEMPORAL }
        assertEquals((60.0 / 66.0 - 0.75) / 0.25, row.strength.toDouble(), 1e-6)
        assertTrue(row.description.contains("75.0%"))
        assertTrue(!row.causalityEstablished)
    }

    private fun root(low: Double, high: Double, f: (Double) -> Double): Double {
        var l = low
        var h = high
        repeat(64) {
            val m = (l + h) / 2.0
            if (f(m) > 0) h = m else l = m
        }
        return (l + h) / 2.0
    }
}
