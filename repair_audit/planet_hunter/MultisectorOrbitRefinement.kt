package com.synthesis.engine.xilon

import kotlin.math.*

internal data class OrbitAlias(val cycleGap: Long, val mismatch: Double, val fit: OrbitRefinement)
internal data class AliasAudit(val state: String, val aliases: List<OrbitAlias> = emptyList()) {
    val selected get() = if (state=="RESOLVED_LOCAL") aliases.firstOrNull() else null
}

// Combine conditional 2D summaries of independently fit discovery sectors,
// retaining both period–epoch covariances. No later-sector photometry is in this API.
internal fun combineDiscoveryOrbits(
    a: OrbitRefinement, b: OrbitRefinement, minPeriod: Double, maxPeriod: Double
): AliasAudit {
    fun admissible(e: OrbitRefinement) = listOf(e.epoch,e.period,e.epochVariance,e.periodVariance,
        e.epochPeriodCovariance,e.depth,e.loss).all(Double::isFinite) &&
        e.period>0 && e.epochVariance>0 && e.periodVariance>0 &&
        e.epochPeriodCovariance.pow(2)<e.epochVariance*e.periodVariance
    if (!admissible(a) || !admissible(b) || !minPeriod.isFinite() || !maxPeriod.isFinite() ||
        minPeriod<=0 || minPeriod>=maxPeriod || b.epoch<=a.epoch) return AliasAudit("INVALID_DISCOVERY")
    // These are engineering guards for local alias search, not 5-sigma confidence assertions.
    val low=max(minPeriod,max(a.period-5*sqrt(a.periodVariance),b.period-5*sqrt(b.periodVariance)))
    val high=min(maxPeriod,min(a.period+5*sqrt(a.periodVariance),b.period+5*sqrt(b.periodVariance)))
    if (low>=high) return AliasAudit("INCOMPATIBLE_PERIOD_BASINS")
    val dt=b.epoch-a.epoch
    val scale=5*sqrt(a.epochVariance+b.epochVariance)
    val from=max(1.0,ceil((dt-scale)/high))
    val to=floor((dt+scale)/low)
    if (to<from) return AliasAudit("NO_LOCAL_CYCLE")
    if (to>1e8 || to-from>=4096) return AliasAudit("ALIAS_BUDGET_UNRESOLVED")
    val aliases=(from.toLong()..to.toLong()).mapNotNull { n ->
        val k=n.toDouble()
        val u=a.epochVariance; val v=a.epochPeriodCovariance; val w=a.periodVariance
        val s00=u+2*k*v+k*k*w+b.epochVariance
        val s01=v+k*w+b.epochPeriodCovariance
        val s11=w+b.periodVariance
        val det=s00*s11-s01*s01
        if (!det.isFinite() || det<=1e-12*s00*s11) return@mapNotNull null
        val r0=dt-k*a.period
        val r1=b.period-a.period
        val z0=(s11*r0-s01*r1)/det
        val z1=(s00*r1-s01*r0)/det
        val gt00=u+k*v; val gt01=v; val gt10=v+k*w; val gt11=w
        val gain00=(gt00*s11-gt01*s01)/det
        val gain01=(gt01*s00-gt00*s01)/det
        val gain10=(gt10*s11-gt11*s01)/det
        val gain11=(gt11*s00-gt10*s01)/det
        val c00=u-gain00*gt00-gain01*gt01
        val c01=v-gain00*gt10-gain01*gt11
        val c11=w-gain10*gt10-gain11*gt11
        val mismatch=r0*z0+r1*z1
        val fit=OrbitRefinement(a.epoch+gt00*z0+gt01*z1,a.period+gt10*z0+gt11*z1,
            c00,c01,c11,a.depth,a.loss+b.loss+mismatch)
        if (!admissible(fit) || !mismatch.isFinite() || mismatch<0) return@mapNotNull null
        OrbitAlias(n,mismatch,fit)
    }.sortedBy { it.mismatch }
    if (aliases.size!=(to-from+1).toInt()) return AliasAudit("NUMERICAL_ALIAS_UNRESOLVED",aliases)
    val best=aliases.first()
    val state=when {
        best.fit.period !in low..high || best.mismatch>9 -> "DISCOVERY_MISMATCH"
        aliases.size>1 && aliases[1].mismatch-best.mismatch<9 -> "MULTIPLE_LOCAL_ALIASES"
        else -> "RESOLVED_LOCAL"
    }
    return AliasAudit(state,aliases)
}
