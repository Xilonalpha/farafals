import com.synthesis.domain.model.*
import com.synthesis.engine.hypothesis.HypothesisEngine
import com.synthesis.service.*
fun main(){
 val e=HypothesisEngine()
 fun obs(id:String, inv:String)=Observation(id,inv,"s","s","target",1,null,Measurement(1.0,"ppm"),"","",1f,ObservationType.ASTRONOMICAL)
 val o=obs("a","i")
 check(e.generateHypotheses(listOf(o),emptyList(),emptyList()).all{it.confidence==0f}); println("PASS no fabricated confidence")
 check(runCatching{e.generateHypotheses(listOf(o,obs("b","j")),emptyList(),emptyList())}.isFailure); println("PASS mixed investigations")
 val a=Anomaly(investigationId="i",observationId="a",expectedValue=0.0,observedValue=1.0,deviation=1.0,deviationPercent=Double.NaN,anomalyScore=90.0)
 check(e.generateHypotheses(listOf(o,o),listOf(a,a),emptyList()).first{it.title.startsWith("Previously")}.description.contains("1 anomaly")); println("PASS deduplication")
 check(e.generateHypotheses(listOf(o),listOf(a.copy(observationId="missing")),emptyList()).first{it.title.startsWith("Previously")}.description.contains("0 anomaly")); println("PASS orphan anomaly")
 val p=FitsImageParser(); val pixels=FloatArray(400){100f}; pixels[210]=5000f
 val im=FitsImageData(FitsMetadata(width=20,height=20,headerGainElectronsPerAdu=1.5,headerReadNoiseElectrons=5.0),pixels)
 check(p.computeAperturePhotometry(im,10f,10f,3f,5f,8f).netSourceFlux>0); println("PASS valid aperture")
 check(p.computeAperturePhotometry(im,1f,10f,3f,5f,8f).netSourceFlux.isNaN()); println("PASS clipped aperture")
 val mask=BooleanArray(400){true};mask[210]=false
 check(p.computeAperturePhotometry(im.copy(validPixelMask=mask),10f,10f,3f,5f,8f).netSourceFlux.isNaN()); println("PASS masked aperture")
 check(runCatching{p.computeAperturePhotometry(im,10f,10f,3f,3f,8f)}.isFailure); println("PASS overlapping aperture")
}
