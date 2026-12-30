import java.security.MessageDigest
/** Experiment only. Computes exact ranks; never emits an astronomical probability.
 *  Complete/null exchangeability and full worker run provenance must be established separately. */
object JointMinRank {
    data class Result(val minRank: IntArray, val jointTailCount: IntArray, val denominator: Int)
    fun compute(matrix: Array<DoubleArray>): Result {
        require(matrix.isNotEmpty())
        val n=matrix.size; val m=matrix[0].size
        require(m>0 && matrix.all{it.size==m&&it.all(Double::isFinite)})
        val mins=IntArray(n){n}
        for(j in 0 until m) {
            val order=(0 until n).sortedByDescending{matrix[it][j]}
            var a=0
            while(a<n) {
                var b=a+1
                while(b<n&&matrix[order[b]][j]==matrix[order[a]][j]) b++
                for(k in a until b) mins[order[k]]=minOf(mins[order[k]],b)
                a=b
            }
        }
        val hist=IntArray(n+1); for(x in mins) hist[x]++
        for(x in 1..n) hist[x]+=hist[x-1]
        return Result(mins,IntArray(n){hist[mins[it]]},n)
    }
}
fun main() {
    val digest=MessageDigest.getInstance("SHA-256")
    var matrices=0;var rowChecks=0L
    for((n,m) in listOf(4 to 2,3 to 3)) {
        var count=1;repeat(n*m){count*=3}
        for(k in 0 until count) {
            var v=k
            val a=Array(n){DoubleArray(m){val z=(v%3-1).toDouble();v/=3;z}}
            val r=JointMinRank.compute(a)
            for(c in 0..n){check(r.jointTailCount.count{it<=c}<=c);rowChecks++}
            val p=JointMinRank.compute(a.reversedArray())
            check(p.minRank.contentEquals(r.minRank.reversedArray())&&p.jointTailCount.contentEquals(r.jointTailCount.reversedArray()))
            val transformed=Array(n){i->DoubleArray(m){j->(j+1)*1000.0+(j+2)*a[i][j]}}
            val t=JointMinRank.compute(transformed)
            check(t.minRank.contentEquals(r.minRank)&&t.jointTailCount.contentEquals(r.jointTailCount))
            val d=JointMinRank.compute(Array(n){i->a[i]+a[i][0]})
            check(d.minRank.contentEquals(r.minRank)&&d.jointTailCount.contentEquals(r.jointTailCount))
            val line="$n,$m,$k:"+r.minRank.joinToString(",")+":"+r.jointTailCount.joinToString(",")+"\n"
            digest.update(line.toByteArray(Charsets.UTF_8));matrices++
        }
    }
    var rejected=0
    for(a in listOf(emptyArray<DoubleArray>(),arrayOf(doubleArrayOf()),arrayOf(doubleArrayOf(1.0),doubleArrayOf(1.0,2.0)),arrayOf(doubleArrayOf(Double.NaN)),arrayOf(doubleArrayOf(Double.POSITIVE_INFINITY)))) {
        try{JointMinRank.compute(a);error("invalid matrix accepted")}catch(_:IllegalArgumentException){rejected++}
    }
    val signed=JointMinRank.compute(arrayOf(doubleArrayOf(-0.0),doubleArrayOf(0.0)))
    check(signed.minRank.contentEquals(intArrayOf(2,2))&&signed.jointTailCount.contentEquals(intArrayOf(2,2)))
    println("matrices=$matrices\nrank_checks=$rowChecks\ninvalid_rejected=$rejected\nsha256="+digest.digest().joinToString(""){"%02x".format(it)})
}
