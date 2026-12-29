import com.synthesis.engine.normalizer.DataNormalizer
import com.synthesis.domain.model.*
fun main() {
 val n=DataNormalizer()
 val cases=mapOf("mW" to "mW", "MW" to "MW", "ms" to "ms", "Ms" to "Ms", "mL" to "mL", "ML" to "ML", "C" to "C", "F" to "F", "hPa" to "hPa", "kPa" to "kPa")
 cases.forEach { (a,b)->check(n.standardizeUnit(a)==b) }
 println("10/10 unit checks PASS")
}
