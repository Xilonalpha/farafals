package com.synthesis.ui.screens.terra

import androidx.compose.material3.Text as MaterialText
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.localizedModuleFormat
import com.synthesis.data.neo.JplRequestGate
import com.synthesis.ui.components.ScientificExportButton
import com.google.gson.Gson
import java.security.MessageDigest
import java.time.Instant
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.google.gson.JsonParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.TimeUnit

internal data class OfficialNeoVectors(val target: String, val rows: List<List<String>>, val sourceUrl: String? = null, val sourceSha256: String? = null, val receivedUtc: String? = null)
private data class EsaEphemeris(val rows: List<List<String>>, val sourceUrl: String, val sourceSha256: String, val receivedUtc: String)
private fun ephemerisSha(raw: String) = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it.toInt() and 0xff) }

internal fun parseOfficialNeoVectors(json: String, number: String, firstJd: Double): OfficialNeoVectors {
    val root = JsonParser.parseString(json).asJsonObject
    val signature = root.getAsJsonObject("signature")
    require(signature["version"].asString == "1.2")
    require(signature["source"].asString.contains("Horizons", ignoreCase = true))
    require(!root.has("error"))
    val report = root["result"].asString
    fun header(name: String): String = report.lineSequence().first { it.substringBefore(':').trim() == name }.substringAfter(':').trim()
    val target = header("Target body name")
    require(target.substringBefore(' ').trim() == number)
    require(header("Center body name").startsWith("Earth (399)"))
    require(header("Center-site name") == "BODY CENTER")
    require(header("Output units") == "KM-S")
    require(header("Reference frame") == "ICRF")
    require(header("Output type") == "GEOMETRIC cartesian states")
    require(report.substringBefore("\$\$SOE").contains("JDTDB"))
    require(report.contains("\$\$SOE") && report.contains("\$\$EOE"))
    // This route requests four daily TDB dates at midnight. Check the two
    // redundant epoch representations agree without assigning UTC to TDB.
    val epochDay = firstJd - 2440587.5
    require(epochDay.isFinite() && epochDay == epochDay.toLong().toDouble())
    val calendarStart = LocalDate.ofEpochDay(epochDay.toLong())
    require(calendarStart.year >= 1583)
    val tdbDate = java.time.format.DateTimeFormatter.ofPattern("uuuu-MMM-dd", java.util.Locale.ENGLISH)
    val rows = report.substringAfter("\$\$SOE").substringBefore("\$\$EOE")
        .lineSequence().filter { it.isNotBlank() }.take(5).map { line ->
            line.trim().trimEnd(',').split(',').map(String::trim).also { x ->
                require(x.size == 8 && x[0].toDouble().isFinite() && x[1].isNotBlank())
                require(x.drop(2).all { it.toDoubleOrNull()?.isFinite() == true })
            }
        }.toList()
    require(rows.size == 4 && rows.withIndex().all { (i, row) ->
        val dayText = "A.D. ${calendarStart.plusDays(i.toLong()).format(tdbDate)} 00:00:00"
        val calendarText = row[1]
        val validCalendar = calendarText == dayText ||
            (calendarText.startsWith("$dayText.") &&
                calendarText.substringAfter("$dayText.").let { it.isNotEmpty() && it.all { digit -> digit == '0' } })
        kotlin.math.abs(row[0].toDouble() - firstJd - i) < 1e-8 && validCalendar
    })
    return OfficialNeoVectors(target, rows)
}

private val neoHorizonsClient = OkHttpClient.Builder()
    .followRedirects(false).followSslRedirects(false).retryOnConnectionFailure(false)
    .callTimeout(20, TimeUnit.SECONDS).build()

private fun readOfficialNeoVectors(number: String, date: LocalDate): OfficialNeoVectors {
    require(number.matches(Regex("[1-9][0-9]{0,8}")))
    val query = mapOf(
        "format" to "json", "COMMAND" to "'$number;'", "MAKE_EPHEM" to "YES",
        "EPHEM_TYPE" to "VECTORS", "CENTER" to "'500@399'", "START_TIME" to "'$date'",
        "STOP_TIME" to "'${date.plusDays(3)}'", "STEP_SIZE" to "'1d'", "REF_SYSTEM" to "ICRF",
        "REF_PLANE" to "FRAME", "OUT_UNITS" to "KM-S", "VEC_TABLE" to "2", "VEC_CORR" to "NONE",
        "CSV_FORMAT" to "YES"
    )
    val url = "https://ssd.jpl.nasa.gov/api/horizons.api".toHttpUrl().newBuilder()
        .apply { for ((key, value) in query) addQueryParameter(key, value) }.build()
    val request = Request.Builder().url(url)
        .header("User-Agent", "SINTESYS/2026.12 (https://github.com/Xilonalpha/farafals/issues)").build()
    val json = synchronized(JplRequestGate.lock) {
        neoHorizonsClient.newCall(request).execute().use { response ->
            require(response.isSuccessful)
            val source = checkNotNull(response.body).source()
            require(!source.request(65537))
            source.readUtf8()
        }
    }
    return parseOfficialNeoVectors(json, number, 2440587.5 + date.toEpochDay()).copy(sourceUrl=url.toString(), sourceSha256=ephemerisSha(json), receivedUtc=Instant.now().toString())
}

internal fun parseOfficialEsaEphemerides(reply: String, date: LocalDate): List<List<String>> {
    val lines = reply.lines().map(String::trim).filter(String::isNotEmpty)
    val d = java.time.format.DateTimeFormatter.ofPattern("uuuu/MM/dd", java.util.Locale.ROOT)
    require(lines.take(5) == listOf(
        "Ephemerides generation for: 99942 Apophis", "Observatory: 500 - Geocentric",
        "Initial Date: ${date.format(d)} 00:00 UTC", "Final Date: ${date.plusDays(3).format(d)} 00:00 UTC",
        "Time step: 1 days"
    ))
    require(lines.any { it.contains("Equatorial coordinates") && it.contains("Sky plane error") })
    val data = lines.dropWhile { !it.startsWith("===========") }.drop(1)
    require(data.size == 4)
    val cal = java.time.format.DateTimeFormatter.ofPattern("d MMM uuuu", java.util.Locale.ENGLISH)
    return data.mapIndexed { i, line ->
        val f = line.split(Regex("\\s+"))
        require(f.size == 29)
        val day = date.plusDays(i.toLong())
        require(LocalDate.parse(f.take(3).joinToString(" "), cal) == day)
        require(f[3].toDouble() == 0.0 && f[4].toDouble() == 40587.0 + day.toEpochDay())
        require(f.subList(5, 11).all { it.toDoubleOrNull()?.isFinite() == true })
        require(f[5].toInt() in 0..23 && f[6].toInt() in 0..59 && f[7].toDouble() in 0.0..<60.0)
        require(f[8].toInt() in -90..90 && f[9].toInt() in 0..59 && f[10].toDouble() in 0.0..<60.0)
        require(kotlin.math.abs(f[8].toInt()) != 90 || (f[9].toInt() == 0 && f[10].toDouble() == 0.0))
        require(f.subList(26, 28).all { it.endsWith('"') && it.dropLast(1).toDoubleOrNull()?.let { n -> n.isFinite() && n >= 0.0 } == true })
        require(f[28].toDoubleOrNull()?.isFinite() == true)
        listOf(day.toString(), f[4], f.subList(5, 8).joinToString(" "), f.subList(8, 11).joinToString(" "), f[26], f[27], f[28])
    }
}
private fun readOfficialEsa(date: LocalDate): EsaEphemeris {
    val url = "https://neo.ssa.esa.int/PSDB-portlet/ephemerides".toHttpUrl().newBuilder()
        .addQueryParameter("des", "99942 Apophis")
        .addQueryParameter("oc", "500")
        .addQueryParameter("t0", "${date}T00:00Z")
        .addQueryParameter("t1", "${date.plusDays(3)}T00:00Z")
        .addQueryParameter("ti", "1").addQueryParameter("tiu", "days").build()
    val request = Request.Builder().url(url).header("User-Agent", "SINTESYS/2026.12 (https://github.com/Xilonalpha/farafals/issues)").build()
    val reply = neoHorizonsClient.newCall(request).execute().use { response ->
        require(response.isSuccessful)
        val source = checkNotNull(response.body).source()
        require(!source.request(65537))
        source.readUtf8()
    }
    return EsaEphemeris(parseOfficialEsaEphemerides(reply, date), url.toString(), ephemerisSha(reply), Instant.now().toString())
}

@Composable
fun OfficialNeoEphemerisCard() {
    val ctx = LocalContext.current
    var number by remember { mutableStateOf("99942") }
    var answer by remember { mutableStateOf<OfficialNeoVectors?>(null) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var esaRows by remember { mutableStateOf<EsaEphemeris?>(null) }
    var esaBusy by remember { mutableStateOf(false) }
    var esaFailed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Efemeridă oficială NASA/JPL Horizons")
            Text("Patru puncte zilnice publicate pentru un asteroid numerotat. Nu este o estimare de impact.")
            OutlinedTextField(number, {
                if (it.length <= 9 && it.all { c -> c in '0'..'9' }) { number = it; answer = null; failed = false }
            }, modifier = Modifier.fillMaxWidth(), enabled = !busy, singleLine = true, label = { Text("Numărul asteroidului") })
            Button(enabled = !busy && answer == null && number.matches(Regex("[1-9][0-9]{0,8}")), onClick = {
                busy = true; failed = false; answer = null
                val id = number
                scope.launch {
                    try {
                        answer = withContext(Dispatchers.IO) { readOfficialNeoVectors(id, LocalDate.now(ZoneOffset.UTC)) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        failed = true
                    } finally {
                        busy = false
                    }
                }
            }) { Text(if (busy) "Interogare…" else "Citește efemerida") }
            if (failed) Text("Date oficiale indisponibile sau format neașteptat. Nicio traiectorie afișată.")
            answer?.let { vectors ->
                Text(vectors.target)
                Text("Geocentric · ICRF · TDB · poziție XYZ în km · viteză XYZ în km/s")
                ScientificExportButton("Exportă vectorii oficiali JPL","sintesys-jpl-ephemeris.json","application/json") {
                    Gson().toJson(mapOf("target" to vectors.target, "provider" to "NASA/JPL Horizons",
                        "source_url" to vectors.sourceUrl, "body_sha256_utf8" to vectors.sourceSha256,
                        "retrieved_utc" to vectors.receivedUtc, "frame" to "ICRF geocentric geometric",
                        "columns" to listOf("jd_tdb","calendar_tdb","x_km","y_km","z_km","vx_km_s","vy_km_s","vz_km_s"),
                        "raw_provider_values" to vectors.rows)).encodeToByteArray()
                }
                vectors.rows.forEach { row ->
                    Text("${row[1]} · JD ${row[0]}")
                row.subList(2, 8).forEachIndexed { index, value ->
                    Text("${listOf("X", "Y", "Z", "VX", "VY", "VZ")[index]}: $value")
                }
                }
            }
            Text("ESA NEOCC · 99942 Apophis · observație geocentrică (500)")
            Button(enabled = !esaBusy && esaRows == null, onClick = {
                esaBusy = true; esaFailed = false
                scope.launch {
                    try {
                        esaRows = withContext(Dispatchers.IO) { readOfficialEsa(LocalDate.now(ZoneOffset.UTC)) }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        esaFailed = true
                    } finally {
                        esaBusy = false
                    }
                }
            }) { Text(if (esaBusy) "Interogare ESA…" else "Citește efemerida ESA") }
            if (esaFailed) Text("Efemerida oficială ESA nu este disponibilă.")
            esaRows?.let { esa ->
                ScientificExportButton("Exportă efemerida oficială ESA","sintesys-esa-apophis-ephemeris.json","application/json") {
                    Gson().toJson(mapOf("target" to "99942 Apophis", "provider" to "ESA NEOCC",
                        "source_url" to esa.sourceUrl, "body_sha256_utf8" to esa.sourceSha256,
                        "retrieved_utc" to esa.receivedUtc, "frame" to "Geocentric optical equatorial, MPC 500",
                        "columns" to listOf("date_utc","mjd_utc","ra_h_m_s","dec_deg_arcmin_arcsec","err1_reported","err2_reported","axis_deg"),
                        "raw_provider_values" to esa.rows)).encodeToByteArray()
                }
            }
            esaRows?.rows?.forEach { row ->
                val errors = localizedModuleFormat("Sky-plane errors: %1\$s, %2\$s; axis %3\$s°", row[4], row[5], row[6])
                MaterialText("${row[0]} 00:00 UTC · MJD ${row[1]}\nRA (h m s): ${row[2]} · Dec (° ′ ″): ${row[3]}\n$errors")
            }
            TextButton(onClick = {
                runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://neo.ssa.esa.int/"))) }
            }) { Text("ESA NEOCC · serviciu oficial separat") }
        }
    }
}
