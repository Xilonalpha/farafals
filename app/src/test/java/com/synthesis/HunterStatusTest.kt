package com.synthesis

import com.synthesis.service.worker.HunterStatus
import com.synthesis.service.worker.HunterStatus.Kind
import org.junit.Assert.assertEquals
import org.junit.Test

class HunterStatusTest {
    @Test fun persistedStatusesRoundTripWithoutDisplayText() {
        for (kind in Kind.entries) {
            val status = HunterStatus(kind, List(kind.arity) { 123L + it })
            assertEquals(status, HunterStatus.decode(status.encode()))
        }
    }

    @Test fun romanianInstallationReceiptsKeepTheirActualArguments() {
        assertEquals(HunterStatus.of(Kind.INDEX, 97, 98), HunterStatus.decode("INDEX MAST • sectoarele 97, 98"))
        assertEquals(HunterStatus.of(Kind.ANALYZING, 25155310), HunterStatus.decode("ANALIZĂ FITS • TIC 25155310"))
        assertEquals(HunterStatus.of(Kind.FITS_GONE, 404),
            HunterStatus.decode("FITS RESPINS • Produsul FITS enumerat nu mai este disponibil (HTTP 404)"))
        assertEquals(HunterStatus.of(Kind.B_CONTROL_ALERT), HunterStatus.decode("B • repetarea nu trece verificarea fixă: CONTROL_ALERT"))
        assertEquals(HunterStatus.of(Kind.REVIEW_SAVED), HunterStatus.decode("Semnal repetat, salvat pentru verificare manuală"))
        assertEquals(HunterStatus.of(Kind.IDLE), HunterStatus.decode(null))
    }

    @Test fun malformedOrUnknownStatusNeverLeaksRawText() {
        for (stored in listOf("hunter1|INDEX|97", "hunter1|ANALYZING|0", "hunter1|FITS_GONE|șir",
            "hunter1|MISSING", "hunter1|", "ANALIZĂ FITS • TIC 111111111111111111111111", "raw exception message")) {
            assertEquals(stored, HunterStatus.of(Kind.UNKNOWN), HunterStatus.decode(stored))
        }
        assertEquals(HunterStatus.of(Kind.B_OTHER), HunterStatus.repeatFailure("ENGINE_FUTURE_CODE"))
    }
}
