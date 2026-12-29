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

private fun dot(a:DoubleArray,b:DoubleArray):Double=a.indices.sumOf{a[it]*b[it]}
fun main(args:Array<String>){
 val f=File(args[0]);require(sha(f)=="ad07c806aeac523e62438456b8049544d5de13a84e175af865b166ad9c6f5264")
 DataInputStream(f.inputStream().buffered()).use { d->
  val magic=ByteArray(4);d.readFully(magic);require(String(magic)=="CT1A"&&d.readInt()==4)
  repeat(4){
   val id=d.readInt();val n=d.readInt();require(n in 1..60000)
   val g=List(n){val t=d.readDouble();val y=d.readDouble();val s=d.readDouble();val k=d.readInt();require(k in 1..100);Group(t,y,s,DoubleArray(k){d.readDouble()})}
   require(d.readInt()==3)
   val rs=List(3){Rank(id,d.readInt(),1,d.readDouble(),d.readDouble(),d.readDouble())}
   val ex=120.0/86400
   val tt=rs.map{q->val pr=HunterJointTransitDiagnostic.FixedTransit(q.p,q.e,q.h/24);DoubleArray(n){i->g[i].native.sumOf{-pr.exposureProfile(it,ex)}/g[i].native.size}}
   for((model,pair) in listOf(0.0 to .02,.0004 to .02,.001 to .08).withIndex()){
    val fac=factor(g,pair.first,pair.second);val state=DoubleArray(6);val z=Array(6){DoubleArray(n)}
    for(i in 0 until n){val x=doubleArrayOf(1.0,g[i].t-g[0].t,g[i].y,tt[0][i],tt[1][i],tt[2][i])
     for(j in x.indices){val v=x[j]-fac.U[i]*state[j];z[j][i]=v/sqrt(fac.d[i]);if(i+1<n)state[j]=fac.phi[i]*(state[j]+fac.w[i]*v)}}
    val q0=z[0];val l0=sqrt(dot(q0,q0));for(i in q0.indices)q0[i]/=l0
    val q1=z[1];val c0=dot(q1,q0);for(i in q1.indices)q1[i]-=c0*q0[i]
    val l1=sqrt(dot(q1,q1));for(i in q1.indices)q1[i]/=l1
    for(j in 2..5){val x=z[j];val a=dot(x,q0);val b=dot(x,q1);for(i in x.indices)x[i]-=a*q0[i]+b*q1[i]}
    val y=z[2]
    for(a in 0..1)for(b in a+1..2){
      val u=z[a+3];val v=z[b+3];val uu=dot(u,u);val vv=dot(v,v);val uv=dot(u,v);require(uu>0&&vv>0)
      val bu=dot(u,y)/uu;val bv=dot(v,y)/vv;val tu=uv/vv;val tv=uv/uu;val cos=uv/sqrt(uu*vv)
      val reV=bv-tu*bu;val reU=bu-tv*bv
      println(listOf(id,model,rs[a].lane,rs[b].lane,bu,bv,tu,tv,cos,reV,reU).joinToString("\t"))
    }
   }
  }
  require(d.read()==-1)
 }
}
