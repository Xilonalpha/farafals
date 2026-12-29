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
    val f=File(args[0]);require(sha(f)=="e547bad2a78aa3d8ab63e4a363e18b252b03490633c9ff5c1b0faa743e5ca63e");val data=linkedMapOf<Int,List<Group>>();val ranks=mutableListOf<Rank>();DataInputStream(f.inputStream().buffered()).use { d->
        val magic=ByteArray(4);d.readFully(magic);require(String(magic)=="GBK1"&&d.readInt()==2)
        repeat(2){val pass=d.readInt();val n=d.readInt();require(n in 1..60000);data[pass]=List(n){val t=d.readDouble();val y=d.readDouble();val s=d.readDouble();val k=d.readInt();require(k in 1..100);Group(t,y,s,DoubleArray(k){d.readDouble()})}}
        val m=d.readInt();require(m==2);repeat(m){ranks.add(Rank(d.readInt(),d.readInt(),d.readInt(),d.readDouble(),d.readDouble(),d.readDouble()))};require(d.read()==-1)
    }
    val phases=doubleArrayOf(0.0,.125,.25,.5,.75);val models=listOf(0.0 to .02,.0004 to .02,.001 to .08);val fs=data.mapValues{(_,g)->models.map{(amp,tau)->factor(g,amp,tau)}}
    val obj=HunterCorrelatedTransitDiagnostic;val solve=obj.javaClass.declaredMethods.single{it.name=="solveNormal"}.also{it.isAccessible=true};val ex=120.0/86400
    for(q in ranks){val g=data.getValue(q.pass);val duration=q.h/24.0;val template=if(duration>0&&duration<q.p/4)Array(g.size){i->DoubleArray(5){j->val model=HunterJointTransitDiagnostic.FixedTransit(q.p,q.e+phases[j]*q.p,duration);g[i].native.sumOf{model.exposureProfile(it,ex)}/g[i].native.size}} else null
        for(j in models.indices){val prefix="${q.pass}\t${q.lane}\t${q.rank}\t$j";if(template==null){println("$prefix\tOUTSIDE_ORIGINAL_JOINT_DURATION_DOMAIN");continue};val counts=IntArray(5){k->template.count{it[k]>0}};if(counts.any{it==0||it==g.size}){println("$prefix\tNO_ESTIMABLE_JOINT_FIT\t${counts.joinToString(",")}");continue}
            val fac=fs.getValue(q.pass)[j];val ncol=7;val normal=Array(ncol){DoubleArray(ncol)};val rhs=DoubleArray(ncol);val state=DoubleArray(ncol+1);
            for(i in g.indices){val x=DoubleArray(ncol+1);x[0]=1.0;x[1]=g[i].t-g[0].t;for(k in 0..4)x[2+k]=-template[i][k];x[7]=g[i].y;for(k in x.indices){val v=x[k]-fac.U[i]*state[k];x[k]=v/sqrt(fac.d[i]);if(i+1<g.size)state[k]=fac.phi[i]*(state[k]+fac.w[i]*v)};for(k in 0 until ncol){rhs[k]+=x[k]*x[7];for(l in 0..k)normal[k][l]+=x[k]*x[l]}}
            val solved=solve.invoke(obj,normal,rhs,g.size.toLong(),emptyMap<Long,Any>());if(solved==null){println("$prefix\tNO_ESTIMABLE_JOINT_FIT\t${counts.joinToString(",")}");continue};val c=solved.javaClass;val coeff=c.getDeclaredMethod("getCoeff").also{it.isAccessible=true}.invoke(solved) as DoubleArray;val contrast=c.getDeclaredMethod("contrastError",DoubleArray::class.java).also{it.isAccessible=true};val error:(DoubleArray)->Double={ w -> contrast.invoke(solved,w) as Double };val depths=coeff.copyOfRange(2,7);val errs=DoubleArray(5){k->error(DoubleArray(5).also{it[k]=1.0})};val diffs=DoubleArray(4){k->depths[0]-depths[k+1]};val diffErr=DoubleArray(4){k->error(DoubleArray(5).also{it[0]=1.0;it[k+1]=-1.0})};val values=depths+errs+diffs+diffErr;require(values.all{it.isFinite()});println("$prefix\tCONDITIONAL_JOINT_FIT_RETURNED\t${counts.joinToString(",")}\t${values.joinToString(",")}")
        }
    }
}
