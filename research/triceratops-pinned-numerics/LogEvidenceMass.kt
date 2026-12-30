/** Research arithmetic only. Inputs must be complete, independently authenticated
 * scenario log evidence on one common scale. This never certifies astrophysical priors,
 * probability calibration or a planetary discovery. */
package com.synthesis.research

import java.io.File
import kotlin.math.*

enum class LogMassKind { FINITE, CERTIFIED_ZERO, UNRESOLVED }
data class LogMassRow(val id:String,val group:ScenarioGroup,val kind:LogMassKind,val logMass:Double?)
data class ConditionalLogMass(val logFpp:Double,val logNfpp:Double)
/** Return conditional log mass fractions, not display probabilities.
 * Missing, nonfinite numerical failure, duplicate, or all-zero evidence fail closed.
 * A certified zero is a structural/model-support assertion, not a floating underflow. */
fun conditionalLogMass(expected:Map<String,ScenarioGroup>,actual:List<LogMassRow>):ConditionalLogMass? {
    if(expected.isEmpty()||ScenarioGroup.TARGET_PLANET !in expected.values) return null
    val map=actual.associateBy{it.id}
    if(map.size!=actual.size||map.keys!=expected.keys) return null
    for((id,g) in expected){
        val row=map[id]?:return null
        if(row.group!=g)return null
        when(row.kind){
            LogMassKind.FINITE->if(row.logMass?.isFinite()!=true)return null
            LogMassKind.CERTIFIED_ZERO->if(row.logMass!=null)return null
            LogMassKind.UNRESOLVED->return null
        }
    }
    val finite=actual.filter{it.kind==LogMassKind.FINITE}
    if(finite.isEmpty())return null
    val maximum=finite.maxOf{it.logMass!!}
    // Avoid absolute log-sum subtraction at a very large common offset.
    val scaled=finite.map{it.group to (it.logMass!!-maximum)}
    if(scaled.any{!it.second.isFinite()})return null // unrepresentable subtraction, never impute zero
    fun lse(values:List<Double>):Double{
        if(values.isEmpty())return Double.NEGATIVE_INFINITY // structural zero only
        val m=values.max()
        // sum of exponentials relative to the local group maximum, with one maximum as 1.
        val j=values.indexOf(m)
        var s=0.0;var c=0.0
        for(i in values.indices)if(i!=j){
            val y=exp(values[i]-m)-c; val t=s+y;c=(t-s)-y;s=t
        }
        return m+ln1p(s)
    }
    val den=lse(scaled.map{it.second})
    val f=lse(scaled.filter{it.first!=ScenarioGroup.TARGET_PLANET}.map{it.second})-den
    val n=lse(scaled.filter{it.first==ScenarioGroup.RESOLVED_NEARBY}.map{it.second})-den
    if(f.isNaN()||n.isNaN()||n>f+1e-12||f>1e-12)return null
    return ConditionalLogMass(min(0.0,f),min(0.0,n))
}

fun main(args:Array<String>){
    require(args.size==1)
    val rows=File(args[0]).readLines().filter{it.isNotBlank()}.map{it.split('\t')}
    val grouped=rows.groupBy{it[0]}
    for((case,rr)in grouped.toSortedMap()){
        val a=rr.map{r->LogMassRow(r[1],ScenarioGroup.valueOf(r[2]),LogMassKind.valueOf(r[3]),r[4].takeIf{it!="_"}?.toDouble())}
        val roster=a.associate{it.id to it.group}
        val x=conditionalLogMass(roster,a)
        println(listOf(case,x?.logFpp?.toString()?:"UNRESOLVED",x?.logNfpp?.toString()?:"UNRESOLVED").joinToString("\t"))
    }
    val g=ScenarioGroup.TARGET_PLANET
    val row=LogMassRow("p",g,LogMassKind.FINITE,0.0)
    val e=mapOf("p" to g,"n" to ScenarioGroup.RESOLVED_NEARBY)
    val n=LogMassRow("n",ScenarioGroup.RESOLVED_NEARBY,LogMassKind.FINITE,-1000.0)
    check(conditionalLogMass(e,listOf(row,n))?.logFpp==-1000.0)
    check(conditionalLogMass(e,listOf(row,n.copy(kind=LogMassKind.CERTIFIED_ZERO,logMass=null)))?.logNfpp==Double.NEGATIVE_INFINITY)
    check(conditionalLogMass(e,listOf(row,n.copy(kind=LogMassKind.UNRESOLVED,logMass=null)))==null)
    check(conditionalLogMass(e,listOf(row,n.copy(logMass=Double.NaN)))==null)
    check(conditionalLogMass(e,listOf(row,n.copy(logMass=Double.POSITIVE_INFINITY)))==null)
    check(conditionalLogMass(e,listOf(row,n.copy(logMass=Double.NEGATIVE_INFINITY)))==null)
    check(conditionalLogMass(e,listOf(row,n,n))==null)
    check(conditionalLogMass(e,listOf(row))==null)
    check(conditionalLogMass(e,listOf(row.copy(logMass=Double.MAX_VALUE),n.copy(logMass=-Double.MAX_VALUE)))==null)
    println("BOUNDARY_CHECKS\t9")
}
