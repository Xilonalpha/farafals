package com.synthesis.ui.screens.xilon

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.synthesis.engine.xilon.HunterSectorPair
import com.synthesis.service.worker.AutonomousPlanetHunterSettings as Settings
import com.synthesis.service.worker.PlanetHunterEvidenceExport as Export
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import com.synthesis.ui.components.ScientificExportButton
import kotlinx.coroutines.delay
import org.json.JSONObject

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AutonomousPlanetHunterCard() {
    val context=LocalContext.current
    val p=remember(context) { Settings.prefs(context) }
    var selected by remember(p) { mutableStateOf(Settings.selected(p)) }
    var enabled by remember(p) { mutableStateOf(p.getBoolean(Settings.ENABLED,false)) }
    var alerts by remember(p) { mutableStateOf(p.getBoolean(Settings.ALERTS,false)) }
    var status by remember(p) { mutableStateOf("") }
    var reviews by remember(p) { mutableLongStateOf(0) }
    var processed by remember(p) { mutableLongStateOf(0) }
    var last by remember(p) { mutableStateOf<JSONObject?>(null) }
    var receipt by remember(p) { mutableStateOf<JSONObject?>(null) }
    var permissionDenied by remember { mutableStateOf(false) }
    fun capture(): Export.Snapshot {
        val all=p.all
        return Export.Snapshot(all[Settings.LATEST] as? String,all[Settings.INDEX] as? String,
            Settings.selected(p).name,all[Settings.STATUS] as? String ?: "OPRIT",
            all[Settings.PROCESSED] as? Long ?: 0L,all[Settings.REVIEWS] as? Long ?: 0L,System.currentTimeMillis())
    }
    val requestPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        permissionDenied=!allowed
    }
    LaunchedEffect(p) {
        while (true) {
            status=p.getString(Settings.STATUS,"OPRIT • alege o pereche sau rulează manual").orEmpty()
            processed=p.getLong(Settings.PROCESSED,0)
            reviews=p.getLong(Settings.REVIEWS,0)
            last=p.getString(Settings.LATEST,null)?.let { runCatching { JSONObject(it) }.getOrNull() }
            receipt=p.getString(Settings.INDEX,null)?.let { runCatching { JSONObject(it) }.getOrNull() }
            delay(1800)
        }
    }
    OutlinedCard(Modifier.fillMaxWidth().testTag("planet_hunter_card")) {
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text("Autonomous Planet Hunter", modifier=Modifier.semantics { heading() })
            Text("Analizează curbe reale SPOC de 2 minute. Caută semnalul în primul sector și îl verifică fără o nouă căutare în următorul. Maximum două stele pe lot.")
            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                HunterSectorPair.entries.forEach { pair ->
                    FilterChip(selected==pair,onClick={ selected=pair; Settings.select(context,pair) },
                        label={ Text("${pair.a} → ${pair.b}") })
                }
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Switch(checked=enabled,onCheckedChange={ enabled=it; Settings.repeat(context,it) },
                    modifier=Modifier.testTag("planet_hunter_periodic"))
                Text("Fundal la 12 ore, când permite Android")
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Switch(checked=alerts,onCheckedChange={
                    alerts=it; Settings.setAlerts(context,it); permissionDenied=false
                    if (it && Build.VERSION.SDK_INT>=33) requestPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                },modifier=Modifier.testTag("planet_hunter_alerts"))
                Text("Alerte locale opționale")
            }
            if (permissionDenied) Text("Android a blocat alertele; semnalele eligibile tot se salvează local.")
            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick={ Settings.runOnce(context) },modifier=Modifier.testTag("planet_hunter_run")) {
                    Text("Rulează un lot")
                }
                OutlinedButton(onClick={ Settings.stopOnce(context) }) { Text("Oprește lotul manual") }
            }
            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                ScientificExportButton(label="Export CSV",suggestedName="SINTESYS-Hunter.csv",mimeType="text/csv",
                    modifier=Modifier.testTag("planet_hunter_export_csv")) {
                    val frozen=capture()
                    Export.csv(frozen).toByteArray(Charsets.UTF_8)
                }
                ScientificExportButton(label="Export JSON",suggestedName="SINTESYS-Hunter.json",mimeType="application/json",
                    modifier=Modifier.testTag("planet_hunter_export_json")) {
                    val frozen=capture()
                    Export.json(frozen).toByteArray(Charsets.UTF_8)
                }
            }
            Text(status.split(" • ", limit=2).map { tr(it) }.joinToString(" • "),modifier=Modifier.testTag("planet_hunter_status"))
            Text(tr("Ținte tratate: %1\$s · semnale pentru revizie: %2\$s").format(java.util.Locale.US,processed,reviews))
            receipt?.let {
                Text(tr("Ultimul lot: %1\$s · %2\$s TIC comune · %3\$s excluse prin TESS-EBs.").format(java.util.Locale.US,it.optString("pair"),it.optInt("indexIntersection"),it.optInt("ebExcluded")))
            }
            last?.let {
                Text(tr("Ultimul semnal pentru revizie: TIC %1\$s, %2\$s → %3\$s; perioadă %4\$s zile. În B: %5\$s/%6\$s ferestre.").format(java.util.Locale.US,it.optLong("tic"),it.optInt("sectorA"),it.optInt("sectorB"),it.optString("period"),it.optInt("B_supported"),it.optInt("B_covered")))
                Text("FITS A: ${it.optString("fileA")}\nFITS B: ${it.optString("fileB")}")
            }
            Text("Este un filtru de revizie, nu confirmare de planetă sau probabilitate de alarmă falsă. Veto-ul utilizează NASA TOI, pscomppars și catalogul TESS-EBs v1, a cărui acoperire este limitată.")
        }
    }
}
