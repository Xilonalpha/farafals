package com.synthesis.engine.xilon

import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.apache.commons.csv.CSVFormat
import kotlinx.coroutines.*
import kotlin.math.*

data class InternationalCatalogEvidence(
    val catalog: String,
    val status: String,
    val rows: List<String>,
    val endpoint: String,
    val query: String,
    val checkedAtMillis: Long,
    val responseRows: Int? = null,
    val unusableRows: Int? = null,
    val providerPreviewLimit: Int? = null,
) {
    val coverageNote: String?
        get() = listOfNotNull(
            if (endpoint.startsWith("https://simbad.cfa.harvard.edu/"))
                "CDS notice 2026-11-09: Harvard mirror through 2026-10-14. Verify freshness." else null,
            providerPreviewLimit?.let { "Requested at most $it provider rows; this route is a bounded positional preview." },
            responseRows?.let { "Received $it rows; retained ${rows.size} positional records; unusable ${unusableRows ?: 0}." },
        ).takeIf { it.isNotEmpty() }?.joinToString(" ")
}

/** ICRS cone screening of catalog coordinates only. No epoch propagation or identity inference. */
internal object InternationalCatalogAudit {
    private val client = OkHttpClient.Builder().connectTimeout(8,TimeUnit.SECONDS)
        .readTimeout(25,TimeUnit.SECONDS).callTimeout(50,TimeUnit.SECONDS).build()
    // The full Exoplanet.eu export can take over one minute even on a healthy connection.
    private val bulkClient = client.newBuilder().callTimeout(150,TimeUnit.SECONDS)
        .readTimeout(75,TimeUnit.SECONDS).build()
    private const val radius = 1.0 / 60.0
    private const val PROVIDER_PREVIEW_LIMIT = 51
    internal data class Source(val name:String, val urls:List<String>, val fields:List<String>,
        val query:String, val table:String? = null, val bulk:Boolean = false)
    internal fun sources(ra:Double,dec:Double):List<Source> {
        require(ra >= 0 && ra < 360 && dec in -90.0..90.0)
        val cone = "CIRCLE('ICRS',$ra,$dec,$radius)"
        fun tap(url:String,sql:String) = url.toHttpUrl().newBuilder()
            .addQueryParameter("REQUEST","doQuery").addQueryParameter("LANG","ADQL")
            .addQueryParameter("FORMAT","csv").addQueryParameter("QUERY",sql).build().toString()
        fun viz(name:String,table:String,fields:String):Source {
            val urls = listOf("vizier.cfa.harvard.edu","vizier.idia.ac.za","vizier.cds.unistra.fr").map {
                "https://$it/viz-bin/asu-tsv".toHttpUrl().newBuilder()
                    .addQueryParameter("-source",table).addQueryParameter("-c","$ra $dec")
                    .addQueryParameter("-c.rs","60").addQueryParameter("-out.max",PROVIDER_PREVIEW_LIMIT.toString())
                    .addQueryParameter("-out",fields).build().toString()
            }
            return Source(name,urls,fields.split(","),"ASU $table ($fields) J2000 $ra $dec r=60 arcsec",table)
        }
        val sim = "SELECT TOP $PROVIDER_PREVIEW_LIMIT main_id,otype,ra,dec FROM basic WHERE 1=CONTAINS(POINT('ICRS',ra,dec),$cone)"
        val width = if (abs(dec)+radius >= 90) 180.0 else radius/cos(Math.toRadians(abs(dec)+radius))
        val bounds = if (ra-width >= 0 && ra+width < 360)
            "s_ra BETWEEN ${ra-width} AND ${ra+width} AND " else ""
        val eso = "SELECT TOP $PROVIDER_PREVIEW_LIMIT obs_id,target_name,s_ra,s_dec FROM ivoa.ObsCore WHERE " +
            "s_dec BETWEEN ${max(-90.0,dec-radius)} AND ${min(90.0,dec+radius)} AND " +
            bounds+"1=CONTAINS(POINT('ICRS',s_ra,s_dec),$cone)"
        return listOf(
            Source("SIMBAD",listOf("cfa.harvard.edu","idia.ac.za","cds.unistra.fr").map {
                tap("https://simbad.$it/simbad/sim-tap/sync",sim)
            },listOf("main_id","otype","ra","dec"),sim),
            viz("VizieR Gaia DR3","I/355/gaiadr3","Source,RUWE,RA_ICRS,DE_ICRS"),
            viz("AAVSO VSX via VizieR","B/vsx/vsx","Name,Type,RAJ2000,DEJ2000"),
            viz("ASAS-SN via VizieR","II/366/catv2021","ASASSN-V,Type,RAJ2000,DEJ2000"),
            Source("Exoplanet.eu",listOf("https://exoplanet.eu/catalog/csv/"),
                listOf("name","planet_status","ra","dec"),"CSV name,planet_status,ra,dec local $cone",bulk=true),
            Source("ESO ObsCore pointings",listOf(tap("https://archive.eso.org/tap_obs/sync",eso)),
                listOf("obs_id","target_name","s_ra","s_dec"),eso)
        )
    }

    internal fun requireCompleteResponse(code:Int, range:String?) {
        require(code == 200 && range == null) { "Expected a complete catalog response" }
    }

    internal fun parse(s:Source,body:String,ra:Double,dec:Double,url:String):InternationalCatalogEvidence {
        val rows=mutableListOf<String>()
        var count=0
        var omitted=0
        fun accept(row:List<String>) {
            count++
            val x=row[2].toDoubleOrNull()
            val y=row[3].toDoubleOrNull()
            if (x==null || y==null || !(x>=0 && x<360) || y !in -90.0..90.0 || row[0].isBlank()) {
                omitted++
                return
            }
            val h=sin(Math.toRadians((y-dec)/2)).pow(2)+cos(Math.toRadians(y))*cos(Math.toRadians(dec))*
                sin(Math.toRadians((x-ra)/2)).pow(2)
            if (h > sin(Math.toRadians(radius/2)).pow(2)) {
                if (!s.bulk) omitted++
                return
            }
            rows.add(JSONArray(row).toString())
        }
        if (s.table != null) {
            val lines=body.lines()
            require(lines.any { it.trim()=="#Name: ${s.table}" } &&
                lines.none { it.startsWith("#INFO") && it.contains("Error=",true) })
            val data=lines.filter { it.isNotBlank() && !it.startsWith("#") }
            require(s.fields.all { key -> lines.any { it.startsWith("#Column\t$key\t") } })
            if (data.isNotEmpty()) {
                val header=data.first().split('\t').map { it.trim() }
                val ix=s.fields.map { field -> header.indices.single { i -> header[i] == field } }
                val separator=data.indexOfFirst { it.startsWith("---") }
                require(separator in 1..2)
                for (line in data.drop(separator+1)) {
                    val raw=line.split('\t')
                    require(raw.size==header.size)
                    accept(ix.map { raw[it].trim() })
                }
            }
        } else {
            CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).build()
                .parse(body.removePrefix("\uFEFF").reader()).use { parser ->
                    val keys=parser.headerNames
                    require(keys.distinct().size == keys.size)
                    val names=s.fields.map { key -> keys.single { it.equals(key,true) } }
                    for (rec in parser) {
                        require(rec.isConsistent)
                        accept(names.map { rec.get(it).trim() })
                    }
                    require(!s.bulk || count>0)
                }
        }
        val status=when {
            !s.bulk && count >= PROVIDER_PREVIEW_LIMIT -> "TRUNCATED_POSITIONAL_RESULTS"
            omitted>0 -> "INCOMPLETE_POSITIONAL_RESULTS"
            rows.isEmpty() -> "NO_ROWS_RETURNED_NOT_EXCLUSION"
            else -> "POSITIONAL_RESULTS_UNVERIFIED"
        }
        return InternationalCatalogEvidence(s.name, status, rows, url, s.query, System.currentTimeMillis(),
            responseRows = count, unusableRows = omitted, providerPreviewLimit = PROVIDER_PREVIEW_LIMIT.takeUnless { s.bulk })
    }

    suspend fun search(ra:Double,dec:Double, diagnostic:(String)->Unit = {}):List<InternationalCatalogEvidence> = coroutineScope {
        sources(ra,dec).map { s -> async(Dispatchers.IO) {
            var last=s.urls.first()
            val attempts = s.urls + listOf(s.urls.first(),s.urls.first())
            var retryAfter = 0L
            for ((index,url) in attempts.withIndex()) {
                ensureActive()
                if (index >= s.urls.size) {
                    if (retryAfter == 0L) break
                    delay(retryAfter)
                    retryAfter = 0L
                }
                last=url
                try {
                    val call=(if (s.bulk) bulkClient else client).newCall(Request.Builder().url(url)
                        .header("User-Agent","SINTESYS/1.0 (Android astronomy; https://github.com/Xilonalpha/farafals)").build())
                    if (s.urls.size > 1) call.timeout().timeout(18,TimeUnit.SECONDS)
                    val evidence=call.execute().use { response ->
                        if (url == s.urls.first() && response.code in listOf(429,502,503,504)) {
                            val seconds=response.header("Retry-After")?.let { it.toLongOrNull() ?: 61L }
                                ?: if (index==0) 4L else 12L
                            if (seconds in 0L..30L) retryAfter=maxOf(1L,seconds)*1000L
                        }
                        if (!response.isSuccessful) {
                            diagnostic(s.name + " HTTP " + response.code)
                        }
                        require(response.request.url.isHttps)
                        requireCompleteResponse(response.code,response.header("Content-Range"))
                        val stream=requireNotNull(response.body).source()
                        val maxBytes=if(s.bulk) 12_000_000L else 1_048_576L
                        check(!stream.request(maxBytes+1))
                        parse(s,stream.readUtf8(),ra,dec,response.request.url.toString())
                    }
                    return@async evidence
                } catch (e:CancellationException) { throw e }
                catch (e:Exception) {
                    ensureActive()
                    if (index == 0 && e is java.io.IOException && !s.bulk) retryAfter = 4000L
                    diagnostic(s.name + " " + url.toHttpUrl().host + " " + e.javaClass.simpleName)
                }
            }
            InternationalCatalogEvidence(s.name, "UNAVAILABLE", emptyList(), last, s.query, System.currentTimeMillis(),
                providerPreviewLimit = PROVIDER_PREVIEW_LIMIT.takeUnless { s.bulk })
        }}.awaitAll()
    }
}
