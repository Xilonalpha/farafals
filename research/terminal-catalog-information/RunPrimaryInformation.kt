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
fun main(args:Array<String>){
    val f=File(args[0]);require(sha(f) in setOf("34ce70758aa2c918b3c5c58ae0743294061977e785227d99c2fb87b6cc61d58b","9c2130a9ea289b4fd707c0646d3228d7c219fa0a202d7912864b2f69b873e83e"));val data=linkedMapOf<Int,List<Group>>();val ranks=mutableListOf<Rank>();DataInputStream(f.inputStream().buffered()).use { d->
        val magic=ByteArray(4);d.readFully(magic);require(String(magic)=="GBK1"&&d.readInt()==3)
        repeat(3){val pass=d.readInt();val n=d.readInt();require(n in 1..60000);data[pass]=List(n){val t=d.readDouble();val y=d.readDouble();val s=d.readDouble();val k=d.readInt();require(k in 1..100);Group(t,y,s,DoubleArray(k){d.readDouble()})}}
        val m=d.readInt();require(m==98);repeat(m){ranks.add(Rank(d.readInt(),d.readInt(),d.readInt(),d.readDouble(),d.readDouble(),d.readDouble()))};require(d.read()==-1)
    }
    val knownFile=File(args[1]);require(sha(knownFile)=="d3a77634d06ebe66ec3078c63a43f333188bc1ecc90101033c612ef5197332b1");val known=knownFile.readLines().map{it.split("\t")}.groupBy{it[0].toInt()}.mapValues{(_,r)->r.map{HunterJointTransitDiagnostic.FixedTransit(it[2].toDouble(),it[3].toDouble(),it[4].toDouble()/24.0)}};require(known.keys==data.keys)
    val phases=doubleArrayOf(.25,.5,.75);val models=listOf(0.0 to .02,.0004 to .02,.001 to .08);val fs=data.mapValues{(_,g)->models.map{(amp,tau)->factor(g,amp,tau)}}
    val obj=HunterCorrelatedTransitDiagnostic;val solve=obj.javaClass.declaredMethods.single{it.name=="solveNormal"}.also{it.isAccessible=true};val ex=120.0/86400
    for(q in ranks) for(conditioned in listOf(false,true)){
        val phase=if(conditioned)1.0 else 0.0
        val g=data.getValue(q.pass);val duration=q.h/24.0;require(duration>0&&duration<q.p/4)
        val profile=HunterJointTransitDiagnostic.FixedTransit(q.p,q.e,duration)
        val template=DoubleArray(g.size){i->g[i].native.sumOf{profile.exposureProfile(it,ex)}/g[i].native.size}
        val primaryProfile=HunterJointTransitDiagnostic.FixedTransit(q.p,q.e,duration)
        val primary=DoubleArray(g.size){i->g[i].native.sumOf{primaryProfile.exposureProfile(it,ex)}/g[i].native.size}
        val extras=(if(conditioned)known.getValue(q.pass) else emptyList()).map{p->DoubleArray(g.size){i->g[i].native.sumOf{p.exposureProfile(it,ex)}/g[i].native.size}}.filter{column->column.any{it!=0.0}}
        val count=template.count{it>0};if(count !in 1 until g.size){for(j in models.indices)println(listOf(q.pass,q.lane,j,phase,count,"UNAVAILABLE").joinToString("\t"));continue}
        for(j in models.indices){
            val fac=fs.getValue(q.pass)[j];val ncol=3+extras.size;val normal=Array(ncol){DoubleArray(ncol)};val rhs=DoubleArray(ncol);val state=DoubleArray(ncol+1)
            for(i in g.indices){val x=doubleArrayOf(1.0,g[i].t-g[0].t)+extras.map{-it[i]}.toDoubleArray()+doubleArrayOf(-template[i],g[i].y)
                for(k in x.indices){val v=x[k]-fac.U[i]*state[k];x[k]=v/sqrt(fac.d[i]);if(i+1<g.size)state[k]=fac.phi[i]*(state[k]+fac.w[i]*v)}
                for(k in 0 until ncol){rhs[k]+=x[k]*x[ncol];for(l in 0..k)normal[k][l]+=x[k]*x[l]}}
            val solved=solve.invoke(obj,normal,rhs,g.size.toLong(),emptyMap<Long,Any>())?:run{println(listOf(q.pass,q.lane,j,phase,count,"UNAVAILABLE").joinToString("\t"));null}
            if(solved==null)continue
            val c=solved.javaClass;val coeff=c.getDeclaredMethod("getCoeff").also{it.isAccessible=true}.invoke(solved) as DoubleArray
            val err=c.getDeclaredMethod("contrastError",DoubleArray::class.java).also{it.isAccessible=true}.invoke(solved,DoubleArray(ncol-2){if(it==ncol-3)1.0 else 0.0}) as Double
            val z=coeff[ncol-1]/err;require(z.isFinite()&&err>0)
            println(listOf(q.pass,q.lane,j,phase,count,coeff[ncol-1],err,z,z*z).joinToString("\t"))
        }
    }
}
