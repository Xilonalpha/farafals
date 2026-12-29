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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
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
import com.synthesis.R
import com.synthesis.engine.xilon.HunterSectorPair
import com.synthesis.service.worker.HunterDiscoveryCampaign
import com.synthesis.service.worker.HunterStatus
import com.synthesis.service.worker.HunterSignalHistory
import com.synthesis.service.worker.AutonomousPlanetHunterSettings as Settings
import com.synthesis.service.worker.PlanetHunterEvidenceExport as Export
import com.synthesis.ui.i18n.LocalAppLanguage
import com.synthesis.ui.i18n.localizedAppContext
import com.synthesis.ui.components.ScientificStreamExportButton
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.text.DecimalFormatSymbols
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AutonomousPlanetHunterCard() {
    val context=LocalContext.current
    val language = LocalAppLanguage.current
    val localized = remember(context, language) { localizedAppContext(context) }
    val p=remember(context) { Settings.prefs(context) }
    var execution by remember(p) { mutableStateOf(Settings.snapshot(p)) }
    val manual by remember(context) { Settings.manualWorkInfo(context) }.collectAsState(initial = null)
    val periodic by remember(context) { Settings.periodicWorkInfo(context) }.collectAsState(initial = null)

    var selected by remember(p) { mutableStateOf(Settings.selected(p)) }
    var campaign by remember(p) { mutableStateOf(Settings.selectedCampaign(p)) }
    var enabled by remember(p) { mutableStateOf(p.getBoolean(Settings.ENABLED,false)) }
    var alerts by remember(p) { mutableStateOf(p.getBoolean(Settings.ALERTS,false)) }
    var status by remember(p) { mutableStateOf(HunterStatus.decode(p.getString(Settings.STATUS,null))) }
    var reviews by remember(p) { mutableLongStateOf(0) }
    var processed by remember(p) { mutableLongStateOf(0) }
    var last by remember(p) { mutableStateOf<JSONObject?>(null) }
    var hostSignals by remember(p) { mutableStateOf(emptyList<JSONObject>()) }
    var receipt by remember(p) { mutableStateOf<JSONObject?>(null) }
    var permissionDenied by remember { mutableStateOf(false) }
    fun capture(): Export.Snapshot {
        val all=p.all
        val newest = all[Settings.LATEST] as? String
        val tic = HunterSignalHistory.latestReview(newest)?.optLong("tic")
        return Export.Snapshot(newest,all[Settings.INDEX] as? String,
            Settings.selected(p).name,HunterStatus.decode(all[Settings.STATUS] as? String).encode(),
            all[Settings.PROCESSED] as? Long ?: 0L,all[Settings.REVIEWS] as? Long ?: 0L,System.currentTimeMillis(),
            tic?.let { all["signal_reviews_$it"] as? String }, all,
            java.io.File(context.noBackupFilesDir,"hunter-target-outcomes-v1"),
            java.io.File(context.noBackupFilesDir,"hunter-unpromoted-v1"))
    }
    val requestPermission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        permissionDenied=!allowed
    }
    LaunchedEffect(p) {
        while (true) {
            val refreshed = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val latest = HunterSignalHistory.latestReview(p.getString(Settings.LATEST,null))
                val related = latest?.optLong("tic")?.takeIf { it > 0 }?.let {
                    HunterSignalHistory.read(p.getString("signal_reviews_$it", null),p.getString("review_$it",null),
                        expectedTic=it).filterNot { row -> HunterSignalHistory.sameReceipt(latest,row) }
                }.orEmpty()
                Triple(latest,related,p.getString(Settings.INDEX,null)?.let { runCatching { JSONObject(it) }.getOrNull() }) to
                    (HunterStatus.decode(p.getString(Settings.STATUS,null)) to Settings.snapshot(p))
            }
            val (items, run) = refreshed
            status=run.first; execution=run.second
            processed=p.getLong(Settings.PROCESSED,0); reviews=p.getLong(Settings.REVIEWS,0)
            last=items.first; hostSignals=items.second; receipt=items.third
            delay(1800)
        }
    }
    OutlinedCard(Modifier.fillMaxWidth().testTag("planet_hunter_card")) {
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text(localized.getString(R.string.hunter_module_title), modifier=Modifier.semantics { heading() })
            Text(localized.getString(R.string.hunter_search_explanation))
            fun pairLabel(pair: HunterSectorPair): String = if (pair.adaptive)
                localized.getString(R.string.hunter_adaptive_pair, pair.label) else pair.label
            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                HunterSectorPair.entries.forEach { pair ->
                    FilterChip(selected==pair,onClick={ if (Settings.select(context,pair)) selected=pair },
                        enabled=Settings.activeSession(p)==null, label={ Text(pairLabel(pair)) })
                }
            }
            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                HunterDiscoveryCampaign.operationalEntries.forEach { option ->
                    val label = when (option) {
                        HunterDiscoveryCampaign.INDEX_ROSTER -> R.string.hunter_campaign_index
                        HunterDiscoveryCampaign.NO_RECORDED_EVENTS -> R.string.hunter_campaign_no_events
                        HunterDiscoveryCampaign.KNOWN_HOST_RESIDUALS -> R.string.hunter_campaign_known
                        HunterDiscoveryCampaign.SINGLE_DIP_REVIEW -> R.string.hunter_campaign_mono
                        HunterDiscoveryCampaign.UNCONFIRMED_HOST_RESIDUALS_RESEARCH -> error("Research-only campaign is not selectable")
                    }
                    FilterChip(campaign == option,
                        onClick = { campaign = option; Settings.selectCampaign(context, option) },
                        enabled = Settings.activeSession(p) == null,
                        modifier = Modifier.testTag("planet_hunter_campaign_" + option.name),
                        label = { Text(localized.getString(label)) })
                }
            }
            Text(localized.getString(R.string.hunter_campaign_scope))
            if (selected.adaptive) Text(localized.getString(R.string.hunter_adaptive_scope))
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Switch(checked=enabled,onCheckedChange={ enabled=it; Settings.repeat(context,it) },
                    modifier=Modifier.testTag("planet_hunter_periodic"))
                Text(localized.getString(R.string.hunter_periodic_toggle))
            }
            Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Switch(checked=alerts,onCheckedChange={
                    alerts=it; Settings.setAlerts(context,it); permissionDenied=false
                    if (it && Build.VERSION.SDK_INT>=33) requestPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                },modifier=Modifier.testTag("planet_hunter_alerts"))
                Text(localized.getString(R.string.hunter_alerts_toggle))
            }
            if (permissionDenied) Text(localized.getString(R.string.hunter_alerts_blocked))
            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick={ Settings.runOnce(context) },modifier=Modifier.testTag("planet_hunter_run")) {
                    Text(localized.getString(R.string.hunter_exec_start))
                }
                OutlinedButton(onClick={ Settings.stopOnce(context) },modifier=Modifier.testTag("planet_hunter_stop")) {
                    Text(localized.getString(R.string.hunter_exec_stop))
                }
            }
            FlowRow(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                ScientificStreamExportButton(label=localized.getString(R.string.hunter_export_csv),suggestedName="SINTESYS-Hunter.csv",mimeType="text/csv",
                    modifier=Modifier.testTag("planet_hunter_export_csv")) { output ->
                    output.bufferedWriter(Charsets.UTF_8).use { Export.writeCsv(capture(), it) }
                }
                ScientificStreamExportButton(label=localized.getString(R.string.hunter_export_json),suggestedName="SINTESYS-Hunter.json",mimeType="application/json",
                    modifier=Modifier.testTag("planet_hunter_export_json")) { output ->
                    output.bufferedWriter(Charsets.UTF_8).use { Export.writeJson(capture(), it) }
                }
            }
            HunterLiveTelemetry(localized, execution, manual, periodic.takeIf { enabled })
            Text(status.localizedText(localized), modifier=Modifier.testTag("planet_hunter_status"))
            Text(localized.getString(R.string.hunter_counter, processed, reviews))
            receipt?.let {
                val ranPair = HunterSectorPair.entries.firstOrNull { pair -> pair.name == it.optString("pair") }
                val pairText = ranPair?.let(::pairLabel)
                    ?: localized.getString(R.string.hunter_unknown_pair)
                val intersection=it.optInt("indexIntersection",-1)
                val excluded=it.optInt("ebExcluded",-1)
                val pairedRoster = it.optString("seedTargetScope") == "AT_LEAST_ONE_PRODUCT_PER_CONFIGURED_AB_GROUP"
                val rosterCount = if (pairedRoster) it.optInt("seedTargetCount",-1) else intersection
                if (rosterCount>=0 && excluded>=0) {
                    val label = if (pairedRoster) R.string.hunter_last_batch_ab_roster else R.string.hunter_last_batch
                    Text(localized.getString(label,pairText,rosterCount,excluded))
                } else Text("$pairText • N/A")
                val campaignProcessed=it.optLong("campaignTargetsProcessed",-1)
                val campaignScored=it.optLong("campaignTargetsScored",-1)
                if (campaignProcessed>=0 && campaignScored>=0) Text(localized.getString(R.string.hunter_campaign_counts,
                    campaignProcessed,campaignScored))

                it.optJSONObject("scopeNotEvaluated")?.takeIf { ranPair == selected }?.let { unvetted ->
                    when (unvetted.optString("scope")) {
                        "PEAK_NOT_VETTED" -> Text(localized.getString(R.string.hunter_depth_scope_not_vetted))
                        "SHADOW_ALTERNATES_NO_PROMOTION" ->
                            Text(localized.getString(R.string.hunter_alternate_peaks_review))
                        "RESIDUAL_NOT_SEARCHED" -> Text(localized.getString(R.string.hunter_residual_scope_not_searched,
                            unvetted.optInt("remainingA"), unvetted.optInt("originalA"),
                            unvetted.optInt("remainingB"), unvetted.optInt("originalB")))
                    }
                }
                if (status.kind == HunterStatus.Kind.RESIDUAL_WORK_LIMIT &&
                    (ranPair == selected || (ranPair == null && execution.tic == it.optLong("lastTic")))) {
                    val grid = it.optJSONObject("gridStop")
                    val requested = grid?.optInt("requestedGridPoints", 0) ?: 0
                    val done = grid?.optInt("completedGridPoints", -1) ?: -1
                    val minimum = grid?.optDouble("minimumDays") ?: Double.NaN
                    val maximum = grid?.optDouble("maximumDays") ?: Double.NaN
                    val reason = grid?.optString("reason")
                    if (reason == "VETTING_TIME_SLICE") Text(localized.getString(R.string.hunter_vetting_resume))
                    if (requested > 0 && done in 0 until requested && minimum.isFinite() &&
                        maximum.isFinite() && minimum > 0 && maximum > minimum) {
                        val fmt = java.text.NumberFormat.getNumberInstance(Locale.forLanguageTag(language.code)).apply {
                            maximumFractionDigits = 5
                        }
                        val message = when (reason) {
                            "UNREPRESENTABLE_GRID", "SINGLE_GRID_POINT_EXCEEDS_BUDGET" -> R.string.hunter_grid_blocked
                            "TIME_SLICE", "BUDGET" -> R.string.hunter_grid_pending
                            else -> R.string.hunter_grid_unfinished
                        }
                        Text(
                            localized.getString(message, done, requested, fmt.format(minimum), fmt.format(maximum)),
                            modifier = Modifier.testTag("planet_hunter_grid_progress"),
                        )
                    }
                }
                if (it.optBoolean("legacySameInputs") && it.optInt("replayOldCohortSize") > 0)
                    Text(localized.getString(R.string.hunter_replay_old_cohort, it.optInt("replayOldCohortDone"),
                        it.optInt("replayOldCohortSize")))
            }
            last?.let {
                val classification = runCatching { HunterStatus.Kind.valueOf(it.optString("catalogDisposition")) }.getOrNull()
                Text(if (classification != null) HunterStatus.of(classification).localizedText(localized)
                    else localized.getString(R.string.hunter_tce_not_checked))
                it.optJSONArray("tceMatches")?.let { matches ->
                    val names = (0 until matches.length()).mapNotNull { index -> matches.optJSONObject(index)?.optString("event") }
                    if (names.isNotEmpty()) Text("Exo.MAST: ${names.joinToString(", ")}")
                }
                val decimalSeparator = DecimalFormatSymbols.getInstance(Locale.forLanguageTag(language.code)).decimalSeparator
                val period = it.optString("period").replace('.', decimalSeparator)
                Text(localized.getString(R.string.hunter_last_signal, it.optLong("tic"), it.optInt("sectorA"),
                    it.optInt("sectorB"), period, it.optInt("B_supported"), it.optInt("B_covered")))
                Text(localized.getString(R.string.hunter_fits_files, it.optString("fileA"), it.optString("fileB")))
                it.optJSONObject("transitWindowEvidence")?.optJSONObject("crossTrendEvidence")
                    ?.optJSONObject("sweetReview")?.takeIf {
                        it.optString("scope") == "RAW_PDCSAP_FIXED_A_DESCRIPTIVE_NO_VETO_OR_FAP"
                    }?.let { sweet ->
                        val fmt = java.text.NumberFormat.getNumberInstance(Locale.forLanguageTag(language.code)).apply {
                            maximumFractionDigits = 1
                        }
                        fun amplitude(side: String): String {
                            val sectors = sweet.optJSONArray(side) ?: return "N/A"
                            if (sectors.length() == 0) return "N/A"
                            val peaks = (0 until sectors.length()).mapNotNull { i ->
                                val fits = sectors.optJSONObject(i)?.optJSONArray("fits") ?: return@mapNotNull null
                                (0 until fits.length()).mapNotNull { j ->
                                    fits.optJSONObject(j)?.optDouble("amplitudePpm")?.takeIf { v -> v.isFinite() && v >= 0 }
                                }.maxOrNull()
                            }
                            if (peaks.size != sectors.length()) return "N/A"
                            return peaks.maxOrNull()?.let { v -> fmt.format(v) } ?: "N/A"
                        }
                        Text(localized.getString(R.string.hunter_sweet_amplitude, amplitude("A"), amplitude("B")))
                    }
                it.optJSONObject("transitWindowEvidence")?.optJSONObject("fixedBoxHarmonicReview")
                    ?.takeIf { it.optBoolean("alternativeSearchTriggered") }
                    ?.let { review ->
                        val outcomes=review.optJSONObject("alternativeEvidence")?.optJSONArray("alternateRankOutcomes")
                        val count=(0 until (outcomes?.length() ?: 0)).count {
                            outcomes?.optJSONObject(it)?.optJSONObject("box") != null
                        }
                        Text(localized.getString(R.string.hunter_competing_harmonic_review,count))
                    }
                it.optJSONObject("pixelAndExternalVetting")?.let { review ->
                    val pixels = review.optJSONArray("pixels")
                    val targets = pixels?.length() ?: 0
                    val read = (0 until targets).count { i -> (pixels?.optJSONObject(i)?.optInt("rows") ?: 0) > 0 }
                    val catalogs = review.optJSONObject("field")?.optJSONArray("catalogs")?.length() ?: 0
                    Text(localized.getString(R.string.hunter_vetting_scope_receipt, read, targets, catalogs))
                }
            }
            if (hostSignals.isNotEmpty()) {
                val fmt = java.text.NumberFormat.getNumberInstance(Locale.forLanguageTag(language.code)).apply {
                    maximumFractionDigits = 5
                }
                hostSignals.forEach { previous ->
                    val period = previous.optDouble("period")
                    val kind = runCatching { HunterStatus.Kind.valueOf(previous.optString("catalogDisposition")) }.getOrNull()
                    if (period.isFinite()) {
                        val label = kind?.let { HunterStatus.of(it).localizedText(localized) }
                            ?: localized.getString(R.string.hunter_tce_not_checked)
                        Text("${fmt.format(period)} d · $label")
                    }
                }
            }
            Text(localized.getString(R.string.hunter_caveat))
        }
    }
}
