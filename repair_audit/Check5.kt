import com.synthesis.engine.astrometry.AstrometryEngine
import com.synthesis.engine.normalizer.DataNormalizer
import com.synthesis.domain.model.GeoLocation
fun main() {
 val a=AstrometryEngine(); val n=DataNormalizer()
 check(runCatching { a.equatorialToEcliptic(0.0,91.0) }.isFailure)
 check(runCatching { a.equatorialToGalactic(Double.NaN,0.0) }.isFailure)
 check(runCatching { a.eclipticToEquatorial(0.0,-91.0) }.isFailure)
 check(runCatching { a.equatorialToEcliptic(0.0,0.0) }.isSuccess)
 check(n.calculateAngularSeparationDeg(GeoLocation(0.0,400.0,coordinateFrame="ICRS"),GeoLocation(0.0,0.0,coordinateFrame="ICRS")).isNaN())
 check(kotlin.math.abs(n.calculateAngularSeparationDeg(GeoLocation(0.0,90.0,coordinateFrame="ICRS"),GeoLocation(0.0,0.0,coordinateFrame="ICRS"))-90.0)<1e-9)
 println("6/6 PASS")
}
