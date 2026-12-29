import java.nio.ByteBuffer
    internal data class FitsCalibration(val scale: Double, val zero: Double, val missing: Long?)

    internal fun fitsCalibration(header: Map<String, String>, n: Int, code: Char): FitsCalibration? {
        fun number(key: String, default: Double): Double? = if (key !in header) default
            else header[key]?.replace('D', 'E')?.replace('d', 'e')?.toDoubleOrNull()?.takeIf { it.isFinite() }
        val scale = number("TSCAL$n", 1.0) ?: return null
        val zero = number("TZERO$n", 0.0) ?: return null
        val missing = if ("TNULL$n" in header) header["TNULL$n"]?.toLongOrNull() ?: return null else null
        if (missing != null && !when (code) {
            'B' -> missing in 0L..255L
            'I' -> missing in Short.MIN_VALUE.toLong()..Short.MAX_VALUE.toLong()
            'J' -> missing in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()
            'K' -> true
            else -> false
        }) return null
        return FitsCalibration(scale, zero, missing)
    }

    internal fun readCalibratedFitsNumber(buf: ByteBuffer, pos: Int, code: Char, cal: FitsCalibration): Double {
        val integer = when (code) {
            'B' -> (buf.get(pos).toInt() and 255).toLong()
            'I' -> buf.getShort(pos).toLong()
            'J' -> buf.getInt(pos).toLong()
            'K' -> buf.getLong(pos)
            else -> null
        }
        if (integer != null && integer == cal.missing) return Double.NaN
        val raw = integer?.toDouble() ?: when (code) {
            'D' -> buf.getDouble(pos)
            'E' -> buf.getFloat(pos).toDouble()
            else -> Double.NaN
        }
        if (!raw.isFinite()) return Double.NaN
        // Decimal arithmetic preserves integer precision before offset cancellation.
        val physical = if (integer != null && code == 'K') {
            java.math.BigDecimal.valueOf(integer).multiply(java.math.BigDecimal.valueOf(cal.scale))
                .add(java.math.BigDecimal.valueOf(cal.zero)).toDouble()
        } else raw * cal.scale + cal.zero
        return physical.takeIf { it.isFinite() } ?: Double.NaN
    }


fun main() {
 val b=ByteBuffer.allocate(8)
 val c=fitsCalibration(mapOf("TSCAL1" to "2D0", "TZERO1" to "10", "TNULL1" to "-32768"),1,'I')!!
 check(readCalibratedFitsNumber(b.putShort(0,3),0,'I',c)==16.0)
 check(readCalibratedFitsNumber(b.putShort(0,-32768),0,'I',c).isNaN())
 check(fitsCalibration(mapOf("TNULL1" to "0"),1,'D')==null)
 check(fitsCalibration(mapOf("TNULL1" to "256"),1,'B')==null)
 check(fitsCalibration(mapOf("TSCAL1" to "NaN"),1,'I')==null)
 check(readCalibratedFitsNumber(b.put(0,-1),0,'B',FitsCalibration(1.0,0.0,null))==255.0)
 check(readCalibratedFitsNumber(b.putDouble(0,Double.MAX_VALUE),0,'D',FitsCalibration(2.0,0.0,null)).isNaN())
 check(readCalibratedFitsNumber(b.putLong(0,9007199254740993L),0,'K',FitsCalibration(1.0,-9007199254740992.0,null))==1.0)
 println("8/8 PASS")
}
