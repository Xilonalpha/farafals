package com.synthesis.data.repository
import com.google.gson.JsonParser
import com.google.gson.JsonObject
import java.time.Instant
import java.net.URLEncoder
import kotlinx.coroutines.runBlocking
fun liveCatalogJson(url: String): JsonObject {
    val p = ProcessBuilder("curl","-fsSL","--max-time","25", url).redirectError(ProcessBuilder.Redirect.INHERIT).start()
    val content = p.inputStream.bufferedReader().use { it.readText() }
    check(p.waitFor() == 0) { url }
    return JsonParser.parseString(content).asJsonObject
}
fun main(args: Array<String>) = runBlocking {
    when (args.single()) {
        "gaia" -> {
            var queries = 0
            val rows = readInvestigationGaiaCone(12.0, 89.9, false, query = { sql ->
                queries++
                liveCatalogJson("https://gea.esac.esa.int/tap-server/tap/sync?REQUEST=doQuery&LANG=ADQL&FORMAT=json&QUERY=" + URLEncoder.encode(sql,"UTF-8"))
            }, pageSize = 12)
            check(rows.size > 12)
            println("GAIA DR3: ${rows.size} verified rows, $queries total queries")
        }
        "usgs" -> {
            val from = Instant.parse("2026-11-19T00:00:00Z")
            val to = Instant.parse("2026-12-19T00:00:00Z")
            val q = "format=geojson&eventtype=earthquake&starttime=$from&endtime=$to&minmagnitude=4.0"
            val base = "https://earthquake.usgs.gov/fdsnws/event/1"
            val rows = readInvestigationUsgsWindow(from,to,{ liveCatalogJson("$base/count?$q").get("count").asInt },
                { off,limit -> liveCatalogJson("$base/query?$q&orderby=time&offset=$off&limit=$limit") }, 200)
            check(rows.size > 50)
            println("USGS: ${rows.size} verified scoped rows")
        }
    }
}
