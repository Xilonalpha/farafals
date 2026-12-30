import java.io.File
import kotlin.math.*
/** Fixed A/B evidence diagnostic, not a scientific FAP. No promotion or search. */
fun main(args:Array<String>){
    for (line in File(args.single()).readLines()) {
        val x=line.split('\t');require(x.size==8)
        val a=x[4].toDouble();val sa=x[5].toDouble();val b=x[6].toDouble();val sb=x[7].toDouble()
        require(listOf(a,sa,b,sb).all{it.isFinite()}&&sa>0&&sb>0)
        val u=1.0/sa;val v=1.0/sb
        val za=a/sa;val zb=b/sb
        val n=u*za+v*zb; val best=maxOf(0.0,za,zb)
        val z0=n/sqrt(u*u+v*v);val z1=n/(u+v)
        val critical=if(best>0&&n>0)(n*n/(best*best)-u*u-v*v)/(2*u*v) else Double.NaN
        val pooled=(u*u*a+v*v*b)/(u*u+v*v)
        println(listOf(x[0],x[1],x[2],x[3],za,zb,pooled,z0,z1,critical,if(best>0&&z0>best)1 else 0,if(best>0&&z1>best)1 else 0).joinToString("\t"))
    }
}
