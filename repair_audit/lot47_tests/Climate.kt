import com.synthesis.engine.exoplanet.EnergyBalanceClimateEngine
fun main() {
 val e=EnergyBalanceClimateEngine()
 val hot=e.simulateClimate("test",2.0,0.01,1.0,surfaceWaterFraction=0.5)
 check(hot.iceFreeSurfaceFractionPercent==100.0)
 check(hot.liquidOceanCoveragePercent==0.0 || hot.liquidOceanCoveragePercent.isNaN())
 check(e.simulateClimate("test",1e-20,0.0,0.0).meanSurfaceTempC < -273.14)
 check(e.simulateClimate("test",1.0,0.0,0.0).liquidOceanCoveragePercent.isNaN())
 check(runCatching { e.simulateClimate("test",Double.MAX_VALUE,0.0,0.0) }.isFailure)
 println("5 checks PASS")
}
