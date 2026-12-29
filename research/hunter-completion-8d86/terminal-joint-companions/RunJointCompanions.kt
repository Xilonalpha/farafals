package com.synthesis.engine.xilon

import java.io.DataInputStream
import java.io.File
import java.security.MessageDigest
import kotlin.math.*

/** Research harness only: actual existing Kotlin profiles and OU solver.
 * Fixed A clocks, B amplitude fits, no gate or production change. */
private data class Row(val t:Double,val y:Double,val s:Double)
private data class Case(val idx:Int,val templates:List<HunterJointTransitDiagnostic.FixedTransit>,val omit:Boolean)
private fun sha(f:File)=MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString(""){"%02x".format(it)}
fun main(args:Array<String>){
    require(args.size==1)
    val f=File(args[0]);require(sha(f)=="2245ff9e035e33ec8f096b94bb23c1cd3847826e4376805664484dc7147f6412")
    lateinit var rows:List<Row>;lateinit var cases:List<Case>
    var omitP=0.0;var omitE=0.0;var omitCycle=0;var omitH=0.0
    DataInputStream(f.inputStream().buffered()).use { d->
        val magic=ByteArray(4);d.readFully(magic);require(String(magic)=="JCP1")
        val n=d.readInt();require(n==28918)
        rows=List(n){Row(d.readDouble(),d.readDouble(),d.readDouble())}
        require((1 until n).all{rows[it].t>rows[it-1].t}&&rows.all{it.s.isFinite()&&it.s>0})
        val m=d.readInt();require(m==13)
        cases=List(m){i->val idx=d.readInt();val count=d.readInt();val omit=d.readBoolean();require(idx==i&&count in 5..7)
            Case(idx,List(count){HunterJointTransitDiagnostic.FixedTransit(d.readDouble(),d.readDouble(),d.readDouble())},omit)}
        omitP=d.readDouble();omitCycle=d.readInt();omitE=d.readDouble();require(d.readInt()==47);omitH=d.readDouble();require(d.read()==-1)
    }
    fun omitted(r:Row):Boolean {val u=(r.t-omitE)/omitP;val j=floor(u+.5)
        return j.toInt()==omitCycle&&u-j>=-omitH/(48*omitP)&&u-j<omitH/(48*omitP)}
    val omittedRows=rows.filter(::omitted);require(omittedRows.size==47)
    val models=listOf(HunterCorrelatedTransitDiagnostic.Noise(0.0,.02),
        HunterCorrelatedTransitDiagnostic.Noise(.0004,.02),HunterCorrelatedTransitDiagnostic.Noise(.001,.08))
    val obj=HunterCorrelatedTransitDiagnostic
    val solve=obj.javaClass.declaredMethods.single{it.name=="solveProfiles"}.also{it.isAccessible=true}
    val exp=120.0/86400
    for(case in cases){
        val keep=if(case.omit)rows.filterNot(::omitted) else rows
        val samples=keep.asSequence().map{HunterJointTransitDiagnostic.Sample(it.t,it.y,1/(it.s*it.s))}
        val funcs:List<(Double)->Double> = case.templates.map{t->{time:Double->t.exposureProfile(time,exp)}}
        val counts=IntArray(funcs.size){j->keep.count{funcs[j](it.t)>0}}
        require(counts.all{it in 1 until keep.size})
        for((mi,noise) in models.withIndex()){
            val solved=checkNotNull(solve.invoke(obj,samples,funcs,noise,{} as ()->Unit,null))
            val c=solved.javaClass
            val coeff=c.getDeclaredMethod("getCoeff").also{it.isAccessible=true}.invoke(solved) as DoubleArray
            val contrast=c.getDeclaredMethod("contrastError",DoubleArray::class.java).also{it.isAccessible=true}
            fun error(w:DoubleArray):Double=contrast.invoke(solved,w) as Double
            val depth=coeff.copyOfRange(2,coeff.size);val n=depth.size
            val errors=DoubleArray(n){j->error(DoubleArray(n).also{it[j]=1.0})}
            val deltas=DoubleArray(4){k->depth[0]-depth[k+1]}
            val deltaErr=DoubleArray(4){k->error(DoubleArray(n).also{it[0]=1.0;it[k+1]=-1.0})}
            var values=depth+errors+deltas+deltaErr
            if(case.omit){
                require(n==7)
                val integral=DoubleArray(2){j->omittedRows.sumOf{funcs[5+j](it.t)}}
                val prediction=integral.indices.sumOf{integral[it]*depth[5+it]}
                val predError=error(DoubleArray(n).also{it[5]=integral[0];it[6]=integral[1]})
                values+=integral+doubleArrayOf(prediction,predError)
            }
            require(values.all{it.isFinite()})
            println("${case.idx}\t$mi\t${keep.size}\t${counts.joinToString(",")}\t${values.joinToString(",")}")
        }
    }
}
