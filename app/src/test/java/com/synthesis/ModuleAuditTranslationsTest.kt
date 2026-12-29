package com.synthesis

import com.synthesis.ui.i18n.AppLanguage
import com.synthesis.ui.i18n.NeoModuleText
import com.synthesis.ui.i18n.SynthesisTranslator
import com.synthesis.ui.i18n.TranslationsModuleAudit
import com.synthesis.ui.i18n.formatModuleTemplate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModuleAuditTranslationsTest {
    private val languages = listOf(AppLanguage.ENGLISH, AppLanguage.ROMANIAN, AppLanguage.ITALIAN, AppLanguage.GERMAN)

    @Test
    fun newModuleRowsResolveInEachLanguageWithoutSemanticCollisions() {
        for (row in TranslationsModuleAudit.entries) {
            for (language in languages) {
                val expected = row.forLanguage(language)
                assertFalse(expected.isBlank())
                for (input in listOf(row.en, row.ro, row.it, row.de)) {
                    assertEquals(expected, SynthesisTranslator.translate(input, language, allowGlossaryFallback = false))
                }
            }
        }
        val addedAliases = TranslationsModuleAudit.entries.flatMap { listOf(it.en, it.ro, it.it, it.de) }
            .map { "Collision on '${it.trim().lowercase()}':" }
        assertFalse(SynthesisTranslator.detectSemanticCollisions().any { collision -> addedAliases.any { collision.startsWith(it) } })
    }

    @Test
    fun formattedResultsPreserveProviderAndMeasurementTokens() {
        assertEquals(
            "Rivelatori riportati: H1, L1",
            formatModuleTemplate("Published detectors: %1\$s", AppLanguage.ITALIAN, "H1, L1")
        )
        assertEquals(
            "H1 · 4096 Hz · GPS-Start 1126259447 · 131072 Abtastwerte",
            formatModuleTemplate("%1\$s · 4096 Hz · GPS start %2\$s · %3\$s samples",
                AppLanguage.GERMAN, "H1", 1126259447, 131072)
        )
        assertEquals(
            "Errori sul piano del cielo: 0.13, 1.21; asse 39.5°",
            formatModuleTemplate("Sky-plane errors: %1\$s, %2\$s; axis %3\$s°",
                AppLanguage.ITALIAN, "0.13", "1.21", "39.5")
        )
    }

    @Test
    fun neoScopeAndBothPublishedRiskShapesAreLocalizedWithoutRewritingValues() {
        val scope = "Pământ · următoarele 30 de zile · ≤ 0,05 au · 20 / 30 rezultate"
        val jpl = "IP cumulată 3.2e-8 · interval 2081-2100 · Palermo max. -2.7 · Torino max. N/A"
        val esa = "IP cumulată 4.1e-8 · interval 2081-2100 · IP max. 8.5e-9 (2081-01-02 03:04) · Palermo max. -2.9 · Torino N/A"
        assertEquals("Terra · prossimi 30 giorni · ≤ 0,05 au · 20 / 30 risultati", NeoModuleText.display(scope, AppLanguage.ITALIAN))
        assertEquals("ESA standard list · 12 objects", NeoModuleText.display("Lista ESA obișnuită · 12 obiecte", AppLanguage.ENGLISH))
        assertEquals(jpl, NeoModuleText.display(jpl, AppLanguage.ROMANIAN))
        assertEquals("IP cumulativa 3.2e-8 · intervallo 2081-2100 · Palermo max -2.7 · Torino max N/A", NeoModuleText.display(jpl, AppLanguage.ITALIAN))
        for (language in languages) {
            val text = NeoModuleText.display(esa, language)
            for (token in listOf("4.1e-8", "2081-2100", "8.5e-9", "(2081-01-02 03:04)", "-2.9", "N/A")) {
                assertTrue(text, token in text)
            }
        }
        val unfamiliar = "Published value example: 0.32 km/s · ESA NEOCC"
        assertEquals(unfamiliar, NeoModuleText.display(unfamiliar, AppLanguage.ITALIAN))
    }
}
