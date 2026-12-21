package com.synthesis.data.repository

import java.io.File
import java.io.FileOutputStream
import java.io.Reader
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Date-aligned geocentric OBSERVER (daily UT) or default VECTORS (TDB), without time conversions. */
internal data class HorizonsDailyScope(
    val target: String, val center: String, val start: LocalDate, val stop: LocalDate,
    val type: String = "OBSERVER",
    val stepMinutes: Int = 1440,
) {
    companion object {
        fun from(target: String, center: String, start: String, stop: String, step: String, type: String): HorizonsDailyScope? {
            val minutes = if (step == "1d") 1440 else
                if (type == "VECTORS") Regex("([1-9][0-9]{0,3})m").matchEntire(step)?.groupValues?.get(1)?.toInt() else null
            if (minutes == null || minutes !in 1..1440 || 1440 % minutes != 0 ||
                type !in setOf("OBSERVER", "VECTORS") || !target.matches(Regex("[1-9][0-9]{0,2}")) ||
                center != "500@399" || !start.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")) ||
                !stop.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}"))) return null
            val begin = parseIsoDate(start) ?: return null
            val end = parseIsoDate(stop) ?: return null
            if (begin < LocalDate.of(1972,1,1) || begin >= end) return null
            return HorizonsDailyScope(target, center, begin, end, type, minutes)
        }
    }

    val timeSystem: String get() = if (type == "VECTORS") "TDB" else "UT"
    // Preserve previously validated OBSERVER journals exactly. VECTORS form a separate scope.
    val key: String get() = if (type == "OBSERVER") "horizons.daily.v1|observer|UT|CAL|minutes|csv|$target|$center|$start|$stop"
        else if (stepMinutes == 1440) "horizons.daily.v1|vectors|TDB|default-ECLIPTIC-J2000|default-KM-S|csv|$target|$center|$start|$stop"
        else "horizons.fixed-grid.v1|vectors|TDB|default-ECLIPTIC-J2000|default-KM-S|csv|$target|$center|$start|$stop|${stepMinutes}m"

    fun inclusiveRows(from: LocalDate, to: LocalDate): Long =
        ChronoUnit.DAYS.between(from, to) * (1440 / stepMinutes) + 1

}

private fun parseIsoDate(input: String): LocalDate? = try {
    LocalDate.parse(input)
} catch (_: java.time.format.DateTimeParseException) {
    null
}

private val horizonsDay = DateTimeFormatter.ofPattern("uuuu-MMM-dd", Locale.US)
private val horizonsMinute = DateTimeFormatter.ofPattern("uuuu-MMM-dd HH:mm", Locale.US)
private const val MAX_HORIZONS_DAILY_SEGMENT_CHARS = 512 * 1024
private const val HORIZONS_DAILY_SEGMENT_AGE_SECONDS = 24 * 60 * 60L

internal data class HorizonsDailyResume(val rows: Long, val resumedSegments: Int)

private data class HorizonsVerifiedDailySegment(
    val headers: List<String>, val trailers: List<String>, val rows: List<String>, val signature: List<String>,
)

private fun parseHorizonsDailySegment(
    text: String, scope: HorizonsDailyScope, start: LocalDate, stop: LocalDate,
): HorizonsVerifiedDailySegment {
    check(text.length <= MAX_HORIZONS_DAILY_SEGMENT_CHARS) { "Oversized Horizons daily segment" }
    val headers = mutableListOf<String>()
    val trailers = mutableListOf<String>()
    val rows = mutableListOf<String>()
    val expectedCount = scope.inclusiveRows(start, stop)
    val n = walkInvestigationHorizonsTable(text.lineSequence(), scope.type, headers::add, trailers::add) { row ->
        check(rows.size < expectedCount)
        val moment = start.atStartOfDay().plusMinutes(rows.size.toLong() * scope.stepMinutes)
        val day = moment.toLocalDate()
        val epoch = moment.format(horizonsMinute)
        if (scope.type == "VECTORS") {
            val jd = row.substringBefore(',').trim().toBigDecimalOrNull()
            // Scope uses Gregorian dates after 1972. JD 2440587.5 is 1970-01-01 at midnight
            // in the same time system; this is epoch notation, not a conversion from UTC.
            val minutes = (moment.hour * 60 + moment.minute).toBigDecimal()
            val expectedJd = "2440587.5".toBigDecimal().add(day.toEpochDay().toBigDecimal())
                .add(minutes.divide(1440.toBigDecimal(), 18, java.math.RoundingMode.HALF_EVEN))
            val calendar = row.substringAfter(',').substringBefore(',').trim()
            // The calendar field fixes the exact minute. JPL rounds the accompanying binary64
            // JD to 9 decimal places (half a binary64 ulp plus half a printed unit).
            val validJd = jd != null && if (scope.stepMinutes == 1440) jd.compareTo(expectedJd) == 0 else
                jd.scale() == 9 && jd.subtract(expectedJd).abs() <= "0.00000000075".toBigDecimal()
            check(validJd && calendar.matches(Regex("""A\.D\. ${Regex.escape(epoch)}:00(?:\.0+)?"""))) {
                "Horizons TDB vector epoch missing, repeated, or shifted"
            }
        } else {
            check(row.substringBefore(',').trim() == epoch) { "Horizons segment epoch missing, repeated, or shifted" }
        }
        rows.add(row)
    }
    check(n == expectedCount) { "Incomplete Horizons date coverage" }
    fun one(test: (String) -> Boolean) = headers.singleOrNull { test(it.trim()) }?.trim()
        ?: error("Missing or repeated Horizons header")
    val version = one { it.startsWith("API VERSION:") }
    val provider = one { it == "API SOURCE: NASA/JPL Horizons API" }
    val target = one { it.startsWith("Target body name:") }
    val center = one { it.startsWith("Center body name:") }
    val site = one { it.startsWith("Center-site name:") }
    val isVector = scope.type == "VECTORS"
    val heading = one { it.startsWith(if (isVector) "JDTDB," else "Date__(UT)__HR:MN,") }
    val cadence = one { it.startsWith("Step-size") }
    check("(${scope.target})" in target && "(399)" in center)
    check(site.substringAfter(':').trim() == if (isVector) "BODY CENTER" else "GEOCENTRIC")
    if (isVector) {
        check("Calendar Date (TDB)" in heading)
        check(one { it.startsWith("Reference frame") }.substringAfter(':').trim() == "Ecliptic of J2000.0")
        check(one { it.startsWith("Output units") }.substringAfter(':').trim() == "KM-S")
    }
    check(cadence.substringAfter(':').trim() in setOf("${scope.stepMinutes} minutes", "${scope.stepMinutes} minute"))
    for ((name, day) in listOf("Start time" to start, "Stop  time" to stop)) {
        val boundary = one { it.startsWith(name) }
        check(boundary.substringAfter(':').trim() == "A.D. ${day.format(horizonsDay)} 00:00:00.0000 ${scope.timeSystem}")
    }
    // Include all static preamble lines after the dynamic window fields, so source model/units/frame
    // changes fail closed. Exact overlap rows are checked independently below.
    val semantics = headers.dropWhile { !it.trim().startsWith("Step-size") }.map { it.trim() }
    return HorizonsVerifiedDailySegment(headers, trailers, rows, listOf(version, provider, target, center, site, heading) + semantics)
}

/** Re-fetch only unchecked segments. HTTP Range is not assumed. Replays always verify exact coverage. */
internal suspend fun walkResumableHorizonsDaily(
    directory: File, scope: HorizonsDailyScope, checkActive: () -> Unit = {},
    fetch: suspend (LocalDate, LocalDate) -> Reader,
    clock: () -> Instant = Instant::now,
    saveHeader: (String) -> Unit = {}, saveSource: (String) -> Unit = {}, accept: (String) -> Unit,
): HorizonsDailyResume {
    check(directory.isDirectory || directory.mkdirs() || directory.isDirectory)
    val journal = File(directory, archiveFileKey(scope.key))
    check(journal.isDirectory || journal.mkdirs() || journal.isDirectory)
    fun readBounded(reader: Reader): String = reader.use {
        val result = StringBuilder()
        val block = CharArray(8192)
        while (true) {
            checkActive()
            val read = it.read(block)
            if (read < 0) break
            check(read <= MAX_HORIZONS_DAILY_SEGMENT_CHARS + 112 - result.length) { "Oversized Horizons daily segment" }
            result.append(block,0,read)
        }
        result.toString()
    }
    fun save(file: File, text: String, receivedAt: Instant) {
        val record = "$receivedAt\n$text"
        val pending = File.createTempFile("horizons-", ".part", journal)
        try {
            FileOutputStream(pending).use { output ->
                output.write((archiveFileKey(record) + "\n" + record).toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            Files.move(pending.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            pending.delete()
        }
    }
    var cursor = scope.start
    var previous: HorizonsVerifiedDailySegment? = null
    var n = 0L
    var reused = 0
    while (cursor < scope.stop) {
        checkActive()
        val end = minOf(cursor.plusDays(if (scope.stepMinutes == 1440) 7 else 1), scope.stop)
        val file = File(journal, "$cursor-$end.segment")
        data class Received(val body: String, val segment: HorizonsVerifiedDailySegment, val at: Instant)
        val checkedAt = clock()
        val cached = if (file.isFile) {
            try {
                val sealed = readBounded(file.reader(Charsets.UTF_8))
                val record = sealed.substringAfter('\n')
                check(sealed.substringBefore('\n') == archiveFileKey(record))
                // v1 did not bind retrieval time. Refresh instead of inferring it from file mtime.
                val receivedAt = Instant.parse(record.substringBefore('\n'))
                check(receivedAt <= checkedAt && receivedAt >= checkedAt.minusSeconds(HORIZONS_DAILY_SEGMENT_AGE_SECONDS))
                val body = record.substringAfter('\n')
                Received(body, parseHorizonsDailySegment(body, scope, cursor, end), receivedAt)
            } catch (cancelled: java.util.concurrent.CancellationException) { throw cancelled }
            catch (_: Exception) { null }
        } else null
        val (body, segment, receivedAt) = cached ?: readBounded(fetch(cursor, end)).let { body ->
            val receivedAt = clock()
            Received(body, parseHorizonsDailySegment(body, scope, cursor, end), receivedAt)
        }
        val prev = previous
        if (prev != null && (segment.signature != prev.signature || segment.rows.first() != prev.rows.last())) {
            // Provider model/metadata or overlap has changed. Do not mix epochs, and avoid retrying
            // against the same obsolete snapshot on next invocation.
            journal.listFiles { f -> f.name.endsWith(".segment") }?.forEach { it.delete() }
            error("Horizons source metadata or exact overlap row changed across segments; restart the same scope")
        }
        if (cached != null) reused++ else save(file, body, receivedAt)
        if (prev == null) segment.headers.forEach(saveHeader)
        saveSource("JPL daily segment $cursor..$end ${scope.timeSystem} (inclusive), retrieved UTC $receivedAt, checkpoint replay ${cached != null}, response SHA-256 ${archiveFileKey(body)}")
        // Retain provider trailer for each segment; subsequent headers contribute their changing
        // bounds/API retrieval lines as source notes, not additional measurements.
        if (prev != null) segment.headers.forEach(saveSource)
        segment.rows.forEachIndexed { index, row ->
            checkActive()
            if (prev == null || index != 0) { accept(row); n++ }
        }
        segment.trailers.forEach(saveSource)
        previous = segment
        cursor = end
    }
    check(n == scope.inclusiveRows(scope.start, scope.stop))
    return HorizonsDailyResume(n, reused)
}
