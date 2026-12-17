import com.synthesis.engine.exoplanet.*
fun main() {
 val b=BayesianUncertaintyEngine()
 check(b.calculateUncertainty(100.0,0.0).isNaN())
 check(b.calculateUncertainty(100.0,2.0)==2.0)
 check(b.fitLinearEphemeris(listOf(0,0,1),listOf(2457000.0,2457000.0,2457001.0),listOf(.01,.01,.01))==null)
 check(b.fitLinearEphemeris(listOf(0,1),listOf(2457001.0,2457000.0),listOf(.01,.01))==null)
 check(kotlin.math.abs(b.fitLinearEphemeris(listOf(0,1,2),listOf(2457000.0,2457000.5,2457001.0),listOf(.01,.01,.01))!!.periodDays-.5)<1e-10)
 val c=EnergyBalanceClimateEngine()
 check(c.simulateClimate("test",1.0,.0004,1.0).liquidOceanCoveragePercent.isNaN())
 check(runCatching { c.simulateClimate("test",1.0,.0004,1.0,surfaceWaterFraction=1.1) }.isFailure)
 check(c.simulateClimate("test",1.0,0.0,0.0,surfaceWaterFraction=.5).liquidOceanCoveragePercent.isNaN())
 println("8/8 PASS")
}
