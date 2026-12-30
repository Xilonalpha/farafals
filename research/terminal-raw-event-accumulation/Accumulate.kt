import kotlin.math.*
fun main(args:Array<String>){
 var n=0;var maxError=0.0
 java.io.File(args.single()).forEachLine { row ->
  val f=row.split('\t');require(f[0].toInt()==n);val count=f[1].toInt();require(count==f.size-8)
  val ev=f.drop(8).map { s->s.split(',').map(String::toDouble) };val ds=ev.map{it[0]};val v=ev.map{it[1]*it[2]};val sd=v.map(::sqrt);require(sd.all{it>0})
  val total=ds.sum();val varSum=v.sum();val sdSum=sd.sum();val peak=ds.zip(sd).maxOf{(d,s)->d/s};val lo=max(0.0,2*sd.max()-sdSum)
  val omit=if(count>1)ds.indices.map{i->(total-ds[i])/sqrt(varSum-v[i])}else emptyList()
  val actual=listOf(total/sqrt(varSum),total/sdSum,peak,lo,omit.minOrNull(),omit.maxOrNull())
  for((a,exp)in actual.zip(f.subList(2,8))){if(exp=="NULL")check(a==null)else{val x=exp.toDouble();check(a!=null&&abs(a-x)<=1e-9*max(1.0,abs(x)));maxError=max(maxError,abs(a-x))}}
  n++
 };println("phases=$n");println("maximum_absolute_error=$maxError");println("CONDITIONAL_ACCUMULATION_MATCH")
}
