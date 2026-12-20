package com.synthesis.ui.i18n

import androidx.compose.runtime.Composable
import java.util.Locale

/** Translate the template before inserting measurements or provider identifiers. */
@Composable
internal fun localizedModuleFormat(template: String, vararg arguments: Any?): String =
    formatModuleTemplate(template, LocalAppLanguage.current, *arguments)

internal fun formatModuleTemplate(template: String, language: AppLanguage, vararg arguments: Any?): String =
    String.format(Locale.ROOT, SynthesisTranslator.translate(template, language, allowGlossaryFallback = false), *arguments)
