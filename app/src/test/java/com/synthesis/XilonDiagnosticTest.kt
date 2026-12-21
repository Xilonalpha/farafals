package com.synthesis

import com.synthesis.data.repository.xilon.XilonDiagnostic
import com.synthesis.data.repository.xilon.XilonStage
import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.CancellationException
import org.junit.Assert.*
import org.junit.Test

class XilonDiagnosticTest {
    @Test fun stageAndCategoryNeverCopyMessageOrCause() {
        val privateText = "https://example.test?token=SECRET&tic=12345678"
        val error = SocketTimeoutException(privateText).apply {
            initCause(IOException(privateText))
        }
        assertEquals("XILON_NASA_CONFIRMED_NETWORK_TIMEOUT",
            XilonDiagnostic.code(XilonStage.NASA_CONFIRMED, error))
        assertEquals("XILON_BROWSE_UNEXPECTED",
            XilonDiagnostic.code(XilonStage.BROWSE, object : Exception(privateText) {}))
    }

    @Test fun cancellationRemainsCancellation() {
        val cancel = CancellationException("private context")
        val thrown = assertThrows(CancellationException::class.java) {
            XilonDiagnostic.code(XilonStage.BROWSE, cancel)
        }
        assertSame(cancel, thrown)
    }
}
