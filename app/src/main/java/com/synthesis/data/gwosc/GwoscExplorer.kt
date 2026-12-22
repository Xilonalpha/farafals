package com.synthesis.data.gwosc

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URI
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import javax.net.ssl.HttpsURLConnection
import kotlin.math.abs

internal object GwoscExplorer {
    private const val base = "https://gwosc.org/api/v2/event-versions/"
    const val SAMPLE_HZ = 4096
    const val DURATION = 32
    private val idPattern = Regex("GW[0-9]{6}(?:_[0-9]{6})?-v[1-9][0-9]{0,2}")
    private val detectorPattern = Regex("[A-Z][1-9]")
    data class Event(val id: String, val name: String, val gps: Double, val catalog: String,
        val detectors: List<String>, val source: String, val doi: String?)
    data class Estimate(val name: String, val unit: String, val value: String, val low: String?,
        val high: String?, val isUpperLimit: Boolean, val isLowerLimit: Boolean, val pipeline: String)
    data class Catalog(val event: Event, val estimates: List<Estimate>, val estimatesUnavailable: Boolean)
    data class StrainProduct(val detector: String, val startGps: Long, val source: String)
    data class Strain(val event: Event, val product: StrainProduct, val sha256: String, val samples: DoubleArray)

    fun validId(id: String) = idPattern.matches(id)

    fun catalog(id: String): Catalog {
        require(validId(id))
        val event = parseEvent(id, get(base + id, 512 * 1024).decodeToString())
        return try {
            Catalog(event, parseEstimates(get(event.source + "/parameters", 2 * 1024 * 1024).decodeToString()), false)
        } catch (_: IOException) {
            Catalog(event, emptyList(), true)
        } catch (_: RuntimeException) {
            Catalog(event, emptyList(), true)
        }
    }

    fun downloadStrain(event: Event, detector: String): Strain {
        require(detectorPattern.matches(detector) && detector in event.detectors)
        val index = event.source + "/strain-files?detector=$detector&sample-rate=4&duration=32&file-format=txt"
        val product = parseProduct(event, detector, get(index, 512 * 1024).decodeToString())
        return parseStrain(event, product, get(product.source, 5 * 1024 * 1024))
    }

    private fun JsonObject.str(name: String): String? =
        get(name)?.takeIf { it.isJsonPrimitive }?.asString
    private fun JsonObject.flag(name: String) = str(name) == "true"

    fun parseEvent(id: String, text: String): Event {
        require(validId(id))
        val j = JsonParser.parseString(text).asJsonObject
        val name = requireNotNull(j.str("name"))
        val version = requireNotNull(j.str("version"))
        require("$name-v$version" == id)
        val gps = j.str("gps")?.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 } ?: error("Invalid GPS")
        val detectors = j.getAsJsonArray("detectors").map { it.asString }
        require(detectors.isNotEmpty() && detectors.all(detectorPattern::matches) &&
            detectors.distinct().size == detectors.size)
        val catalog = requireNotNull(j.str("catalog")).also { require(it.isNotBlank()) }
        val doi = j.str("doi")?.takeIf { it.startsWith("https://doi.org/") }
        return Event(id, name, gps, catalog, detectors, base + id, doi)
    }

    fun parseEstimates(text: String): List<Estimate> {
        val j = JsonParser.parseString(text).asJsonObject
        return j.getAsJsonArray("results").flatMap { result ->
            val series = result.asJsonObject
            if (!series.flag("is_preferred")) return@flatMap emptyList()
            val pipeline = series.str("pipeline").orEmpty().ifBlank { series.str("name").orEmpty() }
            series.getAsJsonArray("parameters").mapNotNull { item ->
                val p = item.asJsonObject
                fun num(key: String) = p.str(key)?.takeIf { it.toDoubleOrNull()?.isFinite() == true }
                val name = p.str("name") ?: return@mapNotNull null
                val best = num("best") ?: return@mapNotNull null
                Estimate(name, p.str("unit").orEmpty(), best, num("lower_error"), num("upper_error"),
                    p.flag("is_upper_limit"), p.flag("is_lower_limit"), pipeline)
            }
        }
    }

    fun parseProduct(event: Event, detector: String, text: String): StrainProduct {
        require(detectorPattern.matches(detector) && detector in event.detectors)
        val json = JsonParser.parseString(text).asJsonObject
        val rows = json.getAsJsonArray("results").mapNotNull {
            val row = it.asJsonObject
            if (row.str("detector") != detector || row.str("duration") != "32" ||
                row.str("sample_rate_kHz") != "4" || !row.str("file_format").equals("TXT", true))
                return@mapNotNull null
            val start = row.str("gps_start")?.toLongOrNull() ?: return@mapNotNull null
            if (start !in 1..4_000_000_000 || event.gps < start || event.gps >= start + DURATION)
                return@mapNotNull null
            val url = row.str("download_url") ?: return@mapNotNull null
            val uri = URI(url)
            val file = uri.rawPath.orEmpty().substringAfterLast('/')
            val filePattern = Regex("[A-Z]-${detector}_[A-Za-z0-9_]+-$start-32[.]txt[.]gz")
            val path = uri.rawPath.orEmpty().split('/')
            if (!trusted(uri) || !filePattern.matches(file) || path.size != 7 ||
                path.take(3) != listOf("", "eventapi", "json") || path[3] != event.catalog ||
                path[4] != event.name || path[5] != event.id.substringAfterLast('-')) return@mapNotNull null
            StrainProduct(detector, start, url)
        }.distinct()
        return rows.singleOrNull() ?: throw IOException("Official strain unavailable or ambiguous")
    }

    private fun trusted(uri: URI): Boolean = uri.scheme == "https" && uri.host == "gwosc.org" &&
        uri.port == -1 && uri.rawUserInfo == null && uri.rawFragment == null

    fun parseStrain(event: Event, product: StrainProduct, gzip: ByteArray): Strain {
        val n = SAMPLE_HZ * DURATION
        val samples = DoubleArray(n)
        val raw = GZIPInputStream(gzip.inputStream()).use { bounded(it, 12 * 1024 * 1024) }.decodeToString()
        val header = raw.lineSequence().takeWhile { it.trimStart().startsWith('#') }.take(12).joinToString("\n")
        require(Regex("(?i)\\b${product.detector}\\b").containsMatchIn(header))
        require(Regex("(?i)\\b4096 samples per second\\b").containsMatchIn(header))
        require(Regex("(?i)\\bstarting GPS ${product.startGps} duration 32\\b").containsMatchIn(header))
        var count = 0
        var valid = 0
        raw.lineSequence().forEach { line ->
            val clean = line.trim()
            if (clean.isBlank() || clean.startsWith('#')) return@forEach
            val parts = clean.split(Regex("\\s+"), limit = 3)
            require(count < n && parts.size in 1..2)
            if (parts.size == 2) {
                val timestamp = parts[0].toDouble()
                val expected = product.startGps + count.toDouble() / SAMPLE_HZ
                require(timestamp.isFinite() && abs(timestamp - expected) < 0.000002)
            }
            val value = parts.last()
            samples[count++] = if (value.equals("nan", ignoreCase = true)) Double.NaN
                else value.toDouble().also { require(it.isFinite()); valid++ }
        }
        require(count == n && valid > 0)
        val sha = MessageDigest.getInstance("SHA-256").digest(gzip).joinToString("") { "%02x".format(it) }
        return Strain(event, product, sha, samples)
    }

    fun writeCsv(strain: Strain, stream: java.io.OutputStream) {
        fun cell(value: String) = "\"" + value.replace("\"", "\"\"") + "\""
        val writer = stream.writer(Charsets.UTF_8).buffered()
        val s = strain.product
        writer.write("event_version,detector,sample_hz,source_url,gzip_sha256,segment_start_gps,exporter_build,exporter_application_id,sample_index,strain_h")
        writer.newLine()
        val meta = listOf(strain.event.id, s.detector, SAMPLE_HZ.toString(), s.source, strain.sha256, s.startGps.toString(), com.synthesis.AppBuildIdentity.current.label(),
            com.synthesis.AppBuildIdentity.current.applicationId)
            .joinToString(",") { cell(it) }
        strain.samples.forEachIndexed { index, value ->
            writer.write(meta)
            writer.write(",")
            writer.write(index.toString())
            writer.write(",")
            if (value.isFinite()) writer.write(value.toString())
            writer.newLine()
        }
        writer.flush()
    }

    fun csv(strain: Strain): ByteArray = ByteArrayOutputStream().use {
        writeCsv(strain, it)
        it.toByteArray()
    }

    private fun bounded(input: InputStream, limit: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val block = ByteArray(8192)
        while (true) {
            val n = input.read(block)
            if (n < 0) break
            if (out.size() > limit - n) throw IOException("GWOSC response too large")
            out.write(block, 0, n)
        }
        return out.toByteArray()
    }

    private fun get(url: String, limit: Int): ByteArray {
        val uri = URI(url)
        require(trusted(uri))
        val connection = uri.toURL().openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 12_000
            connection.readTimeout = 16_000
            connection.setRequestProperty("Accept", if (uri.path.endsWith(".gz")) "*/*" else "application/json")
            connection.setRequestProperty("User-Agent", "SINTESYS GWOSC Explorer (https://github.com/Xilonalpha/farafals/issues)")
            if (connection.responseCode != 200 || connection.contentLength > limit) throw IOException("GWOSC HTTP ${connection.responseCode}")
            return connection.inputStream.use { bounded(it, limit) }
        } finally { connection.disconnect() }
    }
}

