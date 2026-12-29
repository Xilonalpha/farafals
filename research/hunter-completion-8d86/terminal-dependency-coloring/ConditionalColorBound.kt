/** Independent JVM check of anonymous detector multigraph and conditional
 * tail bound. Geometry cannot certify the REQUIRED within-color mutual
 * independence or physical nulls; no astronomical FAP is computed. */
package com.synthesis.research

import java.io.File
import kotlin.math.*

fun conditionalUpper(n:Int, colors:Int, count:Int, alpha:Double):Double {
    require(n>0&&colors in 1..n&&count in 0..n&&alpha>0&&alpha<1&&alpha.isFinite())
    val effective=n.toDouble()/colors
    if(count==0)return -expm1(ln(alpha)/effective)
    if(count==n)return 1.0
    val r=count.toDouble()/n
    fun divergence(q:Double)=r*ln(r/q)+(1-r)*(ln1p(-r)-ln1p(-q))
    var lo=r;var hi=1.0
    repeat(100) {
        val x=(lo+hi)/2
        if(effective*divergence(x)<-ln(alpha))lo=x else hi=x
    }
    return hi
}
fun main(args:Array<String>) {
    val rows=File(args[0]).readLines();val (na,nb)=rows.first().split('\t').map(String::toInt)
    val k=maxOf(na,nb);val real=Array(k){IntArray(k)}
    val seen=mutableSetOf<Pair<Int,Int>>()
    for(row in rows.drop(1)){
        val v=row.split('\t').map(String::toInt);require(v.size==3)
        val (i,j,z)=v;require(i in 0 until na&&j in 0 until nb&&z>0&&seen.add(i to j))
        real[i][j]=z
    }
    val n=real.sumOf{it.sum()};val delta=maxOf(real.maxOf{it.sum()},(0 until k).maxOf{j->real.sumOf{it[j]}})
    val full=Array(k){real[it].copyOf()};val remain=Array(k){real[it].copyOf()}
    val da=IntArray(k){delta-full[it].sum()};val db=IntArray(k){j->delta-full.sumOf{it[j]}}
    require(da.sum()==db.sum());var j=0
    for(i in 0 until k)while(da[i]>0){
        while(db[j]==0)j++
        val z=minOf(da[i],db[j]);full[i][j]+=z;da[i]-=z;db[j]-=z
    }
    check(da.all{it==0}&&db.all{it==0})
    var assigned=0;var minSize=k;var maxSize=0
    repeat(delta){c->
        val adj=Array(k){i->(0 until k).filter{j->full[i][j]>0}.toIntArray()}
        val match=IntArray(k){-1}
        fun augment(i:Int,visited:BooleanArray):Boolean {
            for(jj in adj[i]) {
                if(visited[jj])continue
                visited[jj]=true
                if(match[jj]<0||augment(match[jj],visited)){match[jj]=i;return true}
            }
            return false
        }
        // Independent deterministic augmenting path implementation.
        for(i in 0 until k)check(augment(i,BooleanArray(k)))
        check(match.toSet().size==k&&match.all{it>=0})
        var size=0
        for(jj in 0 until k){
            val i=match[jj];check(full[i][jj]>0);full[i][jj]--
            if(remain[i][jj]>0){remain[i][jj]--;size++}
        }
        minSize=minOf(minSize,size);maxSize=maxOf(maxSize,size);assigned+=size
        check(full.all{it.sum()==delta-c-1})
        check((0 until k).all{j0->full.sumOf{it[j0]}==delta-c-1})
    }
    check(assigned==n&&remain.all{row->row.all{it==0}})
    check(n==9979&&delta==171&&seen.size==517)
    val expected=doubleArrayOf(0.06125611048246307,0.06196052894969612,0.06403482522378762,0.07060232056010335)
    val actual=intArrayOf(0,1,5,22).map{conditionalUpper(n,delta,it,.025)}
    check(actual.indices.all{abs(actual[it]-expected[it])<2e-15})
    println("INDEPENDENT_KOTLIN_MULTIGRAPH n=$n colors=$delta edgeTypes=${seen.size} matchings=$delta assigned=$assigned colorRange=$minSize..$maxSize")
    println("CONDITIONAL_ONLY_HYPOTHETICAL_UPPER ${actual.joinToString(",")} FAP_NULL_NOT_CERTIFIED")
}
