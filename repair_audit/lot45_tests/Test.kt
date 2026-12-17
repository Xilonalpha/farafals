import com.synthesis.engine.exoplanet.*
import com.synthesis.engine.cosmology.*
import com.synthesis.domain.model.cosmology.*
fun main(){
 val b=BlackHoleRelativityEngine()
 for(a in listOf(-0.9999,-0.5,0.0,0.5,0.9999)) { val p=b.computeRelativisticProfile(BlackHoleTarget(spinParameterAStar=a)); check(p.iscoVelocityFractionC in 0.0..1.0); if(a==0.0) check(kotlin.math.abs(p.iscoVelocityFractionC-0.5)<1e-10) }
 val j=JwstTransmissionSpectroscopyEngine(); check(j.synthesizeJwstSpectrum("p","s",1.0,1.0,1.0,300.0,5772.0).spectrumPoints.all{it.transitDepthPpm in 0.0..999999.0}); check(runCatching{j.synthesizeJwstSpectrum("p","s",1.0,1e-12,1.0,300.0,5772.0)}.isFailure)
 val m=SpaceWeatherMagnetosphereEngine(); check(m.evaluateMagnetosphereAndShielding("p","s",1.0,1.0,1.0).estimatedAtmosphericLifetimeGyr.isFinite()); check(runCatching{m.evaluateMagnetosphereAndShielding("p","s",1.0,1e308,1.0)}.isFailure)
 println("PASS: five Kerr spin cases, Schwarzschild velocity, nominal JWST and invalid extended atmosphere")
}
