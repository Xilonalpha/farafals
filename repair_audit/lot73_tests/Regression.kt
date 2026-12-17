import com.synthesis.engine.physics.AstrophysicsConstants as A
import kotlin.math.*
fun main() {
 val a=A.semiMajorAxisAu(1.0,365.25)
 check(abs(a-0.9999874)<0.000001)
 check(abs(A.semiMajorAxisTwoBodyAu(1.0,1.0,365.25)/a-2.0.pow(1.0/3))<1e-12)
 check(A.semiMajorAxisAu(1.0,-1.0).isNaN())
 check(A.semiMajorAxisTwoBodyAu(1.0,-1.0,1.0).isNaN())
 check(A.semiMajorAxisAu(1e300,1e300).isFinite())
 check(A.semiMajorAxisAu(1e-300,1e-300)>0)
 println("6/6 PASS")
}
