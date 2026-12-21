package com.synthesis.ui.screens

import com.synthesis.ui.i18n.tr
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.components.ScientificExportButton
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.synthesis.engine.exoplanet.PublishedKepler9Timing
import com.synthesis.engine.exoplanet.PublishedTimingFit
import com.synthesis.ui.theme.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

@Composable
internal fun PublishedKepler9TimingCard() {
    val scope=rememberCoroutineScope()
    var fit by remember { mutableStateOf<PublishedTimingFit?>(null) }
    var busy by remember { mutableStateOf(false) }
    var msg by remember { mutableStateOf<String?>(null) }
    var index by remember { mutableIntStateOf(0) }
    Card(modifier=Modifier.testTag("hidden_planet_hunter"), colors=CardDefaults.cardColors(containerColor=DarkSurface)) {
        Column(Modifier.padding(16.dp), verticalArrangement=Arrangement.spacedBy(7.dp)) {
            Text("Hidden Planet Hunter • " + tr("TTV observate • Kepler-9 b"), color=AccentCyan)
            Text("Holczer et al. (2016), CDS J/ApJS/225/9, tabelul 3 • BJD_TDB, offset 2454900. Sistem cunoscut; abaterea de la o efemeridă liniară nu identifică o planetă nouă.",color=TextSecondary)
            Button(enabled=!busy, onClick={
                busy=true
                msg=null
                fit=null
                scope.launch {
                    try {
                        fit=withContext(Dispatchers.IO) {
                            val conn=(URL(PublishedKepler9Timing.endpoint).openConnection() as HttpURLConnection).apply {
                                connectTimeout=12000
                                readTimeout=15000
                                instanceFollowRedirects=false
                            }
                            try {
                                check(conn.responseCode==200)
                                val b=conn.inputStream.use { input ->
                                    java.io.ByteArrayOutputStream().use { out ->
                                        val chunk=ByteArray(8192)
                                        while (true) {
                                            val n=input.read(chunk)
                                            if(n<0) break
                                            check(out.size()+n <= 131072)
                                            out.write(chunk,0,n)
                                        }
                                        out.toByteArray()
                                    }
                                }
                                val digest = java.security.MessageDigest.getInstance("SHA-256").digest(b)
                            .joinToString("") { "%02x".format(it.toInt() and 0xff) }
                        PublishedKepler9Timing.fit(PublishedKepler9Timing.parse(b.decodeToString()))
                            .copy(sourceDigest=digest, sourceRetrievedUtc=java.time.Instant.now().toString())
                            } finally { conn.disconnect() }
                        }
                        index=0
                    } catch (e: CancellationException) { throw e } catch (_:Exception) {
                        msg="Tabelul public CDS nu a putut fi preluat sau verificat. Nu sunt afișate valori substituite."
                    } finally { busy=false }
                }
            }) { Text(if(busy) "Se verifică tabelul CDS…" else "Încarcă măsurătorile publicate") }
            val result=fit
            if (result != null) {
                val r=result.rows[index.coerceIn(result.rows.indices)]
                fun fmt(x: Double?)=x?.let { String.format(Locale.US,"%.3f",it) } ?: "N/A"
                Text(tr("%1\$s/%2\$s tranzite: excluse marcajele de anomalie, suprapunerile și erorile substituite.").format(Locale.US,result.rows.size,result.sourceRowCount),color=TextSecondary)
                Text(tr("Perioadă ajustată: %1\$s zile; RMS reziduuri: %2\$s min.").format(Locale.US,String.format(Locale.US,"%.8f",result.periodDays),fmt(result.rmsMinutes)),color=AccentCyan)
                Slider(value=index.toFloat(), onValueChange={ index=kotlin.math.round(it).toInt() }, valueRange=0f..result.rows.lastIndex.toFloat())
                Text(tr("Tranzit %1\$s: observat − calculat = %2\$s min. Eroarea publicată a timpului observat: %3\$s min.").format(Locale.US,r.timing.epoch,fmt(r.ocMinutes),fmt(r.timing.timingErrorMinutes)),color=TextSecondary)
                val c=result.formalCovariance
                Text(tr("Erori standard formale: P %1\$s s; timp la epoca %2\$s: %3\$s s.")
                    .format(Locale.US,fmt(c.periodStandardErrorDays*86400),fmt(result.centerEpoch),fmt(c.centralTimeStandardErrorDays*86400)),color=TextSecondary)
                Text(tr("Suma pătratelor reziduurilor ponderate pe grad de libertate: %1\$s. Covarianța este condiționată de modelul liniar și de erorile publicate presupuse independente. Nu cuantifică variațiile reale, corelația reziduurilor sau eroarea unei predicții.")
                    .format(Locale.US,fmt(result.weightedResidualSquarePerDof)),color=TextSecondary)
                ScientificExportButton(label="Exportă CSV",suggestedName="Kepler-9b_TTV_Holczer2016_BJD-TDB.csv",mimeType="text/csv") { result.csv().encodeToByteArray() }
            }
            msg?.let { Text(it,color=AccentAmber) }
        }
    }
}
