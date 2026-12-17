import com.synthesis.service.FitsImageParser
fun main() {
 fun fits(vararg extra: String): ByteArray {
  val h = (listOf("SIMPLE  = T", "BITPIX  = 16", "NAXIS   = 2", "NAXIS1  = 2", "NAXIS2  = 1") + extra + "END").joinToString(""){it.padEnd(80)}.padEnd(2880).toByteArray()
  return h + byteArrayOf(0,1,0,2)
 }
 val p=FitsImageParser()
 val a=p.parseFitsImage(fits("BZERO   = 1D8", "BSCALE  = 1D-1"))
 check(a.getPixelDouble(0,0)==100000000.1); println("scaled precision PASS")
 check(a.getPixelDouble(1,0)==100000000.2); println("second pixel PASS")
 check(p.parseFitsImage(fits("BLANK   = 1", "BZERO   = 1D8")).getPixelDouble(0,0).isNaN()); println("blank PASS")
 check(p.parseFitsImage(fits("BSCALE  = 1D308")).getPixelDouble(1,0).isNaN()); println("overflow PASS")
 check(p.parseFitsHeader(fits()).expTimeSeconds.isNaN()); println("unknown exposure PASS")
 check(runCatching { p.parseFitsHeader(fits().copyOf(500)) }.isFailure); println("truncated header PASS")
}
