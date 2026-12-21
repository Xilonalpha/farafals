package com.synthesis.data.repository

private const val INVESTIGATION_HORIZONS_MATERIALIZATION_LIMIT = 20_000
private val horizonCalendar = Regex("""(?:(A\.D\.|B\.C\.) )?(\d{1,6})-([A-Za-z]{3})-(\d{2}) (\d{2}):(\d{2})(?::(\d{2})(?:\.(\d{1,9}))?)?""")
private val horizonsMonths = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")

// Calendar labels are compared in the declared calendar, without conversion to UTC.
private fun horizonsCalendarOrder(value: String, gregorianOnly: Boolean): Pair<Long, Long>? {
    val g = horizonCalendar.matchEntire(value)?.groupValues ?: return null
    val eraYear = g[2].toInt()
    if (eraYear == 0) return null
    val year = if (g[1] == "B.C.") 1 - eraYear else eraYear
    val month = horizonsMonths.indexOf(g[3].uppercase(java.util.Locale.US)) + 1
    val day = g[4].toInt()
    val hour = g[5].toInt()
    val minute = g[6].toInt()
    val seconds = g[7].toIntOrNull() ?: 0
    if (month == 0 || hour > 23 || minute > 59 || seconds > 60 ||
        (seconds == 60 && (hour != 23 || minute != 59))) return null
    if (!gregorianOnly && year == 1582 && month == 10 && day in 5..14) return null
    val julian = !gregorianOnly && (year < 1582 || (year == 1582 && (month < 10 || (month == 10 && day < 5))))
    val leap = year % 4 == 0 && (julian || year % 100 != 0 || year % 400 == 0)
    val days = when (month) { 2 -> if (leap) 29 else 28; 4, 6, 9, 11 -> 30; else -> 31 }
    if (day !in 1..days) return null
    val dayKey = year.toLong() * 512L + month * 32L + day
    val nanos = g[8].padEnd(9, '0').toLong()
    return dayKey to ((hour * 3600L + minute * 60L + seconds) * 1_000_000_000L + nanos)
}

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
    var previousNumericEpoch: java.math.BigDecimal? = null
    var previousCalendarEpoch: Pair<Long, Long>? = null
    var gregorianOnly = false
    var columnCount: Int? = null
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
            val commas = row.count { it == ',' }
            val columns = columnCount
            columnCount = columns ?: commas
            check(columns == null || commas == columns) { "Inconsistent Horizons CSV row width" }
            val first = row.substringBefore(',').trim()
            if (type == "OBSERVER") {
                val calendar = horizonsCalendarOrder(first, gregorianOnly)
                val previous = previousCalendarEpoch
                check(calendar != null && (previous == null || calendar.first > previous.first ||
                    (calendar.first == previous.first && calendar.second > previous.second))) {
                    "Invalid or non-increasing Horizons CSV calendar epoch"
                }
                previousCalendarEpoch = calendar
            } else {
                val numeric = first.takeIf { it.length <= 40 }?.toBigDecimalOrNull()
                check(numeric != null && (previousNumericEpoch?.let { numeric > it } != false)) {
                    "Invalid or non-increasing Horizons CSV Julian epoch"
                }
                previousNumericEpoch = numeric
            }
            accept(row)
            count++
        } else if (!started) {
            if (row.startsWith("Calendar mode")) gregorianOnly = row.substringAfter(':').trim() == "Gregorian"
            if (row.startsWith("Date__(") || row.startsWith("JDTDB,")) columnCount = row.count { it == ',' }
            preamble(line.trimEnd())
        } else if (ended) {
            trailer(line.trimEnd())
        }
    }
    check(ended && count > 0) { "Missing or empty Horizons ephemeris table" }
    return count
}
