fun repeatPass(status: String, covered: Int, supported: Int, controlsCovered: Boolean, control: Int): Boolean =
        status == "REPEATED" && covered >= 3 && supported == covered && controlsCovered && control == 0
fun requiredEvents(pass: Int): Int = if (pass == 1) 3 else 4
fun main(args:Array<String>){
 var n=0;var repeatCount=0;var full=0
 java.io.File(args.single()).forEachLine { line ->
  val f=line.split('\t');require(f.size==10)
  val pass=f[0].toInt();val st=f[1];val covered=f[2].toInt();val supported=f[3].toInt()
  val controls=f[4].toBooleanStrict();val hits=f[5].toInt()
  val A=f[6].toBooleanStrict();val B=f[7].toBooleanStrict()
  val repeat=repeatPass(st,covered,supported,controls,hits)&&covered>=requiredEvents(pass)
  val joint=repeat&&A&&B
  check(repeat==f[8].toBooleanStrict()&&joint==f[9].toBooleanStrict())
  n++;if(repeat)repeatCount++;if(joint)full++
 }
 println("actual_rank_occurrences=$n")
 println("repeat_pass_occurrences=$repeatCount")
 println("repeat_and_morphology_occurrences=$full")
 println("EXACT_POLICY_REPLAY_MATCH")
}
