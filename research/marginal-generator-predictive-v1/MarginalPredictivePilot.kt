package com.synthesis.engine.xilon

import com.synthesis.data.remote.api.MastPortalApi
import experimental.hunter.ConditionalSimulator
import java.io.File
import java.io.IOException
import java.lang.reflect.Proxy
import java.security.MessageDigest
import okhttp3.OkHttpClient
import kotlin.math.*

/** One prior-seen public pair; a conditional marginal-model discrepancy
 * experiment, NOT noise-only truth, an independent cohort, FAP or worker. */
private object MarginalPredictivePilot {
    private const val T_0=150428135L
    private const val FIRST_SEED=202612260001L
    private const val LAST_SEED=202612260199L
    private val deadline=System.nanoTime()+180_000_000_000L
    private class Stop(val reason:String):RuntimeException()
    private fun guard(){if(System.nanoTime()-deadline>=0L)throw Stop("TIME_BUDGET")}
    private fun sha(f:File):String {
        val md=MessageDigest.getInstance("SHA-256")
        f.inputStream().buffered().use{input->
            val buf=ByteArray(16384)
            while(true){guard();val n=input.read(buf);if(n<0)break;md.update(buf,0,n)}
        }
        return md.digest().joinToString(""){"%02x".format(it)}
    }
    private fun read(engine:TessFitsLightCurveEngine,file:File,expectedSha:String,
        sector:Int,expectedRows:Int):List<HunterNoiseEstimator.Point>{
        if(!file.isFile||sha(file)!=expectedSha)throw Stop("FIXTURE_SHA_OR_FILE")
        val original=engine.parseTessFitsLightCurve(file)?:throw Stop("PARSE")
        if(original.headerTicId?.trim()?.toLongOrNull()!=T_0||original.sector!=sector||
            original.times.size!=expectedRows)throw Stop("FIXTURE_IDENTITY")
        val table=original.measuredRows()?:throw Stop("ADMISSION")
        val errors=table.fluxErrors?:throw Stop("UNCERTAINTY")
        if(table.times.size!=expectedRows||table.fluxColumnName!="PDCSAP_FLUX"||
            table.qualityFlagStatus!="FILTERED_QUALITY_ZERO"||
            !matchesTessCadence(table.nativeCadenceSeconds,120)||
            errors.size!=table.times.size||errors.any{!it.isFinite()||it<=0})
            throw Stop("PHOTOMETRIC_POLICY")
        val rows=engine.detrendLightCurve(table.times,table.fluxes,errors,
            preserveNativeSampling=false,hunterGroupedTrend=false)
        if(rows.size !in 200..3800||sha(file)!=expectedSha)throw Stop("GROUP_OR_SOURCE")
        return rows.mapIndexed{i,r->
            if((i and 255)==0)guard()
            val err=r.fluxError?:throw Stop("RETAINED_ERROR")
            if(!r.btjd.isFinite()||!r.detrendedFlux.isFinite()||!err.isFinite()||err<=0||
                (i>0&&r.btjd<=rows[i-1].btjd))throw Stop("RETAINED_ROW")
            HunterNoiseEstimator.Point(r.btjd,r.detrendedFlux,err)
        }
    }

    private data class Diagnostics(val energy:Double,val maximum:Double)
    /** Same fixed exponential covariance innovation transform as existing
     * HunterNoiseEstimator.profileLogLikelihood. B's two nuisance columns
     * are projected identically in observed and simulated data; no B noise,
     * transit or epoch fit. LL equality provides independent closure check. */
    private fun describe(points:List<HunterNoiseEstimator.Point>,
        noise:HunterCorrelatedTransitDiagnostic.Noise):Diagnostics{
        if(points.size !in 200..3800)throw Stop("DIAGNOSTIC_SIZE")
        val origin=points.first().time;val span=points.last().time-origin
        val flux0=points.first().flux
        if(!span.isFinite()||span<=0)throw Stop("DIAGNOSTIC_SPAN")
        val station=noise.amplitude*noise.amplitude;val jitter2=noise.jitter*noise.jitter
        var stateVar=station;val state=DoubleArray(3);val z=DoubleArray(3)
        val x0=DoubleArray(points.size);val x1=DoubleArray(points.size);val y=DoubleArray(points.size)
        var a=0.0;var b=0.0;var c=0.0;var p=0.0;var q=0.0;var yy=0.0
        var logdet=0.0;var last=origin
        points.forEachIndexed{i,r->
            if((i and 255)==0)guard()
            if(i>0){
                val dt=r.time-last
                if(!dt.isFinite()||dt<=0)throw Stop("DIAGNOSTIC_TIME")
                val u=dt/noise.correlationDays;val decay=exp(-u)
                stateVar=decay*decay*stateVar-station*expm1(-2*u)
                for(j in 0..2)state[j]*=decay
            }
            val whiteVar=r.error*r.error+jitter2;val v=stateVar+whiteVar
            if(!whiteVar.isFinite()||!v.isFinite()||v<=0||whiteVar<=0)
                throw Stop("DIAGNOSTIC_VARIANCE")
            val gain=stateVar/v;val scale=1/sqrt(v)
            z[0]=1.0;z[1]=(r.time-origin)/span;z[2]=r.flux-flux0
            for(j in 0..2){
                val innovation=z[j]-state[j]
                state[j]+=gain*innovation
                z[j]=innovation*scale
            }
            if(z.any{!it.isFinite()})throw Stop("DIAGNOSTIC_NONFINITE")
            stateVar*=whiteVar/v
            x0[i]=z[0];x1[i]=z[1];y[i]=z[2]
            a+=z[0]*z[0];b+=z[0]*z[1];c+=z[1]*z[1]
            p+=z[0]*z[2];q+=z[1]*z[2];yy+=z[2]*z[2]
            logdet+=ln(v);last=r.time
        }
        val l00=sqrt(a);val l10=b/l00;val l11=sqrt(c-l10*l10)
        if(!l00.isFinite()||!l11.isFinite()||l00<=0||l11<=0)throw Stop("NUISANCE_RANK")
        val h0=p/l00;val h1=(q-l10*h0)/l11
        val beta1=h1/l11;val beta0=(h0-l10*beta1)/l00
        val profileEnergy=yy-h0*h0-h1*h1
        val expectedLl=HunterNoiseEstimator.profileLogLikelihood(points,noise,::guard)
            ?:throw Stop("ACTUAL_PROFILE_UNAVAILABLE")
        val ll=-.5*(profileEnergy.coerceAtLeast(0.0)+logdet+points.size*ln(2*PI))
        if(ll.toRawBits()!=expectedLl.toRawBits())throw Stop("PROFILE_LIKELIHOOD_NOT_EXACT")
        var energy=0.0;var extreme=0.0
        for(i in points.indices){
            if((i and 255)==0)guard()
            val u=x0[i]/l00;val v=(x1[i]-l10*u)/l11
            val variance=1.0-u*u-v*v
            val residual=y[i]-beta0*x0[i]-beta1*x1[i]
            if(!variance.isFinite()||variance<=0||!residual.isFinite())throw Stop("PROJECTED_RESIDUAL")
            energy+=residual*residual
            extreme=max(extreme,abs(residual)/sqrt(variance))
        }
        // Roundoff-only comparison for the differently ordered residual
        // sum versus the original algebraic profile energy; no science gate.
        val scale=maxOf(1.0,abs(yy),abs(h0*h0),abs(h1*h1),abs(profileEnergy))
        val tol=512.0*points.size*Math.ulp(scale)
        if(!energy.isFinite()||!extreme.isFinite()||!tol.isFinite()||
            abs(energy-profileEnergy.coerceAtLeast(0.0))>tol)throw Stop("PROJECTED_ENERGY_PARITY")
        return Diagnostics(energy/(points.size-2),extreme)
    }

    fun run(root:File){
        val api=Proxy.newProxyInstance(MastPortalApi::class.java.classLoader,
            arrayOf(MastPortalApi::class.java)){_,_,_->throw IOException("Offline only")} as MastPortalApi
        val client=OkHttpClient.Builder().addInterceptor{throw IOException("Offline only")}.build()
        val engine=TessFitsLightCurveEngine(api,client)
        val a=read(engine,File(root,"repair_audit/lot101/sample.fits"),
            "4b2aa5d5584b4cc3f4e56eb6d39476ceb3d9176921d5074915f6dd70e189487e",1,18279)
        // Freeze the point hyperparameters using every retained A row before
        // parsing B. Neither known nor candidate ephemerides are supplied.
        val fit=HunterNoiseEstimator.fit(a,::guard)?:throw Stop("A_FIT_UNAVAILABLE")
        if(fit.rows!=a.size||fit.boundary)throw Stop("A_FIT_BOUNDARY_OR_SCOPE")
        val noise=fit.noise
        val frozen=listOf(noise.amplitude,noise.correlationDays,noise.jitter).map{it.toRawBits()}
        val b=read(engine,File(root,"repair_audit/lot101/sector3.fits"),
            "8fc37ca3d0e9f065f74505aaad536554b171627792f22bacb442e515603ed241",3,12370)
        if(a.last().time>=b.first().time)throw Stop("AB_OVERLAP")
        // Conditional marginal model on grouped PDCSAP residual observations.
        // Single target cannot identify detector versus stellar covariance.
        // The generator error field is the effective WHITE sigma including
        // fitted jitter, not an altered report of original FITS uncertainty.
        fun samples(rows:List<HunterNoiseEstimator.Point>,group:String)=rows.map{r->
            val white=sqrt(r.error*r.error+noise.jitter*noise.jitter)
            if(!white.isFinite()||white<=0)throw Stop("EFFECTIVE_WHITE_ERROR")
            ConditionalSimulator.Sample(r.time,group,0,true,white,0.0,0.0,0.0,noise.amplitude)
        }
        val samples=samples(a,"A")+samples(b,"B")
        val design=ConditionalSimulator.Design(ConditionalSimulator.MARGINAL_DOMAIN,
            ConditionalSimulator.MARGINAL_ROLE,listOf(ConditionalSimulator.Detector("unmodeled-shared",noise.correlationDays)),
            listOf(ConditionalSimulator.Star("single-public-host","unmodeled-shared",noise.correlationDays,samples)))
        val identity=ConditionalSimulator.designDigest(design)
        if(!identity.matches(Regex("[a-f0-9]{64}")))throw Stop("DESIGN_ID")
        // Original synthetic scope must reject real marginal design, with
        // no generation; marginal API rejects seeds outside the prereg.
        if(ConditionalSimulator.generate(design,2026122501L)!=null||
            ConditionalSimulator.generateMarginalDevelopmentV1(design,FIRST_SEED-1)!=null)
            throw Stop("DOMAIN_GUARD")
        val observed=describe(b,noise)
        var low=0;var high=0;var maxHigh=0;var done=0
        for(seed in FIRST_SEED..LAST_SEED){
            guard()
            val draw=ConditionalSimulator.generateMarginalDevelopmentV1(design,seed)
                ?:throw Stop("GENERATION_UNAVAILABLE")
            if(draw.seed!=seed||draw.designDigest!=identity||draw.rows.size!=samples.size)
                throw Stop("DRAW_IDENTITY")
            val simB=ArrayList<HunterNoiseEstimator.Point>(b.size)
            draw.rows.forEachIndexed{i,row->
                if((i and 255)==0)guard()
                if(row.star!="single-public-host"||row.detector!="unmodeled-shared"||
                    row.metadata!=samples[i])throw Stop("DRAW_METADATA")
                val flux=row.generatedFlux?:throw Stop("DRAW_ADMISSION")
                if(!flux.isFinite())throw Stop("DRAW_NONFINITE")
                if(i>=a.size){
                    val original=b[i-a.size]
                    simB.add(HunterNoiseEstimator.Point(original.time,flux,original.error))
                }
            }
            val d=describe(simB,noise)
            if(d.energy<=observed.energy)low++
            if(d.energy>=observed.energy)high++
            if(d.maximum>=observed.maximum)maxHigh++
            done++
            if(frozen!=listOf(noise.amplitude,noise.correlationDays,noise.jitter).map{it.toRawBits()})
                throw Stop("A_POINT_FIT_CHANGED")
        }
        if(done!=199)throw Stop("SEED_COUNT")
        // Empirical reference ranks, NOT p-values. With 199 draws their
        // minimum rank is 1/200; prereg three directional comparisons at
        // 0.025/3. Inclusive ties make comparisons conservative.
        val flagged=listOf(low,high,maxHigh).count{(1.0+it)/200.0<=(.025/3.0)}
        println("MARGINAL_MODEL_REFERENCE_COUNTS draws=199 low=$low high=$high maximum=$maxHigh flagged=$flagged")
        println("MARGINAL_MODEL_DIAGNOSTIC_COMPLETE_NOT_NULL_NOT_FAP_NOT_WORKER")
    }

    fun execute(root:File){
        try{run(root)}
        catch(s:Stop){println("MARGINAL_MODEL_DIAGNOSTIC_STOP_"+s.reason);throw IllegalStateException("Scoped diagnostic stopped")}
    }
}
fun main(args:Array<String>){
    require(args.size==2)
    val main=File(args[1]).canonicalFile
    for(c in listOf(TessFitsLightCurveEngine::class.java,HunterNoiseEstimator::class.java,
        HunterCorrelatedTransitDiagnostic::class.java,RawFitsCadence::class.java)){
        require(File(c.protectionDomain.codeSource.location.toURI()).canonicalFile==main)
    }
    MarginalPredictivePilot.execute(File(args[0]))
}
