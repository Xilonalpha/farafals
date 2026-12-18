package com.synthesis.engine.xilon

import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

data class InternationalCatalogEvidence(
    val catalog: String,
    val status: String,
    val rows: List<String>,
    val endpoint: String,
    val query: String,
    val checkedAtMillis: Long
)

/** Positional screening only: no identity, event match or novelty certification. */
internal object InternationalCatalogAudit {
    private val client = OkHttpClient.Builder()
        .callTimeout(15, TimeUnit.SECONDS).build()

    fun search(ra: Double, dec: Double): List<InternationalCatalogEvidence> {
        require(ra.isFinite() && ra >= 0 && ra < 360 && dec.isFinite() && dec in -90.0..90.0)
        val cone = "CIRCLE('ICRS', $ra, $dec, 0.0166666666667)"
        return listOf(
            Triple("SIMBAD", "https://simbad.cds.unistra.fr/simbad/sim-tap/sync",
                "SELECT TOP 51 main_id, otype, ra, dec FROM basic WHERE 1=CONTAINS(POINT('ICRS',ra,dec),$cone)"),
            Triple("VizieR AAVSO VSX", "https://tapvizier.cds.unistra.fr/TAPVizieR/tap/sync",
                "SELECT TOP 51 Name, Type, RAJ2000, DEJ2000 FROM \"B/vsx/vsx\" WHERE 1=CONTAINS(POINT('ICRS',RAJ2000,DEJ2000),$cone)")
        ).map { (catalog, endpoint, query) ->
            val now = System.currentTimeMillis()
            val endpoints = if (catalog == "SIMBAD") listOf(endpoint,
                endpoint.replace("simbad.cds.unistra.fr","simbad.cfa.harvard.edu"),
                endpoint.replace("simbad.cds.unistra.fr","simbad.idia.ac.za")) else listOf(endpoint)
            var evidence: InternationalCatalogEvidence? = null
            for (actualEndpoint in endpoints) {
            try {
                val url = actualEndpoint.toHttpUrl().newBuilder()
                    .addQueryParameter("request","doQuery").addQueryParameter("lang","ADQL")
                    .addQueryParameter("format","json").addQueryParameter("query",query).build()
                val request = Request.Builder().url(url).get().build()
                client.newCall(request).execute().use { response ->
                    check(response.isSuccessful)
                    val payload = requireNotNull(response.body)
                    val source = payload.source()
                    check(!source.request(1_048_577L)) { "Response exceeds limit" }
                    val json = JSONObject(source.readUtf8())
                    val metadata = json.getJSONArray("metadata")
                    check(metadata.length() == 4)
                    val data = json.getJSONArray("data")
                    val rows = (0 until minOf(data.length(),50)).map { i ->
                        val row = data.getJSONArray(i)
                        check(row.length()==4)
                        check(row.getDouble(2).isFinite() && row.getDouble(3).isFinite())
                        row.toString()
                    }
                    evidence = InternationalCatalogEvidence(catalog,
                        if (data.length()>50) "TRUNCATED_POSITIONAL_RESULTS"
                        else if (rows.isEmpty()) "NO_ROWS_RETURNED_NOT_EXCLUSION"
                        else "POSITIONAL_RESULTS_UNVERIFIED",
                        rows,actualEndpoint,query,now)
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                continue
            }
            if (evidence != null) break
            }
            evidence ?: InternationalCatalogEvidence(catalog,"UNAVAILABLE",emptyList(),endpoint,query,now)
        }
    }
}
