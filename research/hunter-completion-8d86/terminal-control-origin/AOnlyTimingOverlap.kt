/** Research-only exact A catalogue timing overlap diagnostic, not a null or promotion rule. */
import java.io.DataInputStream
import java.io.File
import java.security.MessageDigest
import kotlin.math.*
private data class Event(val id:Int,val p:Double,val e:Double,val h:Double,
                        val sigmaP:Double,val sigmaE:Double,val sigmaH:Double)
private data class Dataset(val t:DoubleArray,val ev:List<Event>)
private fun sha(f:File)=MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}
private fun classify(time:Double,event:Event):Int {
    require(time.isFinite()&&event.p>0&&event.h>0&&event.sigmaP>=0&&event.sigmaE>=0&&event.sigmaH>=0)
    val d=time-event.e;val n=Math.rint(d/event.p)
    val delta=abs(d-event.p*n)
    val err=event.sigmaE+abs(n)*event.sigmaP
    val half=event.h/48;val sigmaH=event.sigmaH/48
    require(err+half+sigmaH<event.p/2)
    val nominal=delta<=half
    val certain=delta+err<=max(half-sigmaH,0.0)
    val possible=delta<=half+sigmaH+err
    require((!certain||nominal)&&(!nominal||possible))
    return (if(nominal)1 else 0) or (if(certain)2 else 0) or (if(possible)4 else 0)
}
fun main(args:Array<String>){
    require(args.size==1);val f=File(args[0]);require(sha(f)=="ccfb98baac127c43a062e0a7058664647440b065c28974e650418e15229008c6")
    var windows=0;var comparisons=0
    DataInputStream(f.inputStream().buffered()).use { d->
        val magic=ByteArray(4);d.readFully(magic);require(String(magic)=="ACO1")
        val n=d.readInt();require(n==3);val data=mutableMapOf<Pair<Int,Int>,Dataset>()
        repeat(n){
            val tic=d.readInt();val pass=d.readInt();val count=d.readInt();require(count in 1..60000)
            val t=DoubleArray(count){d.readDouble()};require((1 until t.size).all{t[it]>t[it-1]})
            val m=d.readInt();require(m in 1..3)
            val ev=List(m){Event(d.readInt(),d.readDouble(),d.readDouble(),d.readDouble(),d.readDouble(),d.readDouble(),d.readDouble())}
            require(data.put(tic to pass,Dataset(t,ev))==null)
        }
        val routes=d.readInt();require(routes==95)
        repeat(routes){
            val tic=d.readInt();val pass=d.readInt();val x=data.getValue(tic to pass);val p=d.readDouble();val e=d.readDouble();val h=d.readDouble()
            repeat(4){
                val phase=d.readDouble();require(phase==it*.25)
                val count=d.readInt();require(count>=0)
                val cycles=mutableMapOf<Int,MutableList<Int>>();val epoch=e+phase*p;val half=h/(48*p)
                for(i in x.t.indices){
                    val u=(x.t[i]-epoch)/p;val j=floor(u+.5)
                    if(u-j>=-half&&u-j<half)cycles.getOrPut(j.toInt()){mutableListOf()}.add(i)
                }
                repeat(count){
                    val cycle=d.readInt();val rows=d.readInt();val expected=IntArray(3){d.readInt()};val m=d.readInt();require(m==x.ev.size)
                    val selected=cycles.getValue(cycle);require(selected.size==rows&&rows>=2)
                    val counts=Array(m){IntArray(3)};val union=IntArray(3)
                    for(ix in selected){
                        var flags=0
                        for(j in x.ev.indices){
                            val flag=classify(x.t[ix],x.ev[j]);flags=flags or flag
                            for(k in 0..2)if(flag and (1 shl k)!=0)counts[j][k]++
                        }
                        for(k in 0..2)if(flags and (1 shl k)!=0)union[k]++
                    }
                    require(union.contentEquals(expected));comparisons+=3
                    repeat(m){j->
                        require(d.readInt()==x.ev[j].id)
                        val expectedEvent=IntArray(3){d.readInt()};require(counts[j].contentEquals(expectedEvent));comparisons+=3
                    }
                    windows++
                }
            }
        }
        require(d.read()==-1)
    }
    require(windows==8637)
    println("A_ONLY_CATALOG_OVERLAP_KOTLIN_PARITY_WINDOWS=$windows EXACT_COUNTS=$comparisons NO_FAP_NO_GATE_CHANGE")
}
