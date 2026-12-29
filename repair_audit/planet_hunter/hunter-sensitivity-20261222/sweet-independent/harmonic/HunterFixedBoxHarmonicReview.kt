package com.synthesis.engine.xilon

import kotlin.math.*

/**
 * Fixed-ephemeris, weighted sine versus transit statistic adapted from
 * Astropy v8.0.3 BoxLeastSquares.compute_stats (BSD-3-Clause).
 * https://github.com/astropy/astropy/blob/v8.0.3/astropy/timeseries/periodograms/bls/core.py
 * License: assets/licenses/Astropy-LICENSE.rst.
 *
 * The original computes separate weighted means for the fixed in/out box,
 * and fits sine, cosine and a free offset to every cadence at the FIXED
 * discovery period. There is NO period, duration or epoch optimization
 * on these rows. The difference in white Gaussian conditional log
 * likelihood is descriptive, not calibrated for temporal noise, selection,
 * ephemeris uncertainty, or differing fitted model complexity. It is
 * neither a probability nor FAP, and the sign alone cannot veto a planet.
 */
internal object HunterFixedBoxHarmonicReview {
    data class Measurement(
        val rows: Int, val inTransitRows: Int,
        val boxDepthPpm: Double, val boxConditionalWhiteErrorPpm: Double,
        val harmonicAmplitudePpm: Double, val harmonicMinusBoxWhiteLogLikelihood: Double
    )

    enum class GroupReview { INCOMPLETE, ALL_FAVOR_HARMONIC, NOT_ALL_FAVOR_HARMONIC }

    /** Caller passes one entry (including null) for EVERY selected verified
     * sector in each disjoint group; never drop missing sectors via mapNotNull.
     * Sign only triggers inspection of alternative A-ranked periods,
     * NOT a vote, calibrated probability, veto, masking or promotion criterion. */
    fun groupReview(discovery: List<Measurement?>, validation: List<Measurement?>): GroupReview {
        if(discovery.isEmpty()||validation.isEmpty())return GroupReview.INCOMPLETE
        if((discovery+validation).any { it==null || !it.harmonicMinusBoxWhiteLogLikelihood.isFinite() })
            return GroupReview.INCOMPLETE
        return if ((discovery+validation).all { it!!.harmonicMinusBoxWhiteLogLikelihood>0.0 })
            GroupReview.ALL_FAVOR_HARMONIC else GroupReview.NOT_ALL_FAVOR_HARMONIC
    }

    fun fit(time: DoubleArray, flux: DoubleArray, fluxError: DoubleArray,
            periodDays: Double, epoch: Double, durationDays: Double,
            check: () -> Unit = {}): Measurement? {
        val n=time.size
        if(n<4 || flux.size!=n || fluxError.size!=n || !periodDays.isFinite() || periodDays<=0 ||
            !epoch.isFinite() || !durationDays.isFinite() || durationDays<=0 || durationDays>=periodDays) return null
        for(i in 0 until n) {
            if((i and 255)==0)check()
            if(!time[i].isFinite() || !flux[i].isFinite() || !fluxError[i].isFinite() || fluxError[i]<=0 ||
                (i>0 && time[i]<=time[i-1]))return null
        }
        check()
        val sorted=flux.sortedArray()
        val mid=n/2
        val median=if(n%2==0) sorted[mid-1]/2+sorted[mid]/2 else sorted[mid]
        if(!median.isFinite() || median<=0)return null
        // Like Astropy, relative times avoid an unnecessarily large angular argument.
        val t0=time[0]
        val e0=epoch-t0
        val hp=periodDays/2
        fun inside(i:Int):Boolean {
            val x=(time[i]-t0)-e0+hp
            val wrapped=x%periodDays
            val positive=if(wrapped<0)wrapped+periodDays else wrapped
            return abs(positive-hp)<durationDays/2
        }
        fun y(i:Int)=flux[i]/median-1.0
        fun weight(i:Int):Double {
            val err=fluxError[i]/median
            return 1.0/(err*err)
        }
        val omega=2*PI/periodDays
        var wi=0.0;var wo=0.0;var yi=0.0;var yo=0.0;var count=0
        val m=Array(3){DoubleArray(3)}
        val v=DoubleArray(3)
        for(i in 0 until n) {
            if((i and 255)==0)check()
            val w=weight(i);val f=y(i)
            val a=omega*(time[i]-t0)
            if(!w.isFinite()||w<=0||!f.isFinite()||!a.isFinite())return null
            if(inside(i)){wi+=w;yi+=w*f;count++}else{wo+=w;yo+=w*f}
            val s=sin(a);val c=cos(a)
            m[0][0]+=w*s*s; m[0][1]+=w*s*c; m[0][2]+=w*s
            m[1][1]+=w*c*c; m[1][2]+=w*c; m[2][2]+=w
            v[0]+=w*f*s;v[1]+=w*f*c;v[2]+=w*f
        }
        if(count==0||count==n||!wi.isFinite()||!wo.isFinite()||wi<=0||wo<=0)return null
        m[1][0]=m[0][1];m[2][0]=m[0][2];m[2][1]=m[1][2]
        val coefficients=solve(m,v)?:return null
        val muIn=yi/wi;val muOut=yo/wo
        var boxSse=0.0;var sineSse=0.0
        for(i in 0 until n) {
            if((i and 255)==0)check()
            val f=y(i);val w=weight(i);val angle=omega*(time[i]-t0)
            val rp=f-(if(inside(i))muIn else muOut)
            val rs=f-(coefficients[0]*sin(angle)+coefficients[1]*cos(angle)+coefficients[2])
            boxSse+=w*rp*rp;sineSse+=w*rs*rs
        }
        val depth=(muOut-muIn)*1e6
        val error=sqrt(1/wi+1/wo)*1e6
        val amp=hypot(coefficients[0],coefficients[1])*1e6
        val delta=0.5*(boxSse-sineSse)
        if(!depth.isFinite()||!error.isFinite()||error<=0||!amp.isFinite()||!delta.isFinite())return null
        return Measurement(n,count,depth,error,amp,delta)
    }

    /** Pivoted elimination of the 3x3 weighted normal equations.
     * Reject a numerically singular design rather than invent a likelihood. */
    private fun solve(matrix:Array<DoubleArray>,right:DoubleArray):DoubleArray? {
        val scale=matrix.maxOf{row->row.maxOf{abs(it)}}
        if(!scale.isFinite()||scale<=0||right.any{!it.isFinite()})return null
        val a=Array(3){i->DoubleArray(4){j-> if(j==3)right[i]/scale else matrix[i][j]/scale}}
        for(k in 0..2) {
            var pivot=k
            for(i in k+1..2)if(abs(a[i][k])>abs(a[pivot][k]))pivot=i
            if(abs(a[pivot][k])<=1e-12||!a[pivot][k].isFinite())return null
            val swap=a[k];a[k]=a[pivot];a[pivot]=swap
            for(i in k+1..2) {
                val factor=a[i][k]/a[k][k]
                for(j in k..3)a[i][j]-=factor*a[k][j]
            }
        }
        val out=DoubleArray(3)
        for(i in 2 downTo 0) {
            var sum=a[i][3]
            for(j in i+1..2)sum-=a[i][j]*out[j]
            out[i]=sum/a[i][i]
        }
        return out.takeIf{it.all(Double::isFinite)}
    }
}
