import com.synthesis.engine.exoplanet.BiosignatureTechnosignatureEngine
fun main(){
 val e=BiosignatureTechnosignatureEngine()
 fun score(a:Double,b:Double,d:Double,c:Double?)=e.evaluateTechnosignatures("x","y",a,b,d,c).heuristicAnomalyIndex
 check(score(0.0,0.0,0.0,null).isNaN())
 check(score(0.0,0.0,0.0,6.0).isNaN())
 check(score(1.0,0.0,0.0,6.0).isNaN())
 check(score(1.0,1.0,0.0,null)==0.0)
 check(score(1.0,3.0,0.0,null)==17.5)
 check(score(1.0,1.0,0.0,6.0)==30.0)
 check(score(1.0,1.0,-1.0,null).isNaN())
 println("7/7 PASS")
}
