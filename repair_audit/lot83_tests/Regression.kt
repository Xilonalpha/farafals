import com.synthesis.domain.model.exoplanet.tsmScreeningTier
fun main() {
 val cases = listOf(Triple(1.0,11.0,"TIER 1 TERRESTRIAL"),Triple(1.0,10.0,"SUB-PRAG"),Triple(1.0,100.0,"TIER 1 TERRESTRIAL"),Triple(1.5,91.0,"TIER 1 GOLD"),Triple(4.0,90.0,"TIER 2 SILVER (intern)"),Triple(4.0,15.0,"TIER 3 BRONZE (intern)"),Triple(10.0,100.0,"ÎN AFARA EȘANTIONULUI KEMPTON"),Triple(2.0,Double.NaN,"DATE INVALIDE"))
 cases.forEach { (r,t,e) -> check(tsmScreeningTier(r,t)==e) }; println("8/8 PASS")
}
