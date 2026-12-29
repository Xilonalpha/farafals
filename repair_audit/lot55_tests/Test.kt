import com.synthesis.service.*
import com.synthesis.domain.model.exoplanet.*
fun main() {
 val s=LiveObservationSession(candidateName="test",isRealImportedData=true,aavsoObserverCode="ABC",comparisonStarMag=12.0,checkStarMag=13.0,timeScale=PhotometricTimeScale.BJD_TDB,dataPoints=listOf(PhotometricDataPoint(0.0,2459000.0,1.0,1e-8)),isInstrumentalFluxRatioCalibrated=true)
 val r=AavsoEtdReportGenerator().generateAavsoReport(s)
 check(r.contains("DIAGNOSTIC_ONLY")); val row=r.lines().first{it.startsWith("test,")}.split(','); check(row[8]=="na" && row[10]=="na"); check(row[3].toDouble()>0); println("PASS: diagnostic time scale, instrumental metadata, small uncertainty")
}
