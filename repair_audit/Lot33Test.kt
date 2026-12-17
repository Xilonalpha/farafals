import com.synthesis.engine.astrometry.AstrometryEngine
import com.synthesis.domain.model.exoplanet.*
fun main() {
 val a=AstrometryEngine()
 check(runCatching { a.ttMinusUtcSeconds(63071999999L) }.isFailure)
 check(kotlin.math.abs(a.ttMinusUtcSeconds(63072000000L)-42.184)<1e-10)
 check(kotlin.math.abs(a.ttMinusUtcSeconds(1483228800000L)-69.184)<1e-10)
 val t=StellarLightCurveTemplate("planetary_transit_mandel_agol","test",StellarTemplateCategory.values().first(),"","","","",emptyList(),"","","","")
 for ((u,v) in listOf(-0.1 to 0.2,0.2 to -0.2,0.9 to 0.2)) check(runCatching { t.generateCurve(limbDarkeningU1=u,limbDarkeningU2=v) }.isFailure)
 for ((u,v) in listOf(0.0 to 0.0,0.3 to 0.2,1.0 to 0.0)) check(t.generateCurve(limbDarkeningU1=u,limbDarkeningU2=v).all { it.normalizedFlux.isFinite() && it.normalizedFlux in 0.0..1.0 })
 println("9 checks PASS")
}
