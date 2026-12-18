package com.synthesis

import com.synthesis.domain.model.*
import com.synthesis.engine.anomaly.AnomalyDetector
import com.synthesis.engine.correlation.CorrelationEngine
import com.synthesis.engine.discovery.DiscoveryEngine
import com.synthesis.engine.hypothesis.HypothesisEngine
import com.synthesis.engine.normalizer.DataNormalizer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit

class MultiDomainInvestigationTest {

    @Test
    fun testMultiDomainInvestigationPipeline() = runBlocking {
        val now = System.currentTimeMillis()
        val dayMs = TimeUnit.DAYS.toMillis(1)

        val latCenter = 37.7749
        val lonCenter = -122.4194

        val observations = mutableListOf<Observation>()

        // Domain 1: USGS Earthquakes (9 baseline events + 1 strong 6.9 Mw mainshock -> >2.6 sigma)
        val usgsEvents = listOf(
            Triple(now - 9 * dayMs, 4.1, "Offshore Northern California - Baseline 1"),
            Triple(now - 8 * dayMs, 4.3, "Offshore Northern California - Baseline 2"),
            Triple(now - 7 * dayMs, 4.2, "Offshore Northern California - Baseline 3"),
            Triple(now - 6 * dayMs, 4.4, "Offshore Northern California - Swarm A"),
            Triple(now - 5 * dayMs, 4.3, "Offshore Northern California - Swarm B"),
            Triple(now - 4 * dayMs, 4.5, "Offshore Northern California - Foreshock"),
            Triple(now - 3 * dayMs, 4.2, "Offshore Northern California - Pre-main"),
            Triple(now - 2 * dayMs, 6.9, "Offshore Northern California - Mainshock"),
            Triple(now - 1 * dayMs, 4.3, "Offshore Northern California - Aftershock 1"),
            Triple(now, 4.1, "Offshore Northern California - Aftershock 2")
        )
        usgsEvents.forEachIndexed { idx, (time, mag, place) ->
            observations.add(
                Observation(
                    id = "usgs_test_$idx",
                    investigationId = "inv_seismic_meteo_2026",
                    sourceId = "usgs",
                    sourceName = "USGS Earthquake Catalog",
                    entity = "Northern California regional earthquake magnitude",
                    timestamp = time,
                    timestampIsEventTime = true,
                    location = GeoLocation(latitude = latCenter + (idx * 0.03), longitude = lonCenter - (idx * 0.02), altitude = 12.0),
                    measurement = Measurement(value = mag, unit = "Mw", expectedValue = 4.3, deviation = mag - 4.3),
                    rawData = "mag=$mag,place=$place",
                    normalizedData = "location:$place,mag:$mag",
                    uncertainty = 0.08f,
                    observationType = ObservationType.GEOLOGICAL
                )
            )
        }

        // Domain 2: NASA POWER Surface Pressure (kPa) with pronounced storm depression
        val nasaPowerData = listOf(
            Triple(now - 9 * dayMs, 101.4, "PS"),
            Triple(now - 8 * dayMs, 101.3, "PS"),
            Triple(now - 7 * dayMs, 101.5, "PS"),
            Triple(now - 6 * dayMs, 101.2, "PS"),
            Triple(now - 5 * dayMs, 101.4, "PS"),
            Triple(now - 4 * dayMs, 101.1, "PS"),
            Triple(now - 3 * dayMs, 95.8, "PS"),
            Triple(now - 2 * dayMs, 101.0, "PS"),
            Triple(now - 1 * dayMs, 101.3, "PS"),
            Triple(now, 101.4, "PS")
        )
        nasaPowerData.forEachIndexed { idx, (time, value, param) ->
            observations.add(
                Observation(
                    id = "nasapower_test_$idx",
                    investigationId = "inv_seismic_meteo_2026",
                    sourceId = "nasa_power",
                    sourceName = "NASA POWER Earth Science",
                    entity = "Surface Pressure ($param)",
                    timestamp = time,
                    timestampIsEventTime = true,
                    location = GeoLocation(latitude = latCenter, longitude = lonCenter),
                    measurement = Measurement(value = value, unit = "kPa", expectedValue = 101.3, deviation = value - 101.3),
                    rawData = "param=$param,val=$value",
                    normalizedData = "surface_pressure:$value",
                    uncertainty = 0.02f,
                    observationType = ObservationType.ATMOSPHERIC
                )
            )
        }

        // Domain 3: Open-Meteo 2m Air Temperature
        val meteoData = listOf(
            Triple(now - 6 * dayMs, 16.2, "2m Air Temp"),
            Triple(now - 5 * dayMs, 16.8, "2m Air Temp"),
            Triple(now - 4 * dayMs, 16.5, "2m Air Temp"),
            Triple(now - 3 * dayMs, 26.8, "2m Air Temp"),
            Triple(now - 2 * dayMs, 16.9, "2m Air Temp"),
            Triple(now - 1 * dayMs, 16.4, "2m Air Temp"),
            Triple(now, 16.1, "2m Air Temp")
        )
        meteoData.forEachIndexed { idx, (time, temp, entity) ->
            observations.add(
                Observation(
                    id = "openmeteo_test_$idx",
                    investigationId = "inv_seismic_meteo_2026",
                    sourceId = "open_meteo",
                    sourceName = "Open-Meteo ERA5 Reanalysis",
                    entity = entity,
                    timestamp = time,
                    timestampIsEventTime = true,
                    location = GeoLocation(latitude = latCenter, longitude = lonCenter),
                    measurement = Measurement(value = temp, unit = "°C", expectedValue = 16.5, deviation = temp - 16.5),
                    rawData = "temp=$temp",
                    normalizedData = "temp:$temp",
                    uncertainty = 0.1f,
                    observationType = ObservationType.ATMOSPHERIC
                )
            )
        }

        val normalizer = DataNormalizer()
        val anomalyDetector = AnomalyDetector()
        val anomalies = anomalyDetector.detectAnomalies(observations)
        assertTrue("Pipeline should identify outlier anomalies >= 2.0 sigma", anomalies.isNotEmpty())
        assertTrue("All anomaly scores must be within [10, 100]", anomalies.all { it.anomalyScore in 10.0..100.0 })

        val correlationEngine = CorrelationEngine(normalizer)
        val correlations = correlationEngine.findCorrelations(observations)
        assertTrue("Cross-domain correlations should be found", correlations.isNotEmpty())
        assertTrue("Correlations must preserve investigation identity", correlations.all { it.investigationId == "inv_seismic_meteo_2026" })
        assertTrue("Correlation is not causation", correlations.none { it.causalityEstablished })

        val hypothesisEngine = HypothesisEngine()
        val hypotheses = hypothesisEngine.generateHypotheses(observations, anomalies, correlations)
        assertTrue("Hypotheses must be generated", hypotheses.isNotEmpty())
        assertTrue("Hypothesis confidences must be within [0, 100]", hypotheses.all { it.confidence in 0f..100f })

        val discoveryEngine = DiscoveryEngine()
        val discoveries = discoveryEngine.generateDiscoveries("inv_seismic_meteo_2026", observations)
        assertTrue("Descriptive outliers must produce exploratory screening records", discoveries.isNotEmpty())
        assertTrue("No fabricated USD valuations allowed", discoveries.all { it.estimatedValueUsd == 0.0 })
        assertTrue("No fabricated patentability scores allowed", discoveries.all { it.patentabilityScore == 0.0f })
    }

    @Test
    fun testNegativeControlDistantEpochsAndIncompatibleUnitsNoSpuriousCoincidence() = runBlocking {
        // SYN-285 / SYN-054: Two flat series separated by 5 years with incompatible units & missing event times
        val base2020 = 1577836800000L // 2020-01-01
        val base2025 = 1735689600000L // 2025-01-01
        val dayMs = TimeUnit.DAYS.toMillis(1)

        val obsA = (0 until 6).map { i ->
            Observation(
                id = "neg_a_$i",
                investigationId = "inv_negative_control",
                sourceId = "src_seismic",
                sourceName = "Seismic Catalog",
                entity = "Region A",
                timestamp = base2020 + i * dayMs,
                location = null,
                measurement = Measurement(value = 4.0, unit = "Mw"),
                rawData = "4.0",
                normalizedData = "4.0",
                uncertainty = 0.1f,
                observationType = ObservationType.GEOLOGICAL,
                timestampIsEventTime = true
            )
        }
        val obsB = (0 until 6).map { i ->
            Observation(
                id = "neg_b_$i",
                investigationId = "inv_negative_control",
                sourceId = "src_exoplanet",
                sourceName = "Exoplanet Catalog",
                entity = "Star B",
                timestamp = base2025 + i * dayMs,
                location = null,
                measurement = Measurement(value = 1200.0, unit = "ppm"),
                rawData = "1200",
                normalizedData = "1200",
                uncertainty = 10.0f,
                observationType = ObservationType.ASTRONOMICAL,
                timestampIsEventTime = true
            )
        }

        val allObs = obsA + obsB
        val anomalyDetector = AnomalyDetector()
        val anomalies = anomalyDetector.detectAnomalies(allObs)
        assertTrue("Constant baseline series must yield 0 anomalies", anomalies.isEmpty())

        val correlationEngine = CorrelationEngine(DataNormalizer())
        val correlations = correlationEngine.findCorrelations(allObs)
        assertTrue(
            "Series 5 years apart with constant values and no spatial overlap must yield 0 temporal/spatial correlations (got ${correlations.size})",
            correlations.isEmpty()
        )
    }
}
