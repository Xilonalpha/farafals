import com.synthesis.engine.exoplanet.TtvInversionEngine
import com.synthesis.domain.model.exoplanet.TtvObservedTransit
fun main() {
 val e=TtvInversionEngine()
 fun run(t:List<TtvObservedTransit>)=e.analyzeTtvResiduals("test",2.0,1.0,1.0,1.0,5700.0,t)
 val t=(0..9).map { TtvObservedTransit(it,2450000.0+2*it,3.0+4*it,0.5) }
 check(run(t).confidenceSigma < 1e-8)
 check(run(t+t.first()).estimatedCompanionMassEarth==0.0)
 check(run(t.map { it.copy(timingErrorMinutes=0.0) }).estimatedCompanionMassEarth==0.0)
 println("3/3 PASS")
}
