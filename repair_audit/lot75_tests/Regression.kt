import com.synthesis.engine.physics.AstrophysicsConstants as A
fun main(){
 check(A.radiusEquilibriumSimilarity(1.0,255.0)==1f)
 check(A.radiusEquilibriumSimilarity(null,255.0)==null)
 check(A.radiusEquilibriumSimilarity(1.0,Double.NaN)==null)
 check(A.radiusEquilibriumSimilarity(-1.0,255.0)==null)
 check(A.radiusEquilibriumSimilarity(2.0,255.0)!! in 0f..0.999f)
 check(A.radiusEquilibriumSimilarity(1e300,1e300)!! in 0f..1f)
 println("6/6 PASS")
}
