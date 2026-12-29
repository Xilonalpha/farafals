package com.synthesis.engine.xilon

import kotlin.math.*

/** Independent implementation of the published DV physical *diagnostics*.
 * A transit box depth does not uniquely measure radius/impact. The bolometric
 * blackbody proxy is not a TESS-band brightness temperature. No probabilistic
 * inference, classification or new veto follows from these assumptions.
 */
internal object HunterOccultationPhysics {
    private const val GM_SUN = 1.3271244e20
    private const val R_SUN = 6.957e8
    private const val R_EARTH = 6.3781e6
    private const val HC_OVER_K_NM_K = 1.438776877e7
    data class Star(val mass: Double,val radius: Double,val temperature: Double)
    data class PassbandPoint(val wavelengthNm: Double,val throughput: Double)
    data class Result(val aOverR:Double,val radiusEarth:Double,val reflectionOnlyAlbedo:Double,
        val bolometricTemperatureProxy:Double,val equilibriumT03:Double,
        val tessBlackbodyBrightnessTemperature:Double?,val illustrativeTessOccultationEnvelope:Double?)
    data class ConditionalRange(val lower: Double, val upper: Double)
    /** Extremal reflected-light proxy within the rectangular reported-error
     * excursions. Primary box depth and period fixed; no calibrated coverage
     * probability or covariance assumption is asserted. */
    fun albedoRange(period:Double,primary:Double,secondary:Double,secondaryError:Double?,
        star:Star,massError:Double?,radiusError:Double?):ConditionalRange? {
        if(evaluate(period,primary,secondary,star)==null||secondaryError==null||
            massError==null||radiusError==null||
            listOf(secondaryError,massError,radiusError).any{!it.isFinite()||it<0})return null
        val loMass=star.mass-massError;val hiMass=star.mass+massError
        val loR=star.radius-radiusError;val hiR=star.radius+radiusError
        val hiD=secondary+secondaryError;val loD=max(0.0,secondary-secondaryError)
        if(loMass<=0||loR<=0||hiD>=1)return null
        fun eval(m:Double,r:Double,d:Double):Double?{
            if(d==0.0){
                // Check geometry independently even when the lower physical contrast is zero.
                if(evaluate(period,primary,secondary,Star(m,r,star.temperature))==null)return null
                return 0.0
            }
            return evaluate(period,primary,d,Star(m,r,star.temperature))?.reflectionOnlyAlbedo
        }
        val lo=eval(loMass,hiR,loD)?:return null
        val hi=eval(hiMass,loR,hiD)?:return null
        return ConditionalRange(lo,hi).takeIf{lo<=hi}
    }
    fun validStar(s:Star)=listOf(s.mass,s.radius,s.temperature).all{it.isFinite()&&it>0}
    fun photonFlux(t:Double,passband:List<PassbandPoint>):Double? {
        if(!t.isFinite()||t<=0||passband.size<2||passband.indices.any{i->
            val p=passband[i];!p.wavelengthNm.isFinite()||p.wavelengthNm<=0||
            !p.throughput.isFinite()||p.throughput<0||(i>0&&p.wavelengthNm<=passband[i-1].wavelengthNm)})return null
        fun f(p:PassbandPoint):Double{
            val w=p.wavelengthNm/1000
            return p.throughput/(w*w*w*w)/expm1(HC_OVER_K_NM_K/(p.wavelengthNm*t))
        }
        var result=0.0
        for(i in 1 until passband.size) result+=(passband[i].wavelengthNm-passband[i-1].wavelengthNm)*(f(passband[i])+f(passband[i-1]))*.5
        return result.takeIf{it.isFinite()&&it>=0}
    }
    fun evaluate(periodDays:Double,primaryDepth:Double,secondaryDepth:Double,star:Star,
        passband:List<PassbandPoint> = emptyList()):Result?{
        if(!validStar(star)||!periodDays.isFinite()||periodDays<=0||!primaryDepth.isFinite()||
            primaryDepth<=0||primaryDepth>=1||!secondaryDepth.isFinite()||secondaryDepth<=0||secondaryDepth>=1)return null
        val ratio=sqrt(primaryDepth)
        val a=cbrt(GM_SUN*star.mass*(periodDays*86400/(2*PI)).pow(2))
        val aR=a/(star.radius*R_SUN)
        if(!aR.isFinite()||aR<=1+ratio)return null
        val radius=star.radius*R_SUN*ratio/R_EARTH
        val ag=secondaryDepth*aR*aR/primaryDepth
        val temp=star.temperature*(secondaryDepth/primaryDepth).pow(.25)
        val teq=star.temperature*.7.pow(.25)/sqrt(2*aR)
        if(listOf(radius,ag,temp,teq).any{!it.isFinite()||it<=0})return null
        val sf=photonFlux(star.temperature,passband)?.takeIf{it>0}
        var brightness:Double?=null
        var envelope:Double?=null
        if(sf!=null){
            val target=(secondaryDepth/(1-secondaryDepth))/primaryDepth*sf
            if(target.isFinite()&&target>0){
                var lo=0.0;var hi=star.temperature
                var upper=photonFlux(hi,passband)
                repeat(32){if(upper!=null&&upper!!<target){hi*=2;upper=photonFlux(hi,passband)}}
                if(upper!=null&&upper!!>=target){
                    repeat(64){val mid=(lo+hi)*.5
                        val f=photonFlux(mid,passband)?:return null
                        if(f<target)lo=mid else hi=mid
                    }
                    brightness=(lo+hi)*.5
                }
            }
            // Illustrative envelope only: no-redistribution disk-averaged
            // blackbody f=2/3, zero Bond albedo plus Ag=1 reflection added
            // separately. These assumptions are not a physical universal bound.
            val dayside=star.temperature*(2.0/3).pow(.25)/sqrt(aR)
            val tf=photonFlux(dayside,passband)
            if(tf!=null){val planetFlux=primaryDepth*(tf/sf+1/(aR*aR));envelope=(planetFlux/(1+planetFlux)).takeIf{it.isFinite()}}
        }
        return Result(aR,radius,ag,temp,teq,brightness,envelope)
    }
}
