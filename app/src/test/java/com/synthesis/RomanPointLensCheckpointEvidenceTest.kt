package com.synthesis

import com.synthesis.engine.xilon.RomanPointLens
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.math.hypot
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RomanPointLensCheckpointEvidenceTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun structurallyValidRecordWithInconsistentModelMustBeRecomputed() {
        val points = List(48) { i ->
            val t = 100.0 + i / 3.0
            RomanPointLens.Sample(t, 0.8 * RomanPointLens.magnification(hypot(0.3, (t - 107.5) / 2.0)) + 0.2, 0.02)
        }
        val state = folder.newFile()
        val fit = requireNotNull(RomanPointLens.fit(points, 1.0, 4.0, state))
        val correct = state.readBytes()
        // Construct an internally well-framed numerical regression fixture;
        // the saved source-flux coefficient disagrees with refitting the trial.
        val syntheticRecord = correct.copyOfRange(0, correct.size - 32)
        val coefficientOffset = 32 + 4 + 4 + 1 + 8 * 3
        ByteBuffer.wrap(syntheticRecord).putDouble(coefficientOffset, fit.source * 1.01)
        state.writeBytes(syntheticRecord + MessageDigest.getInstance("SHA-256").digest(syntheticRecord))
        assertEquals(fit, RomanPointLens.fit(points, 1.0, 4.0, state))
        assertArrayEquals(correct, state.readBytes())
    }
}
