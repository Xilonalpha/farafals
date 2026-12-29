package com.synthesis.data.repository

import java.io.InputStream
import java.net.URLEncoder
import java.util.Locale

internal val investigationSesameHosts = listOf("vizier.idia.ac.za", "vizier.cfa.harvard.edu")

internal fun investigationSesameUrl(host: String, name: String): String {
    require(host in investigationSesameHosts && name.length in 1..120 && name.none { it.isISOControl() })
    val target = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
    return "https://$host/viz-bin/nph-sesame/-o/S?$target"
}

internal data class InvestigationSesamePosition(
    val canonicalName: String, val raDegrees: Double, val decDegrees: Double,
    val resolver: String, val reportedCache: Boolean,
)

/** SESAME's SIMBAD-only named position, not a counted catalogue search or current-epoch astrometry. */
internal fun parseInvestigationSesame(input: InputStream, requestedName: String): Pair<InvestigationSesamePosition, String> {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(4096)
    while (true) {
        val n = input.read(buffer)
        if (n < 0) break
        check(n <= 65_536 - output.size()) { "Oversized Sesame result" }
        output.write(buffer, 0, n)
    }
    val raw = output.toString(Charsets.UTF_8.name())
    val lines = raw.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    fun normalized(name: String) = name.filterNot { it.isWhitespace() }.lowercase(Locale.ROOT)
    val echoed = lines.firstOrNull()?.takeIf { it.startsWith("# ") }?.substringAfter("# ")?.substringBefore('\t')
    check(echoed != null && normalized(echoed) == normalized(requestedName)) { "Sesame request echo mismatch" }
    check(lines.lastOrNull()?.matches(Regex("#====Done \\(.*\\)====")) == true) { "Incomplete Sesame receipt" }
    val source = lines.singleOrNull { it.startsWith("#=") && it.getOrNull(2)?.isLetter() == true }
        ?.takeIf { it.matches(Regex("#=S[a-zA-Z]*=Simbad.*:\\s+1\\s+.*", RegexOption.IGNORE_CASE)) }
        ?: error("No unique SIMBAD Sesame resolver record")
    val name = lines.singleOrNull { it.startsWith("%I.0 ") }?.substringAfter("%I.0 ")?.takeIf { it.isNotBlank() }
        ?: error("Missing Sesame SIMBAD canonical name")
    val location = lines.singleOrNull { it.startsWith("%J ") }?.substringAfter("%J ")?.split(Regex("\\s+"))
        ?: error("No unique Sesame SIMBAD J2000 position")
    val ra = location.getOrNull(0)?.toDoubleOrNull()
    val dec = location.getOrNull(1)?.toDoubleOrNull()
    check(ra != null && dec != null && ra.isFinite() && dec.isFinite() && ra >= 0.0 && ra < 360.0 && dec in -90.0..90.0)
    return InvestigationSesamePosition(name, ra, dec, source, source.contains("from cache", ignoreCase = true)) to raw
}
