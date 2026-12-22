package com.synthesis.engine.xilon
import java.io.File
import kotlin.math.*
fun main(args:Array<String>){
 val e=Engine();val root=File(args[0]);val manifest=File(args[1]).readLines().drop(1).map{it.split('\t')}.filter{it[0]=="261136679"}
 fun emit(vararg a:Any?)=println(a.joinToString("\t"){it?.toString()?:"NA"})
 fun group(rows:List<RawFitsCadence>,stride:Int):List<RawFitsCadence>{val out=mutableListOf<RawFitsCadence>();var i=0;while(i<rows.size){var j=i+1;while(j<rows.size&&j-i<stride&&rows[j].btjd-rows[j-1].btjd<=.25)j++;val r=rows.subList(i,j);out.add(RawFitsCadence(r.map{it.btjd}.average(),r.map{it.rawFlux}.average(),r.map{it.detrendedFlux}.average(),sqrt(r.sumOf{it.fluxError!!*it.fluxError!!})/r.size));i=j};return out}
 val all=manifest.map { m-> val c=requireNotNull(e.parseTessFitsLightCurve(File(root,m[4]))); val n=e.detrendLightCurve(c.times,c.fluxes,c.fluxErrors,true);val initial=e.detrendLightCurve(c.times,c.fluxes,c.fluxErrors,false); val stride=ceil(c.times.size/3600.0).toInt().coerceAtLeast(2); val raw=c.times.indices.map{RawFitsCadence(c.times[it],c.fluxes[it],c.fluxes[it],c.fluxErrors!![it])}; val g=group(raw,stride); val gMed=e.detrendLightCurve(g.map{it.btjd}.toDoubleArray(),g.map{it.rawFlux}.toDoubleArray(),g.map{it.fluxError!!}.toDoubleArray(),true);val after=group(n,stride);val u=n.map{it.copy(fluxError=1.0)};val gu=after.map{it.copy(fluxError=1.0)};var gi=0; val nativeGroupedBaseline=raw.mapNotNull { r ->
 while(gi+1<gMed.size&&gMed[gi+1].btjd<=r.btjd)gi++
 val l=gMed[gi];val rr=gMed.getOrNull(gi+1);fun base(x:RawFitsCadence)=x.rawFlux/(1+x.detrendedFlux)
 val med=if(rr!=null&&rr.btjd-l.btjd<=.25&&r.btjd>=l.btjd&&r.btjd<=rr.btjd) {val f=(r.btjd-l.btjd)/(rr.btjd-l.btjd);base(l)*(1-f)+base(rr)*f} else if(rr!=null&&abs(rr.btjd-r.btjd)<abs(l.btjd-r.btjd))base(rr) else base(l)
 val norm=r.rawFlux/med-1;if(!med.isFinite()||med<=0||norm !in -1.0..0.25)null else r.copy(detrendedFlux=norm,fluxError=r.fluxError!!/med)
 };mapOf("NATIVE_GROUPED_MEDIAN_BASELINE" to nativeGroupedBaseline,"GROUPED_BASELINE_THEN_GROUP" to group(nativeGroupedBaseline,stride),"LEGACY" to initial,"NATIVE" to n,"GROUP_BEFORE_EXACT_MEDIAN" to gMed,"GROUP_AFTER_EXACT_MEDIAN" to after,"NATIVE_EQUAL_WEIGHTS" to u,"GROUP_AFTER_EQUAL_WEIGHTS" to gu)}
 emit("arm","nA","nB","period","depth","duration","SDE","Aevents","B_status","B_support","B_covered","B_control")
 for(k in all[0].keys){val a=all[0].getValue(k);val b=all[1].getValue(k);val fit=e.runBoxLeastSquares(a,.6,8.0);val box=fit.diagnosticBox;val held=box?.let{predictSector(b,it.epochBtjd,it.periodDays,it.durationHours,it.depthPpm/1e6)};emit(k,a.size,b.size,box?.periodDays,box?.depthPpm,box?.durationHours,fit.uncensoredSde,fit.distinctTransitEpochsCount,held?.status,held?.supported,held?.covered,held?.control)}
}
