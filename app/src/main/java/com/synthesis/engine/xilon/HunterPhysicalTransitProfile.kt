package com.synthesis.engine.xilon

import kotlin.math.*

/**
 * Uniform circular stellar disk occulted by a circular companion on a
 * circular, edge-on orbit. The assumed radius ratio is sqrt(box depth);
 * the separation is chosen from the A-only first-to-fourth contact duration.
 * No unique orbital geometry, stellar density, limb darkening or
 * confirmation follows from these assumptions. Matches the uniform-disk
 * model of batman; 11 equal exposure subsamples, endpoints included.
 */
internal class HunterPhysicalTransitProfile private constructor(
    val period: Double, val epoch: Double, val durationDays: Double, val radiusRatio: Double,
) {
    private val aOverR=(1+radiusRatio)/sin(PI*durationDays/period)
    fun instantaneous(time: Double): Double {
        val phase=Math.IEEEremainder(time-epoch,period)
        if(abs(phase)>=period/4)return 0.0
        val z=aOverR*abs(sin(2*PI*phase/period))
        val r=radiusRatio
        if(z>=1+r)return 0.0
        if(z<=1-r)return 1.0
        val u=((z*z+r*r-1)/(2*z*r)).coerceIn(-1.0,1.0)
        val v=((z*z+1-r*r)/(2*z)).coerceIn(-1.0,1.0)
        val rad=(-z+r+1)*(z+r-1)*(z-r+1)*(z+r+1)
        val a=r*r*acos(u)+acos(v)-0.5*sqrt(rad.coerceAtLeast(0.0))
        return (a/(PI*r*r)).coerceIn(0.0,1.0)
    }
    fun exposureProfile(time: Double, exposureDays: Double): Double {
        require(exposureDays.isFinite()&&exposureDays>0&&exposureDays<period/2)
        return (0..10).sumOf{instantaneous(time+exposureDays*(it/10.0-.5))}/11
    }
    fun shifted(phase: Double)=HunterPhysicalTransitProfile(period,epoch+phase*period,durationDays,radiusRatio)
    companion object {
        fun fromBox(period: Double, epoch: Double, durationDays: Double, depth: Double): HunterPhysicalTransitProfile? {
            if(!period.isFinite()||period<=0||!epoch.isFinite()||!durationDays.isFinite()||
                durationDays<=0||durationDays>=period/2||!depth.isFinite()||depth<=0||depth>=1)return null
            val r=sqrt(depth)
            if(!((1+r)/sin(PI*durationDays/period)).isFinite())return null
            return HunterPhysicalTransitProfile(period,epoch,durationDays,r)
        }
    }
}
