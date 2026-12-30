import java.security.MessageDigest
/** Exploratory comparator only. Structural absence must be certified by the frozen
 * selection policy; unavailable measurement is not a rankable observation. */
object TypedRank {
 enum class Kind { MEASURED, STRUCTURAL_ABSENCE, UNAVAILABLE }
 data class Cell(val kind:Kind, val value:Double?=null)
 data class Result(val minRank:IntArray,val jointTailCount:IntArray,val denominator:Int)
 fun compute(matrix:Array<Array<Cell>>):Result {
  require(matrix.isNotEmpty());val n=matrix.size;val m=matrix[0].size
  require(m>0 && matrix.all{row->row.size==m&&row.all{c->when(c.kind){Kind.MEASURED->c.value?.isFinite()==true;Kind.STRUCTURAL_ABSENCE->c.value==null;Kind.UNAVAILABLE->false}}})
  val mins=IntArray(n){n}
  for(j in 0 until m){
   val order=(0 until n).filter{matrix[it][j].kind==Kind.MEASURED}.sortedByDescending{matrix[it][j].value!!};var a=0
   while(a<order.size){var b=a+1;while(b<order.size&&matrix[order[b]][j].value!! == matrix[order[a]][j].value!!)b++;for(i in a until b)mins[order[i]]=minOf(mins[order[i]],b);a=b}
   // structural absences have rank n, not a numerical score or an imputed zero.
  }
  val hist=IntArray(n+1);for(x in mins)hist[x]++;for(x in 1..n)hist[x]+=hist[x-1]
  return Result(mins,IntArray(n){hist[mins[it]]},n)
 }
}
fun main(){
 val h=MessageDigest.getInstance("SHA-256");var count=0;var inequalities=0L
 val domain=listOf(TypedRank.Cell(TypedRank.Kind.STRUCTURAL_ABSENCE),*listOf(-1.0,0.0,1.0).map{TypedRank.Cell(TypedRank.Kind.MEASURED,it)}.toTypedArray())
 for((n,m) in listOf(4 to 2,3 to 3)){
  var end=1;repeat(n*m){end*=4}
  for(k in 0 until end){var code=k;val a=Array(n){Array(m){val v=domain[code%4];code/=4;v}};val r=TypedRank.compute(a)
   for(c in 0..n){check(r.jointTailCount.count{it<=c}<=c);inequalities++}
   val p=TypedRank.compute(a.reversedArray());check(p.minRank.contentEquals(r.minRank.reversedArray())&&p.jointTailCount.contentEquals(r.jointTailCount.reversedArray()))
   val d=TypedRank.compute(Array(n){i->a[i]+a[i][0]});check(d.minRank.contentEquals(r.minRank)&&d.jointTailCount.contentEquals(r.jointTailCount))
   val line="$n,$m,$k:"+r.minRank.joinToString(",")+":"+r.jointTailCount.joinToString(",")+"\n";h.update(line.toByteArray(Charsets.UTF_8));count++
  }
 }
 var rejected=0;for(c in listOf(TypedRank.Cell(TypedRank.Kind.UNAVAILABLE),TypedRank.Cell(TypedRank.Kind.STRUCTURAL_ABSENCE,0.0),TypedRank.Cell(TypedRank.Kind.MEASURED),TypedRank.Cell(TypedRank.Kind.MEASURED,Double.NaN),TypedRank.Cell(TypedRank.Kind.MEASURED,Double.POSITIVE_INFINITY))){try{TypedRank.compute(arrayOf(arrayOf(c)));error("invalid accepted")}catch(_:IllegalArgumentException){rejected++}}
 println("matrices=$count\nrank_checks=$inequalities\ninvalid_rejected=$rejected\nsha256="+h.digest().joinToString(""){"%02x".format(it.toInt()and 255)})
}
