package com.synthesis.engine.xilon

import kotlin.math.*

internal data class OrbitRefinement(
    val epoch: Double, val period: Double,
    val epochVariance: Double, val epochPeriodCovariance: Double, val periodVariance: Double,
    val depth: Double, val loss: Double
) {
    // Conditional, within one cycle-count/shape solution. Never a calibrated coverage interval.
    fun conditionalSigmaDays(cycle: Double): Double =
        sqrt(max(0.0, epochVariance + 2.0 * cycle * epochPeriodCovariance + cycle * cycle * periodVariance))
}

// Local profiled weighted least squares. No reference ephemeris, no held-out rows,
// and no acceptance or FAP computation. Null means the bounded local model is inadequate.
internal fun refineDiscoveryOrbit(
    discovery: List<RawFitsCadence>, seedEpoch: Double, seedPeriod: Double,
    durationHours: Double, cadenceSeconds: Double
): OrbitRefinement? {
    if (!seedEpoch.isFinite() || !seedPeriod.isFinite() || seedPeriod <= 0 ||
        !durationHours.isFinite() || durationHours <= 0 || !cadenceSeconds.isFinite() || cadenceSeconds <= 0) return null
    val finite = discovery.filter { it.btjd.isFinite() && it.detrendedFlux.isFinite() }
    if (finite.size != discovery.size || finite.size < 30 ||
        !finite.zipWithNext().all { (a, b) -> a.btjd < b.btjd }) return null
    val midpoint = (finite.last().btjd + finite.first().btjd) / 2
    val anchor = seedEpoch + round((midpoint-seedEpoch)/seedPeriod)*seedPeriod
    val d = durationHours / 24
    val width = cadenceSeconds/86400
    if (d >= .15*seedPeriod || d < 2*width) return null
    val cycles = max(abs(finite.first().btjd-anchor), abs(finite.last().btjd-anchor))/seedPeriod
    if (cycles < 4) return null
    // Coordinates in duration units: x moves the anchor, y moves endpoints.
    val periodScale = d / cycles
    val points = finite.mapNotNull {
        val n = round((it.btjd-anchor)/seedPeriod)
        val r = it.btjd-anchor-n*seedPeriod
        if (abs(r) > 2.5*d+width) null
        else {
            val sigma = it.fluxError?.takeIf { e -> e.isFinite() && e>0 } ?: return null
            Triple(r, n, it.detrendedFlux to (1/(sigma*sigma)))
        }
    }
    if (points.size < 30 || points.map { it.second }.distinct().size < 9) return null
    // Exact integration of a symmetric trapezoid under a rectangular exposure response;
    // fixed 20% ingress/egress is a local timing template, not astrophysical inference.
    val h = .5*d
    val ingress = .2*d
    fun primitive(t: Double): Double = when {
        t <= -h -> 0.0
        t < -h + ingress -> (t+h).pow(2)/(2*ingress)
        t <= h-ingress -> t+h-ingress/2
        t < h -> d-ingress-(h-t).pow(2)/(2*ingress)
        else -> d-ingress
    }
    var sw=0.0; var sf=0.0; var sf2=0.0
    for ((_,_, fw) in points) { val (f,w)=fw; sw+=w; sf+=w*(f-1); sf2+=w*(f-1).pow(2) }
    fun score(x: Double, y: Double): Pair<Double,Double> {
        var st=0.0; var st2=0.0; var sft=0.0
        for ((r,n,fw) in points) {
            val u=r-x*d-n*y*periodScale
            val v=(primitive(u+width/2)-primitive(u-width/2))/width
            val (f,w)=fw
            st+=w*v; st2+=w*v*v; sft+=w*(f-1)*v
        }
        val denominator=st2-st*st/sw
        val depth=if (denominator>0) max(0.0,(sf*st/sw-sft)/denominator) else 0.0
        return sf2-sf*sf/sw-depth*depth*denominator to depth
    }
    var bx=0.0; var by=0.0
    var best=score(bx,by)
    val ax=.375; val ay=.75
    var sx=ax/4; var sy=ay/4
    repeat(5) {
        val ox=bx; val oy=by
        for(i in -4..4) for(j in -4..4) {
            val x=ox+i*sx; val y=oy+j*sy
            if (abs(x)>ax || abs(y)>ay) continue
            val trial=score(x,y)
            if (trial.first<best.first) { bx=x; by=y; best=trial }
        }
        sx/=4; sy/=4
    }
    val step=max(.01, width/d/4)
    if (best.second<=0 || abs(bx)+step>=ax || abs(by)+step>=ay ||
        (abs(bx)+abs(by))*d >= .25*seedPeriod) return null
    fun loss(dx: Double, dy: Double)=score(bx+dx,by+dy).first
    val a=(loss(step,0.0)-2*best.first+loss(-step,0.0))/(step*step)
    val b=(loss(step,step)-loss(-step,step)-loss(step,-step)+loss(-step,-step))/(4*step*step)
    val c=(loss(0.0,step)-2*best.first+loss(0.0,-step))/(step*step)
    val determinant=a*c-b*b
    if (a<=0 || c<=0 || !determinant.isFinite() || determinant<=1e-8*a*c) return null
    val q=2*max(1.0,best.first/(points.size-4))/determinant
    return OrbitRefinement(anchor+bx*d,seedPeriod+by*periodScale,
        q*c*d*d,-q*b*d*periodScale,q*a*periodScale*periodScale,best.second,best.first)
}
