import com.synthesis.service.AavsoEtdReportGenerator
import com.synthesis.domain.model.exoplanet.*
fun main() {
 val g=AavsoEtdReportGenerator()
 val s=LiveObservationSession(timeScale=PhotometricTimeScale.BJD_TDB, dataPoints=listOf(PhotometricDataPoint(0.0,2459000.12345678,1.0,0.001)), expectedDurationMinutes=Double.NaN, signalToNoiseRatio=Double.NaN)
 val r=g.generateEtdReport(s)
 check("EXPECTED_DURATION_MIN  : N/A" in r)
 check("SIGNAL_TO_NOISE_SNR    : N/A" in r)
 check("2459000.12345678" in r)
 check("NOT VALIDATED FOR SUBMISSION" in r)
 check("#DATE=DIAGNOSTIC_ONLY" in g.generateAavsoDiagnosticReport(s))
 check(PhotometricTimeScale.BJD_TDB.aavsoDateHeader=="BJD_TDB")
 println("6/6 PASS")
}
