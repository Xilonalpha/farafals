package com.synthesis.engine.xilon

import java.io.File
import kotlin.math.*

fun main(args: Array<String>) {
    val e = TessFitsLightCurveEngine()
    check(args.isNotEmpty() && args.size%7==0)
    for (i in args.indices step 7) {
        val (tic,ds,hs,expectedCadence,band)=args.slice(i..i+4)
        fun read(path:String, sector:String): List<RawFitsCadence> {
            val fits=checkNotNull(e.parseTessFitsLightCurve(File(path).readBytes()))
            check(fits.headerTicId==tic && fits.sector==sector.toInt() && fits.fluxColumnName=="PDCSAP_FLUX" &&
                fits.qualityFlagStatus == "FILTERED_QUALITY_ZERO")
            check(abs(checkNotNull(fits.nativeCadenceSeconds)-expectedCadence.toDouble())<1)
            return e.detrendLightCurve(fits.times,fits.fluxes,fits.fluxErrors,preserveNativeSampling=true)
        }
        val a=read(args[i+5],ds)
        val limits=band.split(":").map { it.toDouble() }
        val bls=e.runBoxLeastSquares(a,limits[0],limits[1],16384)
        val p=bls.bestPeriodDays; val t=bls.bestEpochBtjd
        val dur=bls.transitDurationHours; val d=bls.transitDepthPpm/1e6
        val fit=refineDiscoveryOrbit(a,t,p,dur,expectedCadence.toDouble())
        val b=read(args[i+6],hs)
        check(a.last().btjd < b.first().btjd)
        fun summary(c:SectorCheck)="${c.status}:${c.supported}/${c.covered}:${c.control}"
        fun predictions(epoch:Double,period:Double)=listOf(0.0,.125).joinToString(","){off->
            summary(predictSector(b,epoch+off*period,period,dur,d))
        }
        val prefix=listOf(tic,ds,hs,expectedCadence,a.size,b.size,p,t,dur,d,bls.sde,bls.distinctTransitEpochsCount,predictions(t,p))
        val tail=fit?.let {
            check(it.epochVariance>0 && it.periodVariance>0)
            check(it.epochPeriodCovariance.pow(2)<it.periodVariance*it.epochVariance)
            val k=(b[b.size/2].btjd-it.epoch)/it.period
            // Keep exact discovery BLS depth/duration for both tests: change only the ephemeris.
            listOf(it.period,it.epoch,sqrt(it.periodVariance)*86400,sqrt(it.epochVariance)*1440,
                it.epochPeriodCovariance,it.conditionalSigmaDays(k)*1440,predictions(it.epoch,it.period))
        } ?: (listOf("UNRESOLVED") + List(6) { "NA" })
        println((prefix+tail).joinToString("\t"))
    }
}
