import com.synthesis.engine.cosmology.BigBangCosmologyEngine
import kotlin.math.abs
fun main() {
 val e=BigBangCosmologyEngine(); val a=e.evaluateAtRedshift(0.0)
 check(a.lookbackTimeBillionYears==0.0 && a.comovingDistanceMpc==0.0); println("PASS origin")
 check(a.ageAtZBillionYears in 13.79..13.81); println("PASS age")
 val b=e.evaluateAtRedshift(1e-16)
 check(abs(b.lookbackTimeBillionYears/(e.hubbleTimeGyr*1e-16)-1)<1e-8); println("PASS tiny redshift")
 val c=e.evaluateAtRedshift(2.0)
 check(abs(c.luminosityDistanceMpc/c.angularDiameterDistanceMpc-9)<1e-12); println("PASS distance duality")
 check(abs(c.ageAtZBillionYears+c.lookbackTimeBillionYears-a.ageAtZBillionYears)<1e-7); println("PASS age closure")
 check(abs(c.matterDensityFractionAtZ+c.radiationFractionAtZ+c.darkEnergyFractionAtZ-1)<1e-12); println("PASS density closure")
}
