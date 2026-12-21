package com.synthesis.data.repository

private const val INVESTIGATION_HORIZONS_MATERIALIZATION_LIMIT = 20_000
private val horizonCalendar = Regex("""(?:A\.D\. |B\.C\. )?\d{1,6}-[A-Za-z]{3}-\d{2} \d{2}:\d{2}(?::\d{2}(?:\.\d+)?)?""")

/** Preserve complete CSV records and dates exactly as declared by Horizons, not as UTC. */
internal fun parseInvestigationHorizonsTable(result: String, ephemerisType: String): List<String> {
    val rows = mutableListOf<String>()
    walkInvestigationHorizonsTable(result.lineSequence(), ephemerisType) {
        check(rows.size < INVESTIGATION_HORIZONS_MATERIALIZATION_LIMIT) {
            "Horizons materialization limit; use the streaming investigation route"
        }
        rows.add(it)
    }
    return rows
}

/** Limit row size, not count; prevents a malformed transmission from allocating one huge line. */
internal fun boundedHorizonsLines(
    reader: java.io.Reader, checkActive: () -> Unit = {},
): Sequence<String> = sequence {
    val block = CharArray(8192)
    val line = StringBuilder()
    while (true) {
        checkActive()
        val n = reader.read(block)
        if (n < 0) break
        for (i in 0 until n) {
            if (block[i] == '\n') {
                yield(line.toString())
                line.setLength(0)
            } else {
                check(line.length < 65_536) { "Oversized Horizons stream line" }
                line.append(block[i])
            }
        }
    }
    if (line.isNotEmpty()) yield(line.toString())
}

internal fun walkInvestigationHorizonsTable(
    lines: Sequence<String>, type: String, preamble: (String) -> Unit = {},
    trailer: (String) -> Unit = {}, accept: (String) -> Unit,
): Long {
    require(type in setOf("OBSERVER", "VECTORS", "ELEMENTS")) { "Unsupported Horizons CSV ephemeris type" }
    val start = "\$\$SOE"
    val end = "\$\$EOE"
    var started = false
    var ended = false
    var count = 0L
    var previousNumericEpoch = Double.NEGATIVE_INFINITY
    for (line in lines) {
        val row = line.trim()
        if (row == start) {
            check(!started && !ended) { "Ambiguous Horizons ephemeris block" }
            started = true
        } else if (row == end) {
            check(started && !ended) { "Unexpected Horizons ephemeris boundary" }
            ended = true
        } else if (started && !ended && row.isNotEmpty()) {
            check(',' in row) { "Non-CSV Horizons ephemeris row" }
            val first = row.substringBefore(',').trim()
            if (type == "OBSERVER") {
                check(horizonCalendar.matches(first)) { "Unrecognized Horizons CSV epoch" }
            } else {
                val numeric = first.toDoubleOrNull()
                check(numeric != null && numeric.isFinite() && numeric > previousNumericEpoch) {
                    "Invalid or non-increasing Horizons CSV Julian epoch"
                }
                previousNumericEpoch = numeric
            }
            accept(row)
            count++
        } else if (!started) {
            preamble(line.trimEnd())
        } else if (ended) {
            trailer(line.trimEnd())
        }
    }
    check(ended && count > 0) { "Missing or empty Horizons ephemeris table" }
    return count
}
