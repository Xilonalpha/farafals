package com.synthesis.service.worker

import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonNull
import com.google.gson.JsonObject
import com.google.gson.JsonPrimitive
import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.synthesis.engine.xilon.HunterEphemeris
import com.synthesis.engine.xilon.HunterProduct
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.io.StringReader
import java.io.Writer
import java.math.BigDecimal
import java.security.DigestOutputStream
import java.security.MessageDigest
import kotlin.math.abs

/** Verify only saved receipt structure and local archive keys, never remote FITS bytes. */
internal object HunterEvidenceIdentity {
    const val REVIEW = "LOCAL_REPEATED_SIGNAL_ONLY_NOT_A_CONFIRMED_PLANET"
    const val MONO = "SINGLE_DIP_SCREEN_ONLY_NOT_A_CONFIRMED_EVENT"
    private val hashPattern = Regex("[0-9a-f]{64}")
    private val archive = Regex("signal_archive_([0-9a-f]{64})")
    private val productFile = Regex("tess[0-9]+-s([0-9]{4})-([0-9]{16})-[0-9]+-s_lc\\.fits")
    private val gson = com.google.gson.GsonBuilder().disableHtmlEscaping().create()

    private fun read(reader: JsonReader, depth: Int): JsonElement {
        require(depth <= 64) { "Receipt structurally too deep" }
        return when (reader.peek()) {
            JsonToken.BEGIN_OBJECT -> JsonObject().apply {
                reader.beginObject()
                while (reader.hasNext()) {
                    val key = reader.nextName()
                    require(!has(key)) { "Ambiguous duplicate JSON property" }
                    add(key, read(reader, depth + 1))
                }
                reader.endObject()
            }
            JsonToken.BEGIN_ARRAY -> JsonArray().apply {
                reader.beginArray()
                while (reader.hasNext()) add(read(reader, depth + 1))
                reader.endArray()
            }
            JsonToken.STRING -> JsonPrimitive(reader.nextString())
            JsonToken.NUMBER -> JsonPrimitive(BigDecimal(reader.nextString()))
            JsonToken.BOOLEAN -> JsonPrimitive(reader.nextBoolean())
            JsonToken.NULL -> { reader.nextNull(); JsonNull.INSTANCE }
            else -> error("Incomplete JSON receipt")
        }
    }

    private fun strict(s: String?): JsonElement? = s?.let {
        runCatching {
            JsonReader(StringReader(it)).use { r ->
                r.strictness = Strictness.STRICT
                read(r, 0).also { require(r.peek() == JsonToken.END_DOCUMENT) }
            }
        }.getOrNull()
    }

    fun obj(s: String?): JsonObject? = strict(s)?.takeIf { it.isJsonObject }?.asJsonObject
    fun array(s: String?): JsonArray? = strict(s)?.takeIf { it.isJsonArray }?.asJsonArray
    fun text(o: JsonObject, key: String): String? =
        o.get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
    private fun decimal(o: JsonObject, key: String): BigDecimal? {
        val token = o.get(key)?.takeIf(JsonElement::isJsonPrimitive)?.asJsonPrimitive ?: return null
        if (!token.isNumber && !token.isString) return null
        return runCatching { BigDecimal(token.asString) }.getOrNull()
    }

    fun integer(o: JsonObject, key: String): Long? =
        runCatching { decimal(o,key)?.longValueExact() }.getOrNull()
    private fun finite(o: JsonObject, key: String): Double? =
        decimal(o,key)?.toDouble()?.takeIf(Double::isFinite)

    fun canonicalHash(value: JsonElement): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val sink = object : OutputStream() {
            override fun write(b: Int) = Unit
            override fun write(b: ByteArray, off: Int, len: Int) = Unit
        }
        fun write(out: Writer, node: JsonElement) {
            when {
                node.isJsonObject -> {
                    out.write("{")
                    node.asJsonObject.entrySet().sortedBy { it.key }.forEachIndexed { index, (key, child) ->
                        if (index > 0) out.write(",")
                        out.write(gson.toJson(key))
                        out.write(":")
                        write(out, child)
                    }
                    out.write("}")
                }
                node.isJsonArray -> {
                    out.write("[")
                    node.asJsonArray.forEachIndexed { index, child ->
                        if (index > 0) out.write(",")
                        write(out, child)
                    }
                    out.write("]")
                }
                node.isJsonPrimitive && node.asJsonPrimitive.isNumber ->
                    out.write(node.asBigDecimal.stripTrailingZeros().toString())
                else -> out.write(gson.toJson(node))
            }
        }
        OutputStreamWriter(DigestOutputStream(sink, digest), Charsets.UTF_8).use { write(it, value) }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun depthIsPhysical(value: Double): Boolean = value > 0.0 && value < 1_000_000.0

    private fun sha(raw: String): String = MessageDigest.getInstance("SHA-256")
        .digest(raw.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }

    fun archiveRow(key: String, raw: String): JsonObject? {
        val expected = archive.matchEntire(key)?.groupValues?.get(1) ?: return null
        return obj(raw)?.takeIf { sha(raw) == expected && review(it) }
    }

    fun ephemeris(o: JsonObject): HunterEphemeris? = runCatching {
        HunterEphemeris(requireNotNull(integer(o, "tic")), requireNotNull(finite(o, "period")),
            requireNotNull(finite(o, "epoch")), requireNotNull(finite(o, "duration")))
    }.getOrNull()

    fun window(o: JsonObject, e: HunterEphemeris): Pair<Double, Double>? {
        if (o.has("startBtjd") != o.has("endBtjd")) return null
        val start = if (o.has("startBtjd")) finite(o, "startBtjd") ?: return null else e.epochBtjd
        val end = if (o.has("endBtjd")) finite(o, "endBtjd") ?: return null else e.epochBtjd
        return (start to end).takeIf { start <= end && (end - start).isFinite() }
    }

    private data class Product(val sector: Int, val file: String, val sha: String, val retained: Long)
    private fun product(o: JsonObject, tic: Long): Product? {
        val sector = integer(o, "sector")?.takeIf { it in 1..9999 }?.toInt() ?: return null
        val file = text(o, "filename") ?: return null
        val match = productFile.matchEntire(file) ?: return null
        if (match.groupValues[1].toIntOrNull() != sector || match.groupValues[2].toLongOrNull() != tic) return null
        val sha = text(o, "sha256")?.takeIf(hashPattern::matches) ?: return null
        if (text(o, "url") != HunterProduct(tic, sector, file).url ||
            text(o, "timeReference") != "BTJD_TDB" || integer(o, "cadenceSeconds") != 120L ||
            text(o, "fluxColumn") != "PDCSAP_FLUX" || text(o, "qualityPolicy") != "QUALITY_ZERO" ||
            text(o, "samplingPolicy") !in setOf("NATIVE_TIMESTAMPS", "LEGACY_TIME_GROUPED")) return null
        val raw = integer(o, "rawCadences")?.takeIf { it > 0 } ?: return null
        val retained = integer(o, "retainedCadences")?.takeIf { it in 1..raw } ?: return null
        return Product(sector, file, sha, retained)
    }

    private fun products(o: JsonObject, key: String, tic: Long): List<Product>? {
        val rows = o.get(key)?.takeIf { it.isJsonArray }?.asJsonArray ?: return null
        if (rows.size() == 0) return null
        return rows.map { product(it.takeIf(JsonElement::isJsonObject)?.asJsonObject ?: return null, tic) ?: return null }
    }

    private fun productLineage(o: JsonObject, tic: Long): List<Product>? {
        val a = products(o, "discoveryProducts", tic) ?: return null
        val b = products(o, "validationProducts", tic) ?: return null
        for ((side, first) in listOf("A" to a.first(), "B" to b.first())) {
            if (integer(o,"sector$side") != first.sector.toLong() || text(o,"file$side") != first.file ||
                text(o,"sha$side") != first.sha) return null
        }
        val both = a + b
        return both.takeIf { both.map(Product::sector).zipWithNext().all { (x,y) -> x < y } &&
            both.map(Product::sha).distinct().size == both.size }
    }

    /** A legacy receipt can lack structured product rows, but an explicitly named
     * file or sector must not contradict its declared TIC or chronology. Missing
     * metadata is unknown, never reconstructed from another observation. */
    fun legacyFileMetadataConsistent(o: JsonObject, tic: Long): Boolean {
        fun present(key: String) = o.get(key)?.isJsonNull == false
        val sectors = mutableListOf<Int?>()
        for (side in listOf("A", "B")) {
            val fileKey = "file$side"
            val sectorKey = "sector$side"
            val declared = if (present(sectorKey)) integer(o, sectorKey)
                ?.takeIf { it in 1..9999 }?.toInt() ?: return false else null
            val fromFile = if (present(fileKey)) {
                val name = text(o, fileKey) ?: return false
                val match = productFile.matchEntire(name) ?: return false
                if (match.groupValues[2].toLongOrNull() != tic) return false
                match.groupValues[1].toIntOrNull()?.takeIf { it > 0 } ?: return false
            } else null
            if (declared != null && fromFile != null && declared != fromFile) return false
            sectors.add(declared ?: fromFile)
        }
        val first = sectors[0]
        val second = sectors[1]
        return first == null || second == null || first < second
    }

    /** Local Hunter has no calibrated FAP, FPP or NFPP. The raw archive
     * remains intact, but a receipt with an unsupported probability claim is
     * not trusted evidence or allowed to suppress later observations. Explicit
     * official mission statistics use their separate event-linked provenance;
     * generic nested local probability names are not such provenance. */
    fun localProbabilityScope(o: JsonObject, allowLegacyNullStatus: Boolean = false): Boolean {
        val unavailable = "UNAVAILABLE_NOT_ESTIMATED"
        val statuses = setOf("fapstatus", "fppstatus", "nfppstatus")
        val values = setOf("fap", "fpp", "nfpp", "falsealarmprobability",
            "falsepositiveprobability", "nearbyfalsepositiveprobability")
        fun isUnavailable(v: JsonElement) = v.isJsonPrimitive && v.asJsonPrimitive.isString &&
            v.asString == unavailable
        fun visit(node: JsonElement): Boolean = when {
            node.isJsonObject -> node.asJsonObject.entrySet().all { (key, value) ->
                val name = key.filterNot { it == '_' || it == '-' }.lowercase(java.util.Locale.ROOT)
                when (name) {
                    in statuses -> isUnavailable(value) || allowLegacyNullStatus && value.isJsonNull
                    in values -> value.isJsonNull || isUnavailable(value)
                    else -> visit(value)
                }
            }
            node.isJsonArray -> node.asJsonArray.all(::visit)
            else -> true
        }
        return visit(o)
    }

    fun review(o: JsonObject): Boolean {
        if (text(o, "review") != REVIEW) return false
        val e = ephemeris(o) ?: return false
        if (window(o,e) == null) return false
        // Absent historical depth stays unknown. A present value is a flux deficit,
        // not a signed contrast, and must be positive and below total extinction.
        if (o.has("depth") && finite(o, "depth")?.let(::depthIsPhysical) != true) return false
        if (o.has("catalogDisposition") && text(o, "catalogDisposition").isNullOrBlank()) return false
        if (!localProbabilityScope(o)) return false
        val a = text(o,"shaA")?.takeIf(hashPattern::matches) ?: return false
        val b = text(o,"shaB")?.takeIf(hashPattern::matches) ?: return false
        if (a == b) return false
        if (o.has("discoveryProducts") || o.has("validationProducts")) return productLineage(o,e.tic) != null
        // Legacy review with declared distinct A/B SHA values, but no linked structured lineage.
        return legacyFileMetadataConsistent(o, e.tic)
    }

    fun reviewProvenance(o: JsonObject): String =
        if (o.has("discoveryProducts")) "PRODUCT_RECEIPTS_STRUCTURALLY_LINKED_BYTES_NOT_RECHECKED"
        else "LEGACY_DECLARED_DIGESTS_ONLY_BYTES_NOT_RECHECKED"

    fun sameProductLineage(a: JsonObject, b: JsonObject): Boolean {
        fun signature(o: JsonObject): List<String>? = runCatching {
            if (!review(o)) return@runCatching null
            val tic = requireNotNull(ephemeris(o)).tic
            productLineage(o,tic)?.map(Product::sha) ?: if (o.has("discoveryProducts") || o.has("validationProducts")) null
            else listOf(requireNotNull(text(o,"shaA")), requireNotNull(text(o,"shaB")))
        }.getOrNull()
        val left = signature(a)
        val right = signature(b)
        return left != null && left == right
    }

    fun mono(o: JsonObject): Boolean {
        val tic = integer(o,"tic")?.takeIf { it > 0 } ?: return false
        if (text(o,"scope") != MONO ||
            o.get("periodDays")?.isJsonNull == false ||
            !localProbabilityScope(o)) return false
        val dips = o.get("candidateDips")?.takeIf(JsonElement::isJsonArray)?.asJsonArray ?: return false
        if (dips.size() != 1) return false
        val dip = dips[0].takeIf(JsonElement::isJsonObject)?.asJsonObject ?: return false
        val sector = integer(dip,"sector")?.takeIf { it in 1..9999 } ?: return false
        if (dip.has("epochBtjd") && finite(dip,"epochBtjd") == null) return false
        if (dip.has("sha256") && text(dip, "sha256")?.matches(hashPattern) != true) return false
        // Timing-only records may omit filename and URL. If supplied, reject
        // contradictory archive metadata even without linked products or a fit.
        fun matchingFile(name: String): Boolean = productFile.matchEntire(name)?.let {
            it.groupValues[1].toLongOrNull() == sector && it.groupValues[2].toLongOrNull() == tic
        } == true
        val declaredFile = if (dip.get("filename")?.isJsonNull == false)
            text(dip,"filename")?.takeIf(::matchingFile) ?: return false else null
        val declaredUrl = if (dip.get("url")?.isJsonNull == false) text(dip,"url") ?: return false else null
        if (declaredUrl != null) {
            val prefix = HunterProduct(tic, sector.toInt(), "").url
            if (!declaredUrl.startsWith(prefix)) return false
            val urlFile = declaredUrl.removePrefix(prefix)
            if (!matchingFile(urlFile) || declaredFile != null && urlFile != declaredFile) return false
        }
        if (!o.has("products") && !dip.has("measurement")) return true // Historical timing-only rows.
        val linked = products(o,"products",tic) ?: return false
        if (text(o,"timeReference") != "BTJD_TDB" || linked.map(Product::sha).distinct().size != linked.size ||
            linked.map(Product::sector).zipWithNext().any { (x,y) -> x >= y }) return false
        val match = linked.singleOrNull { it.sector.toLong() == sector && it.sha == text(dip, "sha256") } ?: return false
        if (declaredFile != null && declaredFile != match.file || declaredUrl != null &&
            declaredUrl != HunterProduct(tic, match.sector, match.file).url) return false
        val m = dip.get("measurement")?.takeIf(JsonElement::isJsonObject)?.asJsonObject ?: return !dip.has("measurement")
        val t = (finite(dip,"epochBtjd") ?: return false)
        val before = finite(m,"beforeBtjd") ?: return false
        val first = finite(m,"firstBelowBtjd") ?: return false
        val last = finite(m,"lastBelowBtjd") ?: return false
        val after = finite(m,"afterBtjd") ?: return false
        if (text(dip,"filename") != match.file ||
            text(dip,"url") != HunterProduct(tic,match.sector,match.file).url ||
            !(before < first && first < last && last < after)) return false
        val expectedLow = (last - first) * 24.0
        val expectedHigh = (after - before) * 24.0
        fun agrees(field: String, expected: Double): Boolean =
            expected.isFinite() && finite(m,field)?.let { abs(it - expected) <= 1e-8 } == true
        if (abs(t - (first + last) / 2.0) > 1e-9 ||
            !agrees("thresholdWidthLowerHours", expectedLow) || !agrees("thresholdWidthUpperHours", expectedHigh)) return false
        val below = integer(m,"belowThresholdCadences") ?: return false
        val usable = integer(m,"distinctUsableCadences") ?: return false
        if (below !in 3..usable || usable > match.retained || usable - below < 2) return false
        if (finite(m,"medianObservedCadenceSeconds")?.let { it > 0.0 } != true ||
            finite(m,"baselineRobustScatterResidual")?.let { it > 0.0 } != true) return false
        val baseline = finite(m,"baselineDetrendedResidual") ?: return false
        val event = finite(m,"eventMedianDetrendedResidual") ?: return false
        if (event >= baseline) return false
        for (field in listOf("dipDepthPpm","firstHalfMedianRelativeDepthPpm","secondHalfMedianRelativeDepthPpm")) {
            val value = m.get(field) ?: return false
            if (!value.isJsonNull && finite(m,field)?.let(::depthIsPhysical) != true) return false
        }
        return listOf("physicalTransitDurationHours","epochUncertaintyBtjdDays","depthUncertaintyPpm")
            .all { m.get(it)?.isJsonNull == true }
    }

    fun monoProvenance(o: JsonObject): String = when {
        !o.has("products") -> "LEGACY_TIMING_RECORD_NO_STRUCTURED_PRODUCT_LINKAGE"
        !o.getAsJsonArray("candidateDips")[0].asJsonObject.has("measurement") ->
            "MONO_DECLARED_PRODUCTS_TIMING_ONLY_BYTES_NOT_RECHECKED"
        else -> "MONO_DECLARED_PRODUCTS_BYTES_NOT_RECHECKED"
    }
}
