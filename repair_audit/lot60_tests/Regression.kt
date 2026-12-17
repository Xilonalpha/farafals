    internal fun fitsIdentityColumn(header: Map<String, String>, n: Int): Boolean {
        fun identity(key: String, expected: Double): Boolean =
            !header.containsKey(key) || header[key]?.replace('D', 'E')?.toDoubleOrNull() == expected
        return identity("TSCAL$n", 1.0) && identity("TZERO$n", 0.0) && !header.containsKey("TNULL$n")
    }

    internal fun checkedFitsDataSize(bitpix: Int, naxis: Int, pcount: Long, header: Map<String, String>, remaining: Long): Long? {
        if (bitpix !in setOf(8, 16, 32, 64, -32, -64) || naxis !in 0..999 || pcount < 0 || remaining < 0) return null
        val axes = (1..naxis).map { header["NAXIS$it"]?.toLongOrNull()?.takeIf { n -> n >= 0 } ?: return null }
        var product = if (naxis == 0 || axes.any { it == 0L }) 0L else 1L
        if (product != 0L) for (axis in axes) {
            if (product > Long.MAX_VALUE / axis) return null
            product *= axis
        }
        val width = kotlin.math.abs(bitpix) / 8L
        if (pcount > Long.MAX_VALUE - product || product + pcount > remaining / width) return null
        return (product + pcount) * width
    }


fun main() {
 check(checkedFitsDataSize(8,2,4,mapOf("NAXIS1" to "10","NAXIS2" to "20"),204)==204L)
 check(checkedFitsDataSize(8,2,0,mapOf("NAXIS1" to "9223372036854775807","NAXIS2" to "2"),100)==null)
 check(checkedFitsDataSize(8,1,0,mapOf("NAXIS1" to "-1"),100)==null)
 check(checkedFitsDataSize(8,1,0,emptyMap(),100)==null)
 check(checkedFitsDataSize(16,1,0,mapOf("NAXIS1" to "51"),100)==null)
 check(checkedFitsDataSize(8,0,0,emptyMap(),0)==0L)
 check(fitsIdentityColumn(mapOf("TSCAL1" to "1D0"),1))
 check(!fitsIdentityColumn(mapOf("TZERO1" to "2"),1))
 check(!fitsIdentityColumn(mapOf("TNULL1" to "-999"),1))
 check(!fitsIdentityColumn(mapOf("TSCAL1" to "bad"),1))
 println("10/10 PASS")
}
