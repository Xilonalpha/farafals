package com.synthesis.engine.xilon
import java.io.*
import java.security.MessageDigest
import org.json.JSONObject
import org.json.JSONArray
private fun hash(b: ByteArray)=MessageDigest.getInstance("SHA-256").digest(b).joinToString(""){"%02x".format(it)}
fun main(args:Array<String>){
    val d=File(args.single());val raw=File(d,"PLAN.json").readBytes()
    check(hash(raw)=="c79c1ead3ced4f71f96c18e0b48b724d77fc7baaeaecc3b471bebe67ad1865ea")
    val p=JSONObject(raw.toString(Charsets.UTF_8)); val ss=p.getJSONArray("series");val rows=p.getJSONArray("rows")
    val a=HashMap<Triple<Long,Int,String>,List<RawFitsCadence>>()
    for(i in 0 until ss.length()){
        val q=ss.getJSONObject(i);val b=File(d.parentFile,"morphology-lanes/"+q.getString("filename")).readBytes()
        check(hash(b)==q.getString("seriesSha256")); val n=q.getInt("rows")
        val series=DataInputStream(ByteArrayInputStream(b)).use{r->check(r.readInt()==n);List(n){val t=r.readDouble();val y=r.readDouble();val e=r.readDouble();RawFitsCadence(t,0.0,y,e)}.also{check(r.read()==-1)}}
        a[Triple(q.getLong("tic"),q.getInt("pass"),q.getString("side"))]=series
    }
    val out=JSONArray()
    for(i in 0 until rows.length()){
        val q=rows.getJSONObject(i)
        if(!q.getBoolean("reached")){out.put(JSONObject().put("index",i).put("status","ORIGINAL_NOT_REACHED_NOT_REPLAYED").put("result",JSONObject.NULL));continue}
        val tic=q.getLong("tic");val pass=q.getInt("pass_number");val g=q.getJSONArray("geometry")
        val period=g.getDouble(0);val epoch=g.getDouble(1);val hours=g.getDouble(2);val depth=q.getDouble("depth")
        val A=checkNotNull(a[Triple(tic,pass,"FITS_A")]);val B=checkNotNull(a[Triple(tic,pass,"FITS_B")])
        var calls=0
        val result=thirdAliasConflict(A,B,epoch,period,hours,depth,pass){calls++}
        // Supplementary evaluation of all four fixed clocks. Not a claim that original short-circuit evaluated them.
        val tests=JSONArray();var idx=0;var expectedCalls=0;var active=true
        for((side,series) in listOf("FITS_A" to A,"FITS_B" to B))for(offset in doubleArrayOf(epoch+period/3,epoch+2*period/3)){
            val h=predictSector(series,offset,period,hours,depth);val accept=HunterResiduals.passesRepeat(pass,h)
            if(active)expectedCalls++
            tests.put(JSONObject().put("side",side).put("offsetIndex",idx%2+1).put("epoch",offset).put("actuallyReachedInOriginalPrefix",active).put("status",h.status).put("covered",h.covered).put("supported",h.supported).put("control",h.control).put("passesRepeat",accept).put("controls",JSONArray(h.controls.map{x->JSONObject().put("percent",x.percent).put("covered",x.covered).put("hits",x.hits)})))
            active=active&&accept;idx++
        }
        check(calls==expectedCalls && active==result && result==q.getBoolean("worker_result"))
        out.put(JSONObject().put("index",i).put("result",result).put("actualOffsetCalls",calls).put("tests",tests))
    }
    File(d,"KOTLIN.json").writeText(JSONObject().put("scope",p.getString("scope")).put("rows",out).put("fap",JSONObject.NULL).toString(2)+"\n")
    println("original third alias calls replayed=3, one skipped gate preserved")
}
