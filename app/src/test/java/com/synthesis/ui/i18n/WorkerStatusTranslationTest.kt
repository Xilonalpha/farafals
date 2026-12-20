package com.synthesis.ui.i18n

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkerStatusTranslationTest {
    @Test
    fun legacyWorkerPayloadIsTranslatedAfterSwitchAndPreservesProviderDiagnostics() {
        val previous = "Periodic: SUCCESS (+17 noi ținte reale) • Imediat: NETWORK_ERROR: Archive unreachable"
        val it = SynthesisTranslator.translate(previous, AppLanguage.ITALIAN)
        val de = SynthesisTranslator.translate(previous, AppLanguage.GERMAN)
        assertEquals(
            "Periodico: Sincronizzazione riuscita · nuovi obiettivi: 17 • Immediato: Errore di rete: Archivio non raggiungibile",
            it,
        )
        assertTrue(de.contains("neue Ziele: 17"))
        assertTrue(de.contains("Netzwerkfehler: Archiv nicht erreichbar"))
        assertFalse(de.contains("noi ținte"))
        assertEquals(
            "Sincronizzazione parziale (TAP: HTTP 503; VizieR: OK)",
            SynthesisTranslator.translate("DEGRADED (TAP: HTTP 503; VizieR: OK)", AppLanguage.ITALIAN),
        )
        assertEquals(
            "Standby · scheduled every 4 h",
            SynthesisTranslator.translate("STANDBY (Programat la 4h)", AppLanguage.ENGLISH),
        )
        assertEquals(
            "Analiză nereușită: HTTP 429",
            SynthesisTranslator.translate("FAILED: HTTP 429", AppLanguage.ROMANIAN),
        )
    }
}
