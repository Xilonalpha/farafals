package com.synthesis.engine.xilon
import java.io.File
import kotlin.math.*
fun main(args:Array<String>) {
 val e=Engine()
 val (a,b) = args.zip(listOf(90,91)).map {(f,s)->
   val h=checkNotNull(e.parseTessFitsLightCurve(File(f).readBytes()))
   check(h.sector==s && h.headerTicId?.trim()?.toLongOrNull()==335590096L && h.fluxColumnName=="PDCSAP_FLUX" && h.qualityFlagStatus=="FILTERED_QUALITY_ZERO" && matchesTessCadence(h.nativeCadenceSeconds,120))
   e.detrendLightCurve(h.times,h.fluxes,h.fluxErrors)
 }
 check(a.last().btjd < b.first().btjd)
 val win=checkNotNull(HunterResiduals.periodWindow(a.last().btjd-a.first().btjd,b.last().btjd-b.first().btjd,1))
 val fit=e.runBoxLeastSquares(a,win.minimum,win.maximum,win.gridPoints)
 val p=fit.bestPeriodDays; val t=fit.bestEpochBtjd; val d=fit.transitDurationHours; val ppm=fit.transitDepthPpm
 val ab=e.computeOddEvenAndSecondary(a,p,t,d); val bb=e.computeOddEvenAndSecondary(b,p,t,d)
 val h=predictSector(b,t,p,d,ppm/1e6)
 val ctrl=predictSector(b,t+p/8,p,d,ppm/1e6)
 // The external period is used only for the post-search identity assertion.
 check(abs(p - 1.522759) < .002 && fit.isSignificant && fit.sde >= HunterResiduals.minimumSde(1))
 check(HunterResiduals.coveragePass(1, fit.distinctTransitEpochsCount))
 // Reproduce the historical 30,000 ppm policy outcome without reapplying it in production.
 check(ppm.isFinite() && ppm > 30_000.0)
 check(PlanetHunterPolicy.passesVeto(ab.oddEvenSigmaDiff, ab.secondarySnr))
 check(PlanetHunterPolicy.passesVeto(bb.oddEvenSigmaDiff, bb.secondarySnr))
 check(HunterResiduals.passesRepeat(1, h) && h.control == 0)
 check(!HunterResiduals.passesRepeat(1, ctrl))
 println("DEEP_KNOWN_REDETECTION_DIAGNOSTIC TIC=335590096 sectorA=90 sectorB=91 " +
     "period=$p fittedDepthPpm=$ppm sde=${fit.sde} durationHours=$d discoverySupport=${fit.distinctTransitEpochsCount} " +
     "heldOut=${h.supported}/${h.covered} ${h.status} phaseControlHits=${h.control} off=${ctrl.supported}/${ctrl.covered} " +
     "grid=${win.gridPoints} discoveryRows=${a.size} holdoutRows=${b.size}")
 // Controlled missing-block stress test, no synthetic astronomical signal added.
 // Endpoints and the original discovery ephemeris stay fixed. This is not a
 // validation of masking overlapping planets and never enters production.
 val reducedB = b.take(b.size * 3 / 10) + b.takeLast(b.size * 3 / 10)
 check(HunterResiduals.residualGate(reducedB,b,b.size) == HunterResiduals.ResidualGate.LOW_RETENTION)
 val reducedHoldout = predictSector(reducedB,t,p,d,ppm/1e6)
 val reducedOff = predictSector(reducedB,t+p/8,p,d,ppm/1e6)
 check(!HunterResiduals.passesRepeat(1,reducedOff))
 println("REAL_PHOTOMETRY_CONTROLLED_BLOCK_REMOVAL B=${reducedB.size}/${b.size} " +
     "positive=${reducedHoldout.supported}/${reducedHoldout.covered} ${reducedHoldout.status} " +
     "off=${reducedOff.supported}/${reducedOff.covered} ${reducedOff.status}")
 val unmodified = HunterEphemeris(335590096L,p,t,d)
 val outA = HunterResiduals.apply(a,listOf(unmodified))
 val outB = HunterResiduals.apply(b,listOf(unmodified))
 check(outA.size in 200 until a.size && outB.size in 200 until b.size)
 // One synthetic small-planet profile superposed on real, detrended noise.
 // Real time stamps, errors and data gaps are kept. Chosen before looking at
 // the injection outcome, these are not fitted parameters or observations.
 val period = .789
 val epoch = a.first().btjd + .43
 val durationHours = .72
 val depth = 75e-6
 val durationDays = durationHours / 24
 val cadenceDays = 120.0 / 86400
 fun addSynthetic(row: RawFitsCadence): RawFitsCadence {
   val profile = (0 until 16).map { j ->
     val time = row.btjd + ((j + .5) / 16 - .5) * cadenceDays
     val nearest = abs(IEEErem(time - epoch,period))
     ((durationDays / 2 - nearest) / (.15 * durationDays)).coerceIn(0.0,1.0)
   }.average()
   return row.copy(detrendedFlux = (1.0 + row.detrendedFlux) * (1.0 - depth * profile) - 1.0)
 }
 val injectedA = outA.map(::addSynthetic)
 val injectedB = outB.map(::addSynthetic)
 val knownInjected = predictSector(injectedB,epoch,period,durationHours,depth)
 val unused = predictSector(outB,epoch,period,durationHours,depth)
 val displaced = predictSector(injectedB,epoch + period/8,period,durationHours,depth)
 // No pass is required or inferred. The scope is a signed-labeled research benchmark.
 val trial = e.runBoxLeastSquares(injectedA,.6,8.0,4096)
 val comparison = e.runBoxLeastSquares(outA,.6,8.0,4096)
 check(!HunterResiduals.passesRepeat(1, knownInjected) &&
     !HunterResiduals.passesRepeat(1, unused) && !HunterResiduals.passesRepeat(1, displaced))
 check(abs(trial.bestPeriodDays - period) > .003 || !trial.isSignificant)

 println("SYNTHETIC_75PPM_ON_REAL_NOISE injectedHeldOut=${knownInjected.supported}/${knownInjected.covered} " +
     "${knownInjected.status} untouched=${unused.supported}/${unused.covered} ${unused.status} " +
     "off=${displaced.supported}/${displaced.covered} ${displaced.status} blind=${trial.bestPeriodDays} " +
     "blindStatus=${trial.detectionStatus} untouchedBlind=${comparison.bestPeriodDays} untouchedBlindStatus=${comparison.detectionStatus} retainedA=${outA.size}/${a.size} retainedB=${outB.size}/${b.size}")
}

private fun IEEErem(t: Double, p: Double) = Math.IEEEremainder(t,p)
