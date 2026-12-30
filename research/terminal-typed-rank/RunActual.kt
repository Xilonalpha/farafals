import java.io.File
fun main(args:Array<String>){
 val rows=File(args.single()).readLines().map{it.split('\t')}.groupBy{it[0]};check(rows.values.sumOf{it.size}==8)
 for((campaign, group) in rows.toSortedMap()){
  val m=group.map{r->r.drop(1).map{v->if(v=="STRUCTURAL")TypedRank.Cell(TypedRank.Kind.STRUCTURAL_ABSENCE)else TypedRank.Cell(TypedRank.Kind.MEASURED,v.toDouble())}.toTypedArray()}.toTypedArray()
  val a=TypedRank.compute(m);val b=TypedRank.compute(Array(m.size){arrayOf(m[it][0])});val equal=a.minRank.indices.count{a.minRank[it]==b.minRank[it]};var inv=0
  for(i in a.minRank.indices)for(j in 0 until i)if((a.minRank[i]-a.minRank[j])*(b.minRank[i]-b.minRank[j])<0)inv++
  println("$campaign\t${m.size}\t$equal\t$inv")
 }
}
