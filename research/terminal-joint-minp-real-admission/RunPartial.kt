import java.io.File
fun main(args:Array<String>){
 val rows=File(args.single()).readLines().filter{it.isNotBlank()}.map{l->l.split('\t').map(String::toDouble).toDoubleArray()}.toTypedArray()
 require(rows.isNotEmpty()&&rows.all{it.size==6})
 val j=JointMinRank.compute(rows)
 val single=JointMinRank.compute(Array(rows.size){doubleArrayOf(rows[it][0])})
 // Deliberately do not emit joint tail counts, fractions, or probabilities.
 println("rows="+rows.size)
 println("standard_min_ranks="+single.minRank.joinToString(","))
 println("partial_six_lane_min_ranks="+j.minRank.joinToString(","))
}
