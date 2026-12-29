import com.synthesis.engine.physics.AstrophysicsConstants as A
fun main() {
 check(A.earthRadiusFromTransitDepth(1.0, 0.0)==0.0)
 check(A.earthRadiusFromTransitDepth(1.0, 1000001.0).isNaN())
 check(A.semiMajorAxisAu(1.0,365.25)==1.0)
 check(A.semiMajorAxisAu(0.0,365.25).isNaN())
 check(A.equilibriumTempK(5772.0,1.0,1.0,1.0)==0.0)
 check(A.equilibriumTempK(5772.0,1.0,1.0,1.1).isNaN())
 check(A.stellarLuminositySun(0.0,5772.0).isNaN())
 check(A.insolationEarthFlux(5772.0,1.0,0.0).isNaN())
 check(A.planckSpectralRadiance(7.5e-6,300.0)>0.0)
 check(A.planckSpectralRadiance(-1.0,300.0).isNaN())
 check(A.studentTTwoTailedPValue(0.0,10)==1.0)
 check(A.studentTTwoTailedPValue(0.0,0).isNaN())
 println("12/12 PASS")
}
