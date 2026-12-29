import java.math.BigInteger
private val ZERO=BigInteger.ZERO
private val ONE=BigInteger.ONE
private fun num(x:Int)=BigInteger.valueOf(x.toLong())
private fun choose(n:Int,k:Int):BigInteger {
    if(k<0||k>n||n<0)return ZERO
    var x=ONE
    val q=minOf(k,n-k)
    for(i in 1..q)x=x.multiply(num(n-i+1)).divide(num(i))
    return x
}
data class Rational(val a:BigInteger,val b:BigInteger):Comparable<Rational>{
    init{require(b>ZERO&&a>=ZERO)}
    override fun compareTo(other:Rational)=a.multiply(other.b).compareTo(other.a.multiply(b))
    fun reduced():String{val g=a.gcd(b);return "${a.divide(g)}/${b.divide(g)}"}
}
/** Conditional on a simple random sample of m of the M realized true-null
 * units of a fixed frame. Exactly counts subsets; no independence of outcomes
 * and no inference about future realizations. */
fun lowerTail(M:Int,K:Int,m:Int,x:Int):Rational {
    require(M>0&&K in 0..M&&m in 0..M&&x in 0..m)
    // Select the K events from the M realized units rather than select m;
    // algebraically identical hypergeometric probability, often cheaper.
    val low=maxOf(0,K-(M-m))
    val hi=minOf(K,m,x)
    var s=ZERO
    for(j in low..hi)s+=choose(m,j)*choose(M-m,K-j)
    return Rational(s,choose(M,K))
}
data class Witness(val M:Int,val K:Int,val p:Rational)
fun ceilRatio(n:Int,a:Int,b:Int)=((n.toLong()*a+b-1)/b).toInt()
fun worstNull(N:Int,m:Int,x:Int,a:Int,b:Int):Witness {
    require(N>0&&m in 1..N&&x in 0..m&&a in 1..b&&b>0)
    var best:Witness?=null
    // At fixed M the CDF is largest at the smallest K under H0.
    // At fixed K the CDF increases when only failures are added to M.
    // It suffices to check right endpoints of each ceil(M*a/b) plateau.
    for(K in 1..ceilRatio(N,a,b)){
        val M=minOf(N.toLong(),(K.toLong()*b)/a).toInt()
        if(M<m||ceilRatio(M,a,b)!=K)continue
        val p=lowerTail(M,K,m,x)
        if(best==null||p>best.p)best=Witness(M,K,p)
    }
    return checkNotNull(best)
}
fun minimumZero(N:Int,a:Int,b:Int,alpha:Rational):Int {
    var lo=1;var hi=N
    require(worstNull(N,hi,0,a,b).p<=alpha)
    while(lo<hi){val mid=lo+(hi-lo)/2
        if(worstNull(N,mid,0,a,b).p<=alpha)hi=mid else lo=mid+1}
    return lo
}
fun main(){
    var count=0
    for(N in 1..16)for(m in 1..N)for(x in 0..m)for((a,b) in listOf(1 to 4,1 to 3,1 to 2,2 to 3,3 to 4,1 to 1)){
        val w=worstNull(N,m,x,a,b)
        var brute=Rational(ZERO,ONE)
        for(M in m..N)for(K in ceilRatio(M,a,b)..M){val p=lowerTail(M,K,m,x);if(p>brute)brute=p}
        check(w.p.compareTo(brute)==0);count++
    }
    println("EXHAUSTIVE_SMALL_FRAMES\t$count")
    val alpha=Rational(ONE,num(40))
    for(N in listOf(284,642,9978,10000,22000)){
        val m=minimumZero(N,1,100,alpha)
        val before=if(m>1)worstNull(N,m-1,0,1,100) else null
        val after=worstNull(N,m,0,1,100)
        check(after.p<=alpha&&(before==null||before.p>alpha))
        println("MIN\t$N\t$m\t${before?.M?:0}\t${before?.K?:0}\t${before?.p?.reduced()?:"NA"}\t${after.M}\t${after.K}\t${after.p.reduced()}")
        for(k in listOf(0,1,2))if(k<=m){
            val w=worstNull(N,m,k,1,100)
            println("TAIL\t$N\t$m\t$k\t${w.M}\t${w.K}\t${w.p.reduced()}")
        }
    }
}
