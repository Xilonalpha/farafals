package com.synthesis.engine.xilon
import java.io.File
import org.json.*
import java.security.MessageDigest
import kotlin.math.*

// Development metadata only. Never a source confirmation or control-null label.
fun main(args:Array<String>){
    val d=File(args.single());fun hash(b:ByteArray)=MessageDigest.getInstance("SHA-256").digest(b).joinToString(""){"%02x".format(it)}
    fun exact(n:String,h:String)=File(d,n).readBytes().also{check(hash(it)==h)}
    val plan=JSONObject(exact("A_HEADER_PLAN.json","8da22625db32a8eb46898c677df321252406346f8a25a3995fe525a11d2d2a58").toString(Charsets.UTF_8)); val list=plan.getJSONArray("rows")
    val receipt=JSONArray(File(d,"A_HEADER_RECEIPT.json").readText());check(receipt.length()==7)
    val tsv=exact("review-coverage-results.tsv","bab9c792ce0319a9b808c68d7df7bfe889f0425651edb01666b7f3ddbd364552").toString(Charsets.UTF_8).trim().lines(); val keys=tsv.first().split('\t');val rows=tsv.drop(1).map{keys.zip(it.split('\t')).toMap()}
    val out=JSONArray();for(i in 0 until list.length()){
        val q=list.getJSONObject(i);val tic=q.getLong("tic");val sec=q.getInt("A");val expected=q.getJSONArray("events");val refs=mutableListOf<Pair<JSONObject,HunterEphemeris>>()
        for(j in 0 until expected.length()){
            val ev=expected.getString(j);val (span,tn)=ev.split(":TCE_");val row=(0 until receipt.length()).map{receipt.getJSONObject(it)}.single{it.getLong("tic")==tic&&it.getString("event")==ev};check(row.getString("status")=="EXACT_PUBLIC_A_FIT_METADATA")
            val h=JSONObject(exact("$tic-$span-tce$tn.json",row.getString("sha256")).toString(Charsets.UTF_8)).getJSONObject("DV Data Header")
            check(h.getLong("TICID")==tic&&h.getString("EXTNAME")=="TCE_$tn"&&h.getString("SECTORS")==span&&h.getString("SIMDATA")=="0"&&h.getString("TIMESYS")=="TDB"&&h.getString("TIMEUNIT")=="d"&&h.getString("TIMEREF")=="SOLARSYSTEM"&&h.getDouble("BJDREFI")==2457000.0&&h.getDouble("BJDREFF")==0.0)
            refs.add(h to HunterEphemeris(tic,h.getDouble("TPERIOD"),h.getDouble("TEPOCH"),h.getDouble("TDUR")))
        }
        val actual=rows.filter{it["tic"]==tic.toString()&&it["scopeType"]=="TRIAL"&&it["holdoutStatus"]=="CONTROL_ALERT"}.distinctBy{listOf(it["periodDays"],it["epochBTJD"],it["durationHours"],it["B_supported"],it["B_covered"],it["B_control"])}
        for(r in actual){
            val local=HunterEphemeris(tic,r.getValue("periodDays").toDouble(),r.getValue("epochBTJD").toDouble(),r.getValue("durationHours").toDouble());val matches=JSONArray()
            for((h,ref) in refs){
                val m=HunterTceMatcher.compare(local,ref,h.getDouble("TSTART"),h.getDouble("TSTOP"));val ratio=local.periodDays/ref.periodDays
                val phaseError=abs(Math.IEEEremainder(local.epochBtjd+.5*local.periodDays-ref.epochBtjd,ref.periodDays))*1440
                val z=JSONObject().put("tce",h.getString("EXTNAME")).put("localToArchivePeriodRatio",ratio).put("halfPhaseNominalOffsetMinutes",phaseError).put("metadataOnlyMatch",m!=null).put("pairedCadenceCoverageVerified",false)
                if(m!=null)z.put("multiplier",m.multiplier).put("localPeriodIsLonger",m.localPeriodIsLonger).put("relativePeriodError",m.relativePeriodError).put("maximumPhaseErrorDays",m.maximumPhaseErrorDays).put("allowedPhaseErrorDays",m.allowedPhaseErrorDays).put("predictedLongEvents",m.predictedLongEvents)
                matches.put(z)
            }
            out.put(JSONObject().put("tic",tic).put("A_sector",sec).put("periodDays",local.periodDays).put("B_supported",r.getValue("B_supported").toInt()).put("B_covered",r.getValue("B_covered").toInt()).put("controlHits",r.getValue("B_control").toInt()).put("matches",matches))
        }
    }
    println(JSONObject().put("scope","EXACT_KOTLIN_A_ONLY_METADATA_MATCH_NOT_COVERAGE_NOT_FAP").put("rows",out).put("protectedAccess",false).put("calibrationEligible",false).toString(2))
}
