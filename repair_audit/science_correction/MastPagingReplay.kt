package com.synthesis.engine.xilon

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import kotlinx.coroutines.runBlocking

/** Live network proof for the production pager only, not Android or FITS analysis. */
fun main() = runBlocking {
    val request = JsonParser.parseString("""{
        "service":"Mast.Caom.Filtered", "format":"json", "pagesize":2, "page":1,
        "params":{"columns":"obsid,obs_id,target_name,provenance_name,sequence_number","filters":[
        {"paramName":"obs_collection","values":["TESS","HLSP"]},
        {"paramName":"dataproduct_type","values":["timeseries"]},
        {"paramName":"target_name","values":["110996418","0000000110996418","TIC 110996418"]}]}
    }""").asJsonObject
    var calls = 0
    val result = readMastPagedRows(request) { q ->
        calls++
        val p = ProcessBuilder("curl", "--proto", "=https", "-fsS", "--max-time", "75",
            "https://mast.stsci.edu/api/v0/invoke", "--data-urlencode", "request=$q")
            .redirectError(ProcessBuilder.Redirect.INHERIT).start()
        val data = p.inputStream.bufferedReader().use { it.readText() }
        check(p.waitFor() == 0)
        JsonParser.parseString(data).asJsonObject
    }
    val sectors = result.rows.map { it.asJsonObject }.mapNotNull { row: JsonObject ->
        row["sequence_number"]?.takeIf { !it.isJsonNull }?.asInt
    }.distinct().sorted()
    val identities = result.rows.all {
        it.asJsonObject["target_name"]?.asString?.removePrefix("TIC ")?.trimStart('0') == "110996418"
    }
    println("TIC=110996418 pages=$calls rows=${result.rows.size()} sectors=$sectors complete=${result.complete} identities=$identities")
    check(result.complete && result.rows.size() > 2 && calls > 1 && identities)
}
