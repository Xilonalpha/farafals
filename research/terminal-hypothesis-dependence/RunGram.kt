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

private fun dot(a:DoubleArray,b:DoubleArray):Double{var v=0.0;for(i in a.indices)v+=a[i]*b[i];return v}
fun main(args:Array<String>){
 val f=File(args[0]);require(sha(f)=="74fcf9f7f948498f204a08088687ef252fe52f40277bf05d3d8798a44ca37688")
 DataInputStream(f.inputStream().buffered()).use { d->
  val magic=ByteArray(4);d.readFully(magic);require(String(magic)=="GRA1"&&d.readInt()==6)
  repeat(6){
   val id=d.readInt();val n=d.readInt();require(n in 1..60000)
   val g=List(n){val t=d.readDouble();val s=d.readDouble();val k=d.readInt();require(k in 1..100);Group(t,0.0,s,DoubleArray(k){d.readDouble()})}
   val m=d.readInt();require(m in 1..98);val ranks=List(m){Rank(id,d.readInt(),1,d.readDouble(),d.readDouble(),d.readDouble())};val ex=120.0/86400
   val tt=ranks.map{q->val pr=HunterJointTransitDiagnostic.FixedTransit(q.p,q.e,q.h/24);DoubleArray(n){i->g[i].native.sumOf{-pr.exposureProfile(it,ex)}/g[i].native.size}}
   for((model,pair) in listOf(0.0 to .02,.0004 to .02,.001 to .08).withIndex()){
    val fac=factor(g,pair.first,pair.second);val state=DoubleArray(m+2);val z=Array(m+2){DoubleArray(n)}
    for(i in 0 until n){for(j in 0 until m+2){val x=when(j){0->1.0;1->g[i].t-g[0].t;else->tt[j-2][i]};val v=x-fac.U[i]*state[j];z[j][i]=v/sqrt(fac.d[i]);if(i+1<n)state[j]=fac.phi[i]*(state[j]+fac.w[i]*v)}}
    for(j in 0..1){val q=z[j];val nn=sqrt(dot(q,q));require(nn>0);for(i in q.indices)q[i]/=nn;for(k in j+1 until m+2){val v=z[k];val vv=dot(q,v);for(i in v.indices)v[i]-=vv*q[i]}}
    val ok=BooleanArray(m)
    for(j in 0 until m){val v=z[j+2];val nn=sqrt(dot(v,v));ok[j]=nn>0&&nn.isFinite();if(ok[j])for(i in v.indices)v[i]/=nn}
    for(a in 0 until m)for(b in a until m){val value=if(ok[a]&&ok[b])dot(z[a+2],z[b+2]).toString() else "UNAVAILABLE";println(listOf(id,model,ranks[a].lane,ranks[b].lane,value).joinToString("\t"))}
   }
  }
  require(d.read()==-1)
 }
}
