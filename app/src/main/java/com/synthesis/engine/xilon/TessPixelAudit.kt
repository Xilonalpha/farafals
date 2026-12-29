package com.synthesis.engine.xilon

import java.io.DataInputStream
import java.nio.ByteBuffer
import kotlin.math.*

data class PixelAudit(
    val status: String = "NOT_RUN",
    val uri: String? = null,
    val events: Int = 0,
    val offset: Double? = null,
    val controlOffset: Double? = null,
    val diagnostic: String? = null,
    val totalRows: Int = 0,
    val usableRows: Int = 0,
    val controlEvents: Int = 0,
    val collectedPixels: Int? = null,
    val photometricAperturePixels: Int? = null,
    val controlPhase: Double? = null,
    val localizationMethod: String? = null,
    val offsetUncertaintyPixels: Double? = null,
    val sourceSha256: String? = null,
    val gaussianTargetCaptureFraction: Double? = null
)

// Strict rectangular SPOC schema. One row at a time, never allocate the entire TPF.
internal object TessPixelAudit {
    // Limit live event accumulator + difference-image primitive bytes, not a
    // scientific aperture size. Retains the original event-count protection.
    private const val EVENT_BYTES_LIMIT = 16L * 1024L * 1024L
    private const val BYTES_PER_EVENT_PIXEL = 3L * (8L + 4L) + 8L
    internal class PixelLayout internal constructor(val width: Int, val height: Int, val pixels: Int) {
        val rowBytes: Int = 28 + 20*pixels
        val fluxOffset: Int = 16 + 4*pixels
        val qualityOffset: Int = 16 + 20*pixels
        val aperturePaddedBytes: Int = 4*pixels + ((2880L - 4L*pixels % 2880) % 2880).toInt()
        fun matchesMask(header: Map<String,String>): Boolean =
            header["NAXIS1"]?.toIntOrNull() == width && header["NAXIS2"]?.toIntOrNull() == height
    }
    private fun dimensions(raw: String?): Pair<Int,Int>? {
        val match = raw?.let { Regex("""\(\s*([0-9]+)\s*,\s*([0-9]+)\s*\)""").matchEntire(it) } ?: return null
        val w = match.groupValues[1].toIntOrNull() ?: return null
        val h = match.groupValues[2].toIntOrNull() ?: return null
        return (w to h).takeIf { w > 0 && h > 0 }
    }
    internal fun pixelLayout(header: Map<String,String>): PixelLayout? {
        val (w,h) = dimensions(header["TDIM5"]) ?: return null
        val count = w.toLong()*h
        if (count > EVENT_BYTES_LIMIT/BYTES_PER_EVENT_PIXEL) return null
        if ((4..8).any { dimensions(header["TDIM$it"]) != (w to h) }) return null
        val n = count.toInt()
        val layout = PixelLayout(w,h,n)
        val forms = listOf("D","E","J","${n}J","${n}E","${n}E","${n}E","${n}E","J","E","E")
        return layout.takeIf { header["NAXIS1"]?.toIntOrNull() == it.rowBytes &&
            forms.indices.all { j -> header["TFORM${j+1}"] == forms[j] } }
    }
    private class Image(private val layout: PixelLayout) {
        val sum = DoubleArray(layout.pixels)
        private val count = IntArray(layout.pixels)
        private var rows = 0
        private var timeSum = 0.0
        fun add(row: ByteBuffer, localTime: Double) {
            for (i in sum.indices) {
                val flux = row.getFloat(layout.fluxOffset + i*4).toDouble()
                if (flux.isFinite()) {
                    sum[i] += flux
                    count[i]++
                }
            }
            rows++
            timeSum += localTime
        }

        fun meanTime(): Double = if (rows >= 3) timeSum / rows else Double.NaN

        // Do not compare images whose different pixels represent different cadence subsets.
        fun completeMean(i: Int): Double =
            if (count[i] >= 3 && count[i] == rows) sum[i] / count[i] else Double.NaN
    }
    private class Event(private val layout: PixelLayout) {
        val bins = Array(3) { Image(layout) }
        fun difference(collected: BooleanArray): DoubleArray? {
            val postWeight = postReferenceWeight(bins[1].meanTime(), bins[0].meanTime(), bins[2].meanTime())
                ?: return null
            return DoubleArray(layout.pixels) { i ->
                if (!collected[i]) Double.NaN
                else (1 - postWeight) * bins[1].completeMean(i) +
                    postWeight * bins[2].completeMean(i) - bins[0].completeMean(i)
            }.takeIf { image -> image.count { it.isFinite() } >= 3 }
        }
    }
    // Affine interpolation reproduces a linear drift at the actual time centroid
    // of the in-transit sample, including gaps and asymmetric quality filtering.
    internal fun postReferenceWeight(pre: Double, inside: Double, post: Double): Double? {
        if (!pre.isFinite() || !inside.isFinite() || !post.isFinite() || !(pre < inside && inside < post))
            return null
        return ((inside - pre) / (post - pre)).takeIf { it.isFinite() && it > 0 && it < 1 }
    }

    // Descriptive screen: positive selection on these same images is not an
    // independent localization and the across-event SE is not a PRF error bar.
    internal fun offset(images: List<DoubleArray>, x: Double, y: Double, width: Int = 11, height: Int = 11): Double? {
        val n = images.size
        val pixels = width.toLong()*height
        if (width <= 0 || height <= 0 || pixels > Int.MAX_VALUE || n < 3 ||
            images.any { it.size.toLong() != pixels }) return null
        var hits = 0
        var weight = 0.0
        var sx = 0.0
        var sy = 0.0
        for (i in 0 until pixels.toInt()) {
            if (images.any { !it[i].isFinite() }) continue
            val mean = images.sumOf { it[i] } / n
            val se = sqrt(images.sumOf { (it[i]-mean)*(it[i]-mean) } / (n-1) / n)
            if (se > 0 && mean > 3 * se) {
                weight += mean
                sx += mean * (1+i%width)
                sy += mean * (1+i/width)
                hits++
            }
        }
        return if (hits < 3 || weight <= 0) null else hypot(sx/weight-x,sy/weight-y).takeIf { it.isFinite() }
    }

    // Complete windows extend through ±3 transit half-durations. Require disjoint
    // support, including all baseline bins, circularly; 0.5 is reserved for cases
    // where the quarter phase is infeasible and may reveal a genuine secondary.
    internal fun separateControlPhase(half: Double): Double? = when {
        !half.isFinite() || half <= 0 -> null
        6 * half < 0.25 -> 0.25
        6 * half < 0.5 -> 0.5
        else -> null
    }

    internal fun pixelTablePadding(rows: Int, rowBytes: Int = 2448): Int {
        require(rows > 0 && rowBytes > 0 && rowBytes % 4 == 0) { "Invalid PIXELS row count/size" }
        return ((2880L - rows.toLong() * rowBytes % 2880) % 2880).toInt()
    }

    private fun readHeader(input: DataInputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        repeat(64) {
            val block = ByteArray(2880)
            input.readFully(block)
            out.write(block)
            if ((0 until 2880 step 80).any { String(block, it, 8, Charsets.US_ASCII).trim() == "END" })
                return out.toByteArray()
        }
        error("FITS header exceeds 64 blocks")
    }

    private fun header(data: ByteArray): Map<String,String> {
        val fields = mutableMapOf<String,String>()
        var continuedKey: String? = null
        for (i in data.indices step 80) {
            val card = String(data,i,80,Charsets.US_ASCII)
            val key = card.take(8).trim()
            if (key == "END") {
                require(i >= data.size - 2880)
                return fields
            }
            if (key == "CONTINUE" && continuedKey != null) {
                val k = continuedKey
                val part = card.substring(8).trimStart()
                require(part.startsWith("'"))
                val fragment = part.substring(1).substringBefore("'")
                fields[k] = fields.getValue(k).removeSuffix("&") + fragment
                continuedKey = if (fragment.endsWith("&")) k else null
                continue
            }
            continuedKey = null
            if (card.substring(8,10) == "= ") {
                val value = card.substring(10).substringBefore(" /").trim().trim('\'').trim()
                val old = fields.put(key,value)
                require(old == null || old == value)
                if (card.substring(10).trimStart().startsWith("'") && value.endsWith("&")) continuedKey = key
            }
        }
        error("Missing FITS END")
    }

    fun read(input: DataInputStream, tic: String, sector: Int, epoch: Double, period: Double,
             hours: Double, checkActive: () -> Unit): PixelAudit {
        require(epoch.isFinite() && period.isFinite() && period > 0 && hours.isFinite())
        val half = hours / 48.0 / period
        val controlPhase = separateControlPhase(half)
            ?: return PixelAudit("INSUFFICIENT", diagnostic = "NO_DISJOINT_CONTROL_WINDOWS")
        val primary = readHeader(input)
        val a = header(primary)
        require(a["SIMPLE"] == "T" && a["NAXIS"] == "0" && a["SIMDATA"] == "F")
        require(a["TICID"] == tic && a["SECTOR"]?.toIntOrNull() == sector)
        require("CHECKSUM" in a && validFitsChecksum(primary,0,primary.size))
        val ext = readHeader(input)
        val h = header(ext)
        require(h["XTENSION"] == "BINTABLE" && h["EXTNAME"] == "PIXELS" && h["SIMDATA"] == "F")
        require(h["TICID"] == tic && h["TFIELDS"] == "11")
        val layout = requireNotNull(pixelLayout(h)) { "PIXELS rectangular schema or resource limit" }
        val width = layout.width
        val height = layout.height
        for (key in listOf("SECTOR", "CAMERA", "CCD")) {
            h[key]?.let { require(it == a[key]) { "PIXELS $key identity" } }
        }
        require(h["BITPIX"] == "8" && h["NAXIS"] == "2" && h["PCOUNT"] == "0" && h["GCOUNT"] == "1")
        require(h["TTYPE1"] == "TIME" && h["TTYPE5"] == "FLUX" && h["TTYPE9"] == "QUALITY")
        require(h["TUNIT5"] == "e-/s" && "CHECKSUM" in h)
        val names = "TIME TIMECORR CADENCENO RAW_CNTS FLUX FLUX_ERR FLUX_BKG FLUX_BKG_ERR QUALITY POS_CORR1 POS_CORR2".split(" ")
        require(names.indices.all { h["TTYPE${it+1}"] == names[it] }) { "PIXELS TTYPE" }
        require(h["TUNIT2"] == "d" && h["TUNIT4"] == "count" &&
            (5..8).all { h["TUNIT$it"] == "e-/s" } &&
            (10..11).all { h["TUNIT$it"] == "pixel" }) { "PIXELS units" }
        for (i in listOf(1,5,9)) require("TSCAL$i" !in h && "TZERO$i" !in h && "TNULL$i" !in h)
        val clock = requireNotNull(tessLightCurveColumnClock(h, 1, h.getValue("TUNIT1"))) { "Unsupported TESS time unit: ${h["TUNIT1"]}" }
        val x = h.getValue("1CRPX5").toDouble()
        val y = h.getValue("2CRPX5").toDouble()
        require(x in 1.0..width.toDouble() && y in 1.0..height.toDouble())
        val ra = h.getValue("RA_OBJ").toDouble()
        val dec = h.getValue("DEC_OBJ").toDouble()
        require(ra >= 0 && ra < 360 && dec in -90.0..90.0 &&
            ra == h.getValue("1CRVL5").toDouble() && dec == h.getValue("2CRVL5").toDouble()) { "PIXELS WCS" }
        val n = h.getValue("NAXIS2").toInt()
        val paddingSize = pixelTablePadding(n,layout.rowBytes)
        var checksum = 0L
        fun update(b: ByteBuffer) {
            for (i in 0 until b.capacity() step 4) {
                checksum += (b.getInt(i).toLong() and 0xffffffffL)
                checksum = (checksum and 0xffffffffL) + (checksum ushr 32)
            }
        }
        update(ByteBuffer.wrap(ext))
        val windows = Array(2) { mutableMapOf<Long,Event>() }
        val bytes = ByteArray(layout.rowBytes)
        val row = ByteBuffer.wrap(bytes)
        var usable = 0
        var previous = Double.NEGATIVE_INFINITY
        repeat(n) { index ->
            if (index % 128 == 0) checkActive()
            input.readFully(bytes)
            update(row)
            val t = clock.btjd(row.getDouble(0))
            if (!t.isFinite() || row.getInt(layout.qualityOffset) != 0) return@repeat
            require(t > previous)
            previous = t
            if ((0 until layout.pixels).none { row.getFloat(layout.fluxOffset+4*it).isFinite() }) return@repeat
            usable++
            for (j in 0..1) {
                val phase = (t-epoch)/period - j*controlPhase
                require(phase.isFinite() && abs(phase) < (1L shl 52)) { "PIXELS unresolved numerical phase" }
                val k = floor(phase+0.5).toLong()
                val u = (phase-k)/half
                val bin = when {
                    u >= -1 && u < 1 -> 0
                    u >= -3 && u < -1.5 -> 1
                    u >= 1.5 && u < 3 -> 2
                    else -> continue
                }
                require(windows[j].size < 1024 || k in windows[j])
                windows[j].getOrPut(k) {
                    val eventCount = windows.sumOf { it.size }.toLong() + 1
                    require(eventCount * layout.pixels * BYTES_PER_EVENT_PIXEL <= EVENT_BYTES_LIMIT) {
                        "PIXELS accumulator resource limit"
                    }
                    Event(layout)
                }.bins[bin].add(row, u)
            }
        }
        val padding = ByteArray(paddingSize)
        input.readFully(padding)
        update(ByteBuffer.wrap(padding))
        require(checksum == 0xffffffffL) { "PIXELS CHECKSUM" }
        val aperture = readHeader(input)
        val mask = header(aperture)
        require(mask["XTENSION"] == "IMAGE" && mask["EXTNAME"] == "APERTURE" &&
            mask["TICID"] == tic && mask["SIMDATA"] == "F" && mask["BITPIX"] == "32" &&
            mask["NAXIS"] == "2" && layout.matchesMask(mask) &&
            mask["PCOUNT"] == "0" && mask["GCOUNT"] == "1") { "APERTURE schema" }
        val apertureBytes = ByteArray(layout.aperturePaddedBytes)
        input.readFully(apertureBytes)
        require("CHECKSUM" in mask && validFitsChecksum(aperture + apertureBytes,0,aperture.size + apertureBytes.size)) { "APERTURE CHECKSUM" }
        for (key in listOf("SECTOR", "CAMERA", "CCD")) {
            mask[key]?.let { require(it == a[key]) { "APERTURE $key identity" } }
        }
        // TESS Science Data Products Description, Table 15: the collation
        // footprint and the optimal photometry aperture are distinct. Include
        // collected neighbors when localizing a possible contaminant.
        require(listOf("BSCALE", "BZERO", "BLANK").none { it in mask }) { "APERTURE non-native image values" }
        val bitmap = ByteBuffer.wrap(apertureBytes)
        val flags = IntArray(layout.pixels) { bitmap.getInt(4 * it) }
        val collected = BooleanArray(layout.pixels) { flags[it] and 1 != 0 }
        val optimal = BooleanArray(layout.pixels) { flags[it] and 2 != 0 }
        require(flags.all { it >= 0 } && optimal.indices.all { !optimal[it] || collected[it] }) { "APERTURE flags" }
        // Older products may end at APERTURE.
        val first = input.read()
        if (first >= 0) {
            val stream = DataInputStream(java.io.PushbackInputStream(input).apply { unread(first) })
            val tail = readHeader(stream)
            val cr = header(tail)
            require(cr["EXTNAME"] == "TARGET COSMIC RAY" && cr["XTENSION"] == "BINTABLE" &&
                cr["SIMDATA"] == "F" && cr["BITPIX"] == "8" && cr["NAXIS"] == "2" &&
                cr["NAXIS1"] == "12" && cr["PCOUNT"] == "0" && cr["GCOUNT"] == "1" &&
                cr["TFIELDS"] == "4" && (1..4).map { cr["TFORM$it"] } == listOf("J","I","I","E")) { "Cosmic ray schema" }
            val count = cr.getValue("NAXIS2").toInt()
            require(count in 0..1000000 && (count == 0 || "CHECKSUM" in cr)) { "Cosmic ray rows or CHECKSUM" }
            checksum = 0L
            update(ByteBuffer.wrap(tail))
            val block = ByteArray(2880)
            repeat((count + 239)/240) {
                checkActive()
                stream.readFully(block)
                update(ByteBuffer.wrap(block))
            }
            require("CHECKSUM" !in cr || checksum == 0xffffffffL) { "Cosmic ray CHECKSUM" }
            require(input.read() == -1) { "Unexpected trailing FITS data" }
        }
        val signal = windows[0].values.mapNotNull { it.difference(collected) }
        val control = windows[1].values.mapNotNull { it.difference(collected) }
        val collectedCount = collected.count { it }
        val optimalCount = optimal.count { it }
        val adequateMask = collectedCount >= 3 && optimalCount > 0 && collected[(y.roundToInt() - 1) * width + x.roundToInt() - 1]
        // Conditional single-source aperture fraction at nominal TESS target
        // position, not actual dilution. No TESS-band neighbor roster or PRF
        // has been established by the current field audit.
        val capture = TessApertureContamination.capture(optimal.indices.filter { optimal[it] }.map {
            TessApertureContamination.Pixel(1+it%width,1+it/width)
        },x,y).takeIf { adequateMask }
        val distance = offset(signal,x,y,width,height)
        val comparison = offset(control,x,y,width,height)
        val state = when {
            !adequateMask -> "INSUFFICIENT"
            comparison != null -> "CONTROL_ALERT"
            distance == null || control.size < 3 -> "INSUFFICIENT"
            distance >= 1.0 -> "OFFSET_ALERT"
            else -> "NEAR_TARGET"
        }
        val diagnostic = when {
            !adequateMask -> "INSUFFICIENT_APERTURE_COVERAGE"
            signal.size < 3 || control.size < 3 -> "INSUFFICIENT_COMPLETE_WINDOWS"
            distance == null && comparison == null -> "UNRESOLVED_DIFFERENCE_IMAGE"
            comparison != null && controlPhase == 0.5 -> "HALF_PHASE_ALERT_SECONDARY_POSSIBLE"
            else -> null
        }
        return PixelAudit(state,events=signal.size,offset=distance.takeIf { adequateMask },
            controlOffset=comparison.takeIf { adequateMask }, diagnostic=diagnostic, totalRows=n,
            usableRows=usable,controlEvents=control.size,collectedPixels=collectedCount,
            photometricAperturePixels=optimalCount,controlPhase=controlPhase,
            localizationMethod="TEMPORAL_INTERPOLATION_POSITIVE_PIXEL_CENTROID_DIAGNOSTIC",
            gaussianTargetCaptureFraction=capture)
    }
}
