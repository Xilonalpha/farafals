package com.synthesis.ui.i18n

/**
 * Render only known, app-generated NEO presentation text. Never change the captured payload
 * or its export. An unfamiliar string is shown unchanged rather than guessed or hidden.
 */
internal object NeoModuleText {
    private val known = listOf(
        Regex("""Pământ · următoarele 30 de zile · ≤ 0,05 au · (\d+(?: / \d+)?) rezultate""") to
            "Earth · next 30 days · ≤ 0.05 au · %1\$s results",
        Regex("""Soluții de impact virtuale publicate de JPL · (\d+) obiecte""") to
            "Virtual impact solutions published by JPL · %1\$s objects",
        Regex("""Lista ESA obișnuită · (\d+) obiecte""") to "ESA standard list · %1\$s objects",
        Regex("""Apropieri viitoare publicate de ESA · (\d+) intrări""") to
            "Upcoming close approaches published by ESA · %1\$s entries",
        Regex("""IP cumulată ([^·]+) · interval ([^·]+) · Palermo max\. ([^·]+) · Torino max\. ([^·]+)""") to
            "Cumulative IP %1\$s · interval %2\$s · maximum Palermo %3\$s · maximum Torino %4\$s",
        Regex("""IP cumulată ([^·]+) · interval ([^·]+) · IP max\. ([^·]+) \(([^·]+)\) · Palermo max\. ([^·]+) · Torino ([^·]+)""") to
            "Cumulative IP %1\$s · interval %2\$s · max. IP %3\$s (%4\$s) · maximum Palermo %5\$s · Torino %6\$s",
    )

    fun display(raw: String, language: AppLanguage): String {
        for ((regex, template) in known) {
            val result = regex.matchEntire(raw) ?: continue
            return formatModuleTemplate(template, language, *result.groupValues.drop(1).toTypedArray())
        }
        return raw
    }
}
