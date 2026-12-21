import com.synthesis.engine.validation.TessSpocDvBootstrapImporter as Importer
import com.synthesis.engine.validation.TessSpocDvBootstrapImporter.ArchiveKey
import com.synthesis.engine.validation.TessSpocDvBootstrapImporter.Evidence
import com.synthesis.engine.validation.TessSpocDvBootstrapImporter.Reason
import java.io.File

private const val SINGLE = "tess2019141104532-s0012-s0012-0000000307210830-00219_dvr.xml"
private const val MULTI = "tess2018206190142-s0001-s0013-0000000307210830-00226_dvr.xml"
private val baseline = ArchiveKey(SINGLE,307210830L,12,12,1,"3.690641","1625.6199219440216")
private val multi = ArchiveKey(MULTI,307210830L,1,13,1,"3.6906037","1356.2047550110988")

fun main(args: Array<String>) {
    fun checkReason(result: Evidence, reason: Reason) {
        check((result as? Evidence.Unavailable)?.reason == reason) { "$result, wanted $reason" }
    }
    fun testXml(p: String?, bootstrapNs: String = "") = """
        <dv:dvTargetResults xmlns:dv="http://www.nasa.gov/2018/TESS/DV" xmlns:wrong="urn:wrong"
          ticId="307210830" simData="false" pipelineTaskId="13131" planetCandidateCount="1" sectorsObserved="0000000000001">
          <dv:planetResults planetNumber="1">
            ${if (p == null) "" else "<${bootstrapNs.ifEmpty {"dv"}}:bootstrapResults significance=\"$p\" transitCount=\"8.0\"/>"}
            <dv:planetCandidate planetNumber="1" orbitalPeriodInDays="3.690641" epochTjd="1625.6199219440216"/>
          </dv:planetResults>
        </dv:dvTargetResults>""".trimIndent()
    fun read(s: String, key: ArchiveKey = baseline) = Importer.readVerifiedDvr(s.toByteArray(),key)
    listOf("-1.0", "NaN", "Inf", "Infinity", "1.01", "-1E-50", "1E-9001").forEach {
        checkReason(read(testXml(it)),Reason.INVALID_BOOTSTRAP)
    }
    checkReason(read(testXml("0.0")),Reason.ARCHIVE_REPORTED_ZERO)
    checkReason(read(testXml("1.2E-5","wrong")),Reason.MISSING_BOOTSTRAP)
    checkReason(read(testXml(null)),Reason.MISSING_BOOTSTRAP)
    checkReason(read(testXml("0.02").replace("simData=\"false\"","simData=\"true\"")),Reason.ARCHIVE_IDENTITY_MISMATCH)
    checkReason(read(testXml("0.02").replace("0000000000001","0100000000001")),Reason.ARCHIVE_IDENTITY_MISMATCH)
    checkReason(read(testXml("0.02"),baseline.copy(firstSector=1)),Reason.INVALID_KEY)
    checkReason(read(testXml("0.02"),baseline.copy(ticId=777)),Reason.INVALID_KEY)
    checkReason(read(testXml("0.02"),baseline.copy(tce=2)),Reason.MISSING_TCE)
    checkReason(read(testXml("0.02"),baseline.copy(periodDays="3.690642")),Reason.EPHEMERIS_MISMATCH)
    checkReason(read(testXml("0.02"),baseline.copy(epochBtjd="1625.6199219440217")),Reason.EPHEMERIS_MISMATCH)
    checkReason(read(testXml("0.02").replace("</dv:planetResults>",
        "<dv:bootstrapResults significance=\"0.03\"/></dv:planetResults>")),Reason.INVALID_BOOTSTRAP)
    checkReason(read(testXml("0.02").replace("<dv:planetCandidate", "<dv:bogus><dv:planetCandidate")
        .replace("1625.6199219440216\"/>", "1625.6199219440216\"/></dv:bogus>")), Reason.EPHEMERIS_MISMATCH)
    checkReason(read("<!DOCTYPE x []>"+testXml("0.01")),
        Reason.INVALID_XML)
    checkReason(Importer.readVerifiedDvr(byteArrayOf(-1,-1),baseline),Reason.INVALID_XML)
    for (invalidCount in listOf("0", "-1", "2.5", "NaN", "2147483648", "1e90")) {
        checkReason(read(testXml("0.02").replace("8.0", invalidCount)), Reason.INVALID_BOOTSTRAP)
    }
    checkReason(read(testXml("0.02").replace(" transitCount=\"8.0\"", "")), Reason.INVALID_BOOTSTRAP)
    check((read(testXml("0.02")) as Evidence.Numeric).bootstrapTransitCount == 8)
    val raw = (read(testXml("1E-800")) as Evidence.Numeric).probabilityText
    check(raw == "1E-800")
    val bucket = "https://stpubdata.s3.us-east-1.amazonaws.com/tess/public/tid/s0012/0000/0003/0721/0830/$SINGLE"
    check(Importer.officialRedirect(302,bucket,SINGLE) == bucket)
    check(Importer.officialRedirect(307,bucket,SINGLE) == bucket)
    check(Importer.officialRedirect(301,bucket,SINGLE) == null)
    check(Importer.officialRedirect(302,bucket,MULTI) == null)
    check(Importer.officialRedirect(302,"https://example.invalid/$SINGLE",SINGLE) == null)
    println("Edge checks complete: invalid/sentinel/mismatch/XXE and exact tiny decimals.")
    if (args.isEmpty()) return
    check(args.size == 1)
    val a = Importer.readVerifiedDvr(File(args[0],SINGLE),baseline) as Evidence.Numeric
    check(a.probabilityText == "2.0070368629055866E-152" && a.pipelineTaskId == 13131L)
    check(a.xmlSha256 == "9d58bec4b07a4a61274e080efe5811a8599102aa9caa51bfd3362577c9b7c61a")
    val b = File(args[0],MULTI)
    checkReason(Importer.readVerifiedDvr(b,multi),Reason.ARCHIVE_REPORTED_ZERO)
    val result = Importer.readVerifiedDvr(b,
        multi.copy(tce=2,periodDays="7.4506807",epochBtjd="1355.2894776097305")) as Evidence.Numeric
    check(result.probabilityText == "1.3491914071858027E-193" && result.pipelineTaskId == 13896L)
    check(result.xmlSha256 == "2638425681e9f176d2e503b783b0794818e3c37347c15a86db27c26efc434636")
    checkReason(Importer.readVerifiedDvr(b,baseline),Reason.ARCHIVE_IDENTITY_MISMATCH)
    println("Real official MAST DVR: S12 TCE 1 exact ${a.probabilityText}; S1–13 TCE 1 archived zero suppressed; S1–13 TCE 2 exact ${result.probabilityText}.")
}
