import java.io.File
import kotlin.math.*
data class E(val d:Double,val v:Double)
fun score(events:Map<Long,E>,drop:Long?):DoubleArray? {
 val v=events.filterKeys{it!=drop}.values
 if(v.isEmpty())return null
 val ds=v.sumOf{it.d}
 return doubleArrayOf(ds/sqrt(v.sumOf{it.v}),ds/v.sumOf{sqrt(it.v)})
}
fun margin(r:Map<Int,Map<Long,E>>,drop:Long?):DoubleArray? {
 val v=listOf(0,25,50,75).map{score(r.getValue(it),drop)}
 if(v.any{it==null})return null
 return DoubleArray(2){j->v[0]!![j]-v.drop(1).maxOf{it!![j]}}
}
fun main(args:Array<String>){
 val all=sortedMapOf<Int,MutableMap<Int,MutableMap<Long,E>>>()
 File(args[0]).forEachLine { l->
  val x=l.split('\t');val e=all.getOrPut(x[0].toInt()){mutableMapOf()}.getOrPut(x[1].toInt()){mutableMapOf()}
  check(e.put(x[2].toLong(),E(x[3].toDouble(),x[4].toDouble()))==null)
 }
 for((idx,r)in all){
  val keys=r.values.flatMap{it.keys}.toSortedSet();val full=margin(r,null)!!
  val del=keys.mapNotNull{margin(r,it)}
  println(listOf(idx,full[0],full[1],keys.size,del.size,del.minOfOrNull{it[0]},del.minOfOrNull{it[1]},del.maxOfOrNull{it[0]},del.maxOfOrNull{it[1]}).joinToString("\t"))
 }
}
