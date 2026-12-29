package com.synthesis

import com.synthesis.data.repository.exoplanet.AtmosphereDecoderCatalog
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class AtmosphereDecoderCatalogTest {
    private fun pinned(): ByteArray {
        val path = "src/main/assets/" + AtmosphereDecoderCatalog.asset
        return listOf(File(path), File("app", path)).first { it.isFile }.readBytes()
    }

    @Test fun publishedNirissCountsModelAndObservationAreDistinct() {
        val rows = AtmosphereDecoderCatalog.readPinned(pinned())
        assertEquals(327, rows.size)
        assertEquals(263, rows.count { it.order == 1 })
        assertEquals(64, rows.count { it.order == 2 })
        val first = rows.first()
        assertEquals(0.8754282110649052, first.wavelengthMicrons, 1e-14)
        assertEquals(21245.742202746, first.observationPpm, 1e-9)
        assertEquals(70.32235303642165, first.observationErrorPpm, 1e-10)
        assertEquals(20986.23193413, first.referencePpm, 1e-8)
        assertEquals(259.510268616, first.residualPpm, 1e-8)
        assertEquals(20897.24919312, first.withoutWaterPpm, 1e-8)
        assertEquals(20986.22846174, first.withoutCarbonDioxidePpm, 1e-8)
    }

    @Test fun rejectsTruncatedOrSubstitutedBytes() {
        val correct = pinned()
        for (invalid in listOf(correct.copyOf(correct.size - 1), correct.copyOf().apply { set(0, 0) })) {
            assertThrows(IllegalArgumentException::class.java) {
                AtmosphereDecoderCatalog.readPinned(invalid)
            }
        }
    }
}