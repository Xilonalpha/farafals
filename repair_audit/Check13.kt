import com.synthesis.domain.model.*
import com.synthesis.engine.discovery.DiscoveryEngine
import com.synthesis.engine.hypothesis.ImpactIpEngine
import com.synthesis.data.repository.SynthesisRepository
import kotlinx.coroutines.runBlocking
fun main() = runBlocking {
 val engine=DiscoveryEngine()
 fun obs(i:Int, target:String, value:Double, unit:String="ppm")=Observation("$i","i","s","s",target,i.toLong(),null,Measurement(value,unit),"","",0f,ObservationType.ASTRONOMICAL, uncertaintyKnown=false)
 val mixed=(0..19).map { obs(it,"A",1.0) }+obs(20,"B",100.0)
 check(engine.generateDiscoveries("i",mixed).isEmpty())
 val same=mixed.dropLast(1)+obs(20,"A",100.0)
 check(engine.generateDiscoveries("i",same).single().discoveryType==DiscoveryType.STATISTICAL_ANOMALY)
 check(engine.generateDiscoveries("other",same).isEmpty())
 check(engine.generateDiscoveries("i",mixed.dropLast(1)+obs(20,"A",100.0,"PPM")).isEmpty())
 val impact=ImpactIpEngine(SynthesisRepository())
 val a=Anomaly(investigationId="i",observationId="0",expectedValue=1.0,observedValue=2.0,deviation=1.0,deviationPercent=100.0,anomalyScore=1.0)
 val result=impact.assessDiscovery("i",emptyList(),listOf(a),emptyList(),emptyList())
 check(result.dimensions.first().score < 0.01f)
 val invalid=impact.assessDiscovery("i",emptyList(),emptyList(),listOf(Correlation("c","i","a","b",CorrelationType.STATISTICAL,Float.NaN,"")),emptyList())
 check(invalid.overallScore.isFinite())
 println("6/6 PASS")
}
