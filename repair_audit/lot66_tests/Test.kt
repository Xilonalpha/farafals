import com.synthesis.domain.model.*
import com.synthesis.engine.hypothesis.HypothesisEngine
fun main() {
 val e=HypothesisEngine()
 val o=Observation("1","i","s","source","star",0,null,Measurement(1.0,"ADU"),"","",0f,ObservationType.ASTRONOMICAL,false)
 val h=e.generateHypotheses(listOf(o),emptyList(),emptyList())
 check(h.size==4); check(h.all { it.confidence==0f }); check(h.all { it.evidenceCount==0 && it.contradictionCount==0 }); check(e.generateNextActions(h).size==7); check(e.generateHypotheses(emptyList(),emptyList(),emptyList()).single().status==HypothesisStatus.PENDING)
 println("5 checks PASS")
}
