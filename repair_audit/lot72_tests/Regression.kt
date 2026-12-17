import com.synthesis.engine.cosmology.BlackHoleRelativityEngine
import com.synthesis.domain.model.cosmology.BlackHoleTarget
import kotlin.math.*
fun main(){
 val e=BlackHoleRelativityEngine(); val t=BlackHoleTarget(massSolar=1.0, distanceMpc=1.0, spinParameterAStar=0.0)
 val p=e.computeRelativisticProfile(t)
 check(abs(p.iscoRadiusKm/p.schwarzschildRadiusKm-3)<1e-12); println("PASS Schwarzschild ISCO")
 check(abs(p.iscoVelocityFractionC-0.5)<1e-12); println("PASS local velocity")
 check(abs(p.penroseEnergyEfficiencyPercent-100*(1-sqrt(8.0/9)))<1e-12); println("PASS efficiency")
 val k=e.computeRelativisticProfile(t.copy(spinParameterAStar=0.9)); check(k.shadowDiameterMicroArcsec==p.shadowDiameterMicroArcsec); println("PASS reference shadow")
 check(runCatching{e.computeRelativisticProfile(t.copy(distanceMpc=1e-30))}.isFailure); println("PASS near observer rejected")
 check(runCatching{e.computeRelativisticProfile(t.copy(distanceMpc=Double.MAX_VALUE))}.isFailure); println("PASS overflow rejected")
}
