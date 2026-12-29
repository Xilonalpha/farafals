import com.synthesis.engine.validation.TessSpocDvBootstrapImporter as Importer
import com.synthesis.engine.validation.TessSpocEvidenceExport
import java.io.File

/** Replay the output path on two official products without writing through Android SAF. */
fun main(args: Array<String>) {
    require(args.size == 2)
    val products = File(args[0])
    val destination = File(args[1])
    require(products.isDirectory && destination.isDirectory)
    val single = "tess2019141104532-s0012-s0012-0000000307210830-00219_dvr.xml"
    val multi = "tess2018206190142-s0001-s0013-0000000307210830-00226_dvr.xml"
    val first = Importer.ArchiveKey(single, 307210830L, 12, 12, 1, "3.690641", "1625.6199219440216")
    val zero = Importer.ArchiveKey(multi, 307210830L, 1, 13, 1, "3.6906037", "1356.2047550110988")
    val second = zero.copy(tce = 2, periodDays = "7.4506807", epochBtjd = "1355.2894776097305")
    for ((key, expectedHash) in listOf(
        first to "9d58bec4b07a4a61274e080efe5811a8599102aa9caa51bfd3362577c9b7c61a",
        second to "2638425681e9f176d2e503b783b0794818e3c37347c15a86db27c26efc434636",
    )) {
        val n = Importer.readVerifiedDvr(File(products, key.productFilename), key) as Importer.Evidence.Numeric
        check(n.xmlSha256 == expectedHash)
        val export = TessSpocEvidenceExport.fromVerified(n)
        val file = File(destination, export.suggestedFilename)
        export.writeAndVerify(file::outputStream, file::inputStream)
        println(file.name)
    }
    check(Importer.readVerifiedDvr(File(products, multi), zero) ==
        Importer.Evidence.Unavailable(Importer.Reason.ARCHIVE_REPORTED_ZERO))
    check(Importer.readVerifiedDvr(File(products, multi), second.copy(epochBtjd = "1355.2894776097306")) ==
        Importer.Evidence.Unavailable(Importer.Reason.EPHEMERIS_MISMATCH))
}
