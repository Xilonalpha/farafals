package com.synthesis.engine.xilon

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.PushbackReader
import java.nio.charset.CodingErrorAction
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resumeWithException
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
    val restoredPages: Int? = null,
    val continuationReason: String? = null,
    val firstPageAtMillis: Long? = null,
    val providerAttempts: List<String> = emptyList(),
) {
    val coverageNote: String?
        get() = listOfNotNull(
            if (endpoint.startsWith("https://simbad.cfa.harvard.edu/"))
                "CDS notice 2026-11-09: Harvard mirror through 2026-10-14. Verify freshness." else null,
            if (catalog == "ESO ObsCore pointings")
                "ESO publishes pointing centres in FK5/J2000; numeric cone screening is not a precise cross-frame match." else null,
            providerPreviewLimit?.let { "Requested at most $it provider rows; this route is a bounded positional preview." },
            pagesReceived?.let {
                "Received $it ordered pages; " +
                    if (scopeReachedEnd == true) "provider returned an empty continuation; not a persistent catalogue snapshot or source exclusion."
                    else "continuation incomplete" + (continuationAfter?.let { key -> " after $key" } ?: "") + "."
            },
            if(catalog=="Exoplanet.eu"&&scopeReachedEnd==true&&pagesReceived==null)
                "Complete bulk response transferred and CSV parser reached EOF; not a persistent catalogue snapshot or source exclusion." else null,
            restoredPages?.takeIf { it > 0 }?.let { "$it pages restored from the device checkpoint; original retrieval times retained." },
            continuationReason?.let { "Continuation status: $it." },
            providerAttempts.takeIf { it.isNotEmpty() }?.let { "Provider attempts: ${it.joinToString("; ")}." },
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
    // A TAP page includes server-side query execution, not just network latency.
    // SIMBAD's official alternate servers can have a transient database backlog.
    // A hard 18 s mirror deadline cancels even before the default 25 s read limit.
    // Keep a finite, cancellable 60 s complete request and 50 s idle-read limit
    // for SIMBAD only; do not extend every VizieR request or bypass TLS.
    private val simbadClient = client.newBuilder().callTimeout(60,TimeUnit.SECONDS)
        .readTimeout(50,TimeUnit.SECONDS).build()
    internal fun catalogClient(source:Source):OkHttpClient =
        if (source.bulk) bulkClient
        else if (source.name == "SIMBAD") simbadClient
        else client

    internal fun newCatalogCall(s:Source, queryUrl:String):Call {
        val call=catalogClient(s).newCall(Request.Builder().url(queryUrl)
            .header("User-Agent","SINTESYS/1.0 (Android astronomy; https://github.com/Xilonalpha/farafals)").build())
        if (s.urls.size > 1 && s.name != "SIMBAD") call.timeout().timeout(18,TimeUnit.SECONDS)
        return call
    }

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
        // Restrict the ordered OID search before evaluating the exact spherical cone.
        // On the official IDIA mirror the unbounded OID query exceeded 77 s; with
        // these conservative bounds both the first page and terminal page returned in 10 s.
        // Pad the rectangle only for rounding; CONTAINS keeps the original radius.
        val simRadius = radius + 1e-10
        val simWidth = if (abs(dec)+simRadius >= 90) 180.0
            else simRadius/cos(Math.toRadians(abs(dec)+simRadius))
        val simBounds = if (ra-simWidth >= 0 && ra+simWidth < 360)
            "ra BETWEEN ${ra-simWidth} AND ${ra+simWidth} AND " else ""
        val sim = "SELECT TOP $PROVIDER_PREVIEW_LIMIT main_id,otype,ra,dec FROM basic WHERE " +
            "dec BETWEEN ${max(-90.0,dec-simRadius)} AND ${min(90.0,dec+simRadius)} AND " +
            simBounds+"1=CONTAINS(POINT('ICRS',ra,dec),$cone)"
        val width = if (abs(dec)+radius >= 90) 180.0 else radius/cos(Math.toRadians(abs(dec)+radius))
        val bounds = if (ra-width >= 0 && ra+width < 360)
            "s_ra BETWEEN ${ra-width} AND ${ra+width} AND " else ""
        val eso = "SELECT TOP $PROVIDER_PREVIEW_LIMIT obs_id,target_name,s_ra,s_dec FROM ivoa.ObsCore WHERE " +
            "s_dec BETWEEN ${max(-90.0,dec-radius)} AND ${min(90.0,dec+radius)} AND " +
            bounds+"1=CONTAINS(POINT('ICRS',s_ra,s_dec),$cone)"
        return listOf(
            Source("SIMBAD",listOf("idia.ac.za","cfa.harvard.edu","cds.unistra.fr").map {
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

    /** Hold cancellation registration through the last body read, not only until headers arrive. */
    internal suspend fun <T> readCall(call: Call, consume: (Response) -> T): T =
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    val result = runCatching { response.use {
                        if (!continuation.isActive) throw CancellationException("Catalogue request cancelled")
                        consume(it)
                    } }
                    continuation.resumeWith(result)
                }
            })
        }

    internal fun readCompleteUtf8(response: Response, maxBytes: Int): String {
        requireCompleteResponse(response.code, response.header("Content-Range"))
        val body = requireNotNull(response.body)
        val announced = body.contentLength()
        require(announced < 0 || announced <= maxBytes) { "Catalogue body length exceeds transfer budget" }
        val stream = body.source()
        require(!stream.request(maxBytes.toLong() + 1)) { "Catalogue body exceeds transfer budget" }
        val bytes = stream.readByteArray()
        require(announced < 0 || announced == bytes.size.toLong()) { "Catalogue body length does not match Content-Length" }
        return InternationalPageJournal.decodeUtf8(bytes)
    }

    /**
     * Bulk Exoplanet.eu CSV is not FITS. Stage the complete HTTP entity on disk and then
     * stream its rows through the existing positional screen, retaining only cone matches.
     * The stage is private to this read and is never published as a reusable archive/cache.
     */
    internal fun readBulkCsv(response: Response, stageRoot: File, source: Source, ra: Double, dec: Double,
                             ensureReading: () -> Unit = {}): InternationalCatalogEvidence {
        require(source.bulk && source.table == null)
        requireCompleteResponse(response.code, response.header("Content-Range"))
        val body = requireNotNull(response.body)
        val announced = body.contentLength()
        if (!stageRoot.isDirectory && !stageRoot.mkdirs() && !stageRoot.isDirectory) {
            throw IOException("Bulk CSV staging directory unavailable")
        }
        // Keep mobile storage headroom, not a fixed science/data-size cap.
        val headroom = 32L * 1024 * 1024
        if (stageRoot.usableSpace <= headroom || announced >= 0 && announced > stageRoot.usableSpace - headroom) {
            throw IOException("Insufficient disk space for bulk CSV")
        }
        val stage = File.createTempFile("catalog-bulk-", ".tmp", stageRoot)
        try {
            var received = 0L
            FileOutputStream(stage).buffered().use { out ->
                val buffer = ByteArray(64 * 1024)
                val input = body.byteStream()
                while (true) {
                    ensureReading()
                    val size = input.read(buffer)
                    if (size < 0) break
                    if (size > stageRoot.usableSpace - headroom) {
                        throw IOException("Insufficient disk space for bulk CSV")
                    }
                    received += size
                    if (announced >= 0 && received > announced) throw IOException("Bulk CSV length mismatch")
                    out.write(buffer, 0, size)
                }
            }
            if (announced >= 0 && received != announced) throw IOException("Bulk CSV length mismatch")
            val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            return PushbackReader(InputStreamReader(FileInputStream(stage), decoder).buffered(), 1).use { reader ->
                val first = reader.read()
                if (first >= 0 && first != 0xFEFF) reader.unread(first)
                CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).build().parse(reader).use { parser ->
                    val keys = parser.headerNames
                    require(keys.distinct().size == keys.size)
                    val names = source.fields.map { key -> keys.single { it.equals(key, true) } }
                    val result = evidenceRows(source, parser.asSequence().map { record ->
                        ensureReading()
                        require(record.isConsistent)
                        val marker = record.get(0).trimStart()
                        require(!marker.startsWith("#ERROR", ignoreCase = true) &&
                            !(marker.startsWith("#") && marker.contains("QUERY_STATUS", ignoreCase = true) &&
                                (marker.contains("OVERFLOW", ignoreCase = true) || marker.contains("ERROR", ignoreCase = true))))
                        names.map { record.get(it).trim() }
                    }, ra, dec, response.request.url.toString())
                    require((result.responseRows ?: 0) > 0) { "Empty bulk CSV export" }
                    // Only this successful post-exhaustion branch marks the
                    // complete response scope, not an HTTP response or null.
                    // Invalid positional rows still retain INCOMPLETE status.
                    result.copy(scopeReachedEnd=true)
                }
            }
        } finally {
            stage.delete()
        }
    }

    private fun sameOrigin(expected: HttpUrl, actual: HttpUrl): Boolean =
        expected.isHttps && actual.isHttps && expected.host == actual.host &&
            expected.port == actual.port && actual.username.isEmpty() && actual.password.isEmpty() && actual.fragment == null

    private fun readRows(s:Source, body:String):List<List<String>> {
        val rows=mutableListOf<List<String>>()
        require(body.lineSequence().none { line ->
            val entry = line.trimStart().removePrefix("\uFEFF").trimStart()
            entry.startsWith("#ERROR", ignoreCase = true) ||
                (entry.startsWith("#") && entry.contains("QUERY_STATUS", ignoreCase=true) &&
                    (entry.contains("OVERFLOW", ignoreCase=true) || entry.contains("ERROR", ignoreCase=true)))
        }) { "TAP provider marked the result truncated or invalid" }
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
                         pages:Int?=null, reachedEnd:Boolean?=null, after:String?=null):InternationalCatalogEvidence =
        evidenceRows(s, raw.asSequence(), ra, dec, url, pages, reachedEnd, after)

    private fun evidenceRows(s:Source, raw:Sequence<List<String>>, ra:Double,dec:Double,url:String,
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
    private const val COMPLETE_CACHE_AGE_MS = 15 * 60_000L
    private val checkpointLocks = Array(32) { Mutex() }

    private fun scope(s:Source,base:String) =
        listOf("catalog-pages-v1",s.name,s.table.orEmpty(),s.cursorColumn.orEmpty(),s.numericCursor.toString(),
            s.fields.joinToString(","),s.query,base).joinToString("\u0000")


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
    internal suspend fun paged(s:Source,base:String,ra:Double,dec:Double,checkpointRoot:File?=null,
                              pageBudget:Int=MOBILE_PAGE_BUDGET,
                              read:suspend (String)->Pair<String,String>):InternationalCatalogEvidence {
        require(pageBudget > 0)
        val identity=scope(s,base)
        val lock=checkpointLocks[(identity.hashCode() and Int.MAX_VALUE) % checkpointLocks.size]
        return lock.withLock {
            val journal=checkpointRoot?.let { InternationalPageJournal(it,identity) }
            val accepted=mutableListOf<List<String>>()
            val key=requireNotNull(s.cursorColumn)
            val fields=(listOf(key)+s.fields).distinct()
            val displayIndices=s.fields.map(fields::indexOf)
            var after:String?=null
            var pages=0
            var restored=0
            var complete=false
            var endpoint=base
            var firstTime:Long?=null
            var lastTime:Long?=null
            var oldestTime:Long?=null
            var newestTime:Long?=null
            var restarted=false
            var firstRows:List<List<String>>?=null
            var mark:List<String>?=null
            val context=currentCoroutineContext()

            data class Decoded(val rows:List<List<String>>,val mark:List<String>?,val end:String?)
            fun decode(receipt:InternationalPageJournal.Page,cursor:String?,expectedMark:List<String>?):Decoded {
                val requested = pageUrl(s,base,cursor)
                check(receipt.request == requested) { "Catalogue checkpoint request changed" }
                val endpointUrl = receipt.endpoint.toHttpUrl()
                val requestUrl = requested.toHttpUrl()
                check(sameOrigin(requestUrl, endpointUrl)) { "Unexpected catalogue mirror change" }
                val esoResult = s.cursorColumn == "obs_publisher_did" &&
                    endpointUrl.encodedPath.matches(Regex("/tap_obs/async/[a-zA-Z0-9-]{1,128}/results/result")) &&
                    endpointUrl.query == null
                check(endpointUrl == requestUrl || esoResult) { "Unexpected catalogue response URL" }
                val nextMark=datasetMark(s,receipt.body)
                if (expectedMark != null) check(expectedMark == nextMark) { "ASU dataset changed during paging" }
                val rows=readRows(s.copy(fields=fields),receipt.body)
                require(rows.size <= PROVIDER_PREVIEW_LIMIT)
                var end=cursor
                for (row in rows) {
                    val raw=row.first()
                    val prev=end
                    if (s.numericCursor) require(raw.toLong() > (prev?.toLong() ?: 0L))
                    else {
                        require(raw.length in 1..512 && raw.none { it.isISOControl() })
                        require(prev == null || raw > prev)
                    }
                    end=raw
                }
                check(rows.isEmpty() || end != cursor)
                return Decoded(rows,nextMark,end)
            }
            fun accept(receipt:InternationalPageJournal.Page,decoded:Decoded) {
                if (pages == 0) {
                    firstTime=receipt.checkedAt
                    firstRows=decoded.rows
                }
                endpoint=receipt.endpoint
                pages++
                lastTime=receipt.checkedAt
                oldestTime=minOf(oldestTime ?: receipt.checkedAt, receipt.checkedAt)
                newestTime=maxOf(newestTime ?: receipt.checkedAt, receipt.checkedAt)
                mark=decoded.mark
                complete=decoded.rows.isEmpty()
                accepted.addAll(decoded.rows.map { row ->
                    val observed = displayIndices.map { row[it] }
                    // Unlike a cursor such as CDS recno, the ESO DID is a published product identifier.
                    if (s.cursorColumn == "obs_publisher_did") observed + row.first() else observed
                })
                after=decoded.end
            }
            fun entireSweepFresh(now:Long):Boolean =
                oldestTime?.let { now-it in 0..COMPLETE_CACHE_AGE_MS } == true &&
                    newestTime?.let { now-it in 0..COMPLETE_CACHE_AGE_MS } == true
            fun result(reason:String?=null) =
                evidence(s,accepted,ra,dec,endpoint,pages,complete,if (complete) null else after).copy(
                    checkedAtMillis=lastTime ?: System.currentTimeMillis(), restoredPages=restored,
                    firstPageAtMillis=firstTime, continuationReason=listOfNotNull(
                        if (restarted) "SOURCE_CHANGED_PREVIOUS_SWEEP_PRESERVED" else null,
                        if (complete && !entireSweepFresh(System.currentTimeMillis())) "POPULATION_RECEIPTS_OUTSIDE_FRESHNESS_WINDOW" else null, reason
                    ).takeIf { it.isNotEmpty() }?.joinToString("; "))
            try {
                journal?.replay(ensureActive = { context.ensureActive() }) { receipt ->
                    context.ensureActive()
                    if (complete) false else {
                        val decoded=try { decode(receipt,after,mark) }
                        catch (e:CancellationException) { throw e }
                        catch (_:Exception) { null }
                        if (decoded == null) false else {
                            accept(receipt,decoded)
                            restored++
                            true
                        }
                    }
                }

                if (complete && entireSweepFresh(System.currentTimeMillis()))
                    return@withLock result()
                if (complete) {
                    // Start a new sweep only for an expired complete checkpoint.
                    val request=pageUrl(s,base,null)
                    val (body,url)=read(request)
                    context.ensureActive()
                    val receipt=InternationalPageJournal.Page(request,url,body,System.currentTimeMillis())
                    val fresh=decode(receipt,null,null)
                    context.ensureActive()
                    journal?.preserveSuperseded()
                    journal?.append(receipt)
                    accepted.clear(); pages=0; restored=0; after=null; mark=null; complete=false; oldestTime=null; newestTime=null
                    accept(receipt,fresh)
                    if (complete) return@withLock result()
                } else if (restored > 0) {
                    // Mutable providers are not promised snapshots. Compare verified
                    // first-page contents (not volatile ASU transport headers) before
                    // associating any new pages with a cross-invocation prefix.
                    val request=pageUrl(s,base,null)
                    val (body,url)=read(request)
                    context.ensureActive()
                    val receipt=InternationalPageJournal.Page(request,url,body,System.currentTimeMillis())
                    val first=decode(receipt,null,null)
                    context.ensureActive()
                    if (first.rows != firstRows || first.mark != mark) {
                        journal?.preserveSuperseded()
                        journal?.append(receipt)
                        accepted.clear(); pages=0; restored=0; after=null; mark=null; complete=false; oldestTime=null; newestTime=null
                        restarted=true
                        accept(receipt,first)
                        if (complete) return@withLock result()
                    }
                }
                repeat(pageBudget) {
                    context.ensureActive()
                    val request=pageUrl(s,base,after)
                    val (body,url)=read(request)
                    context.ensureActive()
                    val receipt=InternationalPageJournal.Page(request,url,body,System.currentTimeMillis())
                    val decoded=decode(receipt,after,mark)
                    context.ensureActive()
                    journal?.append(receipt)
                    accept(receipt,decoded)
                    if (complete) return@withLock result()
                }
            } catch (e:CancellationException) {
                throw e
            } catch (e:Exception) {
                if (pages == 0) throw e
                if (complete) {
                    complete=false
                    return@withLock result("STALE_CACHE_REFRESH_FAILED_${failureCode(e)}")
                }
                return@withLock result("PAUSED_${failureCode(e)}")
            }
            result("NEXT_SLICE_AVAILABLE")
        }
    }

    private class CatalogHttpException(val status: Int) : Exception()

    internal fun failureCode(e:Exception):String = when(e) {
        is CatalogHttpException -> "HTTP_${e.status}"
        is java.net.SocketTimeoutException -> "TRANSPORT_TIMEOUT"
        is java.io.InterruptedIOException -> if (e.message.equals("timeout", ignoreCase=true))
            "TRANSPORT_TIMEOUT" else "IO_InterruptedIOException"
        is java.net.UnknownHostException -> "DNS_UNAVAILABLE"
        is javax.net.ssl.SSLException -> "TLS_FAILURE"
        is java.net.ConnectException -> "CONNECTION_FAILED"
        is java.io.IOException -> "IO_${e.javaClass.simpleName}"
        else -> "RESPONSE_${e.javaClass.simpleName}"
    }

    private const val ESO_TAP_HOST = "archive.eso.org"
    private const val ESO_UWS_PATH = "/tap_obs/async"
    private val esoUwsClient = client.newBuilder().followRedirects(false).build()

    internal fun esoJobLocation(request:HttpUrl, location:String?):HttpUrl {
        val job=requireNotNull(location?.let(request::resolve)) { "ESO UWS missing job location" }
        require(job.isHttps && job.host == ESO_TAP_HOST && job.port == 443 &&
            job.username.isEmpty() && job.password.isEmpty() && job.query == null && job.fragment == null &&
            job.encodedPath.matches(Regex("/tap_obs/async/[a-zA-Z0-9-]{1,128}"))) {
            "Unexpected ESO UWS job location"
        }
        return job
    }

    /** ESO's documented UWS flow: create, start on the job URL, poll phase, fetch actual CSV.
     * Each page remains tied to the exact ADQL and cursor; an unfinished job is not an empty page.
     */
    internal suspend fun fetchEsoUws(queryUrl:String, transport:OkHttpClient=esoUwsClient,
                                     diagnostic:(String)->Unit = {}):Pair<String,String> {
        val sync = queryUrl.toHttpUrl()
        require(sync.isHttps && sync.host == ESO_TAP_HOST && sync.port == 443 && sync.encodedPath == "/tap_obs/sync")
        val async = "https://$ESO_TAP_HOST$ESO_UWS_PATH".toHttpUrl()
        val post = FormBody.Builder().add("REQUEST","doQuery").add("LANG","ADQL").add("FORMAT","csv")
            .add("QUERY",requireNotNull(sync.queryParameter("QUERY"))).build()
        fun request(url:HttpUrl) = Request.Builder().url(url)
            .header("User-Agent","SINTESYS/1.0 (Android astronomy; https://github.com/Xilonalpha/farafals)")
        val job = readCall(transport.newCall(request(async).post(post).build())) {
            if (it.code != 303) throw CatalogHttpException(it.code)
            esoJobLocation(async,it.header("Location"))
        }
        var completed = false
        try {
            currentCoroutineContext().ensureActive()
            readCall(transport.newCall(request(job).post(FormBody.Builder().add("PHASE","RUN").build()).build())) {
                if (it.code != 303) throw CatalogHttpException(it.code)
                require(esoJobLocation(job,it.header("Location")) == job)
            }
            val phaseUrl = job.newBuilder().addPathSegment("phase").build()
            val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(70)
            while (System.nanoTime() < deadline) {
                currentCoroutineContext().ensureActive()
                val phase = readCall(transport.newCall(request(phaseUrl).build())) {
                    if (!it.isSuccessful) throw CatalogHttpException(it.code)
                    check(it.request.url == phaseUrl)
                    readCompleteUtf8(it,128).trim()
                }
                when (phase) {
                    "COMPLETED" -> {
                        val result = job.newBuilder().addPathSegments("results/result").build()
                        val page = readCall(transport.newCall(request(result).build())) {
                            if (!it.isSuccessful) throw CatalogHttpException(it.code)
                            check(it.request.url == result)
                            require(it.body?.contentType()?.let { type -> type.type=="text" && type.subtype=="csv" } == true)
                            readCompleteUtf8(it,InternationalPageJournal.MAX_BODY_BYTES) to result.toString()
                        }
                        completed = true
                        return page
                    }
                    "PENDING","QUEUED","EXECUTING" -> delay(1500)
                    else -> throw java.io.IOException("ESO UWS did not complete")
                }
            }
            throw java.net.SocketTimeoutException("ESO UWS phase deadline")
        } finally {
            // Abort only this application's verified unfinished job, never
            // delete results or follow an arbitrary redirect. Retain the
            // original exception/cancellation even if cleanup fails.
            if (!completed) withContext(NonCancellable) {
                val outcome = try {
                    val abort = transport.newCall(request(job).post(
                        FormBody.Builder().add("PHASE","ABORT").build()).build())
                    abort.timeout().timeout(5,TimeUnit.SECONDS)
                    readCall(abort) {
                        if (it.code != 303) throw CatalogHttpException(it.code)
                        require(esoJobLocation(job,it.header("Location")) == job)
                    }
                    "ESO UWS abort requested"
                } catch (e:Exception) {
                    "ESO UWS abort unconfirmed " + failureCode(e)
                }
                runCatching { diagnostic(outcome) }
            }
        }
    }

    suspend fun search(ra:Double,dec:Double, checkpointRoot:File?=null, selected:Set<String>?=null,
                       bulkTempRoot:File?=checkpointRoot,
                       diagnostic:(String)->Unit = {}):List<InternationalCatalogEvidence> = coroutineScope {
        sources(ra,dec).filter { selected == null || it.name in selected }.map { s -> async(Dispatchers.IO) {
            var last=s.urls.first()
            val failedAttempts=mutableListOf<String>()
            val ordered = if (checkpointRoot == null || s.cursorColumn == null) s.urls else
                s.urls.sortedByDescending { InternationalPageJournal(checkpointRoot,scope(s,it)).exists() }
            val attempts = ordered + listOf(s.urls.first(),s.urls.first())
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
                    suspend fun <T> fetchWith(queryUrl: String, consume: (Response) -> T): T {
                        val call=newCatalogCall(s,queryUrl)
                        return readCall(call) { response ->
                            if (url == s.urls.first() && response.code in listOf(429,502,503,504)) {
                                val seconds=response.header("Retry-After")?.let { it.toLongOrNull() ?: 61L }
                                    ?: if (index==0) 4L else 12L
                                if (seconds in 0L..30L) retryAfter=maxOf(1L,seconds)*1000L
                            }
                            if (!response.isSuccessful) {
                                diagnostic(s.name + " HTTP " + response.code)
                                throw CatalogHttpException(response.code)
                            }
                            require(sameOrigin(queryUrl.toHttpUrl(), response.request.url))
                            consume(response)
                        }
                    }
                    suspend fun fetch(queryUrl: String): Pair<String,String> = fetchWith(queryUrl) { response ->
                        readCompleteUtf8(response, InternationalPageJournal.MAX_BODY_BYTES) to response.request.url.toString()
                    }
                    if (s.bulk) {
                        val staging = requireNotNull(bulkTempRoot) { "Bulk catalogue needs app-owned staging storage" }
                        val context = currentCoroutineContext()
                        val result = fetchWith(url) { response ->
                            readBulkCsv(response, staging, s, ra, dec) { context.ensureActive() }
                        }
                        return@async result.copy(providerAttempts=failedAttempts.toList())
                    }
                    if (s.cursorColumn != null) {
                        try {
                            val result=paged(s,url,ra,dec,checkpointRoot) { query ->
                                ensureActive()
                                if (s.cursorColumn == "obs_publisher_did") fetchEsoUws(query, diagnostic=diagnostic) else fetch(query)
                            }
                            return@async result.copy(providerAttempts=failedAttempts.toList())
                        } catch (e:CancellationException) { throw e }
                        catch (e:Exception) {
                            ensureActive()
                            diagnostic(s.name + " paging unavailable " + failureCode(e))
                            if (e is CatalogHttpException || e is java.io.IOException) throw e
                            failedAttempts += url.toHttpUrl().host + ": paging " + failureCode(e)
                        }
                    }
                    val (body, finalUrl)=fetch(url)
                    return@async parse(s,body,ra,dec,finalUrl).copy(providerAttempts=failedAttempts.toList())
                } catch (e:CancellationException) { throw e }
                catch (e:Exception) {
                    ensureActive()
                    if (index == 0 && e is java.io.IOException && !s.bulk) retryAfter = 4000L
                    val attempt=url.toHttpUrl().host + ": " + failureCode(e)
                    failedAttempts += attempt
                    diagnostic(s.name + " " + attempt)
                }
            }
            InternationalCatalogEvidence(s.name, "UNAVAILABLE", emptyList(), last, s.query, System.currentTimeMillis(),
                providerPreviewLimit = PROVIDER_PREVIEW_LIMIT.takeUnless { s.bulk },
                continuationReason = "NO_VERIFIED_RESPONSE", providerAttempts = failedAttempts.toList())
        }}.awaitAll()
    }
}

