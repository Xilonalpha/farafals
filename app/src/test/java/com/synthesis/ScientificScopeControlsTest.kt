package com.synthesis

import com.synthesis.data.remote.api.ExoplanetArchiveApi
import com.synthesis.data.repository.exoplanet.PublicSpectralDatasetRegistry
import com.synthesis.domain.model.exoplanet.*
import com.synthesis.engine.exoplanet.BayesianUncertaintyEngine
import com.synthesis.engine.flight.ProtocolSchemaValidator
import com.synthesis.engine.xilon.RomanPointLens
import com.synthesis.service.AgencyReportProtocolService
import com.synthesis.service.PlanetarySpectralAnomalyService
import java.lang.reflect.Proxy
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class ScientificScopeControlsTest {
    @Test fun physicalPointLensMatchesClosedFormAndNeverDimsTheSource() {
        for (u in listOf(0.01,0.2,0.99,1.0,1.01,2.0,10.0,100.0)) {
            val expected = (u*u+2)/(u*sqrt(u*u+4))
            assertEquals(expected, RomanPointLens.magnification(u), max(1e-14, expected*2e-15))
            assertEquals(expected-1, exp(PointLensMagnification.logExcess(u)), maxOf(1e-14, expected * 2e-15))
        }
        var previous = Double.POSITIVE_INFINITY
        for (i in 0..1600) {
            val current = RomanPointLens.magnification(10.0.pow(-1.0+i/200.0))
            assertTrue(current in 1.0..previous)
            previous = current
        }
        assertEquals(1.0,RomanPointLens.magnification(Double.MAX_VALUE),0.0)
        assertThrows(IllegalArgumentException::class.java) { RomanPointLens.magnification(0.0) }
    }

    @Test fun illustrativeTemplateHasFiniteCentralPeakEvenAtSubnormalWidth() {
        val template = StellarLightCurveTemplate("gravitational_microlensing_paczynski","fixture",
            StellarTemplateCategory.GRAVITATIONAL_MICROLENSING,"","","","",emptyList(),"","","","")
        val numbers = template.generateCurve(5,10000.0,Double.MIN_VALUE,paczynskiU0=0.3)
            .map { it.normalizedFlux }
        assertEquals(listOf(1.0,1.0,1.01,1.0,1.0),numbers)
    }

    @Test fun incompatibleRegistryInputsNeverProduceAnomalyScores() {
        val api = Proxy.newProxyInstance(ExoplanetArchiveApi::class.java.classLoader,
            arrayOf(ExoplanetArchiveApi::class.java)) { _,_,_ -> error("offline unit fixture") } as ExoplanetArchiveApi
        val registry = PublicSpectralDatasetRegistry()
        val service = PlanetarySpectralAnomalyService(registry,api)
        val a = SpectralDataPoint(3.0,10000.0,30.0,100.0)
        val b = a.copy(wavelengthMicrons=3.1)
        // Explicit fixture markers exercise the branch intended for future verified tables.
        val reference = registry.findBenchmarkById("wasp39b_jwst_ers")!!.copy(
            primaryTableVerified = true, spectrumPoints = listOf(a,b))
        val observation = RetrievedPlanetarySpectrum("test","WASP-39 b",hostStar="WASP-39",
            spectralPoints = listOf(a,b), dataOrigin = SpectralDataOrigin.OBSERVATION,
            observableType = SpectralObservableType.TRANSMISSION_DEPTH_PPM, provenanceSource = "test fixture")
        assertTrue(service.compareAgainstBenchmark(observation,reference).comparisonPerformed)
        val refused = listOf(
            observation.copy(targetName="Different b"),
            observation.copy(observableType=SpectralObservableType.EMISSION_CONTRAST_PPM),
            observation.copy(observableType=SpectralObservableType.UNKNOWN),
            observation.copy(observableUnit="percent"),
            observation.copy(spectralPoints=listOf(a.copy(resolutionR=2000.0),b)),
            observation.copy(spectralPoints=listOf(a.copy(wavelengthMicrons=2.98))),
            observation.copy(spectralPoints=listOf(a,a)))
        for (case in refused) {
            val result = service.compareAgainstBenchmark(case,reference)
            assertFalse(result.comparisonPerformed)
            assertNull(result.reducedChiSquaredNullable)
            assertNull(result.maxDeviationSigmaNullable)
            assertNull(result.noveltyIndexPercentNullable)
            assertTrue(result.identifiedAnomalies.isEmpty())
        }
        assertFalse(service.compareAgainstPublicRegistry(observation).comparisonPerformed)
    }

    private val service = AgencyReportProtocolService(BayesianUncertaintyEngine())
    private fun report(epoch:Double, iso:String?=null, observatory:String?=null) =
        service.generateVoEventXml("test b","test",42.0,-32.0,epoch,2.0,500.0,4.0,2.0,
            observationTimeIso=iso, observatoryLocationId=observatory)

    @Test fun bjdAndUnknownTimestampNeverBecomeUtcIsoTime() {
        val bjd = report(2460500.5)
        assertTrue(bjd.contains("2460500.50000000"))
        assertTrue(bjd.contains("UNAVAILABLE_WITH_OBSERVATORY_PROVENANCE"))
        assertFalse(bjd.contains("ISOTime"))
        val unknown = report(Double.NaN)
        assertFalse(unknown.contains("TransitEpochBjd"))
        assertTrue(ProtocolSchemaValidator.validateIvoaVoEventXml(unknown).valid)
        assertFalse(report(0.0, "2024-01-03T11:50:00Z").contains("ISOTime"))
        assertThrows(IllegalArgumentException::class.java) { report(0.0,"2024-01-03T11:50:00","Test Observatory") }
    }

    @Test fun explicitlyTimedObservatoryUsesUtcTopocentricCoordinates() {
        val xml = report(Double.NaN,"2024-01-03T12:50:00+01:00","Test & Observatory")
        assertTrue(xml.contains("<ISOTime>2024-01-03T11:50:00Z</ISOTime>"))
        assertTrue(xml.contains("UTC-ICRS-TOPO"))
        assertTrue(xml.contains("id=\"Test &amp; Observatory\""))
        assertTrue(ProtocolSchemaValidator.validateIvoaVoEventXml(xml).valid)
        assertFalse(ProtocolSchemaValidator.validateIvoaVoEventXml(
            xml.replace("2024-01-03T11:50:00Z","UNKNOWN_OBSERVATION_TIME")).valid)
    }
}
