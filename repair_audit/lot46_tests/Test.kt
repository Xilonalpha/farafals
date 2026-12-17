import com.synthesis.engine.cosmology.BigBangCosmologyEngine
fun main() {
 val e=BigBangCosmologyEngine()
 check(kotlin.math.abs(e.dimensionlessHubbleE(0.0)-1)<1e-12)
 check(e.evaluateAtRedshift(1e-17).comovingDistanceMpc>0)
 check(e.evaluateAtRedshift(1.0).lookbackTimeBillionYears>0)
 check(e.evaluateAtRedshift(1089.8).radiationFractionAtZ>0)
 check(runCatching { e.evaluateAtRedshift(Double.MAX_VALUE) }.isFailure)
 println("5/5 PASS")
}
