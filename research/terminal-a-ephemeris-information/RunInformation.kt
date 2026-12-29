package com.synthesis.engine.xilon

import java.io.DataInputStream
import java.io.File
import java.security.MessageDigest
import kotlin.math.*

/** Experimental exact group observation operator; reuse original Kotlin profiles and private normal solver.
 * No production registration, new search, threshold or calibrated probability. */
private data class Group(val t:Double,val y:Double,val s:Double,val native:DoubleArray)
private data class Rank(val pass:Int,val lane:Int,val rank:Int,val p:Double,val e:Double,val h:Double)
private data class Factor(val U:DoubleArray,val d:DoubleArray,val w:DoubleArray,val phi:DoubleArray)
private fun factor(g:List<Group>,amp:Double,tau:Double):Factor{
    val n=g.size;val U=DoubleArray(n);val V=DoubleArray(n);val A=DoubleArray(n);val phi=DoubleArray(n-1)
    for(i in g.indices){val x=g[i];val ts=x.native;require(ts.isNotEmpty()&&x.s>0);require((1 until ts.size).all{ts[it]>ts[it-1]});if(i>0)require(g[i-1].native.last()<ts.first());U[i]=amp*ts.sumOf{exp(-(it-x.t)/tau)}/ts.size;V[i]=amp*ts.sumOf{exp((it-x.t)/tau)}/ts.size;var diag=0.0;for(a in ts)for(b in ts)diag+=exp(-abs(a-b)/tau);A[i]=x.s*x.s+amp*amp*diag/(ts.size.toDouble()*ts.size);if(i+1<n)phi[i]=exp(-(g[i+1].t-x.t)/tau)}
    val d=DoubleArray(n);val w=DoubleArray(n);var state=0.0
    for(i in g.indices){d[i]=A[i]-U[i]*U[i]*state;require(d[i].isFinite()&&d[i]>0);w[i]=(V[i]-U[i]*state)/d[i];if(i+1<n)state=phi[i]*phi[i]*(state+d[i]*w[i]*w[i])}
    return Factor(U,d,w,phi)
}
private fun sha(f:File)=MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}

private fun dot(a:DoubleArray,b:DoubleArray)=a.indices.sumOf{a[it]*b[it]}
private fun invert3(a:Array<DoubleArray>):Array<DoubleArray>{
 val l=Array(3){DoubleArray(3)}
 for(i in 0..2)for(j in 0..i){var v=a[i][j];for(k in 0 until j)v-=l[i][k]*l[j][k];if(i==j){require(v>0);l[i][j]=sqrt(v)}else l[i][j]=v/l[j][j]}
 val inv=Array(3){DoubleArray(3)}
 for(j in 0..2){val z=DoubleArray(3);for(i in 0..2){var v=if(i==j)1.0 else 0.0;for(k in 0 until i)v-=l[i][k]*z[k];z[i]=v/l[i][i]}
  for(i in 2 downTo 0){var v=z[i];for(k in i+1..2)v-=l[k][i]*inv[k][j];inv[i][j]=v/l[i][i]}}
 return inv
}
fun main(args:Array<String>){
 val f=File(args[0]);require(sha(f)=="5a4905f5ba418091b1af09ab2edb0622d3b64125d1751c35af0a973773468107")
 DataInputStream(f.inputStream().buffered()).use { d->
  val magic=ByteArray(4);d.readFully(magic);require(String(magic)=="FIS1"&&d.readInt()==2)
  repeat(2){
   val id=d.readInt();val n=d.readInt();val g=List(n){val t=d.readDouble();val s=d.readDouble();val k=d.readInt();require(k in 1..100);Group(t,0.0,s,DoubleArray(k){d.readDouble()})}
   val nb=d.readInt();val bt=DoubleArray(nb){d.readDouble()};require(d.readInt()==3)
   val ex=120.0/86400
   val fs=listOf(0.0 to .02,.0004 to .02,.001 to .08).map{factor(g,it.first,it.second)}
   repeat(3){
    val oid=d.readInt();val p=d.readDouble();val origin=d.readDouble();val h=d.readDouble()/24;val depths=DoubleArray(3){d.readDouble()}
    val pivotCycle=Math.rint(((g.first().native.first()+g.last().native.last())/2-origin)/p).toInt()
    val pivot=origin+pivotCycle*p
    val scale=max(1.0,g.maxOf{x->x.native.maxOf{abs(Math.rint((it-pivot)/p))}})
    val pr=HunterJointTransitDiagnostic.FixedTransit(p,pivot,h)
    val grid=bt.filter{pr.exposureProfile(it,ex)>0.0}.map{Math.rint((it-pivot)/p).toInt()}.distinct().sorted();require(grid.isNotEmpty())
    for(step in 0..1){
     val f0=ex/(16.0*(1 shl step));val ss=doubleArrayOf(f0/scale,f0,f0)
     val tc=DoubleArray(n){i->g[i].native.sumOf{-pr.exposureProfile(it,ex)}/g[i].native.size}
     val derivatives=Array(3){j->
      val x=doubleArrayOf(p,pivot,h);val xp=x.clone();val xm=x.clone();xp[j]+=ss[j];xm[j]-=ss[j]
      val plus=HunterJointTransitDiagnostic.FixedTransit(xp[0],xp[1],xp[2]);val minus=HunterJointTransitDiagnostic.FixedTransit(xm[0],xm[1],xm[2])
      DoubleArray(n){i->g[i].native.sumOf{(minus.exposureProfile(it,ex)-plus.exposureProfile(it,ex))/2}/g[i].native.size}
     }
     for(model in 0..2){
      val fa=fs[model];val st=DoubleArray(6);val z=Array(6){DoubleArray(n)}
      for(i in 0 until n){val x=doubleArrayOf(1.0,g[i].t-g[0].t,tc[i],depths[model]*derivatives[0][i],depths[model]*derivatives[1][i],depths[model]*derivatives[2][i])
       for(j in x.indices){val v=x[j]-fa.U[i]*st[j];z[j][i]=v/sqrt(fa.d[i]);if(i+1<n)st[j]=fa.phi[i]*(st[j]+fa.w[i]*v)}}
      for(j in 0..2){val q=z[j];val nn=sqrt(dot(q,q));require(nn>0);for(i in q.indices)q[i]/=nn;for(k in j+1..5){val v=z[k];val vv=dot(q,v);for(i in v.indices)v[i]-=vv*q[i]}}
      val info=Array(3){a->DoubleArray(3){b->dot(z[a+3],z[b+3])}};val inv=invert3(info);val cov=Array(3){a->DoubleArray(3){b->inv[a][b]*ss[a]*ss[b]}}
      val sig=grid.map{k->sqrt(cov[1][1]+2*k*cov[0][1]+k.toDouble()*k*cov[0][0])*1440}
      println((listOf(id,oid,step,model,pivotCycle,grid.size,grid.first(),grid.last(),sig.min(),sig.max())+listOf(cov[0][0],cov[0][1],cov[0][2],cov[1][1],cov[1][2],cov[2][2])).joinToString("\t"))
     }
    }
   }
  }
  require(d.read()==-1)
 }
}
