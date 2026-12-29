import com.synthesis.domain.model.exoplanet.PhysicalUncertaintyQuantification
fun main() {
 fun model(depth:Double, chi:Double)=PhysicalUncertaintyQuantification(1.0,0.1,1.0,0.1,300.0,10.0,10.0,0.1,depth,1.0,chi,10)
 check(runCatching { model(1e6,1.0) }.isFailure)
 check(runCatching { model(-1.0,1.0) }.isFailure)
 check(model(999999.0,0.0).formatLatexString().endsWith("0.00"))
 check(model(0.0,Double.NaN).formatLatexString().endsWith("\\text{N/A}"))
 println("4/4 PASS")
}
