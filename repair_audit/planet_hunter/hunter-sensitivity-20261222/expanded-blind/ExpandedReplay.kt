package com.synthesis.engine.xilon

import com.synthesis.service.worker.HunterCatalogueMembership
import com.synthesis.service.worker.HunterDiscoveryCampaign
import com.synthesis.service.worker.HunterCtoi
import com.synthesis.service.worker.HunterExoMast
import java.io.File
import java.security.MessageDigest
import org.json.JSONObject
import org.json.JSONArray

private fun finite(v: Double?) = v?.takeIf { it.isFinite() } ?: JSONObject.NULL
private fun digest(file:File):String {
    val h=MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input -> val buf=ByteArray(65536); while(true){ val n=input.read(buf); if(n<0)break; h.update(buf,0,n) } }
    return h.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
}
fun main(args:Array<String>) {
    val root=File(args[0]); val manifest=JSONObject(File(root,"roster.json").readText()); val roster=manifest.getJSONArray("roster")
    for (q in 0 until roster.length()) {
        val row=roster.getJSONObject(q); val tic=row.getLong("tic"); val record=JSONObject().put("tic",tic)
            .put("scope","FIRST_PASS_EXACT_KOTLIN_HOST_EXTRACT_NO_WORKER_OR_VETTING")
            .put("fap","UNAVAILABLE_NOT_ESTIMATED").put("pair",row.getString("pair")).put("shaRank",row.getString("shaRank"))
        val engine=TessFitsLightCurveEngine()
        var excludedErrors=0
        fun group(label:String):List<RawFitsCadence>{
            val products=row.getJSONArray(label); val evidence=JSONArray(); val all=mutableListOf<RawFitsCadence>()
            record.put("products"+label,evidence)
            for(i in 0 until products.length()){
                val name=products.getString(i)
                val file=File(root,"fits/"+name); val p=JSONObject().put("name",name)
                evidence.put(p)
                require(file.isFile) {"FITS_UNAVAILABLE"}
                p.put("sha256",digest(file)).put("bytes",file.length())
                val original=checkNotNull(engine.parseTessFitsLightCurve(file)) {"FITS_INVALID"}
                val table=checkNotNull(original.measuredRows()) {"FITS_UNVERIFIED_ERRORS"}
                val excluded=original.times.size-table.times.size
                excludedErrors+=excluded
                val sector=name.split("-")[1].removePrefix("s").toInt()
                require(table.sector==sector && table.headerTicId?.trim()?.toLongOrNull()==tic && table.fluxColumnName=="PDCSAP_FLUX" &&
                    table.qualityFlagStatus=="FILTERED_QUALITY_ZERO" && matchesTessCadence(table.nativeCadenceSeconds,120) &&
                    table.times.size in 1200..50_000 && table.fluxErrors!=null && table.fluxErrors.all{it.isFinite() && it>0.0}) {"FITS_UNVERIFIED"}
                val points=engine.detrendLightCurve(table.times,table.fluxes,table.fluxErrors, preserveNativeSampling=true,hunterGroupedTrend=true)
                require(points.size>=200 && points.first().btjd<points.last().btjd) {"FITS_TOO_FEW"}
                require(all.isEmpty() || all.last().btjd<points.first().btjd) {"OVERLAPPING"}
                all.addAll(points)
                p.put("sector",sector).put("rawRows",table.totalRows).put("qualityRows",original.times.size)
                    .put("excludedErrorRows",excluded).put("measuredRows",table.times.size).put("retainedRows",points.size)
                    .put("firstBtjd",points.first().btjd).put("lastBtjd",points.last().btjd)
                    .put("cadenceSeconds",table.nativeCadenceSeconds).put("fluxColumn",table.fluxColumnName)
            }
            return all
        }
        try {
            val a=group("A"); val b=group("B")
            require(a.isNotEmpty() && b.isNotEmpty() && a.last().btjd<b.first().btjd) {"OVERLAPPING"}
            record.put("rowsA",a.size).put("rowsB",b.size).put("excludedErrorRows",excludedErrors)
            val baseline=a.last().btjd-a.first().btjd; val spanB=b.last().btjd-b.first().btjd
            val bands=listOf("SHORT" to HunterResiduals.periodWindow(baseline,spanB,1,true),
                "ULTRA" to HunterResiduals.ultraWindow(baseline,spanB,1),
                "STANDARD" to HunterResiduals.periodWindow(baseline,spanB,1,false))
            val results=JSONArray(); record.put("bands",results)
            for((band,window) in bands){
                val entry=JSONObject().put("band",band);results.put(entry)
                if(window==null){entry.put("status","UNAVAILABLE_WINDOW");continue}
                require(window.requiredGridPoints<=Int.MAX_VALUE)
                entry.put("minimum",window.minimum).put("maximum",window.maximum).put("requested",window.gridPoints)
                val key=HunterBlsCheckpoint.identity("host-expanded-20261222-$tic-$band",1,window.minimum,window.maximum,window.gridPoints,a)
                val checkpoint=File(root,"scores/$tic-$band.spectrum")
                val limit=if(row.getJSONArray("A").length()>1 || row.getJSONArray("B").length()>1) HunterResiduals.MULTI_GRID_WORK else HunterResiduals.MAX_GRID_WORK
                val cost=window.gridWork(a.size)/window.gridPoints
                val chunks=(limit/cost).coerceAtLeast(1)
                var fit:TessFitsLightCurveEngine.BlsOutput?=null
                var count=0; var slices=0
                val start=System.nanoTime()
                HunterFileSpectrum(checkpoint,key,window.gridPoints).use { spectrum ->
                    do{
                        val stop=(spectrum.count + chunks).coerceAtMost(window.gridPoints.toLong()).toInt()
                        fit=engine.scanBoxLeastSquares(a,window.minimum,window.maximum,window.gridPoints,stopExclusive=stop,
                            spectrum=spectrum,collectShadowRegions=band=="STANDARD",adaptiveRegions=true)
                        val after=spectrum.count; slices++
                        if(fit==null && after==count) error("GRID_NO_ADVANCE")
                        count=after
                    }while(fit==null)
                }
                val result=checkNotNull(fit)
                val elapsed=(System.nanoTime()-start)/1e9
                entry.put("completed",count).put("gridSlices",slices).put("elapsedSeconds",elapsed)
                    .put("detectionStatus",result.detectionStatus).put("isSignificant",result.isSignificant)
                    .put("weightingMode",result.weightingMode).put("sde",finite(result.sde))
                    .put("uncensoredSde",finite(result.uncensoredSde)).put("A_distinctTransitEpochs",result.distinctTransitEpochsCount)
                    .put("shadowRegionTrialPeriods",JSONArray(result.shadowRegionTrials))
                    .put("periodogram",JSONArray(result.periodogram.map{JSONObject().put("periodDays",finite(it.periodDays))}))
                if(count!=window.gridPoints){entry.put("status","GRID_NOT_EXECUTED");continue}
                val box=result.diagnosticBox
                val q1=result.isSignificant && result.weightingMode=="WEIGHTED_FLUX_ERR" &&
                    HunterResiduals.coveragePass(1,result.distinctTransitEpochsCount) && result.sde.isFinite() && result.sde>=HunterResiduals.minimumSde(1) &&
                    result.bestPeriodDays in window.minimum..window.maximum && result.bestEpochBtjd.isFinite() && result.transitDurationHours>0 && result.transitDurationHours<6*result.bestPeriodDays
                val depthGate=HunterResiduals.depthGate(result.transitDepthPpm)==HunterResiduals.DepthGate.WITHIN
                entry.put("A_numericalGate",q1&&depthGate)
                if(box!=null) {
                    val held=predictSector(b,box.epochBtjd,box.periodDays,box.durationHours,box.depthPpm/1e6)
                    val af=engine.computeOddEvenAndSecondary(a,box.periodDays,box.epochBtjd,box.durationHours)
                    val bf=engine.computeOddEvenAndSecondary(b,box.periodDays,box.epochBtjd,box.durationHours)
                    val aVeto=PlanetHunterPolicy.passesVeto(af.oddEvenSigmaDiff,af.secondarySnr)
                    val bVeto=PlanetHunterPolicy.passesVeto(bf.oddEvenSigmaDiff,bf.secondarySnr)
                    val repeat=HunterResiduals.passesRepeat(1,held)
                    val alias=q1&&depthGate&&repeat&&aVeto&&bVeto&&thirdAliasConflict(a,b,box.epochBtjd,box.periodDays,box.durationHours,box.depthPpm/1e6,1)
                    entry.put("diagnosticBox",JSONObject().put("period",box.periodDays).put("epoch",box.epochBtjd)
                        .put("durationHours",box.durationHours).put("depthPpm",box.depthPpm))
                        .put("B_status",held.status).put("B_supported",held.supported).put("B_covered",held.covered)
                        .put("B_control",held.control).put("B_gate",repeat)
                        .put("A_oddEven",finite(af.oddEvenSigmaDiff)).put("A_secondary",finite(af.secondarySnr))
                        .put("B_oddEven",finite(bf.oddEvenSigmaDiff)).put("B_secondary",finite(bf.secondarySnr))
                        .put("A_veto_pass",aVeto).put("B_veto_pass",bVeto).put("thirdAlias",alias)
                        .put("numericalPassOnly",q1&&depthGate&&repeat&&aVeto&&bVeto&&!alias&&excludedErrors==0)
                        .put("promotionEligible",false)
                }
            }
        } catch(e:Exception) {
            record.put("scopeStatus","INCOMPLETE_OR_UNAVAILABLE").put("exactFailure",e.javaClass.simpleName+":"+e.message)
        }
        // Post-detection catalog evidence. Missing or malformed responses are not zero.
        val cat=JSONObject();record.put("catalogChecks",cat)
        fun checked(k:String,parse:(File)->Int):Int? {
            val f=File(root,"catalogs/$tic-$k")
            if(!f.isFile){cat.put(k,"UNAVAILABLE");return null}
            return try {parse(f).also { cat.put(k,JSONObject().put("count",it).put("sha256",digest(f))) }}
            catch(e:Exception){cat.put(k,"INVALID_OR_UNAVAILABLE");null}
        }
        fun count(f:File,key:String,prefix:String):Int{
            val rows=JSONArray(f.readText());for(i in 0 until rows.length())
                require(rows.getJSONObject(i).get(key).toString().removePrefix(prefix).trim().toLong()==tic)
            return rows.length()
        }
        val toi=checked("toi"){count(it,"tid","")}
        val ps=checked("ps"){count(it,"tic_id","TIC")}
        val tce=checked("tce"){HunterExoMast.list(it.readText()).size}
        val ctoi=checked("ctoi"){HunterCtoi.parse(it.readText(),tic).size}
        val eligibility=if(toi==null||ps==null||tce==null) "CATALOG_INCOMPLETE" else
            HunterDiscoveryCampaign.NO_RECORDED_EVENTS.eligibility(HunterCatalogueMembership(toi,ps,tce,ctoi)).name
        cat.put("eligibilityNoRecordedEvents",eligibility).put("scope","HOST_MEMBERSHIP_ONLY_NO_ORBITAL_ASSOCIATION")
        println(record.toString())
    }
}
