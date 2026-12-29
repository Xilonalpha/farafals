package com.synthesis.data.repository

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.synthesis.data.remote.api.requireTapRows
import java.time.Instant
import kotlin.math.*

internal data class InvestigationTapPageReceipt(
    val retrievedAt: Instant, val pagesReused: Boolean, val querySha256: String, val receivedRowsSha256: String,
    val afterExclusive: Long, val lastInclusive: Long, val numberOfRows: Int,
) {
    fun asArchiveNote(): String = JsonObject().apply {
        addProperty("recordType", "validated_tap_page_v1")
        addProperty("pageRetrievedAtUtc", retrievedAt.toString())
        addProperty("replayedFromCheckpoint", pagesReused)
        addProperty("adqlSha256", querySha256)
        addProperty("receivedRowsSha256", receivedRowsSha256)
        addProperty("afterExclusive", afterExclusive.toString())
        addProperty("lastInclusive", lastInclusive.toString())
        addProperty("numberOfRows", numberOfRows)
    }.toString()
}

internal const val INVESTIGATION_GAIA_MEMORY_LIMIT = 20_000
internal const val INVESTIGATION_USGS_SERVICE_LIMIT = 20_000

/** Complete only for the declared request and a stable upstream count. No partial data as success. */
internal suspend fun <T> readCountedCatalog(
    count: suspend () -> Int,
    maxRows: Int,
    pageSize: Int,
    read: suspend (received: Int, limit: Int) -> List<T>,
    key: (T) -> String
): List<T> {
    require(maxRows > 0 && pageSize > 0)
    val expected = count()
    require(expected >= 0) { "Invalid catalog count" }
    check(expected <= maxRows) { "Catalog coverage unavailable: $expected rows exceed this investigation's $maxRows-row materialization budget" }
    val all = ArrayList<T>(expected)
    val seen = HashSet<String>()
    while (all.size < expected) {
        val wanted = minOf(pageSize, expected - all.size)
        val rows = read(all.size, wanted)
        check(rows.isNotEmpty() && rows.size <= wanted) { "Catalog returned an empty or oversized page before $expected rows" }
        for (row in rows) {
            check(seen.add(key(row))) { "Duplicate catalog identity during pagination" }
            all.add(row)
        }
    }
    check(count() == expected) { "Catalog count changed during pagination" }
    return all
}

private const val INVESTIGATION_GAIA_RADIUS_DEG = 0.25
// Numerical boundary allowance (0.036 milliarcsecond), not an astrometric error budget.
private const val GAIA_CONE_ROUNDING_DEG = 1e-8

internal fun insideInvestigationGaiaCone(centerRa: Double, centerDec: Double, ra: Double, dec: Double): Boolean {
    if (!ra.isFinite() || ra < 0.0 || ra >= 360.0 || !dec.isFinite() || dec !in -90.0..90.0) return false
    val centerLatitude = Math.toRadians(centerDec)
    val latitude = Math.toRadians(dec)
    val deltaLongitude = Math.toRadians(Math.IEEEremainder(ra - centerRa, 360.0))
    val h = sin((latitude - centerLatitude) / 2).pow(2) +
        cos(centerLatitude) * cos(latitude) * sin(deltaLongitude / 2).pow(2)
    val limit = sin(Math.toRadians(INVESTIGATION_GAIA_RADIUS_DEG + GAIA_CONE_ROUNDING_DEG) / 2).pow(2)
    return h <= limit
}

internal suspend fun readInvestigationGaiaCone(
    ra: Double, dec: Double, dr4: Boolean, query: suspend (String) -> JsonObject,
    pageSize: Int = 500, maxRows: Int = INVESTIGATION_GAIA_MEMORY_LIMIT,
): List<JsonArray> {
    val result = mutableListOf<JsonArray>()
    walkInvestigationGaiaCone(ra, dec, dr4, query, pageSize, maxRows.toLong()) { result.add(it) }
    return result
}

/** Ordered numeric source IDs prove uniqueness without retaining a global set or list. */
internal suspend fun walkInvestigationGaiaCone(
    ra: Double, dec: Double, dr4: Boolean, query: suspend (String) -> JsonObject,
    pageSize: Int = 500, materializationLimit: Long? = null,
    checkpoint: InvestigationGaiaCheckpoint? = null,
    onPage: (reused: Boolean) -> Unit = {},
    onPageReceipt: ((InvestigationTapPageReceipt) -> Unit)? = null,
    accept: suspend (JsonArray) -> Unit,
): Long {
    require(ra.isFinite() && ra >= 0.0 && ra < 360.0 && dec in -90.0..90.0 && pageSize > 0)
    val schema = if (dr4) "gaiadr4" else "gaiadr3"
    val region = "FROM $schema.gaia_source WHERE 1=CONTAINS(POINT('ICRS',ra,dec),CIRCLE('ICRS',$ra,$dec,$INVESTIGATION_GAIA_RADIUS_DEG))"
    suspend fun count(): Long {
        val result = query("SELECT COUNT(*) $region").requireTapRows()
        check(result.size() == 1 && result[0].asJsonArray.size() == 1)
        return result[0].asJsonArray[0].asString.toLong().also { check(it >= 0) }
    }
    val expected = count()
    check(materializationLimit == null || expected <= materializationLimit) {
        "Catalog coverage unavailable: $expected rows exceed the legacy in-memory API limit"
    }
    var cursor = 0L
    var seen = 0L
    while (seen < expected) {
        val limit = minOf(pageSize.toLong(), expected - seen).toInt()
        val sql = "SELECT TOP $limit source_id,ra,dec,phot_g_mean_mag,parallax,parallax_error,ref_epoch $region AND source_id > $cursor ORDER BY source_id ASC"
        fun validate(rows: JsonArray) {
            check(rows.size() in 1..limit) { "Unexpected Gaia page size" }
            var last = cursor
            for (item in rows) {
                val row = item.asJsonArray
                check(row.size() == 7)
                check((1..2).all { row[it].isJsonPrimitive && row[it].asJsonPrimitive.isNumber } &&
                    insideInvestigationGaiaCone(ra, dec, row[1].asDouble, row[2].asDouble)) {
                    "Gaia row has invalid coordinates or lies outside the requested ICRS cone"
                }
                val id = row[0].asString.toLong()
                check(id > last) { "Non-increasing Gaia source_id" }
                last = id
            }
        }
        val after = cursor
        val cached = checkpoint?.readReceipt(sql, expected)?.takeIf {
            try { validate(it.rows); true } catch (_: Exception) { false }
        }
        val page = cached?.rows ?: query(sql).requireTapRows().also { validate(it) }
        val retrievedAt = cached?.retrievedAt ?: Instant.now()
        for (item in page) {
            val row = item.asJsonArray
            accept(row)
            cursor = row[0].asString.toLong()
            seen++
        }
        if (cached == null) checkpoint?.write(sql, expected, page, retrievedAt)
        onPage(cached != null)
        onPageReceipt?.invoke(InvestigationTapPageReceipt(retrievedAt, cached != null, archiveFileKey(sql),
            cached?.rowsSha256 ?: archiveFileKey(page.toString()), after, cursor, page.size()))
    }
    check(count() == expected) { "Gaia catalog count changed during pagination" }
    return seen
}

internal suspend fun readInvestigationUsgsWindow(
    from: Instant, to: Instant, count: suspend () -> Int,
    query: suspend (oneBasedOffset: Int, limit: Int) -> JsonObject, pageSize: Int = 100
): List<JsonElement> {
    require(from < to)
    require(pageSize > 0)
    suspend fun validatedPass(): List<JsonElement> {
        var previousTime = to.toEpochMilli()
        return readCountedCatalog(count, INVESTIGATION_USGS_SERVICE_LIMIT, pageSize, read = { received, limit ->
            val payload = query(received + 1, limit)
            check(payload.get("type")?.asString == "FeatureCollection") { "Unexpected USGS envelope" }
            val rows = requireNotNull(payload.getAsJsonArray("features"))
            check(rows.size() == limit) { "USGS returned a short page" }
            rows.map {
                val obj = it.asJsonObject
                val epoch = requireNotNull(obj.getAsJsonObject("properties")?.get("time")).asString.toLong()
                check(epoch >= from.toEpochMilli() && epoch <= previousTime) { "USGS event outside requested descending time window" }
                previousTime = epoch
                it
            }
        }, key = { it.asJsonObject.get("id").asString.also { id -> check(id.isNotBlank()) } })
    }
    val first = validatedPass()
    // A count cannot detect a same-count replacement between offset pages. Verify the
    // complete second traversal against the first, without keeping a second population.
    // Agreement is a consistency check, not an upstream atomic snapshot guarantee.
    if (first.size > pageSize) {
        check(count() == first.size) { "USGS count changed before replay" }
        var offset = 0
        while (offset < first.size) {
            val limit = minOf(pageSize, first.size - offset)
            val payload = query(offset + 1, limit)
            check(payload.get("type")?.asString == "FeatureCollection") { "Unexpected USGS replay envelope" }
            val rows = requireNotNull(payload.getAsJsonArray("features"))
            check(rows.size() == limit && (0 until limit).all { rows[it] == first[offset + it] }) {
                "USGS event content or ordering changed during the repeated window"
            }
            offset += limit
        }
        check(count() == first.size) { "USGS count changed after replay" }
    }
    return first
}

/**
 * A primary TAP probe is advisory for this entry point. The Investigation catalogue route has
 * official mirrors and a separately labelled named resolver that do not share that health gate.
 */
internal suspend fun <T> dispatchInvestigationSimbad(
    query: String, onPrimaryTapUnavailable: () -> Unit, primaryTapOnline: Boolean,
    request: suspend (String) -> T,
): T? {
    val term = query.trim()
    if (term.length !in 1..200 || term.any { it.isISOControl() }) return null
    if (!primaryTapOnline) onPrimaryTapUnavailable()
    return request(term)
}

internal suspend fun readInvestigationSimbadMatches(
    target: String, query: suspend (String) -> JsonObject, pageSize: Int = 200,
): List<JsonArray> {
    val result = mutableListOf<JsonArray>()
    walkInvestigationSimbadMatches(target, query, pageSize,
        materializationLimit = INVESTIGATION_GAIA_MEMORY_LIMIT.toLong()) { result.add(it) }
    return result
}

/**
 * A name can be a SIMBAD cross-identification rather than the canonical main_id. Use a
 * membership predicate (not a many-to-one JOIN in the result) to count each basic.oid once.
 */
internal fun investigationSimbadExactCanonical(term: String): Boolean =
    term.any { it == '%' || it == '_' || it == '\\' }

internal const val INVESTIGATION_TAP_SNAPSHOT_QUALIFICATION =
    "Ordered, count-checked TAP pages; equal counts and page hashes do not establish a provider-pinned snapshot."

internal fun investigationSimbadRegion(target: String): String {
    val term = target.trim()
    require(term.length in 1..200 && term.none { it.isISOControl() }) { "Invalid SIMBAD target" }
    val quoted = term.replace("'", "''")
    // Avoid broadening a named-object search. Portable exact matching for literal pattern controls
    // because SIMBAD mirror support for LIKE ... ESCAPE is not established by this client.
    val mainPredicate = if (investigationSimbadExactCanonical(term)) "main_id = '$quoted'"
        else "main_id LIKE '%$quoted%'"
    return "FROM basic WHERE ($mainPredicate OR oid IN (SELECT oidref FROM ident WHERE id = '$quoted'))"
}

internal suspend fun walkInvestigationSimbadMatches(
    target: String, query: suspend (String) -> JsonObject, pageSize: Int = 200,
    materializationLimit: Long? = null, checkpoint: InvestigationGaiaCheckpoint? = null,
    onPage: (Boolean) -> Unit = {},
    onPageReceipt: ((InvestigationTapPageReceipt) -> Unit)? = null, accept: suspend (JsonArray) -> Unit,
): Long {
    require(pageSize > 0)
    val region = investigationSimbadRegion(target)
    suspend fun count(): Long {
        val result = query("SELECT COUNT(*) $region").requireTapRows()
        check(result.size() == 1 && result[0].asJsonArray.size() == 1)
        return result[0].asJsonArray[0].asString.toLong().also { check(it >= 0) }
    }
    val expected = count()
    check(materializationLimit == null || expected <= materializationLimit) { "Use the disk-backed SIMBAD route" }
    var cursor = 0L
    var emitted = 0L
    while (emitted < expected) {
        val limit = minOf(expected - emitted, pageSize.toLong()).toInt()
        val sql = "SELECT TOP $limit oid,main_id,ra,dec,otype_txt,sp_type $region AND oid > $cursor ORDER BY oid ASC"
        fun validate(rows: JsonArray) {
            check(rows.size() in 1..limit) { "Invalid SIMBAD page size" }
            var last = cursor
            for (item in rows) {
                val row = item.asJsonArray
                check(row.size() == 6 && row[1].asString.isNotBlank())
                val id = row[0].asString.toLong()
                check(id > last) { "Non-increasing SIMBAD oid" }
                last = id
            }
        }
        val after = cursor
        val cached = checkpoint?.readReceipt(sql, expected)?.takeIf {
            try { validate(it.rows); true } catch (_: Exception) { false }
        }
        val rows = cached?.rows ?: query(sql).requireTapRows().also { validate(it) }
        val retrievedAt = cached?.retrievedAt ?: Instant.now()
        for (item in rows) {
            val row = item.asJsonArray
            accept(row)
            cursor = row[0].asString.toLong()
            emitted++
        }
        if (cached == null) checkpoint?.write(sql, expected, rows, retrievedAt)
        onPage(cached != null)
        onPageReceipt?.invoke(InvestigationTapPageReceipt(retrievedAt, cached != null, archiveFileKey(sql),
            cached?.rowsSha256 ?: archiveFileKey(rows.toString()), after, cursor, rows.size()))
    }
    check(count() == expected) { "SIMBAD source count changed during paging" }
    return emitted
}

internal data class InvestigationSimbadEndpoint(val host: String, val isMirror: Boolean, val snapshotNote: String?) {
    val url: String get() = "https://$host/simbad/sim-tap/sync"
    val canSupportScopedEmpty: Boolean get() = !isMirror
}

internal val investigationSimbadEndpoints = listOf(
    InvestigationSimbadEndpoint("simbad.cds.unistra.fr", false, null),
    InvestigationSimbadEndpoint("simbad.idia.ac.za", true, "Mirror freshness unverified"),
    InvestigationSimbadEndpoint("simbad.cfa.harvard.edu", true, "CDS notice 2026-11-09: ingested through 2026-10-14; refresh not established"),
)

internal fun exactInvestigationTic(input: String): String? {
    val value = input.trim()
    val exact = Regex("^(?:TIC\\s*[-:]?\\s*)?(\\d{1,16})$", RegexOption.IGNORE_CASE)
    val token = Regex("\\bTIC\\s*[-:]?\\s*(\\d{1,16})\\b", RegexOption.IGNORE_CASE)
    val ids = exact.matchEntire(value)?.groupValues?.get(1)?.let(::listOf)
        ?: token.findAll(value).map { it.groupValues[1] }.distinct().toList()
    require(ids.size <= 1) { "Specify one TIC identity per exact query" }
    return ids.singleOrNull()?.toLongOrNull()?.also { require(it > 0) { "Invalid TIC identity" } }?.toString()
}
