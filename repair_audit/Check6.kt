import com.synthesis.domain.model.exoplanet.PhysicalUncertaintyQuantification
fun main() {
 val p=PhysicalUncertaintyQuantification(1.0,0.1,1.0,0.1,300.0,1.0,2.0,0.1,1000.0,1.0,1.0,5)
 val cases=listOf<()->Any>({p.copy(planetRadiusEarth=0.0)},{p.copy(semiMajorAxisAu=-1.0)},{p.copy(equilibriumTempK=0.0)},{p.copy(periodDays=-1.0)},{p.copy(transitDepthPpm=-1.0)},{p.copy(transitDepthPpm=1000001.0)})
 cases.forEach { check(runCatching { it() }.exceptionOrNull() is IllegalArgumentException) }
 check(p.copy(transitDepthPpm=0.0).transitDepthPpm==0.0)
 println("7/7 PASS")
}
