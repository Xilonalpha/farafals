package com.synthesis.engine.xilon

import kotlin.math.*

/** Conditional held-out event depth consistency, not a FAP, FPP, or alert gate.
 * Generalized least squares for a fixed A-selected ephemeris and A-fit stationary OU noise.
 * Common amplitude subspace nested in independent epoch amplitudes; Q is the difference
 * of minimized whitened RSS. Conditional chi-square nominal dof = event count minus one,
 * only if noise model, linear shape and covariance are correct.
 */
internal object HunterEventConsistency {
    data class Evidence(val rows: Int, val events: Int, val conditionalDepth: Double,
        val conditionalDepthError: Double, val matchedContrast: Double, val consistencyQ: Double,
        val nominalConsistencyDof: Int, val minEventRows: Int, val maxEventRows: Int)

    private data class Solution(val coefficients: DoubleArray, val depthError: Double)
    /** Solve positive information matrix via scaled Cholesky; fail closed if singular. */
    private fun solve(matrix: Array<DoubleArray>, rhs: DoubleArray): Solution? {
        val n=rhs.size
        val scale=DoubleArray(n) { sqrt(matrix[it][it]) }
        if (scale.any { !it.isFinite() || it <= 0.0 }) return null
        val l=Array(n){DoubleArray(n)}
        for(i in 0 until n) for(j in 0..i){
            var v=(matrix[i][j]/scale[i])/scale[j]
            for(k in 0 until j)v-=l[i][k]*l[j][k]
            if(i==j){ if(!v.isFinite() || v<=64*Math.ulp(1.0))return null; l[i][j]=sqrt(v) }
            else l[i][j]=v/l[j][j]
        }
        fun solveScaled(r: DoubleArray): DoubleArray {
            val x=DoubleArray(n)
            for(i in 0 until n){ var v=r[i];for(j in 0 until i)v-=l[i][j]*x[j];x[i]=v/l[i][i] }
            for(i in n-1 downTo 0){ var v=x[i];for(j in i+1 until n)v-=l[j][i]*x[j];x[i]=v/l[i][i] }
            return x
        }
        val coef=solveScaled(DoubleArray(n){rhs[it]/scale[it]})
        for(i in coef.indices)coef[i]/=scale[i]
        val inv=solveScaled(DoubleArray(n){if(it==n-1)1.0 else 0.0})
        val err=sqrt(inv.last())/scale.last()
        return if(err.isFinite()&&err>0&&coef.all{it.isFinite()}) Solution(coef,err) else null
    }
    fun fit(rows: List<RawFitsCadence>, ephemeris: HunterJointTransitDiagnostic.FixedTransit,
            exposureDays: Double, noise: HunterCorrelatedTransitDiagnostic.Noise,
            checkActive: () -> Unit = {}): Evidence? {
        if(rows.size<5 || !exposureDays.isFinite() || exposureDays<=0||exposureDays>=ephemeris.period/2)return null
        val profile=DoubleArray(rows.size)
        val cycles=LongArray(rows.size)
        val epochCounts=linkedMapOf<Long,Int>()
        rows.forEachIndexed { i,r ->
            if((i and 255)==0)checkActive()
            val e=r.fluxError?.takeIf{it.isFinite()&&it>0&& (it*it).isFinite() && it*it>0}?:return null
            if(!r.btjd.isFinite()||!r.detrendedFlux.isFinite()||(i>0&&r.btjd<=rows[i-1].btjd))return null
            val c=(r.btjd-ephemeris.epoch)/ephemeris.period
            if(!c.isFinite() || abs(c)>=4503599627370496.0)return null
            profile[i]=ephemeris.exposureProfile(r.btjd,exposureDays)
            cycles[i]=floor(c+.5).toLong()
            if(profile[i]>0)epochCounts[cycles[i]]=(epochCounts[cycles[i]]?:0)+1
        }
        val p=epochCounts.size
        if(p<2 || rows.size<=p+2)return null
        // Explicit bounded diagnostic, never truncates an epoch set or emits a partial Q.
        // P=512 implies >2.1e6 bytes Gram and O(N*P^2) arithmetic. Not a physical cutoff.
        if(p>512 || rows.size.toLong()*p*p>600_000_000L)return null
        val idx=epochCounts.keys.withIndex().associate{it.value to it.index+2}
        val n=p+2
        val gram=Array(n){DoubleArray(n)}
        val rhs=DoubleArray(n)
        val state=DoubleArray(n+1);val z=DoubleArray(n+1)
        val stationary=noise.amplitude*noise.amplitude
        var stateVar=stationary
        var last=rows.first().btjd
        val origin=last
        rows.forEachIndexed{ i,r ->
            if((i and 63)==0) checkActive()
            if(i>0){
                val dt=r.btjd-last
                val u=dt/noise.correlationDays
                val decay=exp(-u)
                stateVar=decay*decay*stateVar-stationary*expm1(-2*u)
                for(k in state.indices)state[k]*=decay
            }
            val whiteVar=r.fluxError!!*r.fluxError+noise.jitter*noise.jitter
            val v=stateVar+whiteVar
            if(v<=0||!v.isFinite())return null
            val gain=stateVar/v;val inv=1/sqrt(v)
            z.fill(0.0);z[0]=1.0;z[1]=r.btjd-origin
            if(profile[i]>0)z[idx.getValue(cycles[i])]=-profile[i]
            z[n]=r.detrendedFlux
            for(k in state.indices){val inn=z[k]-state[k];state[k]+=gain*inn;z[k]=inn*inv}
            stateVar*=whiteVar/v
            for(j in 0 until n){rhs[j]+=z[j]*z[n];for(k in 0..j)gram[j][k]+=z[j]*z[k]}
            last=r.btjd
        }
        for(j in 0 until n)for(k in 0 until j)gram[k][j]=gram[j][k]
        val separate=solve(gram,rhs)?:return null
        val common=Array(3){DoubleArray(3)};val cRhs=DoubleArray(3)
        for(j in 0 until n){
            val u=minOf(j,2);cRhs[u]+=rhs[j]
            for(k in 0 until n)common[u][minOf(k,2)]+=gram[j][k]
        }
        val shared=solve(common,cRhs)?:return null
        val delta=DoubleArray(n){separate.coefficients[it]-shared.coefficients[minOf(it,2)]}
        var q=0.0;var posScale=0.0
        for(j in 0 until n)for(k in 0..j){
            val term=delta[j]*gram[j][k]*delta[k]*(if(j==k)1 else 2)
            q+=term;posScale+=abs(term)
        }
        if(!q.isFinite()||!posScale.isFinite()||q < -1e-10*posScale)return null
        checkActive()
        val depth=shared.coefficients.last();val err=shared.depthError
        val zscore=depth/err
        if(!zscore.isFinite())return null
        return Evidence(rows.size,p,depth,err,zscore,maxOf(0.0,q),p-1,
            epochCounts.values.min(),epochCounts.values.max())
    }
}
