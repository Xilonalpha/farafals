package com.synthesis.engine.roman

import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

internal data class RomanCgiImagePreview(
    val width: Int, val height: Int, val bitpix: Int, val pixels: DoubleArray,
    val unit: String?, val dateObs: String?, val timeObs: String?, val timeSystem: String?,
    val hdu: Int, val sha256: String,
    val auxiliaryAudit: RomanCgiFitsPreview.AuxiliaryAudit? = null,
)

internal class RomanFitsSource private constructor(val size: Int, private val open: (Int) -> DataInputStream) {
    fun at(offset: Int) = open(offset)
    fun digest(): String {
        val hash=MessageDigest.getInstance("SHA-256")
        at(0).use { input ->
            val buffer=ByteArray(32*1024)
            var remaining=size
            while (remaining>0) {
                val count=minOf(remaining,buffer.size)
                input.readFully(buffer,0,count)
                hash.update(buffer,0,count)
                remaining-=count
            }
        }
        return hash.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
    }
    companion object {
        fun bytes(bytes: ByteArray) = RomanFitsSource(bytes.size) { offset ->
            DataInputStream(bytes.inputStream(offset,bytes.size-offset))
        }
        fun file(file: File, prefix: Int=0): RomanFitsSource {
            val size=file.length()-prefix
            require(prefix>=0 && size in 0..RomanCgiFitsPreview.maxBytes.toLong())
            return RomanFitsSource(size.toInt()) { offset ->
                val stream=FileInputStream(file)
                try {
                    stream.channel.position(prefix.toLong()+offset)
                    DataInputStream(stream.buffered(32*1024))
                } catch (e: Exception) { stream.close(); throw e }
            }
        }
    }
}

/** Bounded display decoder, not a calibration, classification, or source-detection engine. */
internal object RomanCgiFitsPreview {
    const val maxBytes = 16 * 1024 * 1024
    private const val block = 2880
    private const val maxAxis = 2048
    private const val maxPixels = 1_048_576L

    fun parse(bytes: ByteArray) = parse(RomanFitsSource.bytes(bytes))

    fun parse(source: RomanFitsSource): RomanCgiImagePreview {
        require(source.size in block..maxBytes && source.size % block == 0)
        var offset = 0
        var hdu = 0
        var primary = emptyMap<String,String>()
        while (offset < source.size && hdu < 32) {
            val (hdr, base) = header(source, offset)
            if (hdu == 0) require(hdr["SIMPLE"] == "T") else require(!hdr["XTENSION"].isNullOrBlank())
            if (hdu == 0) primary = hdr
            val bitpix = hdr.getValue("BITPIX").toInt()
            require(bitpix in listOf(8,16,32,64,-32,-64))
            val naxis = hdr.getValue("NAXIS").toInt()
            require(naxis in 0..4)
            val axes = List(naxis) { requireNotNull(hdr["NAXIS${it+1}"]?.toLongOrNull()).also { n -> require(n in 0..maxBytes.toLong()) } }
            var count = if(naxis==0) 0L else 1L
            for (dim in axes) {
                require(dim==0L || count <= maxBytes.toLong()/dim)
                count *= dim
            }
            val group = hdr["GCOUNT"]?.toLong() ?: 1L
            val extra = hdr["PCOUNT"]?.toLong() ?: 0L
            require(hdr["GROUPS"]!="T" && group == 1L && extra in 0..maxBytes.toLong())
            val dataBytes = (count + extra) * (kotlin.math.abs(bitpix) / 8)
            val rounded = (dataBytes + block - 1) / block * block
            require(base.toLong()+rounded <= source.size)
            val image = if(hdu==0) naxis>0 else hdr["XTENSION"]=="IMAGE"
            val name = hdr["EXTNAME"].orEmpty().uppercase(java.util.Locale.ROOT)
            if (image && (hdu==0 || name in listOf("SCI","IMAGE",""))) {
                require(naxis==2 && extra==0L && count in 1..maxPixels && axes.all { it in 1..maxAxis.toLong() })
                require(hdr["ZIMAGE"]!="T")
                val scale = hdr["BSCALE"]?.let(::number) ?: 1.0
                val zero = hdr["BZERO"]?.let(::number) ?: 0.0
                val blank = if(bitpix>0) hdr["BLANK"]?.toLong() else null
                val values = source.at(base).use { data -> DoubleArray(count.toInt()) {
                    val integer: Long? = when(bitpix) {
                        8 -> data.readUnsignedByte().toLong()
                        16 -> data.readShort().toLong()
                        32 -> data.readInt().toLong()
                        64 -> data.readLong()
                        else -> null
                    }
                    val digit = integer?.toDouble() ?: if(bitpix == -32) data.readFloat().toDouble() else data.readDouble()
                    if ((integer!=null && integer==blank) || !digit.isFinite()) Double.NaN
                    else (digit*scale+zero).takeIf(Double::isFinite) ?: Double.NaN
                }
                }
                require(values.any(Double::isFinite))
                fun meta(key:String)=hdr[key] ?: primary[key]
                return RomanCgiImagePreview(axes[0].toInt(),axes[1].toInt(),bitpix,values,meta("BUNIT"),
                    meta("DATE-OBS"),meta("TIME-OBS"),meta("TIMESYS"),hdu,
                    source.digest())
                // Orientation, WCS, and time scale are not inferred by this display parser.
            }
            offset = (base + rounded).toInt()
            hdu++
        }
        throw IllegalArgumentException("No supported two-dimensional image HDU")
    }

    data class AuxiliaryAudit(
        val qualityCodes: Map<Int, Int>,
        val finiteScience: Int,
        val finitePositiveCombinedError: Int,
        val finiteScienceWithZeroQualityAndPositiveError: Int,
        val scienceFinitenessQualityDisagreements: Int,
        val finiteBiasEntries: Int,
    )

    /** Diagnostic for the pinned, already verified commissioning L2b only.
     * Raw unsigned DQ codes are not interpreted as universal quality flags. */
    fun auditPinnedL2bAuxiliary(bytes: ByteArray, image: RomanCgiImagePreview) =
        auditPinnedL2bAuxiliary(RomanFitsSource.bytes(bytes),image)

    fun auditPinnedL2bAuxiliary(source: RomanFitsSource, image: RomanCgiImagePreview): AuxiliaryAudit {
        require(source.size == RomanCgiDownload.productBytes && image.sha256 == RomanCgiDownload.sha256)
        require(source.digest()==RomanCgiDownload.sha256)
        require(image.width == 1024 && image.height == 1024 && image.hdu == 1 &&
            image.bitpix == -32 && image.unit == "photoelectron" && image.pixels.size == 1024 * 1024)
        data class Hdu(val headers: Map<String, String>, val dataOffset: Int)
        val hdus = ArrayList<Hdu>(5)
        var offset = 0
        while (offset < source.size) {
            require(hdus.size < 5)
            val (hdr, base) = header(source, offset)
            val axes = hdr.getValue("NAXIS").toInt()
            require(axes in 0..4 && (hdr["PCOUNT"]?.toInt() ?: 0) == 0 &&
                (hdr["GCOUNT"]?.toInt() ?: 1) == 1)
            val elements = (1..axes).fold(if (axes == 0) 0L else 1L) { acc, axis ->
                val n = hdr.getValue("NAXIS$axis").toLong()
                require(n in 1..maxPixels && acc <= maxBytes / n)
                acc * n
            }
            val bitpix = hdr.getValue("BITPIX").toInt()
            require(bitpix in listOf(8, 16, -32))
            val payload = elements * (kotlin.math.abs(bitpix) / 8)
            val end = base + (payload + block - 1) / block * block
            require(end in (offset + 1).toLong()..source.size.toLong())
            hdus.add(Hdu(hdr, base))
            offset = end.toInt()
        }
        require(hdus.size == 5 && offset == source.size)

        fun calibrated(index: Int, name: String?, bitpix: String, axes: List<Int>,
                       bscale: Double = 1.0, bzero: Double = 0.0): Int {
            val (h, offset) = hdus[index]
            require(h["XTENSION"] == "IMAGE" && h["EXTNAME"] == name &&
                h["BITPIX"] == bitpix && h["NAXIS"]?.toIntOrNull() == axes.size &&
                axes.withIndex().all { (i, n) -> h["NAXIS${i + 1}"]?.toIntOrNull() == n } &&
                (h["BSCALE"]?.let(::number) ?: 1.0) == bscale &&
                (h["BZERO"]?.let(::number) ?: 0.0) == bzero && h["BLANK"] == null && h["ZIMAGE"] != "T")
            return offset
        }
        val science = calibrated(1, null, "-32", listOf(1024, 1024))
        require(hdus[1].headers["BUNIT"] == "photoelectron")
        val errors = calibrated(2, "ERR", "-32", listOf(1024, 1024, 1))
        require(hdus[2].headers["LAYER_1"] == "combined_error" &&
            hdus[2].headers["BUNIT"] == "photoelectron")
        val quality = calibrated(3, "DQ", "16", listOf(1024, 1024), bzero = 32768.0)
        val bias = calibrated(4, "BIAS", "-32", listOf(1024))
        val observed = sortedMapOf<Int, Int>()
        var finiteScience = 0
        var validError = 0
        var coincident = 0
        var different = 0
        source.at(science).use { sci -> source.at(errors).use { e -> source.at(quality).use { q ->
        image.pixels.forEach { sample ->
            val raw = sci.readFloat().toDouble()
            val decoded = if (raw.isFinite()) raw * 1.0 + 0.0 else Double.NaN
            require(sample.toBits() == decoded.toBits()) { "Preview pixels do not match the pinned SCI payload" }
            val code = q.readShort().toInt() + 32768
            val err = e.readFloat()
            val usableError = err.isFinite() && err > 0
            val finite = sample.isFinite()
            observed[code] = (observed[code] ?: 0) + 1
            if (finite) finiteScience++
            if (usableError) validError++
            if (finite && usableError && code == 0) coincident++
            if (finite != (code == 0)) different++
        }
        } } }
        val finiteBias = source.at(bias).use { input -> (1..1024).count { input.readFloat().isFinite() } }
        return AuxiliaryAudit(observed, finiteScience, validError, coincident, different, finiteBias)
    }

    private fun number(s:String) = s.replace('D','E').replace('d','e').toDouble().also { require(it.isFinite()) }

    private fun header(source:RomanFitsSource, start:Int): Pair<Map<String,String>,Int> = source.at(start).use { input ->
        val fields=linkedMapOf<String,String>()
        var pos=start
        val raw=ByteArray(80)
        while (pos+80<=source.size && pos-start<block*128) {
            input.readFully(raw)
            val card=raw.decodeToString()
            require(card.length==80 && card.all { it in ' '..'~' })
            val key=card.substring(0,8).trim()
            if (key=="END") return fields to (start+(pos-start+80+block-1)/block*block)
            if (key.isNotEmpty() && card[8]=='=' && card[9]==' ') {
                val rest=card.substring(10).trimStart()
                val value = if(rest.startsWith("'")) {
                    val out=StringBuilder()
                    var i=1
                    var closed=false
                    while(i<rest.length) {
                        val c=rest[i++]
                        if(c=='\'') {
                            if(i<rest.length && rest[i]=='\'') { out.append(c);i++ }
                            else { closed=true;break }
                        } else out.append(c)
                    }
                    require(closed)
                    out.toString().trimEnd()
                } else rest.substringBefore('/').trim()
                if (key in listOf("SIMPLE","XTENSION","BITPIX","NAXIS","PCOUNT","GCOUNT","BSCALE","BZERO","BLANK","EXTNAME","GROUPS","ZIMAGE") ||
                    key.matches(Regex("NAXIS[0-9]+"))) require(key !in fields)
                fields.putIfAbsent(key,value)
            }
            pos+=80
        }
        throw IllegalArgumentException("Missing FITS END header card")
    }
}
