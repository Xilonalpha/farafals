package com.synthesis.data.repository

private const val INVESTIGATION_HORIZONS_MATERIALIZATION_LIMIT = 20_000
private val horizonCalendar = Regex("""(?:A\.D\. |B\.C\. )?\d{1,6}-[A-Za-z]{3}-\d{2} \d{2}:\d{2}(?::\d{2}(?:\.\d+)?)?""")

/** Preserve complete CSV records and dates exactly as declared by Horizons, not as UTC. */
internal fun parseInvestigationHorizonsTable(result: String, ephemerisType: String): List<String> {
    require(ephemerisType in setOf("OBSERVER", "VECTORS", "ELEMENTS")) { "Unsupported Horizons CSV ephemeris type" }
    val lines = result.lineSequence()
    val start = "\$\$SOE"
    val end = "\$\$EOE"
    var started = false
    var ended = false
    val rows = mutableListOf<String>()
    for (line in lines) {
        val row = line.trim()
        if (row == start) {
            check(!started && !ended) { "Ambiguous Horizons ephemeris block" }
            started = true
        } else if (row == end) {
            check(started && !ended) { "Unexpected Horizons ephemeris boundary" }
            ended = true
        } else if (started && !ended && row.isNotEmpty()) {
            check(rows.size < INVESTIGATION_HORIZONS_MATERIALIZATION_LIMIT) { "Horizons materialization limit; request a shorter interval or larger step" }
            check(',' in row) { "Non-CSV Horizons ephemeris row" }
            val first = row.substringBefore(',').trim()
            check(if (ephemerisType == "OBSERVER") horizonCalendar.matches(first)
                else first.toDoubleOrNull()?.isFinite() == true) { "Unrecognized Horizons CSV epoch" }
            rows.add(row)
        }
    }
    check(ended && rows.isNotEmpty()) { "Missing or empty Horizons ephemeris table" }
    return rows
}
