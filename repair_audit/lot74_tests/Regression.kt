import com.synthesis.engine.physics.AstrophysicsConstants as A
import kotlin.math.*
fun main(){
 check(abs(A.stellarLuminositySun(1.0,5772.0)-1)<1e-12)
 check(abs(A.insolationEarthFlux(5772.0,1.0,1.0)-1)<1e-12)
 check(A.equilibriumTempK(5772.0,1.0,1.0) in 254.0..256.0)
 check(A.equilibriumTempK(5772.0,1.0,0.001).isNaN())
 check(A.insolationEarthFlux(5772.0,1e150,1e150) in 0.999..1.001)
 check(A.estimateMassEarthWithUncertainty(12.0).estimatedMassEarth.isNaN())
 check(A.estimateMassEarthWithUncertainty(1.0).lower1SigmaMassEarth.isNaN())
 check(A.computeSchulzeMakuchEsi(1.0,5.514,11.186,288.0)==1.0)
 check(A.computeSchulzeMakuchEsi(0.0,5.514,11.186,288.0).isNaN())
 check(A.planckSpectralRadiance(5e-7,5772.0) in 2.5e13..2.7e13)
 println("10 checks PASS")
}
