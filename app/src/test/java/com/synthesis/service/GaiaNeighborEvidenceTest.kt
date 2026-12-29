package com.synthesis.service

import com.synthesis.engine.xilon.GaiaNeighborStar
import org.junit.Assert.*
import org.junit.Test

class GaiaNeighborEvidenceTest {
    @Test fun allOverflowRowsAppearInOrderWithoutTruncatedIdentifiers() {
        val records = (1..200).map { i ->
            GaiaNeighborStar(
                sourceId = "diagnostic-long-source-identifier-$i",
                raDeg = 0.0, decDeg = 0.0, deltaRaArcsec = 0.0, deltaDecArcsec = 0.0,
                separationArcsec = 1.0, gMag = 10.0, deltaGMag = 0.0, fluxRatio = 1.0,
                ruwe = null, parallaxMas = null, teffK = null, isTargetStar = false, gaiaRelease = "DR3"
            )
        }
        for (preview in listOf(0, 3, 16, 199, 200)) {
            val lines = gaiaNeighborContinuation(records, preview).toList()
            if (preview == 200) assertTrue(lines.isEmpty())
            else {
                assertEquals(1 + 2 * (200 - preview), lines.size)
                assertEquals(records.drop(preview).map { "DR3:${it.sourceId}" },
                    lines.drop(1).filterIndexed { i, _ -> i % 2 == 0 }.map { it.split(" | ")[1] })
            }
        }
    }
}
