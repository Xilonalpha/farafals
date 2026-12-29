/** Research-only exact conditional posterior envelope. No FAP, FPP/NFPP
 * calibration, real observation, or promotion. Inputs must be externally
 * certified joint, common-scale, complete scenario mass bounds. */
package com.synthesis.research

import java.math.BigInteger

data class MassInterval(val lo:BigInteger,val hi:BigInteger) {
    init { require(lo.signum()>=0 && hi>=lo) }
}
data class Rational(val numerator:BigInteger,val denominator:BigInteger): Comparable<Rational> {
    init { require(numerator.signum()>=0 && denominator.signum()>0 && numerator<=denominator) }
    override fun compareTo(other:Rational):Int =
        (numerator*other.denominator).compareTo(other.numerator*denominator)
    fun reduced():String { val g=numerator.gcd(denominator);return "${numerator/g}/${denominator/g}" }
}
data class Bounds(val fppLower:Rational,val fppUpper:Rational,val nfppLower:Rational,val nfppUpper:Rational)
fun exactConditionalEnvelope(t:MassInterval?,n:MassInterval?,o:MassInterval?):Bounds? {
    // Unknown scenario group is not an interval of zero mass.
    if(t==null||n==null||o==null||t.lo+n.lo+o.lo==BigInteger.ZERO)return null
    return Bounds(
        Rational(n.lo+o.lo,t.hi+n.lo+o.lo),
        Rational(n.hi+o.hi,t.lo+n.hi+o.hi),
        Rational(n.lo,t.hi+n.lo+o.hi),
        Rational(n.hi,t.lo+n.hi+o.lo),
    )
}
enum class ScenarioGroup { TARGET_PLANET, RESOLVED_NEARBY, OTHER_FALSE_POSITIVE }
data class ScenarioMass(val id:String,val group:ScenarioGroup,val mass:MassInterval?,val evidenceReceiptSha256:String)
/** Roster equality and arithmetic are checked here; the scientific validity of
 * the predeclared roster, receipt contents, joint coverage and priors must be
 * verified separately. A SHA string is not a scientific certificate. */
fun exactRosterEnvelope(expected:Map<String,ScenarioGroup>,observed:List<ScenarioMass>):Bounds? {
    if(expected.isEmpty()||expected.keys.any{it.isBlank()}||
        ScenarioGroup.TARGET_PLANET !in expected.values) return null
    val actual=observed.associateBy{it.id}
    if(actual.size!=observed.size||actual.keys!=expected.keys)return null
    val sums=ScenarioGroup.entries.associateWith{MassInterval(BigInteger.ZERO,BigInteger.ZERO)}.toMutableMap()
    for((id,group) in expected){
        val row=actual[id]?:return null
        if(row.group!=group||!row.evidenceReceiptSha256.matches(Regex("[0-9a-f]{64}")))return null
        val z=row.mass?:return null
        val prev=sums.getValue(group)
        sums[group]=MassInterval(prev.lo+z.lo,prev.hi+z.hi)
    }
    return exactConditionalEnvelope(sums[ScenarioGroup.TARGET_PLANET],sums[ScenarioGroup.RESOLVED_NEARBY],sums[ScenarioGroup.OTHER_FALSE_POSITIVE])
}

fun main() {
    fun bi(x:Int)=BigInteger.valueOf(x.toLong())
    val boxes=(0..3).flatMap{lo->(lo..3).map{hi->MassInterval(bi(lo),bi(hi))}}
    var checked=0;var rejected=0;var points=0
    var upperWrong=0
    for(t in boxes)for(n in boxes)for(o in boxes){
        val b=exactConditionalEnvelope(t,n,o)
        if(t.lo+n.lo+o.lo==BigInteger.ZERO){check(b==null);rejected++;continue}
        check(b!=null);checked++
        val f=mutableListOf<Rational>();val nf=mutableListOf<Rational>()
        for(tt in t.lo.toInt()..t.hi.toInt())for(nn in n.lo.toInt()..n.hi.toInt())for(oo in o.lo.toInt()..o.hi.toInt()){
            val d=bi(tt+nn+oo);points++
            f+=Rational(bi(nn+oo),d);nf+=Rational(bi(nn),d)
        }
        check(f.minOrNull()!!.compareTo(b.fppLower)==0&&f.maxOrNull()!!.compareTo(b.fppUpper)==0)
        check(nf.minOrNull()!!.compareTo(b.nfppLower)==0&&nf.maxOrNull()!!.compareTo(b.nfppUpper)==0)
        check(b.nfppUpper<=b.fppUpper && b.nfppLower<=b.fppLower)
        // Demonstrate why using the upper bound of a COMPETING false scenario
        // in the NFPP denominator can falsely shrink an asserted upper bound.
        val wrong=Rational(n.hi,t.lo+n.hi+o.hi)
        if(wrong<b.nfppUpper)upperWrong++
    }
    val m=MassInterval(bi(1),bi(2))
    check(exactConditionalEnvelope(m,m,null)==null&&exactConditionalEnvelope(m,null,m)==null&&exactConditionalEnvelope(null,m,m)==null)
    val b=checkNotNull(exactConditionalEnvelope(MassInterval(bi(10),bi(20)),MassInterval(bi(1),bi(3)),MassInterval(bi(0),bi(100))))
    check(b.nfppUpper.reduced()=="3/13")
    val roster=mapOf("TP" to ScenarioGroup.TARGET_PLANET,"NTP:synthetic" to ScenarioGroup.RESOLVED_NEARBY,"DEB" to ScenarioGroup.OTHER_FALSE_POSITIVE)
    val mass=roster.map{(id,group)->ScenarioMass(id,group,m,"a".repeat(64))}
    check(exactRosterEnvelope(roster,mass)!=null)
    val rejects=listOf(mass.dropLast(1),mass+mass[0],mass.map{if(it.id=="DEB")it.copy(mass=null)else it},
        mass.map{if(it.id=="DEB")it.copy(group=ScenarioGroup.TARGET_PLANET)else it},
        mass.map{if(it.id=="DEB")it.copy(evidenceReceiptSha256="unknown")else it})
    rejects.forEach{check(exactRosterEnvelope(roster,it)==null)}
    println("boxes=$checked rejected=$rejected points=$points wrongUpperCounterexamples=$upperWrong syntheticNfppUpper=${b.nfppUpper.reduced()} rosterRejected=${rejects.size} FPP_NFPP_NOT_CALIBRATED")
}
