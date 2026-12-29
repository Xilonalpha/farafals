import com.synthesis.domain.model.exoplanet.*
fun main() {
 val t=StellarLightCurveTemplate("gravitational_microlensing_paczynski","test",StellarTemplateCategory.GRAVITATIONAL_MICROLENSING,"","","","",emptyList(),"","","","")
 for (u in listOf(1e-200,0.3,1e4,1e150)) {
  val c=t.generateCurve(101,250000.0,0.3,paczynskiU0=u)
  check(c.all { it.normalizedFlux.isFinite() && it.normalizedFlux in 1.0..1.25 })
  check(kotlin.math.abs(c[50].normalizedFlux-1.25)<1e-12)
  check(kotlin.math.abs(c.first().normalizedFlux-c.last().normalizedFlux)<1e-12)
 }
 println("12 checks PASS")
}
