package com.synthesis.engine.validation

import java.io.File
import java.io.FilterReader
import java.io.InputStream
import java.io.InputStreamReader
import java.io.PushbackReader
import java.security.DigestInputStream
import java.util.concurrent.CancellationException
import java.math.BigDecimal
import java.net.URI
import java.nio.charset.CodingErrorAction
import java.security.MessageDigest
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler

/** Archival SPOC bootstrap result for one exact official TPS TCE. Never a local BLS FAP. */
object TessSpocDvBootstrapImporter {
    private const val NS = "http://www.nasa.gov/2018/TESS/DV"
    private const val DOWNLOAD = "https://mast.stsci.edu/api/v0.1/Download/file?uri=mast%3ATESS%2Fproduct%2F"
    const val MAX_XML_BYTES = 20 * 1024 * 1024
    private val filename = Regex("tess[0-9]{13}-s([0-9]{4})-s([0-9]{4})-([0-9]{16})-[0-9]{5}_dvr[.]xml")
    private val number = Regex("[+-]?(?:[0-9]+(?:[.][0-9]*)?|[.][0-9]+)(?:[eE][+-]?[0-9]{1,4})?")

    /** Use only explicit official DVR TCE identity, not a local detection or TOI/name match. */
    data class ArchiveKey(
        val productFilename: String, val ticId: Long, val firstSector: Int, val lastSector: Int,
        val tce: Int, val periodDays: String, val epochBtjd: String,
    )

    enum class Reason {
        INVALID_KEY, INVALID_XML, ARCHIVE_IDENTITY_MISMATCH, MISSING_TCE, AMBIGUOUS_TCE,
        EPHEMERIS_MISMATCH, MISSING_BOOTSTRAP, INVALID_BOOTSTRAP, ARCHIVE_REPORTED_ZERO,
    }

    sealed interface Evidence {
        class Numeric internal constructor(
            val probabilityText: String, val sourceUrl: String, val key: ArchiveKey,
            val xmlSha256: String, val pipelineTaskId: Long, val bootstrapTransitCount: Int,
            val officialPeriodDaysText: String, val officialEpochBtjdText: String, val sectorsObservedMask: String,
        ) : Evidence
        data class Unavailable(val reason: Reason) : Evidence
    }

    private fun decimal(s: String?): BigDecimal? =
        if (s == null || s.length > 80 || !number.matches(s)) null
        else s.toBigDecimalOrNull()?.takeIf { it.scale() in -2000..2000 }

    fun verifiedSourceUrl(key: ArchiveKey): String? {
        val m = filename.matchEntire(key.productFilename) ?: return null
        val valid = key.ticId > 0 && key.firstSector in 1..9999 &&
            key.lastSector in key.firstSector..9999 && key.tce in 1..999 &&
            m.groupValues[1].toInt() == key.firstSector && m.groupValues[2].toInt() == key.lastSector &&
            m.groupValues[3].toLong() == key.ticId &&
            (decimal(key.periodDays)?.signum() ?: 0) > 0 && (decimal(key.epochBtjd)?.signum() ?: 0) > 0
        return if (valid) DOWNLOAD + key.productFilename else null
    }

    /** Accept only an observed MAST GET redirect to the official STScI data bucket. */
    fun officialRedirect(status: Int, location: String?, productFilename: String): String? {
        if (status !in listOf(302, 307) || location == null || !filename.matches(productFilename)) return null
        val target = try { URI(location) } catch (_: java.net.URISyntaxException) { return null }
        val path = target.rawPath.orEmpty()
        if (target.scheme != "https" || target.host != "stpubdata.s3.us-east-1.amazonaws.com" ||
            target.port != -1 || target.rawUserInfo != null || target.rawQuery != null ||
            target.rawFragment != null || !path.startsWith("/tess/public/tid/") ||
            path.substringAfterLast('/') != productFilename ||
            !path.split('/').drop(1).all { it.matches(Regex("[A-Za-z0-9._-]+")) && it != "." && it != ".." }) return null
        return target.toASCIIString()
    }

    private data class Candidate(
        val number: Int, var identities: Int = 0, var sameNumber: Boolean = false,
        var periodText: String? = null, var epochText: String? = null, var bootstraps: Int = 0,
        var significance: String? = null, var transitCount: String? = null,
    )

    private class DvrHandler(private val key: ArchiveKey) : DefaultHandler() {
        var depth = 0
        var rootSeen = false
        var archiveIdentityMatches = false
        var taskId: Long? = null
        var declaredCount: Int? = null
        var sectorsObservedMask: String? = null
        val tces = mutableListOf<Candidate>()
        private var current: Candidate? = null

        override fun resolveEntity(publicId: String?, systemId: String?): InputSource =
            throw SAXException("External XML entities are not permitted")

        override fun startElement(uri: String, localName: String, qName: String, attrs: Attributes) {
            depth++
            if (depth > 64) throw SAXException("DVR nesting exceeds allowed depth")
            if (depth == 1) {
                if (uri != NS || localName != "dvTargetResults") throw SAXException("Unexpected DVR root")
                rootSeen = true
                taskId = attrs.getValue("pipelineTaskId")?.toLongOrNull()?.takeIf { it > 0 }
                declaredCount = attrs.getValue("planetCandidateCount")?.toIntOrNull()?.takeIf { it in 0..999 }
                // ICD: the first character is sector 0. Unobserved gaps in the searched span are allowed.
                val mask = attrs.getValue("sectorsObserved")
                sectorsObservedMask = mask
                val observed = mask?.indices?.filter { mask[it] == '1' }.orEmpty()
                archiveIdentityMatches = attrs.getValue("ticId")?.toLongOrNull() == key.ticId &&
                    attrs.getValue("simData") == "false" && taskId != null && mask != null &&
                    mask.length in 2..10000 && mask.all { it == '0' || it == '1' } &&
                    observed.isNotEmpty() && observed.all { it in key.firstSector..key.lastSector }
            }
            if (uri != NS) return
            if (depth == 2 && localName == "planetResults") {
                val n = attrs.getValue("planetNumber")?.toIntOrNull()?.takeIf { it in 1..999 }
                    ?: throw SAXException("Missing official TCE number")
                if (tces.size >= 999) throw SAXException("Too many DVR TCEs")
                current = Candidate(n).also { tces.add(it) }
            }
            val c = current ?: return
            if (depth == 3 && localName == "planetCandidate") {
                c.identities++
                c.sameNumber = attrs.getValue("planetNumber")?.toIntOrNull() == c.number
                c.periodText = attrs.getValue("orbitalPeriodInDays")
                c.epochText = attrs.getValue("epochTjd")
            }
            if (depth == 3 && localName == "bootstrapResults") {
                c.bootstraps++
                c.significance = attrs.getValue("significance")
                c.transitCount = attrs.getValue("transitCount")
            }
        }

        override fun endElement(uri: String, localName: String, qName: String) {
            if (depth == 2) current = null
            depth--
        }
    }

    /**
     * Caller fetches only [verifiedSourceUrl] over authenticated HTTPS and must not supply
     * unrelated/user XML as official archive content. This parser verifies document identity,
     * not the network chain; it never substitutes a threshold, SDE, MES, or local estimate.
     */
    fun readVerifiedDvr(xml: ByteArray, key: ArchiveKey): Evidence =
        readVerifiedDvr(xml.size.toLong(), key, {}, xml::inputStream)

    internal fun readVerifiedDvr(xml: File, key: ArchiveKey, ensureReading: () -> Unit = {}): Evidence =
        readVerifiedDvr(xml.length(), key, ensureReading, xml::inputStream)

    private fun readVerifiedDvr(length: Long, key: ArchiveKey, ensureReading: () -> Unit,
                                open: () -> InputStream): Evidence {
        val source = verifiedSourceUrl(key) ?: return Evidence.Unavailable(Reason.INVALID_KEY)
        if (length !in 1L..MAX_XML_BYTES.toLong()) return Evidence.Unavailable(Reason.INVALID_XML)
        val digest = MessageDigest.getInstance("SHA-256")
        val h = try {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
            PushbackReader(InputStreamReader(DigestInputStream(open(), digest), decoder).buffered(), 1).use { raw ->
                val first = raw.read()
                if (first >= 0 && first != 0xFEFF) raw.unread(first)
                // Scan across buffer boundaries before handing each chunk to SAX. Reject declarations
                // consistently on Android and JVM without relying on optional SAX features.
                val reader = object : FilterReader(raw) {
                    var tail = ""
                    override fun read(dst: CharArray, off: Int, len: Int): Int {
                        ensureReading()
                        val size = super.read(dst, off, minOf(len, 8192))
                        if (size > 0) {
                            val sample = tail + String(dst, off, size)
                            if ("<!DOCTYPE" in sample || "<!ENTITY" in sample) throw SAXException("DVR entity declaration")
                            tail = sample.takeLast(8)
                        }
                        return size
                    }
                    override fun read(): Int {
                        val single = CharArray(1)
                        return if (read(single, 0, 1) < 0) -1 else single[0].code
                    }
                    override fun close() = Unit // Outer scope owns the stream.
                }
                val handler = DvrHandler(key)
                val factory = SAXParserFactory.newInstance().apply { isNamespaceAware = true; isValidating = false }
                factory.newSAXParser().parse(InputSource(reader), handler)
                val remainder = CharArray(8192)
                while (reader.read(remainder) >= 0) { /* Validate UTF-8 and hash through EOF. */ }
                handler
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return Evidence.Unavailable(Reason.INVALID_XML)
        }
        if (!h.rootSeen || !h.archiveIdentityMatches) return Evidence.Unavailable(Reason.ARCHIVE_IDENTITY_MISMATCH)
        if (h.declaredCount != h.tces.size) return Evidence.Unavailable(Reason.INVALID_XML)
        val matches = h.tces.filter { it.number == key.tce }
        if (matches.isEmpty()) return Evidence.Unavailable(Reason.MISSING_TCE)
        if (matches.size != 1 || h.tces.map { it.number }.distinct().size != h.tces.size)
            return Evidence.Unavailable(Reason.AMBIGUOUS_TCE)
        val c = matches.single()
        if (c.identities != 1 || !c.sameNumber || decimal(c.periodText)?.compareTo(decimal(key.periodDays)!!) != 0 ||
            decimal(c.epochText)?.compareTo(decimal(key.epochBtjd)!!) != 0)
            return Evidence.Unavailable(Reason.EPHEMERIS_MISMATCH)
        if (c.bootstraps == 0 || c.significance == null) return Evidence.Unavailable(Reason.MISSING_BOOTSTRAP)
        val p = decimal(c.significance)
        if (c.bootstraps != 1 || p == null || p.signum() < 0 || p.compareTo(BigDecimal.ONE) > 0)
            return Evidence.Unavailable(Reason.INVALID_BOOTSTRAP)
        // The archive stores rounded finite numeric output. A literal zero is not proof of no risk.
        if (p.signum() == 0) return Evidence.Unavailable(Reason.ARCHIVE_REPORTED_ZERO)
        // ICD Table 41: actual number of transits used, not a local cadence count.
        // Official XML writes count as an integral decimal (e.g. 8.0).
        val transitCount = decimal(c.transitCount)?.let { runCatching { it.intValueExact() }.getOrNull() }
            ?.takeIf { it > 0 } ?: return Evidence.Unavailable(Reason.INVALID_BOOTSTRAP)
        val sha256 = digest.digest().joinToString("") { "%02x".format(it) }
        return Evidence.Numeric(
            c.significance!!, source, key, sha256, h.taskId!!, transitCount,
            c.periodText!!, c.epochText!!, h.sectorsObservedMask!!
        )
    }
}
