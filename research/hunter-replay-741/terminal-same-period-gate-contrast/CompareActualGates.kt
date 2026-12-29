package com.synthesis.engine.xilon

import java.io.DataInputStream
import java.io.File
import java.io.BufferedInputStream
import java.security.MessageDigest
import kotlin.math.*

private fun sha(file:File)=MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString(""){"%02x".format(it)}
private data class Clock(val period:Double,val epoch:Double,val hours:Double,val depth:Double)
private data class Event(val measurement:HunterGateWindowMeasurement,val members:Set<Int>)
fun main(args:Array<String>){
    require(args.size==2);val f=File(args[0]);require(sha(f)=="dc09e9c60294a83a76b09904836522d887d60551f8efb3a1d9528912ac05eab8")
    val datasets=linkedMapOf<Pair<Long,Int>,List<RawFitsCadence>>()
    DataInputStream(BufferedInputStream(f.inputStream())).use{d->
        require(d.readInt()==0x44474331&&d.readInt()==4)
        repeat(4){
            val tic=d.readLong();val pass=d.readInt();val n=d.readInt()
            datasets[tic to pass]=List(n){val t=d.readDouble();val y=d.readDouble();val e=d.readDouble();val raw=d.readDouble();val err=d.readDouble();RawFitsCadence(t,raw,y,e,err)}
        }
        // The remaining pinned direct-clock roster is not needed for this read-only comparison.
    }
    val clocks=File(args[1]);require(sha(clocks)=="0b043a2b0a75e214a9d09d33412fc2bac137c8af901a6e916a540137310535d1");val lines=clocks.readLines();require(lines.size==4)
    for(line in lines){
        val s=line.split('\t');require(s.size==16)
        val tic=s[0].toLong();val pass=s[1].toInt();val rows=datasets.getValue(tic to pass)
        fun clock(i:Int)=Clock(s[i].toDouble(),s[i+1].toDouble(),s[i+2].toDouble(),s[i+3].toDouble()/1e6)
        val a=clock(2);val b=clock(6);require(a.period.toRawBits()==b.period.toRawBits())
        fun events(c:Clock,offset:Int):Map<Pair<Int,Long>,Event>{
            val acc=linkedMapOf<Pair<Int,Long>,HunterGateWindowMeasurement>()
            val gate=predictSector(rows,c.epoch,c.period,c.hours,c.depth){phase,x->check(acc.put(phase to x.cycle,x)==null)}
            check(listOf(gate.covered,gate.supported,gate.control)==s.subList(offset,offset+3).map(String::toInt))
            check(gate==predictSector(rows,c.epoch,c.period,c.hours,c.depth))
            val members=linkedMapOf<Pair<Int,Long>,MutableSet<Int>>()
            for(phase in listOf(0,25,50,75)){
                val center=c.epoch+c.period*(phase/100.0)
                val half=c.hours/(48*c.period)
                for((i,r) in rows.withIndex()){
                    val cycle=(r.btjd-center)/c.period;val k=floor(cycle+0.5).toLong()
                    if(cycle-k>=-half&&cycle-k<half)members.getOrPut(phase to k){linkedSetOf()}.add(i)
                }
            }
            return acc.filterValues{it.rows>=2}.mapValues{(k,x)->val mm=members.getValue(k);check(mm.size==x.rows);Event(x,mm)}
        }
        val aa=events(a,10);val bb=events(b,13)
        for(k in (aa.keys intersect bb.keys).sortedWith(compareBy<Pair<Int,Long>>{it.first}.thenBy{it.second})){
            val x=aa.getValue(k);val y=bb.getValue(k);val common=x.members intersect y.members;val removed=x.members-common;val added=y.members-common
            val v=x.measurement;val w=y.measurement
            val dx=common.size*(w.baseline-v.baseline);val plus=added.sumOf{w.baseline-rows[it].detrendedFlux};val minus=removed.sumOf{v.baseline-rows[it].detrendedFlux}
            val delta=w.deficit-v.deficit
            check(abs(delta-(dx+plus-minus))<=1e-12+1e-10*abs(delta))
            println(listOf(tic,pass,k.first,k.second,v.rows,w.rows,common.size,removed.size,added.size,v.supported,w.supported,v.hits,w.hits,v.deficit,w.deficit,3*sqrt(v.variance*v.inflation),3*sqrt(w.variance*w.inflation),dx,plus,minus,delta).joinToString("\t"))
        }
    }
}
