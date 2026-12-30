import java.io.File
fun main(args:Array<String>){
 var groups=0;var ranks=0
 val byBuild=linkedMapOf<String,Int>()
 File(args.single()).forEachLine { line ->
  val f=line.split('\t');require(f.size>=6)
  val id=f[0].toInt();require(id==groups+1)
  val n=f[3].toInt();require(n>0&&f.size==5+n)
  val expected=f[4].toLong()
  val values=f.drop(5).map{Double.fromBits(it.toLong())};require(values.all{it.isFinite()})
  val actual=values.maxOrNull()!!.toRawBits()
  check(actual==expected)
  groups++;ranks+=n;byBuild[f[2]]=(byBuild[f[2]]?:0)+n
 }
 check(groups==16&&ranks==312)
 println("actual_retained_rank_rows=$ranks")
 println("actual_retained_lane_maxima=$groups")
 println("exact_build_rows="+byBuild.getValue("exact_build"))
 println("HOST_ONLY_rows="+byBuild.getValue("HOST_ONLY"))
 println("ALL_BINARY64_MAXIMA_MATCH")
}
