package com.synthesis.data.repository
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.net.URLEncoder
import java.io.File
import kotlinx.coroutines.runBlocking

fun main(args: Array<String>) = runBlocking {
    val directory = java.nio.file.Files.createTempDirectory("sintesys-archive-live").toFile()
    try {
        val result = InvestigationArchiveWriter(directory, args.first(), JsonObject()).use { store ->
            val count = if (args.first() == "gaia") {
                walkInvestigationGaiaCone(12.0,89.9,false,query={ sql ->
                    val p = ProcessBuilder("curl","-fsSL","--retry","2","--max-time","25",
                        "https://gea.esac.esa.int/tap-server/tap/sync?REQUEST=doQuery&LANG=ADQL&FORMAT=json&QUERY="+URLEncoder.encode(sql,"UTF-8"))
                        .redirectError(ProcessBuilder.Redirect.INHERIT).start()
                    val data = p.inputStream.bufferedReader().use { it.readText() }
                    check(p.waitFor()==0)
                    JsonParser.parseString(data).asJsonObject
                }) { row -> store.row(JsonObject().apply { addProperty("sourceId",row[0].asString); add("tapRow",row) }) }
            } else {
                File(args[1]).reader().use { reader ->
                    walkInvestigationHorizonsTable(boundedHorizonsLines(reader),args.getOrElse(2) { "OBSERVER" },store::sourceHeader,store::sourceTrailer) {
                        row -> store.row(JsonObject().apply { addProperty("csv",row) })
                    }
                }
            }
            store.seal(count)
        }
        File(directory,result.name).inputStream().use { verifyInvestigationArchive(it) }
        println("${args.first()} rows=${result.rows} sha256=${result.payloadSha256}")
    } finally { directory.deleteRecursively() }
}
