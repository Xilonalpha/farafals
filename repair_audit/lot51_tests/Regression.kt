import com.synthesis.engine.exoplanet.PeriodicTransitAnalysisEngine
import com.synthesis.domain.model.exoplanet.*
import kotlin.math.*
fun main() {
 val e=PeriodicTransitAnalysisEngine()
 fun samples(inject:Boolean, mixed:Boolean=false)=(0..400).map { i ->
 val t=i*.015; val f=1.0+0.0004*sin(t*50) - if(inject && t%1.5<.1) .012 else 0.0
 FramePhotometrySample(i.toLong(),i.toLong(),t*1440,2460000+t,f,1.0,f,f,if(mixed && i==0) Double.NaN else .0008,0f,0f,0f,0f,2f,0.0)
 }
 val a=e.analyzeSamples(samples(true),.5,3.0); check(a.isPeriodicCandidate && !a.isTransitConfirmed && abs(a.detectedPeriodDays-1.5)<.075); println("PASS synthetic injection period and candidate")
 val b=e.analyzeSamples(samples(false),.5,3.0); check(!b.isPeriodicCandidate); println("PASS synthetic control")
 val c=e.analyzeSamples(samples(true,true),.5,3.0); check(c.noiseModelNote=="EMPIRICAL_MAD_INCOMPLETE_ERRORS"); println("PASS uniform empirical weights")
}
