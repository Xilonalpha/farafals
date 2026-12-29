package com.synthesis.service

/** Syntax and unit/range gate only; not a frame, horizon or mechanical safety check. */
internal object MountCoordinateSafety {
    private val decimal = Regex("""[0-9]{1,2}(?:\.[0-9]+)?""")
    private val colon = Regex("""([0-9]{1,2})\s*:\s*([0-9]{1,2}(?:\.[0-9]+)?)(?:\s*:\s*([0-9]{1,2}(?:\.[0-9]+)?))?""")
    private val space = Regex("""([0-9]{1,2})\s+([0-9]{1,2}(?:\.[0-9]+)?)(?:\s+([0-9]{1,2}(?:\.[0-9]+)?))?""")
    private val raUnits = Regex("""([0-9]{1,2})\s*h\s*([0-9]{1,2}(?:\.[0-9]+)?)\s*m(?:\s*([0-9]{1,2}(?:\.[0-9]+)?)\s*s)?""", RegexOption.IGNORE_CASE)
    private val decUnits = Regex("""([0-9]{1,2})\s*[d°]\s*([0-9]{1,2}(?:\.[0-9]+)?)\s*[m′'](?:\s*([0-9]{1,2}(?:\.[0-9]+)?)\s*[s″"])?""", RegexOption.IGNORE_CASE)

    private fun magnitude(body: String, units: Regex): Double? {
        if (decimal.matches(body)) return body.toDoubleOrNull()
        val bits = (colon.matchEntire(body) ?: space.matchEntire(body) ?: units.matchEntire(body))?.groupValues ?: return null
        val main = bits[1].toIntOrNull() ?: return null
        val min = bits[2].toDoubleOrNull()?.takeIf { it >= 0.0 && it < 60.0 } ?: return null
        val sec = if (bits[3].isEmpty()) 0.0 else {
            if ('.' in bits[2]) return null
            bits[3].toDoubleOrNull()?.takeIf { it >= 0.0 && it < 60.0 } ?: return null
        }
        return main + min / 60.0 + sec / 3600.0
    }

    fun rightAscensionHours(input: String): Double? =
        magnitude(input.trim(), raUnits)?.takeIf { it >= 0 && it < 24 && it.isFinite() }

    fun declinationDegrees(input: String): Double? {
        val value = input.trim()
        val sign = if (value.startsWith("-") || value.startsWith("−")) -1.0 else 1.0
        val body = if (value.firstOrNull() in listOf('+', '-', '−')) value.drop(1) else value
        return magnitude(body, decUnits)?.takeIf { it in 0.0..90.0 && it.isFinite() }?.times(sign)
    }
}
