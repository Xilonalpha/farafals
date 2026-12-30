package com.synthesis.engine.xilon

import kotlin.math.*
import java.nio.ByteBuffer
import java.security.MessageDigest

/**
 * Restricted exponential GP, equivalent to celerite2 RealTerm(a=sigma²,c=1/tau)
 * with diagonal reported errors plus fitted white jitter. Exact irregular-time
 * OU innovations; intercept and linear trend profiled by GLS.
 *
 * The fit uses ONLY discovery A, excluding exposure-overlap with A's frozen
 * primary ephemeris. Its finite search bounds are numerical MODEL bounds,
 * not statistical acceptance thresholds. Correlated noise need not be OU;
 * no FAP or promotion rule follows from this likelihood.
 */
internal object HunterNoiseEstimator {
    data class Point(val time: Double, val flux: Double, val error: Double)
    data class Estimate(val noise: HunterCorrelatedTransitDiagnostic.Noise,
        val logLikelihood: Double, val whiteNoise: HunterCorrelatedTransitDiagnostic.Noise,
        val whiteLogLikelihood: Double, val rows: Int, val trials: Int,
        val boundary: Boolean, val amplitudeUpper: Double, val jitterUpper: Double,
        val tauLowerDays: Double, val tauUpperDays: Double)

    /** Research-only ordered trial custody. Each trial is stage (1 byte),
     * amplitude, tau, jitter (raw binary64), status (1 byte), likelihood
     * (raw binary64, zero placeholder only for unavailable). No probabilities. */
    data class TrialReceipt(val status:String,val inputSha256:String?,val rows:Int,
        val visited:Int,val finite:Int,val unavailable:Int,val orderedSha256:String,
        val maximum:Double?,val whiteMaximum:Double?,val selected:Estimate?)
    class ResearchCapture(private val sink:((ByteArray)->Unit)?=null) {
        private val md=MessageDigest.getInstance("SHA-256")
        private var started=false
        private var final:TrialReceipt?=null
        private var inputHash:String?=null
        private var rows=0
        private var visited=0
        private var finite=0
        private var maximum:Double?=null
        private var whiteMaximum:Double?=null
        private fun ByteArray.hex()=joinToString(""){"%02x".format(it)}
        internal fun begin(){check(!started);started=true}
        internal fun bind(points:List<Point>){
            val input=MessageDigest.getInstance("SHA-256")
            val word=ByteBuffer.allocate(24)
            points.forEach {
                word.clear();word.putLong(it.time.toRawBits()).putLong(it.flux.toRawBits()).putLong(it.error.toRawBits())
                input.update(word.array())
            }
            rows=points.size;inputHash=input.digest().hex()
        }
        internal fun trial(stage:Int,amp:Double,tau:Double,jit:Double,ll:Double?){
            check(started&&final==null)
            val word=ByteBuffer.allocate(34).put(stage.toByte()).putLong(amp.toRawBits())
                .putLong(tau.toRawBits()).putLong(jit.toRawBits()).put((if(ll==null)0 else 1).toByte())
                .putLong(ll?.toRawBits()?:0L).array()
            visited++;if(ll!=null){
                check(ll.isFinite());finite++;if(maximum==null||ll>maximum!!)maximum=ll
                if(stage==0&&(whiteMaximum==null||ll>whiteMaximum!!))whiteMaximum=ll
            }
            md.update(word);sink?.invoke(word)
        }
        internal fun finish(result:Estimate?) {
            check(started&&final==null)
            if(result!=null)check(result.rows==rows&&result.trials==visited&&result.logLikelihood==maximum&&result.whiteLogLikelihood==whiteMaximum)
            final=TrialReceipt(if(result==null)"UNAVAILABLE_NO_ESTIMABLE_A_COVARIANCE" else "COMPLETED_A_ONLY_TRIALS",
                inputHash,rows,visited,finite,visited-finite,md.digest().hex(),maximum,whiteMaximum,result)
        }
        fun receipt():TrialReceipt=checkNotNull(final)
    }
    fun estimateCaptured(rows:List<RawFitsCadence>, period:Double, epoch:Double,
        durationDays:Double, exposureDays:Double, capture:ResearchCapture,
        checkCancelled:()->Unit={}):Estimate? {
        capture.begin()
        val points=outsidePrimary(rows,period,epoch,durationDays,exposureDays,checkCancelled)
        val result=points?.let{capture.bind(it);fitInternal(it,capture,checkCancelled)}
        capture.finish(result);return result
    }

    /** Null denotes missing/invalid photometric covariance inputs. */
    fun estimate(rows: List<RawFitsCadence>, period: Double, epoch: Double,
        durationDays: Double, exposureDays: Double, checkCancelled: () -> Unit = {}): Estimate? {
        val points=outsidePrimary(rows,period,epoch,durationDays,exposureDays,checkCancelled) ?: return null
        return fit(points,checkCancelled)
    }

    /** Fixed A parameters only. Nuisance intercept/slope profiled separately
     * on B; not posterior predictive evidence or statistically calibrated. */
    fun evaluate(rows: List<RawFitsCadence>, period: Double, epoch: Double,
        durationDays: Double, exposureDays: Double, noise: HunterCorrelatedTransitDiagnostic.Noise,
        checkCancelled: () -> Unit = {}): Double? {
        val points=outsidePrimary(rows,period,epoch,durationDays,exposureDays,checkCancelled) ?: return null
        return profileLogLikelihood(points,noise,checkCancelled)
    }

    private fun outsidePrimary(rows: List<RawFitsCadence>, period: Double, epoch: Double,
        durationDays: Double, exposureDays: Double, checkCancelled: () -> Unit): List<Point>? {
        if (!period.isFinite() || period <= 0 || !epoch.isFinite() ||
            !durationDays.isFinite() || durationDays <= 0 || durationDays >= period / 2 ||
            !exposureDays.isFinite() || exposureDays <= 0 || exposureDays >= period / 2) return null
        val points = ArrayList<Point>()
        rows.forEachIndexed { i,r ->
            if ((i and 255) == 0) checkCancelled()
            if (!r.btjd.isFinite() || !r.detrendedFlux.isFinite()) return null
            val err = r.fluxError ?: return null
            if (!err.isFinite() || err <= 0 || !(err*err).isFinite() || err*err == 0.0) return null
            if (i > 0 && r.btjd <= rows[i-1].btjd) return null
            if (abs(Math.IEEEremainder(r.btjd-epoch,period)) >
                (durationDays+exposureDays)*0.5) points += Point(r.btjd,r.detrendedFlux,err)
        }
        return points
    }

    /** Log likelihood evaluated under a fixed GP, after GLS profiling of
     * intercept and time trend. Whitening 3 columns; no dense covariance. */
    fun profileLogLikelihood(points: List<Point>, noise: HunterCorrelatedTransitDiagnostic.Noise,
        checkCancelled: () -> Unit = {}): Double? {
        if (points.size < 4) return null
        val origin = points.first().time
        val span = points.last().time-origin
        if (!span.isFinite() || span <= 0) return null
        val flux0 = points.first().flux
        val station = noise.amplitude*noise.amplitude
        val jitter2 = noise.jitter*noise.jitter
        var stateVar = station
        val state = DoubleArray(3)
        val z = DoubleArray(3)
        var a = 0.0; var b = 0.0; var c = 0.0
        var p = 0.0; var q = 0.0; var yy = 0.0
        var logdet = 0.0; var last = origin
        points.forEachIndexed { i,r ->
            if ((i and 1023) == 0) checkCancelled()
            if (!r.time.isFinite() || !r.error.isFinite() || r.error <= 0 || !r.flux.isFinite()) return null
            if (i > 0) {
                val dt = r.time-last
                if (!dt.isFinite() || dt <= 0) return null
                val u = dt/noise.correlationDays
                val decay = exp(-u)
                stateVar = decay*decay*stateVar-station*expm1(-2*u)
                for (j in 0..2) state[j] *= decay
            }
            val whiteVar = r.error*r.error+jitter2
            val v = stateVar+whiteVar
            if (!v.isFinite() || v <= 0 || whiteVar <= 0) return null
            val gain = stateVar/v; val scale = 1/sqrt(v)
            z[0]=1.0; z[1]=(r.time-origin)/span; z[2]=r.flux-flux0
            for (j in 0..2) {
                val innovation = z[j]-state[j]
                state[j] += gain*innovation
                z[j] = innovation*scale
            }
            stateVar *= whiteVar/v
            a+=z[0]*z[0]; b+=z[0]*z[1]; c+=z[1]*z[1]
            p+=z[0]*z[2]; q+=z[1]*z[2]; yy+=z[2]*z[2]
            logdet+=ln(v); last=r.time
        }
        val l00=sqrt(a); val l10=b/l00; val l11=sqrt(c-l10*l10)
        if (!l00.isFinite() || !l11.isFinite() || l00 <= 0 || l11 <= 0) return null
        val h0=p/l00; val h1=(q-l10*h0)/l11
        val chi2=yy-h0*h0-h1*h1
        if (chi2 < -64*Math.ulp(yy)) return null
        return (-0.5*(chi2.coerceAtLeast(0.0)+logdet+points.size*ln(2*PI))).takeIf { it.isFinite() }
    }

    /** A deterministic finite grid + bounded profile-likelihood coordinate
     * refinement. Includes the best fitted white-only comparator, including
     * original reported errors. No assertion of global optimum. */
    fun fit(points: List<Point>, checkCancelled: () -> Unit = {}): Estimate? = fitInternal(points,null,checkCancelled)

    private fun fitInternal(points: List<Point>, capture:ResearchCapture?, checkCancelled: () -> Unit): Estimate? {
        if (points.size < 4 || points.any { !it.time.isFinite() || !it.flux.isFinite() ||
            !it.error.isFinite() || it.error<=0 }) return null
        val gaps=DoubleArray(points.size-1){points[it+1].time-points[it].time}
        if (gaps.any{!it.isFinite()||it<=0})return null
        gaps.sort()
        val dt=gaps[gaps.size/2]
        val span=points.last().time-points.first().time
        val mean=points.map{it.flux}.average()
        val sd=sqrt(points.sumOf{(it.flux-mean).pow(2)}/points.size)
        val err=points.map{it.error}.sorted()[points.size/2]
        val scale=max(sd,err)
        if(!scale.isFinite()||scale<=0||!span.isFinite()||span<=0)return null
        val ampMax=4*scale; val jitMax=4*scale
        val tauLo=dt/4; val tauHi=max(span,tauLo)
        if(!ampMax.isFinite()||!tauLo.isFinite()||tauLo<=0||!(ampMax*ampMax).isFinite())return null
        var trials=0
        var stage=0
        data class Candidate(val amp:Double,val tau:Double,val jit:Double,val ll:Double)
        fun evaluate(amp:Double,tau:Double,jit:Double):Candidate?{
            checkCancelled(); trials++
            val n=HunterCorrelatedTransitDiagnostic.Noise(amp,tau,jit)
            val ll=profileLogLikelihood(points,n,checkCancelled)
            capture?.trial(stage,amp,tau,jit,ll)
            return ll?.let{Candidate(amp,tau,jit,it)}
        }
        var white=evaluate(0.0,dt,0.0)?:return null
        val levels=listOf(0.0,.25,.5,1.0,2.0,4.0).map{it*scale}
        for(j in levels){
            val z=evaluate(0.0,dt,j); if(z!=null&&z.ll>white.ll)white=z
        }
        var step=jitMax/4
        repeat(12){
            for(sign in listOf(-1,1)){
                val z=evaluate(0.0,dt,(white.jit+sign*step).coerceIn(0.0,jitMax))
                if(z!=null&&z.ll>white.ll)white=z
            }
            step/=2
        }
        stage=1
        var best=white
        val taus=(0..8).map{exp(ln(tauLo)+(ln(tauHi)-ln(tauLo))*it/8.0)}
        for(a in levels.drop(1))for(t in taus)for(j in listOf(0.0,white.jit,scale)){
            val z=evaluate(a,t,j)
            if(z!=null&&z.ll>best.ll)best=z
        }
        stage=2
        var linearStep=ampMax/4; var logStep=(ln(tauHi)-ln(tauLo))/4
        repeat(12){
            for(axis in 0..2)for(sign in listOf(-1,1)){
                val z=evaluate(
                    if(axis==0)(best.amp+sign*linearStep).coerceIn(0.0,ampMax) else best.amp,
                    if(axis==1)exp((ln(best.tau)+sign*logStep).coerceIn(ln(tauLo),ln(tauHi))) else best.tau,
                    if(axis==2)(best.jit+sign*linearStep).coerceIn(0.0,jitMax) else best.jit)
                if(z!=null&&z.ll>best.ll)best=z
            }
            linearStep/=2; logStep/=2
        }
        val boundary=best.amp>=ampMax*(1-1e-10)||best.jit>=jitMax*(1-1e-10)||
            (best.amp>0&&(best.tau<=tauLo*(1+1e-10)||best.tau>=tauHi*(1-1e-10)))
        return Estimate(HunterCorrelatedTransitDiagnostic.Noise(best.amp,best.tau,best.jit),
            best.ll,HunterCorrelatedTransitDiagnostic.Noise(0.0,dt,white.jit),white.ll,
            points.size,trials,boundary,ampMax,jitMax,tauLo,tauHi)
    }
}
