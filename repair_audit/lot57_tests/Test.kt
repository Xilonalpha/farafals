import com.synthesis.service.*
import com.synthesis.domain.model.exoplanet.*
fun main() {
 val p=PhotometricDataPoint(0.0,2459000.0,1.0,Double.NaN)
 val s=LiveObservationSession(candidateName="Test b",hostStar="Test",aavsoObserverCode="ABC",isRealImportedData=true,timeScale=PhotometricTimeScale.BJD_TDB,dataPoints=listOf(p,p.copy(bjdTime=2459000.01)))
 val m=AavsoExoplanetMetadata("Synthesis test","CCD","1x1",30.0,"V",true,true)
 val out=AavsoExoplanetExporter.generate(s,m)
 check(out.contains("#TYPE=EXOPLANET")); check(out.contains("2459000.00000000,1.000000,na"))
 check(runCatching { AavsoExoplanetExporter.generate(s.copy(isRealImportedData=false),m) }.isFailure)
 check(runCatching { AavsoExoplanetExporter.generate(s.copy(dataPoints=listOf(p,p)),m) }.isFailure)
 check(runCatching { AavsoExoplanetExporter.generate(s,m.copy(midpointTimesConfirmed=false)) }.isFailure)
 check(runCatching { AavsoExoplanetExporter.generate(s.copy(hostStar="x\n#TYPE=x"),m) }.isFailure)
 println("6 checks PASS")
}
