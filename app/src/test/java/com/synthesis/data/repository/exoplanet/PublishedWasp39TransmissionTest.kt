package com.synthesis.data.repository.exoplanet

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class PublishedWasp39TransmissionTest {
    @Test fun archivedPointTableHasValidUnitsUncertaintiesAndTraceableCsv() {
        val path = "src/main/assets/" + PublishedWasp39Transmission.asset
        val file = listOf(File(path), File("app/$path"), File("sint-advanced-root/app/$path")).first { it.isFile }
        val bytes = file.readBytes()
        val rows = PublishedWasp39Transmission.readPinned(bytes)
        assertEquals(344, rows.size)
        assertEquals(2.76293, rows.first().wavelengthMicrons, 1e-10)
        assertEquals(5.16907, rows.last().wavelengthMicrons, 1e-10)
        assertEquals(22255.7, rows.first().depthPpm, 1e-8)
        assertEquals(306.5, rows.first().errorUpperPpm, 1e-8)
        assertEquals(306.5, rows.first().errorLowerPpm, 1e-8)
        assertTrue(PublishedWasp39Transmission.toCsv(rows).contains(PublishedWasp39Transmission.sourceBibcode))
        assertThrows(IllegalArgumentException::class.java) {
            PublishedWasp39Transmission.readPinned(bytes.copyOf(bytes.size - 1))
        }
    }
}
