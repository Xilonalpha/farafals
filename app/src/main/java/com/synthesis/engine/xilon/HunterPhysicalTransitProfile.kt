package com.synthesis.engine.xilon

import kotlin.math.*

/**
 * Circular stellar disk occulted by a circular companion on a circular orbit.
 * Legacy fromBox assumes a uniform edge-on disk and radius ratio sqrt(box depth);
 * the separation is chosen from the A-only first-to-fourth contact duration.
 * fromGeometry accepts explicitly conditional impact and quadratic limb darkening.
 * No unique orbital geometry, stellar density or confirmation follows. Matches the uniform-disk
 * model of batman; 11 equal exposure subsamples, endpoints included.
 */
internal class HunterPhysicalTransitProfile private constructor(
    val period: Double, val epoch: Double, val durationDays: Double, val radiusRatio: Double,
    val impactParameter: Double = 0.0, val u1: Double = 0.0, val u2: Double = 0.0,
) {
    // z²=b²+(a²-b²)sin²(orbital angle); duration is first-to-fourth contact.
    val aOverR = if (impactParameter==0.0) (1+radiusRatio)/sin(PI*durationDays/period) else sqrt(impactParameter*impactParameter +
        ((1+radiusRatio)*(1+radiusRatio)-impactParameter*impactParameter)/
            sin(PI*durationDays/period).pow(2))
    val inclinationDegrees = acos(impactParameter/aOverR)*180/PI
    private val diskMean=1-u1/3-u2/6
    fun instantaneous(time: Double): Double {
        val phase=Math.IEEEremainder(time-epoch,period)
        if(abs(phase)>=period/4)return 0.0
        val angle=2*PI*phase/period
        val z=hypot(aOverR*sin(angle),impactParameter*cos(angle))
        val r=radiusRatio
        if(z>=1+r)return 0.0
        if(u1!=0.0||u2!=0.0)return limbDarkened(z)
        if(z<=1-r)return 1.0
        val u=((z*z+r*r-1)/(2*z*r)).coerceIn(-1.0,1.0)
        val v=((z*z+1-r*r)/(2*z)).coerceIn(-1.0,1.0)
        val rad=(-z+r+1)*(z+r-1)*(z-r+1)*(z+r+1)
        val a=r*r*acos(u)+acos(v)-0.5*sqrt(rad.coerceAtLeast(0.0))
        return (a/(PI*r*r)).coerceIn(0.0,1.0)
    }
    /**
     * Radial stellar-ring occultation integral. Integrate the complete central
     * annuli analytically and partial annuli by Gauss-Legendre quadrature
     * after a sine change of variable that regularizes contact endpoints.
     * Returned template is flux deficit divided by k² (can exceed one).
     */
    private fun limbDarkened(z: Double): Double {
        val k=radiusRatio
        val full=(k-z).coerceIn(0.0,1.0)
        val full2=full*full
        // 2 integral_0^full I(r) r dr, divided by stellar mean intensity.
        val total=(1-u1-u2)*full*full +
            2*(u1+2*u2)*(-expm1(1.5*ln1p(-full*full)))/3 -
            u2*full2*(2-full2)/2
        if(z==0.0)return total/(diskMean*k*k)
        val lo=abs(z-k).coerceAtMost(1.0)
        val hi=(z+k).coerceAtMost(1.0)
        if(hi<=lo)return total/(diskMean*k*k)
        var partial=0.0
        val half=(hi-lo)/2
        val center=(hi+lo)/2
        for(i in quadrature.first.indices){
            val theta=quadrature.first[i]*PI/2
            val radius=center+half*sin(theta)
            val mu=sqrt((1-radius*radius).coerceAtLeast(0.0))
            val intensity=1-u1*(1-mu)-u2*(1-mu)*(1-mu)
            val alpha=acos(((radius*radius+z*z-k*k)/(2*radius*z)).coerceIn(-1.0,1.0))
            partial+=quadrature.second[i]*alpha*radius*intensity*half*cos(theta)*PI/2
        }
        return ((total+2*partial/PI)/(diskMean*k*k)).coerceAtLeast(0.0)
    }
    fun exposureProfile(time: Double, exposureDays: Double): Double {
        require(exposureDays.isFinite()&&exposureDays>0&&exposureDays<period/2)
        return (0..10).sumOf{instantaneous(time+exposureDays*(it/10.0-.5))}/11
    }
    fun shifted(phase: Double)=HunterPhysicalTransitProfile(period,epoch+phase*period,durationDays,radiusRatio,impactParameter,u1,u2)
    companion object {
        // Numerical quadrature order, not a statistical significance threshold.
        private val quadrature by lazy {
            val n=64
            val x=DoubleArray(n)
            val w=DoubleArray(n)
            for(i in 0 until n/2){
                var z=cos(PI*(i+.75)/(n+.5))
                fun polynomial(t: Double): Pair<Double,Double>{
                    var p0=1.0
                    var p1=t
                    for(j in 2..n){
                        val p=((2*j-1)*t*p1-(j-1)*p0)/j
                        p0=p1;p1=p
                    }
                    return p1 to n*(t*p1-p0)/(t*t-1)
                }
                for(iter in 0 until 40){
                    val (p,d)=polynomial(z)
                    val next=z-p/d
                    if(abs(next-z)<=2*Math.ulp(z)){z=next;break}
                    z=next
                }
                val derivative=polynomial(z).second
                val weight=2/((1-z*z)*derivative*derivative)
                x[i]=-z;x[n-1-i]=z
                w[i]=weight;w[n-1-i]=weight
            }
            x to w
        }
        /**
         * A conditional geometry, not an inferred orbit. Limb darkening must be
         * nonnegative and monotonically darker toward the edge on the full disk.
         * Duration is contact-to-contact, not the box equivalent duration.
         */
        fun fromGeometry(period: Double, epoch: Double, durationDays: Double,
            radiusRatio: Double, impactParameter: Double, u1: Double, u2: Double): HunterPhysicalTransitProfile? {
            if(!period.isFinite()||period<=0||!epoch.isFinite()||
                !durationDays.isFinite()||durationDays<=0||durationDays>=period/2||
                !radiusRatio.isFinite()||radiusRatio<=0||radiusRatio>=1||
                !impactParameter.isFinite()||impactParameter<0||impactParameter>=1+radiusRatio||
                !u1.isFinite()||!u2.isFinite()||u1<0||u1+u2>1||u1+2*u2<0)return null
            val model=HunterPhysicalTransitProfile(period,epoch,durationDays,radiusRatio,impactParameter,u1,u2)
            return model.takeIf{it.aOverR.isFinite()&&it.aOverR>1+radiusRatio}
        }
        fun fromBox(period: Double, epoch: Double, durationDays: Double, depth: Double): HunterPhysicalTransitProfile? {
            if(!period.isFinite()||period<=0||!epoch.isFinite()||!durationDays.isFinite()||
                durationDays<=0||durationDays>=period/2||!depth.isFinite()||depth<=0||depth>=1)return null
            val r=sqrt(depth)
            if(!((1+r)/sin(PI*durationDays/period)).isFinite())return null
            return HunterPhysicalTransitProfile(period,epoch,durationDays,r)
        }
    }
}
