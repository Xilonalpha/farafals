import kotlin.math.*
fun main(args:Array<String>){
 val p=args[0].toDouble(); val e=args[1].toDouble(); val d=args[2].toDouble()
 val bins=IntArray(10)
 val off=d/p; val lo=0.5-off; val hi=0.5+off
 val by=sortedMapOf<Long,MutableList<Double>>(); val observed=HashSet<Long>()
 for(line in generateSequence(::readLine)){
  val t=line.toDouble(); val x=t-e
  val raw=(x+0.5*p)%p/p
  if(raw>lo&&raw<=hi){
   var b=floor((raw-lo)/(hi-lo)*10).toInt().coerceIn(0,9)
   fun edge(i:Int)=if(i==10)hi else lo+i*((hi-lo)/10)
   if(b>0&&raw<edge(b))b--
   if(b<9&&raw>=edge(b+1))b++
   bins[b]++
  }
  var ph=(x%p)/p
  if(ph<0)ph+=1
  if(ph>0.5)ph-=1
  if(abs(ph)<2*off){
   val k=round(x/p).toLong()
   by.getOrPut(k){ArrayList()}.add(t)
   if(abs(ph)<0.5*off)observed.add(k)
  }
 }
 println(bins.joinToString(","))
 println(by.filterKeys{it in observed}.values.joinToString(","){ a ->
  val ds=a.zipWithNext{l,r->r-l}.sorted()
  val med=if(ds.isEmpty())Double.NaN else (ds[(ds.size-1)/2]+ds[ds.size/2])/2
  (a.size/(4*d/med)).toString()
 })
}
