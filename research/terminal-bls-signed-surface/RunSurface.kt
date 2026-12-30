package com.synthesis.engine.xilon
import java.io.DataInputStream
import java.io.FileInputStream
import java.io.DataOutputStream
import java.io.FileOutputStream
fun main(args:Array<String>){
 val groups=linkedMapOf<Int,List<RawFitsCadence>>()
 DataInputStream(FileInputStream(args[0])).use { r ->
  require(r.readInt()==4)
  repeat(4){val i=r.readInt();val n=r.readInt();groups[i]=List(n){val t=r.readDouble();val y=r.readDouble();val e=r.readDouble();RawFitsCadence(t,1+y,y,e)}}
  require(r.readInt()==10)
  DataOutputStream(FileOutputStream(args[1])).use{out->
   repeat(10){
    val i=r.readInt();val di=r.readInt();val n=r.readInt();val bins=r.readInt();val width=r.readInt();val min=r.readDouble();val max=r.readDouble()
    val scores=DoubleArray(n){r.readDouble()};val counts=Array(n){IntArray(3){r.readInt()}}
    var pos=0L;var neg=0L;var z=0L;var finite=0L;var maxpos=0.0;var maxneg=0.0;var scoreDiff=0;var countDiff=0;var arithmetic=0;var nonrepresentable=0L;var maxError=0.0
    replay(groups.getValue(di),min,max,n,bins,width){k,period,s,f,nr,bad,p,nm,zero,pm,negm->
     if(s.toRawBits()!=scores[k].toRawBits())scoreDiff++
     maxError=maxOf(maxError,kotlin.math.abs(s-scores[k]))
     if(f!=counts[k][0]||nr!=counts[k][1]||(if(bad)1 else 0)!=counts[k][2])countDiff++
     check(f==p+nm+zero)
     finite+=f;pos+=p;neg+=nm;z+=zero;maxpos=maxOf(maxpos,pm);maxneg=maxOf(maxneg,negm)
     if(bad)arithmetic++;nonrepresentable+=nr
     out.writeInt(i);out.writeInt(k);out.writeDouble(period);out.writeDouble(s);out.writeInt(f);out.writeInt(nr);out.writeInt(if(bad)1 else 0);out.writeInt(p);out.writeInt(nm);out.writeInt(zero);out.writeDouble(pm);out.writeDouble(negm)
    }
    println(listOf(i,di,n,bins,finite,pos,neg,z,maxpos,maxneg,scoreDiff,countDiff,nonrepresentable,arithmetic,maxError).joinToString("\t"))
   }
  };require(r.read()==-1)
 }
}
