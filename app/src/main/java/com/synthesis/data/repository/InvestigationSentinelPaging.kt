package com.synthesis.data.repository

import com.google.gson.JsonObject
import java.net.URI
import java.net.URLDecoder
import java.time.Instant

internal const val SENTINEL_ORDER = "ContentDate/Start asc,Id asc"
private const val SENTINEL_PROVIDER_MAX_SKIP = 10_000

internal fun sentinelScope(latitude: Double, longitude: Double, from: Instant, to: Instant): String {
    require(latitude in -90.0..90.0 && longitude in -180.0..180.0 && from < to)
    return "Collection/Name eq 'SENTINEL-2' and " +
        "OData.CSC.Intersects(area=geography'SRID=4326;POINT($longitude $latitude)') and " +
        "ContentDate/Start ge $from and ContentDate/Start lt $to"
}

/** Continuations authorize advancement only, never a request to the returned URI. */
internal fun validateSentinelContinuation(raw: String, filter: String, size: Int, expectedSkip: Int) {
    val uri = URI(raw)
    require(uri.scheme == "https" && uri.host == "catalogue.dataspace.copernicus.eu" &&
        (uri.port == -1 || uri.port == 443) && uri.rawUserInfo == null && uri.rawFragment == null &&
        uri.rawPath == "/odata/v1/Products")
    val pairs = requireNotNull(uri.rawQuery).split('&').map {
        val fields = it.split('=', limit = 2)
        require(fields.size == 2)
        URLDecoder.decode(fields[0], "UTF-8") to URLDecoder.decode(fields[1], "UTF-8")
    }
    val expected = mapOf("\$filter" to filter, "\$orderby" to SENTINEL_ORDER, "\$top" to size.toString(),
        "\$skip" to expectedSkip.toString(), "\$count" to "true")
    require(pairs.size == expected.size && pairs.toMap() == expected && expectedSkip in 1..SENTINEL_PROVIDER_MAX_SKIP) {
        "Invalid Sentinel page continuation or provider offset exceeded"
    }
}

internal suspend fun readInvestigationSentinel(
    filter: String, pageSize: Int = 100, fetch: suspend (skip: Int, size: Int) -> JsonObject
): List<JsonObject> {
    require(pageSize in 1..1_000)
    val ids = HashSet<String>()
    val all = ArrayList<JsonObject>()
    var expected: Int? = null
    while (true) {
        val response = fetch(all.size, pageSize)
        val count = response.get("@odata.count").asString.toInt()
        check(count in 0..SENTINEL_PROVIDER_MAX_SKIP + pageSize) { "Sentinel offset/materialization bound; use a narrower scope" }
        check(expected == null || expected == count) { "Sentinel count changed during paging" }
        expected = count
        val rows = requireNotNull(response.getAsJsonArray("value"))
        check(rows.size() <= pageSize && (rows.size() > 0 || all.size == count))
        rows.forEach { row ->
            val item = row.asJsonObject
            val id = item.get("Id").asString
            check(id.isNotBlank() && ids.add(id)) { "Duplicate/missing Sentinel product ID" }
            all.add(item)
        }
        check(all.size <= count)
        val next = response.get("@odata.nextLink")?.takeUnless { it.isJsonNull }?.asString
        if (all.size == count) {
            if (next != null) {
                validateSentinelContinuation(next, filter, pageSize, all.size)
                val tail = fetch(all.size, pageSize)
                check(tail.get("@odata.count").asString.toInt() == count &&
                    tail.getAsJsonArray("value").size() == 0 &&
                    (tail.get("@odata.nextLink") == null || tail.get("@odata.nextLink").isJsonNull)) {
                    "Unexpected Sentinel products beyond reported total"
                }
            }
            if (count > pageSize) check(fetch(0, 1).get("@odata.count").asString.toInt() == count) {
                "Sentinel count changed when rechecked"
            }
            return all
        }
        validateSentinelContinuation(checkNotNull(next) { "Missing Sentinel continuation before reported total" },
            filter, pageSize, all.size)
    }
}
