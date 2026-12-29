package com.synthesis.service.worker
import com.synthesis.engine.xilon.*
import java.io.File
import kotlin.math.*
import org.json.JSONObject
import org.json.JSONArray
fun main(args:Array<String>){
 val lines=File(args.single()).readLines();var i=0
 while(i<lines.size) {
    val h=lines[i++].split('\t');check(h[0]=="CENTER");val label=h[1];val ra=h[2].toDouble();val dec=h[3].toDouble()
    val count=h[4].toInt()
    val all=List(count) {
       val p=lines[i++].split('\t');val nra=p[1].toDouble();val ndec=p[2].toDouble()
       var dr=nra-ra;if(dr>180.0)dr-=360.0;if(dr< -180.0)dr+=360.0
       GaiaNeighborStar(p[0],nra,ndec,dr*cos(Math.toRadians(dec))*3600.0,(ndec-dec)*3600.0,
        gaiaAngularSeparationArcsec(ra,dec,nra,ndec),p[3].toDoubleOrNull()?:Double.NaN,0.0,0.0,
        p[4].toDoubleOrNull(),p[5].toDoubleOrNull(),null,false,"DR3")
    }
    val raw=all.filter{it.separationArcsec<=60.0}
    val roster=GaiaRosterDigest().apply{raw.forEach{add(it.sourceId)}}.finish()
    val target=raw.filter{it.separationArcsec<=6.0}.singleOrNull()
    val targetG=target?.gMag?.takeIf{it.isFinite()}
    val resolved=raw.map { row ->
       val isTarget=row.sourceId==target?.sourceId
       val dg=if(targetG!=null)row.gMag-targetG else Double.NaN
       val flux=when{isTarget->1.0;targetG!=null&&dg.isFinite()->10.0.pow(-0.4*dg);else->Double.NaN}
       row.copy(isTargetStar=isTarget,deltaGMag=dg,fluxRatio=flux)
    }.sortedBy{it.separationArcsec}
    val inside=resolved.filter{!it.isTargetStar&&it.separationArcsec<=42.0}
    val ratio=if(raw.isNotEmpty()&&targetG!=null&&inside.all{it.fluxRatio.isFinite()&&it.fluxRatio>=0.0})
       inside.map{it.fluxRatio}.sum() else Double.NaN
    val status=if(ratio.isFinite())"WARN" else "UNAVAILABLE"
    val result=hunterGaiaFieldOperands(ra,dec,resolved,roster,target?.sourceId,targetG,ratio,status)
    check(validHunterGaiaFieldOperands(result));println(JSONObject().put("case",label).put("inputRows",count).put("evidence",result))
 }
 check(i==lines.size)
}
