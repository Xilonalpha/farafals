package com.synthesis.engine.xilon

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Independent implementation of the degree-2 Savitzky–Golay least-squares
 * smoother used by Lightkurve flatten (2.6.0). Fixed 721 native 120-s rows,
 * gap tolerance 5, three 3-sigma trend-fitting iterations. Clipping is
 * internal to estimating the trend; no measured sample is dropped.
 * This is a review-only alternative, not a significance or FAP calibration.
 */
internal object HunterReferenceTrend {
    private const val WINDOW = 721
    private const val HALF = WINDOW / 2
    private const val SIGMA = 3.0
    private const val GAP = 5.0

    private fun median(a: DoubleArray): Double {
        val x = a.copyOf().apply { sort() }
        val n = x.size
        return if (n % 2 == 0) x[n/2-1] / 2 + x[n/2] / 2 else x[n/2]
    }

    private fun std(a: DoubleArray): Double {
        val m = a.average()
        return sqrt(a.sumOf { (it-m)*(it-m) } / a.size)
    }

    // Centered polynomial least squares with SciPy's interpolated edge
    // semantics. Rebase sums periodically to bound accumulated roundoff.
    private fun segment(y: DoubleArray, from: Int, until: Int, out: DoubleArray, check: () -> Unit) {
        if (until-from < WINDOW) {
            val m = median(y.copyOfRange(from,until))
            for (i in from until until) out[i] = m
            return
        }
        val n = WINDOW.toDouble()
        val h = HALF.toDouble()
        val x2 = h*(h+1)*(2*h+1)/3
        val x4 = h*(h+1)*(2*h+1)*(3*h*h+3*h-1)/15
        val det = n*x4-x2*x2
        var s0 = 0.0; var s1 = 0.0; var s2 = 0.0
        val first = from+HALF
        val last = until-1-HALF
        for (c in first..last) {
            if ((c-first) % 128 == 0) {
                check()
                s0=0.0; s1=0.0; s2=0.0
                for (i in -HALF..HALF) {
                    val v=y[c+i]; val x=i.toDouble()
                    s0+=v; s1+=x*v; s2+=x*x*v
                }
            } else {
                val removed=y[c-HALF-1]
                val added=y[c+HALF]
                val z0=s0-removed; val z1=s1+h*removed; val z2=s2-h*h*removed
                s0=z0+added
                s1=z1-z0+h*added
                s2=z2-2*z1+z0+h*h*added
            }
            val a=(s0*x4-s2*x2)/det
            val b=s1/x2
            val q=(n*s2-x2*s0)/det
            out[c]=a
            // scipy.signal.savgol_filter(mode="interp") fits a complete
            // edge window, evaluating its polynomial on the outer samples.
            if(c==first) for(i in from until c) {
                val x=(i-c).toDouble(); out[i]=a+b*x+q*x*x
            }
            if(c==last) for(i in c+1 until until) {
                val x=(i-c).toDouble(); out[i]=a+b*x+q*x*x
            }
        }
    }

    fun flatten(times: DoubleArray, flux: DoubleArray, errors: DoubleArray,
                check: () -> Unit = {}): List<RawFitsCadence>? {
        val n=times.size
        if(n<3 || flux.size!=n || errors.size!=n) return null
        if(times.indices.any { i -> !times[i].isFinite() || !flux[i].isFinite() ||
            !errors[i].isFinite() || errors[i]<=0 || (i>0 && times[i]<=times[i-1]) }) return null
        val scale=median(flux)
        if(!scale.isFinite() || scale<=0) return null
        val y=DoubleArray(n) { flux[it]/scale }
        val cutoff=SIGMA*std(y)
        if(!cutoff.isFinite()) return null
        var active=times.indices.filter { abs(y[it]-1)<=cutoff }.toIntArray()
        var trend=DoubleArray(n)
        repeat(3) {
            check()
            if(active.size<2) return null
            val deltas=DoubleArray(active.size-1){times[active[it+1]]-times[active[it]]}
            val gap=GAP*median(deltas)
            val vals=DoubleArray(active.size){y[active[it]]}
            val local=DoubleArray(active.size)
            var lo=0
            for(i in deltas.indices) if(deltas[i]>gap) {
                segment(vals,lo,i+1,local,check);lo=i+1
            }
            segment(vals,lo,active.size,local,check)
            val residual=DoubleArray(active.size){vals[it]-local[it]}
            val clip=SIGMA*std(residual)+1e-14/scale
            val kept=active.indices.filter { abs(residual[it])<clip }
            if(kept.size<2) return null
            val next=IntArray(kept.size){active[kept[it]]}
            val fit=DoubleArray(kept.size){local[kept[it]]}
            if(fit.any{!it.isFinite()}) return null
            var k=0
            for(i in times.indices){
                if((i and 255)==0)check()
                while(k+1<next.lastIndex && times[next[k+1]]<times[i])k++
                val a=next[k]; val b=next[k+1]
                val w=(times[i]-times[a])/(times[b]-times[a])
                trend[i]=fit[k]+w*(fit[k+1]-fit[k])
            }
            active=next
        }
        if(trend.any{!it.isFinite()||it<=0})return null
        return times.indices.map{i->
            if((i and 255)==0)check()
            val rel=y[i]/trend[i]-1
            val err=errors[i]/scale/trend[i]
            if(!rel.isFinite() || !err.isFinite()||err<=0) return null
            RawFitsCadence(times[i],flux[i],rel,err)
        }
    }
}
