import com.synthesis.engine.exoplanet.PeriodicTransitAnalysisEngine
fun main() {
 val e = PeriodicTransitAnalysisEngine()
 val r = e.analyzePeriodicity(List(20) { if (it in 5..8) 0.999 else 1.0 })
 check(!r.isSingleEventDetected && r.noiseModelNote == "NO_ESTIMABLE_NOISE" && r.chiSquaredNuNullable == null)
 println("PASS: zero MAD does not create transit significance")
}
