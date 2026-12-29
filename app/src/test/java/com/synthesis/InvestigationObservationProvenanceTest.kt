package com.synthesis

import com.synthesis.data.local.entity.AnomalyEntity
import com.synthesis.data.local.entity.ObservationEntity
import com.synthesis.data.local.mapper.toDomain
import com.synthesis.data.local.mapper.toEntity
import com.synthesis.domain.model.AnomalySeverity
import com.synthesis.domain.model.ObservationTimeRole
import com.synthesis.engine.normalizer.DataNormalizer
import org.junit.Assert.*
import org.junit.Test

class InvestigationObservationProvenanceTest {
    private val ts = 1_767_225_600_000L
    private fun legacy() = ObservationEntity(
        id = "synthetic-legacy", investigationId = "test", sourceId = "gaia", sourceName = "fixture",
        entity = "test target", timestamp = ts, latitude = 12.0, longitude = 80.0, altitude = null,
        value = 2.0, unit = "ppm", expectedValue = null, deviation = null, rawData = "{}",
        normalizedData = "[ICRS] dossier text [FETCHED_AT_MS=1767225600100]", uncertainty = 0f,
        observationType = "ASTRONOMICAL",
    )

    @Test fun legacyNumericTimeAndTextDoNotCertifyScientificMetadata() {
        val domain = legacy().toDomain()
        assertEquals(ts, domain.timestamp)
        assertFalse(domain.timestampIsEventTime)
        assertEquals(ObservationTimeRole.UNKNOWN, domain.timeRole)
        assertEquals("UNKNOWN", domain.location?.coordinateFrame)
        assertFalse(domain.uncertaintyKnown)
        assertTrue(domain.uncertainty.isNaN())
        assertNull(DataNormalizer().normalize(domain).fetchedAtMs)
        assertNull(domain.toEntity().reportedUncertainty)
    }

    @Test fun explicitMetadataRoundTripsAndModelValidityIsNotAnObservation() {
        val stored = legacy().copy(timeRole = "OBSERVED_EVENT", coordinateFrame = "ICRS",
            reportedUncertainty = 0.125f, retrievedAtMs = ts + 500)
        val domain = stored.toDomain()
        assertTrue(domain.timestampIsEventTime)
        assertEquals("ICRS", domain.location?.coordinateFrame)
        assertEquals(0.125f, domain.uncertainty, 0f)
        assertEquals(ts + 500, domain.fetchedAtMs)
        val reread = domain.toEntity().toDomain()
        assertEquals(domain, reread)
        val forecast = stored.copy(timeRole = "MODEL_VALIDITY", coordinateFrame = "WGS84").toDomain()
        assertEquals(ObservationTimeRole.MODEL_VALIDITY, forecast.timeRole)
        assertFalse(forecast.timestampIsEventTime)
        assertEquals("WGS84", forecast.location?.coordinateFrame)
        assertFalse(stored.copy(timestamp = 0).toDomain().timestampIsEventTime)
        assertEquals("UNKNOWN", stored.copy(latitude = 193.0).toDomain().location?.coordinateFrame)
    }

    @Test fun unknownSeverityIsNotClassifiedAsMedium() {
        val row = AnomalyEntity("a", "inv", "obs", 1.0, 2.0, 1.0, 100.0, 5f, "[]", "NOT_PROVIDED")
        assertEquals(AnomalySeverity.UNKNOWN, row.toDomain().severity)
        assertEquals("UNKNOWN", row.toDomain().toEntity().severity)
    }
}
