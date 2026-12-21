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

/** Supports the app's date-only, daily, geocentric OBSERVER request without converting UT to UTC. */
internal data class HorizonsDailyScope(
    val target: String, val center: String, val start: LocalDate, val stop: LocalDate,
) {
    companion object {
        fun from(target: String, center: String, start: String, stop: String, step: String, type: String): HorizonsDailyScope? {
            if (type != "OBSERVER" || step != "1d" || !target.matches(Regex("[1-9][0-9]{0,2}")) ||
                center != "500@399" || !start.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")) ||
                !stop.matches(Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}"))) return null
            val begin = LocalDate.parse(start)
            val end = LocalDate.parse(stop)
            if (begin < LocalDate.of(1972,1,1) || begin >= end) return null
            return HorizonsDailyScope(target, center, begin, end)
        }
    }

    val key: String get() = "horizons.daily.v1|observer|UT|CAL|minutes|csv|$target|$center|$start|$stop"
}

private val horizonsDay = DateTimeFormatter.ofPattern("uuuu-MMM-dd", Locale.US)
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
    val expectedCount = ChronoUnit.DAYS.between(start, stop) + 1
    val n = walkInvestigationHorizonsTable(text.lineSequence(), "OBSERVER", headers::add, trailers::add) { row ->
        check(rows.size < expectedCount)
        val epoch = start.plusDays(rows.size.toLong()).format(horizonsDay) + " 00:00"
        check(row.substringBefore(',').trim() == epoch) { "Horizons segment epoch missing, repeated, or shifted" }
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
    val heading = one { it.startsWith("Date__(UT)__HR:MN,") }
    val cadence = one { it.startsWith("Step-size") }
    check("(${scope.target})" in target && "(399)" in center && site.endsWith("GEOCENTRIC"))
    check(cadence.substringAfter(':').trim() == "1440 minutes")
    for ((name, day) in listOf("Start time" to start, "Stop  time" to stop)) {
        val boundary = one { it.startsWith(name) }
        check(boundary.substringAfter(':').trim() == "A.D. ${day.format(horizonsDay)} 00:00:00.0000 UT")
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
            check(read <= MAX_HORIZONS_DAILY_SEGMENT_CHARS + 65 - result.length) { "Oversized Horizons daily segment" }
            result.append(block,0,read)
        }
        result.toString()
    }
    fun save(file: File, text: String) {
        val pending = File.createTempFile("horizons-", ".part", journal)
        try {
            FileOutputStream(pending).use { output ->
                output.write((archiveFileKey(text) + "\n" + text).toByteArray(Charsets.UTF_8))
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
        val end = minOf(cursor.plusDays(7), scope.stop)
        val file = File(journal, "$cursor-$end.segment")
        val touched = Instant.ofEpochMilli(file.lastModified())
        val now = Instant.now()
        val cached = if (file.isFile && touched <= now && touched >= now.minusSeconds(HORIZONS_DAILY_SEGMENT_AGE_SECONDS)) {
            try {
                val sealed = readBounded(file.reader(Charsets.UTF_8))
                val body = sealed.substringAfter('\n')
                check(sealed.substringBefore('\n') == archiveFileKey(body))
                body to parseHorizonsDailySegment(body, scope, cursor, end)
            } catch (cancelled: java.util.concurrent.CancellationException) { throw cancelled }
            catch (_: Exception) { null }
        } else null
        val (body, segment) = cached ?: readBounded(fetch(cursor, end)).let { it to parseHorizonsDailySegment(it, scope, cursor, end) }
        val prev = previous
        if (prev != null && (segment.signature != prev.signature || segment.rows.first() != prev.rows.last())) {
            // Provider model/metadata or overlap has changed. Do not mix epochs, and avoid retrying
            // against the same obsolete snapshot on next invocation.
            journal.listFiles { f -> f.name.endsWith(".segment") }?.forEach { it.delete() }
            error("Horizons source metadata or exact overlap row changed across segments; restart the same scope")
        }
        if (cached != null) reused++ else save(file, body)
        if (prev == null) segment.headers.forEach(saveHeader)
        saveSource("JPL daily segment $cursor..$end UT (inclusive), response SHA-256 ${archiveFileKey(body)}")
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
    check(n == ChronoUnit.DAYS.between(scope.start, scope.stop) + 1)
    return HorizonsDailyResume(n, reused)
}
