import com.synthesis.engine.exoplanet.BayesianUncertaintyEngine
import kotlin.math.abs
fun main(){
 val e=BayesianUncertaintyEngine()
 val f=e.fitLinearEphemeris(listOf(2000000000,2000000001,2000000002),listOf(2450000.0,2450002.0,2450004.0),listOf(.01,.01,.01))!!
 check(abs(f.periodDays-2)<1e-12); println("PASS centered regression")
 val m=e.estimatePosteriorUncertainty(snrSigma=10.0,dataPointsCount=100,inTransitPointsCount=10,transitDurationHours=2.0,numTransitsObserved=3)
 check(m.rawBicPosteriorPercent.isNaN()); println("PASS missing chi2")
 check(m.falseAlarmProbabilityFap.isNaN()); println("PASS missing trials")
 check(m.timingErrorDays.isNaN() && !m.isPeriodIdentifiable); println("PASS missing ingress")
 check(e.estimatePosteriorUncertainty().depthErrorPpm.isNaN()); println("PASS missing data")
}
