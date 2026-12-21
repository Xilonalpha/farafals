package com.synthesis.engine.roman

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

internal data class RomanCgiImagePreview(
    val width: Int, val height: Int, val bitpix: Int, val pixels: DoubleArray,
    val unit: String?, val dateObs: String?, val timeObs: String?, val timeSystem: String?,
    val hdu: Int, val sha256: String
)

/** Bounded display decoder, not a calibration, classification, or source-detection engine. */
internal object RomanCgiFitsPreview {
    const val maxBytes = 16 * 1024 * 1024
    private const val block = 2880
    private const val maxAxis = 2048
    private const val maxPixels = 1_048_576L

    fun parse(bytes: ByteArray): RomanCgiImagePreview {
        require(bytes.size in block..maxBytes && bytes.size % block == 0)
        var offset = 0
        var hdu = 0
        var primary = emptyMap<String,String>()
        while (offset < bytes.size && hdu < 32) {
            val (hdr, base) = header(bytes, offset)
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
            require(base.toLong()+rounded <= bytes.size)
            val image = if(hdu==0) naxis>0 else hdr["XTENSION"]=="IMAGE"
            val name = hdr["EXTNAME"].orEmpty().uppercase(java.util.Locale.ROOT)
            if (image && (hdu==0 || name in listOf("SCI","IMAGE",""))) {
                require(naxis==2 && extra==0L && count in 1..maxPixels && axes.all { it in 1..maxAxis.toLong() })
                require(hdr["ZIMAGE"]!="T")
                val scale = hdr["BSCALE"]?.let(::number) ?: 1.0
                val zero = hdr["BZERO"]?.let(::number) ?: 0.0
                val blank = if(bitpix>0) hdr["BLANK"]?.toLong() else null
                val data = ByteBuffer.wrap(bytes,base,dataBytes.toInt()).order(ByteOrder.BIG_ENDIAN)
                val values = DoubleArray(count.toInt()) {
                    val integer: Long? = when(bitpix) {
                        8 -> (data.get().toInt() and 255).toLong()
                        16 -> data.short.toLong()
                        32 -> data.int.toLong()
                        64 -> data.long
                        else -> null
                    }
                    val digit = integer?.toDouble() ?: if(bitpix == -32) data.float.toDouble() else data.double
                    if ((integer!=null && integer==blank) || !digit.isFinite()) Double.NaN
                    else (digit*scale+zero).takeIf(Double::isFinite) ?: Double.NaN
                }
                require(values.any(Double::isFinite))
                fun meta(key:String)=hdr[key] ?: primary[key]
                return RomanCgiImagePreview(axes[0].toInt(),axes[1].toInt(),bitpix,values,meta("BUNIT"),
                    meta("DATE-OBS"),meta("TIME-OBS"),meta("TIMESYS"),hdu,
                    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it.toInt() and 255) })
                // Orientation, WCS, and time scale are not inferred by this display parser.
            }
            offset = (base + rounded).toInt()
            hdu++
        }
        throw IllegalArgumentException("No supported two-dimensional image HDU")
    }

    private fun number(s:String) = s.replace('D','E').replace('d','e').toDouble().also { require(it.isFinite()) }

    private fun header(bytes:ByteArray, start:Int): Pair<Map<String,String>,Int> {
        val fields=linkedMapOf<String,String>()
        var pos=start
        while (pos+80<=bytes.size && pos-start<block*128) {
            val card=bytes.decodeToString(pos,pos+80)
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
