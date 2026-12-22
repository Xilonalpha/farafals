package com.synthesis.engine.xilon
import java.io.File
fun main(args:Array<String>){
 val e=Engine()
 val (a,b)=args.map { file->val p=checkNotNull(e.parseTessFitsLightCurve(File(file)));e.detrendLightCurve(p.times,p.fluxes,p.fluxErrors,true,false) }
 val w=checkNotNull(HunterResiduals.periodWindow(a.last().btjd-a.first().btjd,b.last().btjd-b.first().btjd,1,shortBand=true))
 val bls=e.runBoxLeastSquares(a,w.minimum,w.maximum,w.gridPoints)
 println("epoch\tcenter\tcadences\thits\tconditional_heuristic_contrast\tmin_minutes\tmax_minutes\thalf_duration_minutes\tnoise_ppm\trho\tdepth_ppm")
 debugTransit=true
 val reported=supportedEpochs(b,bls.bestEpochBtjd,bls.bestPeriodDays,bls.transitDurationHours,bls.transitDepthPpm/1e6)
 debugTransit=false
 println("support=$reported")
}
