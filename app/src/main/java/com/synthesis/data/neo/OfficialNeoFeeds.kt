package com.synthesis.data.neo

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URL
import java.security.MessageDigest
import java.time.Instant
import javax.net.ssl.HttpsURLConnection

/** Serializes official JPL SSD requests across the app's asteroid tools. */
internal object JplRequestGate { val lock = Any() }

internal object OfficialNeoFeeds {
    enum class Feed(val title: String, val url: String, val isJpl: Boolean) {
        JPL_CLOSE("NASA/JPL · CAD",
            "https://ssd-api.jpl.nasa.gov/cad.api?date-min=now&date-max=%2B30&dist-max=0.05&body=Earth&neo=true&sort=date&limit=20", true),
        JPL_RISK("NASA/JPL · Sentry", "https://ssd-api.jpl.nasa.gov/sentry.api", true),
        ESA_CLOSE("ESA NEOCC · Close approaches",
            "https://neo.ssa.esa.int/PSDB-portlet/download?file=esa_upcoming_close_app", false),
        ESA_RISK("ESA NEOCC · Risk list",
            "https://neo.ssa.esa.int/PSDB-portlet/download?file=esa_risk_list", false),
    }

    data class Row(val designation: String, val name: String, val text: String)
    data class Snapshot(
        val rows: List<Row>, val scope: String, val providerUpdated: String?,
        val receivedUtc: Instant? = null, val originalText: String? = null
    )

    fun fetch(feed: Feed, appVersion: String): Snapshot {
        val text = if (feed.isJpl) synchronized(JplRequestGate.lock) { request(feed.url, appVersion) }
        else request(feed.url, appVersion)
        return parse(feed, text).copy(receivedUtc = Instant.now(), originalText = text)
    }

    fun export(feed: Feed, snapshot: Snapshot): ByteArray {
        val raw = requireNotNull(snapshot.originalText)
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
        return JsonObject().apply {
            addProperty("schema", "sintesys-neo-archive-v1")
            addProperty("kind", "published_provider_feed")
            addProperty("provider", feed.title)
            addProperty("source_url", feed.url)
            addProperty("retrieved_utc", requireNotNull(snapshot.receivedUtc).toString())
            addProperty("provider_updated", snapshot.providerUpdated)
            addProperty("scope", snapshot.scope)
            addProperty("parsed_rows", snapshot.rows.size)
            addProperty("body_format", if (feed.isJpl) "json" else "provider_text")
            addProperty("body_text_sha256_utf8", digest)
            addProperty("original_body_text", raw)
        }.toString().toByteArray(Charsets.UTF_8)
    }

    fun parse(feed: Feed, text: String): Snapshot = when (feed) {
        Feed.JPL_CLOSE -> jplClose(text)
        Feed.JPL_RISK -> jplRisk(text)
        Feed.ESA_CLOSE -> esa(text, risk = false)
        Feed.ESA_RISK -> esa(text, risk = true)
    }

    private fun JsonObject.str(name: String): String =
        get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
    private fun probability(value: String): String {
        require(value.toBigDecimalOrNull()?.let { it.signum() >= 0 && it <= java.math.BigDecimal.ONE } == true)
        return value
    }
    private fun nonnegative(value: String): String {
        require(value.toBigDecimalOrNull()?.signum()?.let { it >= 0 } == true)
        return value
    }

    private fun jplClose(text: String): Snapshot {
        val json = jplJson(text, "NASA/JPL SBDB Close Approach Data API", "1.5")
        val count = json.str("count").toInt()
        require(count >= 0)
        val fields = json.getAsJsonArray("fields")?.map { it.asString }.orEmpty()
        if (count > 0) require(setOf("des", "cd", "dist", "v_rel").all(fields::contains))
        val data = json.getAsJsonArray("data")?.toList().orEmpty()
        require(data.size == count)
        val rows = data.map { record ->
            val values = record.asJsonArray
            require(values.size() == fields.size)
            fun get(n: String) = values[fields.indexOf(n)].asString
            val d = get("des").trim().also { require(it.isNotBlank()) }
            Row(d, d, "${get("cd")} TDB · ${nonnegative(get("dist"))} au · ${nonnegative(get("v_rel"))} km/s")
        }
        val total = json.str("total").toIntOrNull()?.also { require(it >= count) }
        return Snapshot(rows, "Pământ · următoarele 30 de zile · ≤ 0,05 au · ${total?.let { "$count / $it" } ?: count} rezultate", null)
    }

    private fun jplRisk(text: String): Snapshot {
        val json = jplJson(text, "NASA/JPL Sentry Data API", "2.0")
        val count = json.str("count").toInt()
        val data = json.getAsJsonArray("data")?.toList().orEmpty()
        require(count >= 0 && data.size == count)
        val rows = data.map { entry ->
            val row = entry.asJsonObject
            val d = row.str("des").trim().also { require(it.isNotBlank()) }
            val range = row.str("range")
            val p = probability(row.str("ip"))
            Row(d, row.str("fullname").trim().ifBlank { d },
                "IP cumulată $p · interval $range · Palermo max. ${row.str("ps_max").ifBlank { "N/A" }} · Torino max. ${row.str("ts_max").ifBlank { "N/A" }}")
        }
        return Snapshot(rows, "Soluții de impact virtuale publicate de JPL · $count obiecte", null)
    }

    private fun jplJson(text: String, source: String, version: String): JsonObject =
        JsonParser.parseString(text).asJsonObject.also {
            val signature = it.getAsJsonObject("signature")
            require(!it.has("error") && signature.str("source") == source && signature.str("version") == version)
        }

    private val date = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
    private val epoch = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2}")
    private val update = Regex("Last Update: ([0-9]{4}-[0-9]{2}-[0-9]{2} [0-9]{2}:[0-9]{2} UTC)")
    private fun esa(text: String, risk: Boolean): Snapshot {
        val lines = text.trim().lines()
        val updated = update.matchEntire(lines.first().trim())?.groupValues?.get(1)
            ?: error("Missing ESA update")
        val header = lines.take(8).joinToString(" ")
        require(if (risk) "IP cum" in header && "IP max" in header else "Miss Distance" in header && "Rel. vel" in header)
        val rows = lines.drop(1).filterNot(String::isBlank).mapNotNull { line ->
            val fields = line.split('|').map(String::trim)
            val index = if (risk) 3 else 1
            if (fields.size <= index || !(if (risk) epoch else date).matches(fields[index])) return@mapNotNull null
            val first = fields[0].split(Regex("\\s{2,}"), limit = 2)
            val d = first[0].also { require(it.isNotBlank()) }
                .replace(Regex("^([0-9]{4})([A-Z]{2}[0-9]*)$"), "$1 $2")
            if (risk) {
                require(fields.size >= 11)
                val p = probability(fields[9])
                Row(d, fields[0],
                    "IP cumulată $p · interval ${fields[8]} · IP max. ${probability(fields[4])} (${fields[3]}) · Palermo max. ${fields[5]} · Torino ${fields[6].ifBlank { "N/A" }}")
            } else {
                require(fields.size >= 10)
                Row(d, fields[0],
                    "${fields[1]} · ${nonnegative(fields[2])} km · ${nonnegative(fields[3])} au · ${nonnegative(fields[9])} km/s")
            }
        }
        // An unrecognized response or a schema change must not masquerade as an empty safety list.
        require(rows.isNotEmpty())
        return Snapshot(rows, if (risk) "Lista ESA obișnuită · ${rows.size} obiecte" else
            "Apropieri viitoare publicate de ESA · ${rows.size} intrări", updated)
    }

    private fun request(url: String, appVersion: String): String {
        val c = URL(url).openConnection() as HttpsURLConnection
        try {
            c.instanceFollowRedirects = false
            c.connectTimeout = 12_000
            c.readTimeout = 12_000
            c.setRequestProperty("User-Agent", "SINTESYS/$appVersion (https://github.com/Xilonalpha/farafals/issues)")
            val status = c.responseCode
            if (status != 200) throw IOException("HTTP $status")
            val max = 4 * 1024 * 1024
            if (c.contentLength > max) throw IOException("Oversized official response")
            val out = ByteArrayOutputStream()
            c.inputStream.use { input ->
                val bytes = ByteArray(8192)
                while (true) {
                    val n = input.read(bytes)
                    if (n < 0) break
                    if (out.size() > max - n) throw IOException("Oversized official response")
                    out.write(bytes, 0, n)
                }
            }
            return out.toString(Charsets.UTF_8.name())
        } finally { c.disconnect() }
    }
}
