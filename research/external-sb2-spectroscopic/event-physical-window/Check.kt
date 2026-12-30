import kotlin.math.*
import java.io.File
fun main(args:Array<String>){
 for(line in File(args[0]).readLines()){
  val p=line.split('\t');val (e,i,a,rs)=p.subList(2,6).map(String::toDouble)
  val period=p[6].toDouble();val delta=p[7].toDouble();val dur=p[8].toDouble();val te=p[9].toDouble()
  val q=rs/(a*(1-e))
  val ci=abs(cos(Math.toRadians(i)));val si=abs(sin(Math.toRadians(i)))
  require(q>=ci)
  val angle=if(si>0)asin(min(1.0,sqrt(max(0.0,q*q-ci*ci))/si)) else PI/2
  val offset=angle*(1+e)*(1+e)/(2*PI*sqrt(1-e*e))
  val shift=(asin(e)+e*sqrt(1-e*e))/PI
  val width=(te+dur/2)/period+2*offset
  val phase=delta/period
  val primary=max(0.0,abs(Math.IEEEremainder(phase,1.0))-width)
  val secondary=max(0.0,abs(Math.IEEEremainder(phase-0.5,1.0))-width-shift)
  println(listOf(p[0],p[1],primary,secondary,shift,width,min(primary,secondary)).joinToString("\t"))
 }
}
