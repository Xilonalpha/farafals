fun main() {
 val p = PaczynskiMicrolensingPhysics
 check(kotlin.math.abs(p.magnification(1.0)-3.0/kotlin.math.sqrt(5.0))<1e-12)
 check(p.magnification(1e200)==1.0)
 check(runCatching { p.magnification(0.0) }.isFailure)
 check(runCatching { p.einsteinRadiusAu(-1.0, 2.0) }.isFailure)
 check(runCatching { p.crossingTimeDays(0.0, 150.0) }.isFailure)
 check(kotlin.math.abs(p.crossingTimeDays(1.0, 1.0)-1731.4568)<1e-9)
 check(p.einsteinAngleMas(0.22,6.6,8.0)>0)
 println("7/7 PASS")
}
