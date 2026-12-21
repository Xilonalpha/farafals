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
    val pagesReceived: Int? = null,
    val scopeReachedEnd: Boolean? = null,
    val continuationAfter: String? = null,
) {
    val coverageNote: String?
        get() = listOfNotNull(
            if (endpoint.startsWith("https://simbad.cfa.harvard.edu/"))
                "CDS notice 2026-11-09: Harvard mirror through 2026-10-14. Verify freshness." else null,
            providerPreviewLimit?.let { "Requested at most $it provider rows; this route is a bounded positional preview." },
            pagesReceived?.let {
                "Received $it ordered pages; " +
                    if (scopeReachedEnd == true) "provider returned an empty continuation; not a catalogue exclusion."
                    else "continuation incomplete" + (continuationAfter?.let { key -> " after $key" } ?: "") + "."
            },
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
        val query:String, val table:String? = null, val bulk:Boolean = false,
        val cursorColumn:String? = null, val numericCursor:Boolean = true)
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
            return Source(name,urls,fields.split(","),"ASU $table ($fields) J2000 $ra $dec r=60 arcsec",table,
                cursorColumn = if (table == "I/355/gaiadr3") "Source" else "recno")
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
            },listOf("main_id","otype","ra","dec"),sim,cursorColumn="oid"),
            viz("VizieR Gaia DR3","I/355/gaiadr3","Source,RUWE,RA_ICRS,DE_ICRS"),
            viz("AAVSO VSX via VizieR","B/vsx/vsx","Name,Type,RAJ2000,DEJ2000"),
            viz("ASAS-SN via VizieR","II/366/catv2021","ASASSN-V,Type,RAJ2000,DEJ2000"),
            Source("Exoplanet.eu",listOf("https://exoplanet.eu/catalog/csv/"),
                listOf("name","planet_status","ra","dec"),"CSV name,planet_status,ra,dec local $cone",bulk=true),
            Source("ESO ObsCore pointings",listOf(tap("https://archive.eso.org/tap_obs/sync",eso)),
                listOf("obs_id","target_name","s_ra","s_dec"),eso,cursorColumn="obs_publisher_did",numericCursor=false)
        )
    }

    internal fun requireCompleteResponse(code:Int, range:String?) {
        require(code == 200 && range == null) { "Expected a complete catalog response" }
    }

    private fun readRows(s:Source, body:String):List<List<String>> {
        val rows=mutableListOf<List<String>>()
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
                    rows += ix.map { raw[it].trim() }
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
                        rows += names.map { rec.get(it).trim() }
                    }
                    require(!s.bulk || rows.isNotEmpty())
                }
        }
        return rows
    }

    internal fun parse(s:Source,body:String,ra:Double,dec:Double,url:String):InternationalCatalogEvidence =
        evidence(s,readRows(s,body),ra,dec,url)

    private fun evidence(s:Source, raw: List<List<String>>, ra:Double,dec:Double,url:String,
                         pages:Int?=null, reachedEnd:Boolean?=null, after:String?=null):InternationalCatalogEvidence {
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
        raw.forEach(::accept)
        val status=when {
            reachedEnd == false -> "INCOMPLETE_POSITIONAL_RESULTS"
            pages == null && !s.bulk && count >= PROVIDER_PREVIEW_LIMIT -> "TRUNCATED_POSITIONAL_RESULTS"
            omitted>0 -> "INCOMPLETE_POSITIONAL_RESULTS"
            rows.isEmpty() -> "NO_ROWS_RETURNED_NOT_EXCLUSION"
            else -> "POSITIONAL_RESULTS_UNVERIFIED"
        }
        return InternationalCatalogEvidence(s.name, status, rows, url, s.query, System.currentTimeMillis(),
            responseRows = count, unusableRows = omitted,
            providerPreviewLimit = PROVIDER_PREVIEW_LIMIT.takeUnless { s.bulk || pages != null },
            pagesReceived = pages, scopeReachedEnd = reachedEnd, continuationAfter = after)
    }

    private const val MOBILE_PAGE_BUDGET = 20

    internal fun pageUrl(s:Source,url:String,after:String?):String {
        val key=requireNotNull(s.cursorColumn)
        require(after == null || if (s.numericCursor) after.toLongOrNull()?.let { it > 0 } == true
            else after.length in 1..512 && after.none { it.isISOControl() })
        val target=url.toHttpUrl().newBuilder()
        if (s.table != null) {
            target.setQueryParameter("-out",(listOf(key)+s.fields).distinct().joinToString(","))
                .setQueryParameter("-sort",key)
            if (after != null) target.setQueryParameter(key,">$after")
        } else {
            val region = s.query.substringAfter(" FROM ")
            val seek = if (after == null) "" else if (s.numericCursor) " AND $key > $after"
                else " AND $key > '${after.replace("'", "''")}'"
            target.setQueryParameter("QUERY",
                "SELECT TOP $PROVIDER_PREVIEW_LIMIT $key,${s.fields.joinToString(",")} FROM $region AND $key IS NOT NULL$seek ORDER BY $key ASC")
        }
        return target.build().toString()
    }

    private fun datasetMark(s:Source,body:String):List<String>? =
        if (s.table == null) null else body.lineSequence().filter {
            it.startsWith("#INFO\tpublication_date=") || it.startsWith("#Name: ") ||
                it.startsWith("#Title: ") || it.startsWith("#Column\t")
        }.toList()

    /** Keep accepted pages on a later outage; never combine two mirrors mid-sweep. */
    internal suspend fun paged(s:Source,base:String,ra:Double,dec:Double,
                              read:suspend (String)->Pair<String,String>):InternationalCatalogEvidence {
        val accepted=mutableListOf<List<String>>()
        val key=requireNotNull(s.cursorColumn)
        val fields=(listOf(key)+s.fields).distinct()
        val displayIndices=s.fields.map(fields::indexOf)
        var after:String?=null
        var pages=0
        var endpoint=base
        var mark:List<String>?=null
        try {
            repeat(MOBILE_PAGE_BUDGET) {
                val (body,finalUrl)=read(pageUrl(s,base,after))
                check(finalUrl.toHttpUrl().host == base.toHttpUrl().host) { "Unexpected catalogue mirror change" }
                val nextMark=datasetMark(s,body)
                if (pages != 0) check(mark == nextMark) { "ASU dataset changed during paging" }
                val page=readRows(s.copy(fields=fields),body)
                require(page.size <= PROVIDER_PREVIEW_LIMIT)
                var end=after
                for (row in page) {
                    val raw=row.first()
                    val prev=end
                    if (s.numericCursor) {
                        val number=raw.toLong()
                        require(number > (prev?.toLong() ?: 0L))
                    } else {
                        require(raw.length in 1..512 && raw.none { it.isISOControl() })
                        require(prev == null || raw > prev)
                    }
                    end=raw
                }
                check(page.isEmpty() || end != after)
                endpoint=finalUrl
                pages++
                mark=nextMark
                if (page.isEmpty()) return evidence(s,accepted,ra,dec,endpoint,pages,true)
                accepted.addAll(page.map { row -> displayIndices.map { row[it] } })
                after=end
            }
        } catch (e:CancellationException) {
            throw e
        } catch (e:Exception) {
            if (pages == 0) throw e
        }
        return evidence(s,accepted,ra,dec,endpoint,pages,false,after)
    }

    private class CatalogHttpException(val status: Int) : Exception()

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
                    fun fetch(queryUrl: String): Pair<String,String> {
                        val call=(if (s.bulk) bulkClient else client).newCall(Request.Builder().url(queryUrl)
                            .header("User-Agent","SINTESYS/1.0 (Android astronomy; https://github.com/Xilonalpha/farafals)").build())
                        if (s.urls.size > 1) call.timeout().timeout(18,TimeUnit.SECONDS)
                        return call.execute().use { response ->
                            if (url == s.urls.first() && response.code in listOf(429,502,503,504)) {
                                val seconds=response.header("Retry-After")?.let { it.toLongOrNull() ?: 61L }
                                    ?: if (index==0) 4L else 12L
                                if (seconds in 0L..30L) retryAfter=maxOf(1L,seconds)*1000L
                            }
                            if (!response.isSuccessful) {
                                diagnostic(s.name + " HTTP " + response.code)
                                throw CatalogHttpException(response.code)
                            }
                            require(response.request.url.isHttps)
                            requireCompleteResponse(response.code,response.header("Content-Range"))
                            val stream=requireNotNull(response.body).source()
                            val maxBytes=if(s.bulk) 12_000_000L else 1_048_576L
                            check(!stream.request(maxBytes+1))
                            stream.readUtf8() to response.request.url.toString()
                        }
                    }
                    if (s.cursorColumn != null) {
                        try {
                            return@async paged(s,url,ra,dec) { query ->
                                ensureActive()
                                fetch(query)
                            }
                        } catch (e:CancellationException) { throw e }
                        catch (e:Exception) {
                            ensureActive()
                            diagnostic(s.name + " paging unavailable " + e.javaClass.simpleName)
                            if (e is CatalogHttpException || e is java.io.IOException) throw e
                        }
                    }
                    val (body, finalUrl)=fetch(url)
                    return@async parse(s,body,ra,dec,finalUrl)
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
