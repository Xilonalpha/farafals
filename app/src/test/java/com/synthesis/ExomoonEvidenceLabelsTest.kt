package com.synthesis

import com.synthesis.ui.i18n.AppLanguage
import com.synthesis.ui.i18n.SynthesisTranslator
import org.junit.Assert.*
import org.junit.Test

class ExomoonEvidenceLabelsTest {
    @Test fun anUnmeasuredPhaseIsNotRenderedAsAnObservationInAnySupportedLanguage() {
        val expected = mapOf(
            AppLanguage.ROMANIAN to "Nemăsurat",
            AppLanguage.ENGLISH to "Not measured",
            AppLanguage.ITALIAN to "Non misurato",
            AppLanguage.GERMAN to "Nicht gemessen",
        )
        expected.forEach { (lang, label) ->
            assertEquals(label, SynthesisTranslator.translate("Nemăsurat", lang))
        }
    }
}
